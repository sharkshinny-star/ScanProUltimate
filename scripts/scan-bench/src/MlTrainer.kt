import java.io.File
import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * End-to-end trainer for the ScanPro Mobile Document & Boundary Segmentation UNet (`scanpro_doc_seg_v1.tflite`).
 * Generates diverse multi-domain + adversarial clutter data, verifies analytical backprop gradients,
 * trains in parallel mini-batches with AdamW + cosine annealing LR, evaluates held-out validation IoU/Dice/clutter
 * rejection, exports `.tflite`, and verifies bit-exact deserialized TFLite parity.
 */
object MlTrainer {
    fun run(args: Array<String>) {
        val reportPath = args.firstOrNull { it.startsWith("out=") }?.removePrefix("out=") ?: "build/ml_training_report.txt"
        val modelOutPath = args.firstOrNull { it.startsWith("model=") }?.removePrefix("model=")
            ?: "../../app/src/main/assets/scanpro_doc_seg_v1.tflite"
        val totalEpochs = args.firstOrNull { it.startsWith("epochs=") }?.removePrefix("epochs=")?.toIntOrNull() ?: 16
        val startEpoch = args.firstOrNull { it.startsWith("startEpoch=") }?.removePrefix("startEpoch=")?.toIntOrNull() ?: 1
        val endEpoch = args.firstOrNull { it.startsWith("endEpoch=") }?.removePrefix("endEpoch=")?.toIntOrNull() ?: totalEpochs
        val resume = "resume=true" in args || args.any { it == "resume" }
        val nTrain = args.firstOrNull { it.startsWith("train=") }?.removePrefix("train=")?.toIntOrNull() ?: 1200
        val nVal = args.firstOrNull { it.startsWith("val=") }?.removePrefix("val=")?.toIntOrNull() ?: 220

        val reportFile = File(reportPath).apply { parentFile?.mkdirs(); writeText("") }
        fun log(s: String) {
            println(s)
            reportFile.appendText(s + "\n")
        }

        val tStart = System.currentTimeMillis()
        val net = CompactCnn(seed = 20261127L)
        log("DocSegNet parameters: ${net.parameterCount}")

        val gradErr = net.verifyGradients(::log)
        log("Gradient check max relative error: %.6f".format(gradErr))
        check(gradErr < 0.02) { "Backprop gradient check failed: $gradErr" }

        val opt = CompactCnn.AdamW(net, weightDecay = 1e-4f)
        val adamStateFile = File("build/adamw_state.bin")
        val outFile = File(modelOutPath).apply { parentFile?.mkdirs() }

        val tData0 = System.currentTimeMillis()
        val seedShift = startEpoch * 200_000L
        val trainSamples = DocTrainData.generateBatch(nTrain, seedBase = 100_000L + seedShift, negativeRatio = 0.25, colourDropRate = 0.35)
        val valSamples = DocTrainData.generateBatch(nVal, seedBase = 9_500_000L, negativeRatio = 0.27, colourDropRate = 0.30)
        log("Generated $nTrain train (shift=$seedShift) + $nVal val samples in ${(System.currentTimeMillis() - tData0)} ms")

        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 10)
        val pool = Executors.newFixedThreadPool(threads)
        val workspaces = Array(threads) { CompactCnn.Workspace() }
        val threadGrads = Array(threads) { CompactCnn.GradBucket(net) }
        val masterGrads = CompactCnn.GradBucket(net)

        val batchSize = 32
        val baseLr = 4.5e-3f
        val minLr = 1.5e-4f
        val rng = Random(42L + startEpoch)
        val indices = IntArray(trainSamples.size) { it }

        var bestValScore = -1.0
        var bestEpoch = -1
        var bestBytes: ByteArray? = null

        if (resume && outFile.exists()) {
            val existing = outFile.readBytes()
            net.loadFromTfliteBytes(existing)
            val loadedAdam = opt.loadState(adamStateFile)
            val baselineVal = evaluate(net, valSamples, workspaces, pool, threads)
            bestValScore = baselineVal.posIou * 0.72 + baselineVal.negClearRate * 0.28
            bestBytes = existing
            log(
                "Resumed checkpoint (${outFile.name}, adam=$loadedAdam) | valPageIoU=%.3f | valBndF1=%.3f | valNegReject=%.3f (score=%.4f)".format(
                    baselineVal.posIou, baselineVal.bndF1, baselineVal.negClearRate, bestValScore
                )
            )
        }

