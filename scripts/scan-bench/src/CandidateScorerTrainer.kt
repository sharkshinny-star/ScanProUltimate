import com.example.scanpro.scanner.DocumentEdgeDetector
import com.example.scanpro.scanner.DocumentMlScorer
import com.example.scanpro.scanner.MlPreprocess
import com.example.scanpro.scanner.MlSegmentation
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Trains the dual candidate reranker & clutter classifier MLPs embedded in `DocumentMlScorer.kt`:
 *  - Hybrid MLP (`18 -> 16 -> 2`): combines geometry, edge/bezel cues, and `scanpro_doc_seg_v1.tflite` masks.
 *  - Fallback MLP (`14 -> 14 -> 2`): runs cleanly even when neural segmentation is unavailable.
 *
 * Strictly trains and validates on independent synthetic high-res (`1280x960`) scenes from `DocTrainData`, keeping
 * all `Bench.kt` test scenes 100% held-out to verify genuine out-of-distribution generalization.
 */
object CandidateScorerTrainer {
    private class Row(
        val features: FloatArray,
        val targetFit: Float,
        val targetIsPage: Float,
        val isPositiveScene: Boolean
    )

    private class Mlp(val nIn: Int, val nHidden: Int, seed: Long) {
        val w1 = FloatArray(nHidden * nIn)
        val b1 = FloatArray(nHidden)
        val w2 = FloatArray(nHidden * 2)
        val b2 = FloatArray(2)

        private val mw1 = FloatArray(w1.size); private val vw1 = FloatArray(w1.size)
        private val mb1 = FloatArray(b1.size); private val vb1 = FloatArray(b1.size)
        private val mw2 = FloatArray(w2.size); private val vw2 = FloatArray(w2.size)
        private val mb2 = FloatArray(b2.size); private val vb2 = FloatArray(b2.size)
        private var step = 0

        init {
            val r = Random(seed)
            val s1 = sqrt(2.0 / nIn).toFloat()
            val s2 = sqrt(2.0 / nHidden).toFloat()
            for (i in w1.indices) w1[i] = (r.nextGaussian() * s1).toFloat()
            for (i in w2.indices) w2[i] = (r.nextGaussian() * s2).toFloat()
        }

        private fun sigmoid(x: Float): Float = if (x >= 0f) 1f / (1f + exp(-x)) else {
            val e = exp(x); e / (1f + e)
        }

        fun predict(x: FloatArray): Pair<Float, Float> {
            val h = FloatArray(nHidden)
            for (j in 0 until nHidden) {
                var s = b1[j]
                val off = j * nIn
                for (i in 0 until nIn) s += x[i] * w1[off + i]
                h[j] = if (s > 0f) s else 0f
            }
            var o0 = b2[0]; var o1 = b2[1]
            for (j in 0 until nHidden) {
                o0 += h[j] * w2[j]
                o1 += h[j] * w2[nHidden + j]
            }
            return sigmoid(o0) to sigmoid(o1)
        }