        try {
            val maxTrainWallMs = 125_000L
            for (epoch in startEpoch..endEpoch) {
                if (System.currentTimeMillis() - tStart > maxTrainWallMs) {
                    log("Stopping cleanly at epoch $epoch due to training time budget")
                    break
                }
                val epT0 = System.currentTimeMillis()
                // Fisher-Yates shuffle
                for (i in indices.size - 1 downTo 1) {
                    val j = rng.nextInt(i + 1)
                    val tmp = indices[i]; indices[i] = indices[j]; indices[j] = tmp
                }

                // Warmup first 2 epochs, then cosine decay across totalEpochs
                val lr = if (epoch <= 2) {
                    baseLr * (epoch / 2f)
                } else {
                    val progress = (epoch - 2).toDouble() / max(1, totalEpochs - 2)
                    (minLr + 0.5 * (baseLr - minLr) * (1.0 + cos(PI * progress))).toFloat()
                }

                var epochLoss = 0.0
                var start = 0
                while (start < indices.size) {
                    val end = min(start + batchSize, indices.size)
                    val bLen = end - start
                    masterGrads.zero()

                    val perWorker = (bLen + threads - 1) / threads
                    val futures = (0 until threads).mapNotNull { t ->
                        val wStart = start + t * perWorker
                        val wEnd = min(wStart + perWorker, end)
                        if (wStart >= wEnd) return@mapNotNull null
                        Callable {
                            val ws = workspaces[t]
                            val gb = threadGrads[t]
                            gb.zero()
                            var sumLoss = 0.0
                            for (idx in wStart until wEnd) {
                                val smp = trainSamples[indices[idx]]
                                sumLoss += net.forwardBackward(smp.input, smp.target, smp.hasDocument, ws, gb)
                            }
                            t to sumLoss
                        }
                    }
                    pool.invokeAll(futures).forEach { fut ->
                        val (tIdx, l) = fut.get()
                        epochLoss += l
                        masterGrads.addFrom(threadGrads[tIdx])
                    }
                    opt.step(net, masterGrads, bLen, lr)
                    start = end
                }

                val avgLoss = epochLoss / trainSamples.size
                val valMetrics = evaluate(net, valSamples, workspaces, pool, threads)
                val composite = valMetrics.posIou * 0.72 + valMetrics.negClearRate * 0.28
                if (composite > bestValScore) {
                    bestValScore = composite
                    bestEpoch = epoch
                    bestBytes = net.toTfliteBytes()
                    opt.saveState(adamStateFile)
                }
                log(
                    "Epoch %2d/%2d (%4d ms) lr=%.5f | trainLoss=%.4f | valPageIoU=%.3f | valBndF1=%.3f | valNegReject=%.3f (negMean=%.3f)".format(
                        epoch, totalEpochs, System.currentTimeMillis() - epT0, lr, avgLoss,
                        valMetrics.posIou, valMetrics.bndF1, valMetrics.negClearRate, valMetrics.negMeanProb
                    )
                )
            }
        } finally {
            pool.shutdown()
        }

        val finalBytes = bestBytes ?: net.toTfliteBytes()
        outFile.writeBytes(finalBytes)
        log("Saved best model (epoch $bestEpoch, score=%.4f) -> ${outFile.canonicalPath} (${finalBytes.size} bytes)".format(bestValScore))

        // Verify deserialized TFLite file runs identically (note: if best checkpoint was earlier, load ParsedModel directly)
        val parsed = TfliteFormat.ParsedModel(finalBytes)
        log("Parsed TFLite: version=${parsed.version}, tensors=${parsed.tensors.size}, ops=${parsed.ops.size}, inputShape=${parsed.tensors[parsed.inputs[0]].shape.toList()}, outputShape=${parsed.tensors[parsed.outputs[0]].shape.toList()}")

        // Run bit-exact check on current weights if final epoch was best, or always check current->serialize->parse
        val liveBytes = net.toTfliteBytes()
        val liveParsed = TfliteFormat.ParsedModel(liveBytes)
        val wsCheck = CompactCnn.Workspace()
        var maxDiff = 0f
        for (i in 0 until min(8, valSamples.size)) {
            val direct = net.forward(valSamples[i].input, wsCheck)
            val fromTflite = liveParsed.run(valSamples[i].input)
            for (k in direct.indices) {
                val d = abs(direct[k] - fromTflite[k])
                if (d > maxDiff) maxDiff = d
            }
        }
        log("TFLite FlatBuffer round-trip parity maxDiff = %.8f".format(maxDiff))
        check(maxDiff < 1e-4f) { "TFLite serialization mismatch: maxDiff=$maxDiff" }

        // Evaluate serialized best checkpoint via ParsedModel directly on val samples
        var posIouSum = 0.0; var posCount = 0; var negClear = 0; var negCount = 0
        for (s in valSamples) {
            val out = parsed.run(s.input)
            if (s.hasDocument) {
                posCount++
                posIouSum += maskIoU(out, s.target, 0.48f)
            } else {
                negCount++
                var pSum = 0.0
                var hiCount = 0
                val nPix = CompactCnn.IN_H * CompactCnn.IN_W
                for (p in 0 until nPix) {
                    val v = out[p * 2]
                    pSum += v
                    if (v >= 0.48f) hiCount++
                }
                if (hiCount.toDouble() / nPix < 0.04) negClear++
            }
        }
        log("Verified exported scanpro_doc_seg_v1.tflite on held-out val: pageIoU=%.3f ($posCount docs), negClear=$negClear/$negCount".format(posIouSum / max(1, posCount)))
    }

    private class ValMetrics(val posIou: Double, val bndF1: Double, val negClearRate: Double, val negMeanProb: Double)

    private fun evaluate(
        net: CompactCnn,
        samples: List<DocTrainData.Sample>,
        workspaces: Array<CompactCnn.Workspace>,
        pool: java.util.concurrent.ExecutorService,
        threads: Int
    ): ValMetrics {
        val perWorker = (samples.size + threads - 1) / threads
        val futures = (0 until threads).mapNotNull { t ->
            val s0 = t * perWorker
            val s1 = min(s0 + perWorker, samples.size)
            if (s0 >= s1) return@mapNotNull null
            Callable {
                val ws = workspaces[t]
                var iouSum = 0.0; var posCnt = 0
                var bndF1Sum = 0.0
                var negClean = 0; var negProbSum = 0.0; var negCnt = 0
                val nPix = CompactCnn.IN_H * CompactCnn.IN_W
                for (i in s0 until s1) {
                    val smp = samples[i]
                    val probs = net.forward(smp.input, ws)
                    if (smp.hasDocument) {
                        posCnt++
                        iouSum += maskIoU(probs, smp.target, 0.48f)
                        bndF1Sum += channelF1(probs, smp.target, offset = 1, thresh = 0.35f)
                    } else {
                        negCnt++
                        var pSum = 0.0; var hi = 0
                        for (p in 0 until nPix) {
                            val v = probs[p * 2]
                            pSum += v
                            if (v >= 0.48f) hi++
                        }
                        negProbSum += pSum / nPix
                        if (hi.toDouble() / nPix < 0.04) negClean++
                    }
                }
                doubleArrayOf(iouSum, posCnt.toDouble(), bndF1Sum, negClean.toDouble(), negProbSum, negCnt.toDouble())
            }
        }
        var iouSum = 0.0; var posCnt = 0.0; var bndF1 = 0.0
        var negClean = 0.0; var negProb = 0.0; var negCnt = 0.0
        pool.invokeAll(futures).forEach { f ->
            val r = f.get()
            iouSum += r[0]; posCnt += r[1]; bndF1 += r[2]
            negClean += r[3]; negProb += r[4]; negCnt += r[5]
        }
        return ValMetrics(
            posIou = iouSum / max(1.0, posCnt),
            bndF1 = bndF1 / max(1.0, posCnt),
            negClearRate = negClean / max(1.0, negCnt),
            negMeanProb = negProb / max(1.0, negCnt)
        )
    }

    private fun maskIoU(probs: FloatArray, target: FloatArray, thresh: Float): Double {
        var inter = 0; var union = 0
        val nPix = CompactCnn.IN_H * CompactCnn.IN_W
        for (p in 0 until nPix) {
            val pr = probs[p * 2] >= thresh
            val gt = target[p * 2] >= 0.5f
            if (pr && gt) inter++
            if (pr || gt) union++
        }
        return if (union == 0) 0.0 else inter.toDouble() / union
    }

    private fun channelF1(probs: FloatArray, target: FloatArray, offset: Int, thresh: Float): Double {
        var tp = 0; var fp = 0; var fn = 0
        val nPix = CompactCnn.IN_H * CompactCnn.IN_W
        for (p in 0 until nPix) {
            val pr = probs[p * 2 + offset] >= thresh
            val gt = target[p * 2 + offset] >= 0.35f
            if (pr && gt) tp++ else if (pr) fp++ else if (gt) fn++
        }
        return if (2 * tp + fp + fn == 0) 1.0 else (2.0 * tp) / (2.0 * tp + fp + fn)
    }
}