        fun trainEpoch(rows: List<Row>, lr: Float, weightDecay: Float = 6e-4f): Double {
            val gw1 = FloatArray(w1.size)
            val gb1 = FloatArray(b1.size)
            val gw2 = FloatArray(w2.size)
            val gb2 = FloatArray(b2.size)
            val h = FloatArray(nHidden)
            val gh = FloatArray(nHidden)
            var totalLoss = 0.0

            for (row in rows) {
                val x = row.features
                for (j in 0 until nHidden) {
                    var s = b1[j]
                    val off = j * nIn
                    for (i in 0 until nIn) s += x[i] * w1[off + i]
                    h[j] = if (s > 0f) s else 0f
                }
                var o0 = b2[0]; var o1 = b2[1]
                for (j in 0 until nHidden) {
                    o0 += h[j] * w2[j]
                    o1 += h[j] * w2[nHidden + j]
                }
                val pFit = sigmoid(o0).coerceIn(1e-6f, 1f - 1e-6f)
                val pPage = sigmoid(o1).coerceIn(1e-6f, 1f - 1e-6f)

                val t0 = row.targetFit
                val t1 = row.targetIsPage
                // Slightly upweight hard negatives vs abundant partial positives so clutter rejection is sharp
                val wClass = if (!row.isPositiveScene) 1.35f else 1.0f
                totalLoss += (-(t0 * ln(pFit) + (1f - t0) * ln(1f - pFit)) -
                    (t1 * ln(pPage) + (1f - t1) * ln(1f - pPage))) * wClass

                val g0 = (pFit - t0) * wClass
                val g1 = (pPage - t1) * wClass
                gb2[0] += g0; gb2[1] += g1
                for (j in 0 until nHidden) {
                    gw2[j] += g0 * h[j]
                    gw2[nHidden + j] += g1 * h[j]
                    gh[j] = g0 * w2[j] + g1 * w2[nHidden + j]
                }
                for (j in 0 until nHidden) {
                    if (h[j] <= 0f) continue
                    val g = gh[j]
                    gb1[j] += g
                    val off = j * nIn
                    for (i in 0 until nIn) gw1[off + i] += g * x[i]
                }
            }

            step++
            val invN = 1f / rows.size.coerceAtLeast(1)
            val beta1 = 0.9f; val b2Rate = 0.999f; val eps = 1e-8f
            val c1 = (1.0 - Math.pow(beta1.toDouble(), step.toDouble())).toFloat()
            val c2 = (1.0 - Math.pow(b2Rate.toDouble(), step.toDouble())).toFloat()

            fun apply(p: FloatArray, g: FloatArray, m: FloatArray, v: FloatArray, decay: Boolean) {
                for (i in p.indices) {
                    val gi = g[i] * invN
                    m[i] = beta1 * m[i] + (1f - beta1) * gi
                    v[i] = b2Rate * v[i] + (1f - b2Rate) * gi * gi
                    val mHat = m[i] / c1
                    val vHat = v[i] / c2
                    if (decay) p[i] *= (1f - lr * weightDecay)
                    p[i] -= lr * mHat / (sqrt(vHat) + eps)
                }
            }
            apply(w1, gw1, mw1, vw1, decay = true)
            apply(this.b1, gb1, mb1, vb1, decay = false)
            apply(w2, gw2, mw2, vw2, decay = true)
            apply(this.b2, gb2, mb2, vb2, decay = false)
            return totalLoss * invN
        }
    }

    fun run(args: Array<String>) {
        val reportPath = args.firstOrNull { it.startsWith("out=") }?.removePrefix("out=") ?: "build/scorer_training_report.txt"
        val modelPath = args.firstOrNull { it.startsWith("model=") }?.removePrefix("model=")
            ?: "../../app/src/main/assets/scanpro_doc_seg_v2.tflite"
        val scorerFile = File(args.firstOrNull { it.startsWith("scorer=") }?.removePrefix("scorer=")
            ?: "../../app/src/main/java/com/example/scanpro/scanner/DocumentMlScorer.kt")

        enable = "enable=true" in args
        rankByFit = "rankbyfit=false" !in args
        scorerDoc = "    /** Trained by `gradle run --args=\"train-scorer model=${File(modelPath).name}${if (rankByFit) "" else " rankbyfit=false"}\"` (T82). */\n"
        val reportFile = File(reportPath).apply { parentFile?.mkdirs(); writeText("") }
        fun log(s: String) {
            println(s)
            reportFile.appendText(s + "\n")
        }

        val t0 = System.currentTimeMillis()
        val modelBytes = File(modelPath).readBytes()
        val tlParsed = ThreadLocal.withInitial { TfliteFormat.ParsedModel(modelBytes) }
        log("Loaded TFLite segmentation model: $modelPath (${modelBytes.size} bytes)")

        fun inferSeg(gray: Mat, planes: Mat?): MlSegmentation {
            val inp = MlPreprocess.buildInput(gray, planes)
            val raw = tlParsed.get().run(inp)
            val nPix = MlPreprocess.MODEL_W * MlPreprocess.MODEL_H
            val p = FloatArray(nPix)
            val b = FloatArray(nPix)
            for (k in 0 until nPix) {
                p[k] = raw[k * 2]
                b[k] = raw[k * 2 + 1]
            }
            return MlSegmentation(p, b, MlPreprocess.MODEL_W, MlPreprocess.MODEL_H)
        }

        fun collectRows(nPos: Int, nNeg: Int, seedBase: Long): Pair<List<Row>, List<Row>> {
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 10)
            val pool = Executors.newFixedThreadPool(threads)
            try {
                val tasks = (0 until (nPos + nNeg)).map { i ->
                    val isNeg = i >= nPos
                    Callable {
                        val s = DocTrainData.generateHiResScene(seedBase + i * 1009L, negative = isNeg)
                        val hybOut = ArrayList<Row>()
                        val fbOut = ArrayList<Row>()
                        val rgba = Mat()
                        val fullChroma = DocumentEdgeDetector.chromaMap(
                            rgba.also { Imgproc.cvtColor(s.color, it, Imgproc.COLOR_BGR2RGBA) }
                        )
                        val fullPlanes = DocumentEdgeDetector.colourPlanes(rgba)
                        val qChroma = Mat(); val qPlanes = Mat()
                        Imgproc.resize(fullChroma, qChroma, Size(fullChroma.cols() / 4.0, fullChroma.rows() / 4.0), 0.0, 0.0, Imgproc.INTER_AREA)
                        Imgproc.resize(fullPlanes, qPlanes, Size(fullPlanes.cols() / 4.0, fullPlanes.rows() / 4.0), 0.0, 0.0, Imgproc.INTER_AREA)
                        fullChroma.release(); fullPlanes.release(); rgba.release()

                        fun addCandidates(cands: List<DocumentEdgeDetector.TrainingCandidate>, dst: MutableList<Row>) {
                            for (c in cands) {
                                val candPts = c.points.map { P(it.x / c.analysisWidth * W, it.y / c.analysisHeight * H) }
                                val ov = if (!isNeg) iou(s.truth, candPts) else 0.0
                                val fit = if (isNeg) 0f else ov.pow(1.45).toFloat().coerceIn(0f, 1f)
                                val isPage = if (!isNeg && ov >= 0.45) 1f else 0f
                                dst += Row(c.features, fit, isPage, !isNeg)
                            }
                        }

                        // Hybrid mode: both grey-only (live no-chroma edge case) and colour+live-quarter
                        val segGrey = inferSeg(s.gray, null)
                        addCandidates(DocumentEdgeDetector.collectCandidatesForTraining(s.gray, null, null, segGrey), hybOut)
                        val segCol = inferSeg(s.gray, qPlanes)
                        addCandidates(DocumentEdgeDetector.collectCandidatesForTraining(s.gray, qChroma, qPlanes, segCol), hybOut)

                        // Fallback OpenCV-only mode
                        addCandidates(DocumentEdgeDetector.collectCandidatesForTraining(s.gray, null, null, null), fbOut)
                        addCandidates(DocumentEdgeDetector.collectCandidatesForTraining(s.gray, qChroma, qPlanes, null), fbOut)

                        s.gray.release(); s.color.release(); qChroma.release(); qPlanes.release()
                        hybOut to fbOut
                    }
                }
                val hybAll = ArrayList<Row>()
                val fbAll = ArrayList<Row>()
                pool.invokeAll(tasks).forEach { fut ->
                    val (h, f) = fut.get()
                    hybAll += h
                    fbAll += f
                }
                return hybAll to fbAll
            } finally {
                pool.shutdown()
            }
        }

        val (trainHyb, trainFb) = collectRows(nPos = 260, nNeg = 150, seedBase = 30_000_000L)
        val (valHyb, valFb) = collectRows(nPos = 80, nNeg = 50, seedBase = 40_000_000L)
        log("Collected trainHyb=${trainHyb.size} (pos=${trainHyb.count { it.targetIsPage > 0.5f }}, neg=${trainHyb.count { !it.isPositiveScene }}), valHyb=${valHyb.size} in ${(System.currentTimeMillis() - t0)} ms")

        fun evalMlp(mlp: Mlp, rows: List<Row>): Triple<Double, Double, Double> {
            var fitMae = 0.0
            var posOk = 0; var posTot = 0
            var negOk = 0; var negTot = 0
            for (r in rows) {
                val (pFit, pPage) = mlp.predict(r.features)
                fitMae += abs(pFit - r.targetFit)
                if (r.targetIsPage > 0.5f) {
                    posTot++
                    if (pPage >= 0.48f) posOk++
                } else if (!r.isPositiveScene) {
                    negTot++
                    if (pPage < 0.48f) negOk++
                }
            }
            return Triple(fitMae / rows.size.coerceAtLeast(1), posOk.toDouble() / max(1, posTot), negOk.toDouble() / max(1, negTot))
        }

        fun trainWithBestVal(tag: String, mlp: Mlp, trainRows: List<Row>, valRows: List<Row>, epochs: Int = 540) {
            var bestScore = Double.NEGATIVE_INFINITY
            var bw1 = mlp.w1.copyOf(); var bb1 = mlp.b1.copyOf()
            var bw2 = mlp.w2.copyOf(); var bb2 = mlp.b2.copyOf()
            var bestEp = 1
            for (ep in 1..epochs) {
                val progress = (ep - 1.0) / (epochs - 1.0)
                val lr = (0.0012 + 0.5 * (0.016 - 0.0012) * (1.0 + kotlin.math.cos(Math.PI * progress))).toFloat()
                val trLoss = mlp.trainEpoch(trainRows, lr)
                if (ep >= 90 && ep % 15 == 0) {
                    val (vMae, vPos, vNeg) = evalMlp(mlp, valRows)
                    val score = vPos + vNeg - 1.4 * vMae
                    if (score > bestScore) {
                        bestScore = score
                        bestEp = ep
                        bw1 = mlp.w1.copyOf(); bb1 = mlp.b1.copyOf()
                        bw2 = mlp.w2.copyOf(); bb2 = mlp.b2.copyOf()
                    }
                    if (ep % 90 == 0 || ep == epochs) {
                        log("%-3s ep=%3d | loss=%.4f | valFitMAE=%.3f | valPosRecall=%.3f | valNegReject=%.3f".format(tag, ep, trLoss, vMae, vPos, vNeg))
                    }
                } else if (ep == 1) {
                    val (vMae, vPos, vNeg) = evalMlp(mlp, valRows)
                    log("%-3s ep=%3d | loss=%.4f | valFitMAE=%.3f | valPosRecall=%.3f | valNegReject=%.3f".format(tag, ep, trLoss, vMae, vPos, vNeg))
                }
            }
            bw1.copyInto(mlp.w1); bb1.copyInto(mlp.b1); bw2.copyInto(mlp.w2); bb2.copyInto(mlp.b2)
            val (vMae, vPos, vNeg) = evalMlp(mlp, valRows)
            log("$tag BEST ep=$bestEp | valFitMAE=${"%.3f".format(vMae)} | valPosRecall=${"%.3f".format(vPos)} | valNegReject=${"%.3f".format(vNeg)}")
        }

        try {
            val hybMlp = Mlp(DocumentMlScorer.TOTAL_FEATURES, 16, seed = 777L)
            trainWithBestVal("HYB", hybMlp, trainHyb, valHyb)

            val fbMlp = Mlp(DocumentMlScorer.BASE_FEATURES, 14, seed = 888L)
            trainWithBestVal("FB", fbMlp, trainFb, valFb)

            // Write trained weights directly into DocumentMlScorer.kt
            patchScorerFile(scorerFile, hybMlp, fbMlp)
            log("Updated trained weights in ${scorerFile.canonicalPath}")
        } catch (t: Throwable) {
            log("ERROR: ${t.stackTraceToString()}")
            throw t
        }
    }

    /** T82: `enable=true` writes IS_TRAINED = true (default false: turning the finder on is the bench gate's call). */
    private var enable = false
    /** T82: `rankbyfit=false` makes the scorer a page-or-clutter classifier only (see DocumentMlScorer.predict). */
    private var rankByFit = true
    private var scorerDoc = ""

    private fun patchScorerFile(file: File, hyb: Mlp, fb: Mlp) {
        val text = file.readText()
        val startTag = "    // <TRAINED_WEIGHTS_START>"
        val endTag = "    // <TRAINED_WEIGHTS_END>"
        val sIdx = text.indexOf(startTag)
        val eIdx = text.indexOf(endTag)
        require(sIdx >= 0 && eIdx > sIdx) { "Could not find trained weights markers in ${file.absolutePath}" }

        fun fmtArray(name: String, arr: FloatArray): String {
            val sb = StringBuilder()
            sb.append("    private val ").append(name).append(" = floatArrayOf(\n")
            for (i in arr.indices) {
                if (i % 8 == 0) sb.append("        ")
                sb.append("%.6ff".format(arr[i]))
                if (i + 1 < arr.size) sb.append(", ")
                if (i % 8 == 7 || i + 1 == arr.size) sb.append("\n")
            }
            sb.append("    )\n")
            return sb.toString()
        }

        val block = buildString {
            append(startTag).append("\n")
            append(scorerDoc)
            append("    internal const val IS_TRAINED = $enable\n")
            append("    private const val RANK_BY_FIT = $rankByFit\n")
            append("    private const val HYB_HIDDEN = ${hyb.nHidden}\n")
            append(fmtArray("HYB_W1", hyb.w1))
            append(fmtArray("HYB_B1", hyb.b1))
            append(fmtArray("HYB_W2", hyb.w2))
            append(fmtArray("HYB_B2", hyb.b2))
            append("\n")
            append("    private const val FB_HIDDEN = ${fb.nHidden}\n")
            append(fmtArray("FB_W1", fb.w1))
            append(fmtArray("FB_B1", fb.b1))
            append(fmtArray("FB_W2", fb.w2))
            append(fmtArray("FB_B2", fb.b2))
            append(endTag)
        }

        val updated = text.substring(0, sIdx) + block + text.substring(eIdx + endTag.length)
        file.writeText(updated)
    }
}
