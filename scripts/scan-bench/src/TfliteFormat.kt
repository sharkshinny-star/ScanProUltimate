import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin TensorFlow Lite v3 ("TFL3") FlatBuffer serializer & verifying reader/executor.
 * Matches `schema.fbs` (Model, SubGraph, Tensor, OperatorCode, Operator, Buffer, BuiltinOptions).
 */
object TfliteFormat {
    const val TENSOR_FLOAT32: Byte = 0
    const val TENSOR_FLOAT16: Byte = 1
    const val TENSOR_INT32: Byte = 2

    const val OP_ADD = 0
    const val OP_CONV_2D = 3
    const val OP_DEPTHWISE_CONV_2D = 4
    const val OP_DEQUANTIZE = 6
    const val OP_LOGISTIC = 14
    const val OP_RESIZE_BILINEAR = 23
    const val OP_PAD = 34

    const val OPT_NONE: Byte = 0
    const val OPT_CONV_2D: Byte = 1
    const val OPT_DEPTHWISE_CONV_2D: Byte = 2
    const val OPT_ADD: Byte = 11
    const val OPT_RESIZE_BILINEAR: Byte = 15

    const val PADDING_SAME: Byte = 0
    const val PADDING_VALID: Byte = 1

    const val ACT_NONE: Byte = 0
    const val ACT_RELU: Byte = 1
    const val ACT_RELU6: Byte = 3

    class TensorDef(
        val shape: IntArray,
        val type: Byte,
        val bufferIndex: Int,
        val name: String
    )

    sealed class OpOptions {
        data class Conv2D(
            val padding: Byte = PADDING_SAME,
            val strideW: Int = 1,
            val strideH: Int = 1,
            val activation: Byte = ACT_NONE,
            val dilationW: Int = 1,
            val dilationH: Int = 1
        ) : OpOptions()

        data class DepthwiseConv2D(
            val padding: Byte = PADDING_SAME,
            val strideW: Int = 1,
            val strideH: Int = 1,
            val depthMultiplier: Int = 1,
            val activation: Byte = ACT_NONE,
            val dilationW: Int = 1,
            val dilationH: Int = 1
        ) : OpOptions()

        data class Add(val activation: Byte = ACT_NONE) : OpOptions()

        data class ResizeBilinear(
            val alignCorners: Boolean = false,
            val halfPixelCenters: Boolean = false
        ) : OpOptions()

        object Logistic : OpOptions()
    }

    class OpDef(
        val builtinOp: Int,
        val version: Int = 1,
        val inputs: IntArray,
        val outputs: IntArray,
        val options: OpOptions
    )

    class ModelSpec(
        val description: String,
        val tensors: List<TensorDef>,
        val inputs: IntArray,
        val outputs: IntArray,
        val ops: List<OpDef>,
        val buffers: List<ByteArray>
    )

    fun floatsToBytes(floats: FloatArray): ByteArray {
        val bb = ByteBuffer.allocate(floats.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.asFloatBuffer().put(floats)
        return bb.array()
    }

    fun intsToBytes(ints: IntArray): ByteArray {
        val bb = ByteBuffer.allocate(ints.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.asIntBuffer().put(ints)
        return bb.array()
    }

    /** Minimal spec-compliant back-to-front FlatBuffer builder. */
    private class FlatBuilder(initialCapacity: Int = 1 shl 20) {
        private var buf = ByteArray(initialCapacity)
        private var space = initialCapacity
        private var minAlign = 1
        private val vtable = IntArray(16)
        private var vtableSlots = 0
        private var objectStart = 0
        private val vtableOffsets = ArrayList<Int>()

        private fun offset(): Int = buf.size - space

        private fun ensureSpace(needed: Int) {
            if (space >= needed) return
            val oldSize = buf.size
            var newSize = oldSize
            while (newSize - oldSize + space < needed) newSize *= 2
            val next = ByteArray(newSize)
            System.arraycopy(buf, space, next, newSize - (oldSize - space), oldSize - space)
            space += newSize - oldSize
            buf = next
        }

        fun prep(size: Int, additionalBytes: Int) {
            if (size > minAlign) minAlign = size
            val alignSize = ((buf.size - space + additionalBytes).inv() + 1) and (size - 1)
            ensureSpace(alignSize + additionalBytes + size)
            repeat(alignSize) { buf[--space] = 0 }
        }

        fun putByte(v: Byte) {
            prep(1, 0)
            buf[--space] = v
        }

        fun putShort(v: Short) {
            prep(2, 0)
            space -= 2
            buf[space] = (v.toInt() and 0xFF).toByte()
            buf[space + 1] = ((v.toInt() ushr 8) and 0xFF).toByte()
        }

        fun putInt(v: Int) {
            prep(4, 0)
            space -= 4
            buf[space] = (v and 0xFF).toByte()
            buf[space + 1] = ((v ushr 8) and 0xFF).toByte()
            buf[space + 2] = ((v ushr 16) and 0xFF).toByte()
            buf[space + 3] = ((v ushr 24) and 0xFF).toByte()
        }

        fun putOffset(off: Int) {
            prep(4, 0)
            val rel = offset() - off + 4
            require(rel > 0)
            putInt(rel)
        }

        fun createByteVector(data: ByteArray, align: Int = 1): Int {
            prep(4, data.size + align)
            // Align payload end relative to buffer end when force_align > 1.
            if (align > 1) {
                val payloadStartDist = buf.size - space + data.size
                val pad = ((-payloadStartDist) and (align - 1))
                ensureSpace(pad + data.size + 4)
                repeat(pad) { buf[--space] = 0 }
            }
            ensureSpace(data.size + 4)
            space -= data.size
            System.arraycopy(data, 0, buf, space, data.size)
            putInt(data.size)
            return offset()
        }

        fun createIntVector(data: IntArray): Int {
            prep(4, data.size * 4)
            for (i in data.size - 1 downTo 0) putInt(data[i])
            putInt(data.size)
            return offset()
        }

        fun createOffsetVector(offsets: IntArray): Int {
            prep(4, offsets.size * 4)
            for (i in offsets.size - 1 downTo 0) putOffset(offsets[i])
            putInt(offsets.size)
            return offset()
        }

        fun createString(s: String): Int {
            val bytes = s.toByteArray(Charsets.UTF_8)
            prep(4, bytes.size + 1)
            buf[--space] = 0
            space -= bytes.size
            System.arraycopy(bytes, 0, buf, space, bytes.size)
            putInt(bytes.size)
            return offset()
        }

        fun startTable(numFields: Int) {
            vtable.fill(0, 0, numFields)
            vtableSlots = numFields
            objectStart = offset()
        }

        fun addByte(slot: Int, v: Byte, defaultVal: Byte = 0) {
            if (v != defaultVal) {
                putByte(v)
                vtable[slot] = offset()
            }
        }

        fun addBool(slot: Int, v: Boolean, defaultVal: Boolean = false) {
            addByte(slot, if (v) 1 else 0, if (defaultVal) 1 else 0)
        }

        fun addInt(slot: Int, v: Int, defaultVal: Int = 0) {
            if (v != defaultVal) {
                putInt(v)
                vtable[slot] = offset()
            }
        }

        fun addOffset(slot: Int, off: Int) {
            if (off != 0) {
                putOffset(off)
                vtable[slot] = offset()
            }
        }

        fun endTable(): Int {
            putInt(0) // placeholder for soffset to vtable
            val vtableLoc = offset()
            var trimmedSlots = vtableSlots
            while (trimmedSlots > 0 && vtable[trimmedSlots - 1] == 0) trimmedSlots--
            for (i in trimmedSlots - 1 downTo 0) {
                val off = if (vtable[i] != 0) vtableLoc - vtable[i] else 0
                putShort(off.toShort())
            }
            val objByteSize = vtableLoc - objectStart
            putShort(objByteSize.toShort())
            val vtableByteSize = (trimmedSlots + 2) * 2
            putShort(vtableByteSize.toShort())

            val existingVtable = findExistingVtable(vtableByteSize)
            val finalVtableLoc: Int
            if (existingVtable != 0) {
                // Reclaim freshly written duplicate vtable
                space = buf.size - vtableLoc
                finalVtableLoc = existingVtable
            } else {
                finalVtableLoc = offset()
                vtableOffsets.add(finalVtableLoc)
            }
            // Write signed soffset (vtableLoc - objectLoc, written little endian at vtableLoc)
            val soffsetIdx = buf.size - vtableLoc
            val relVtable = finalVtableLoc - vtableLoc
            buf[soffsetIdx] = (relVtable and 0xFF).toByte()
            buf[soffsetIdx + 1] = ((relVtable ushr 8) and 0xFF).toByte()
            buf[soffsetIdx + 2] = ((relVtable ushr 16) and 0xFF).toByte()
            buf[soffsetIdx + 3] = ((relVtable ushr 24) and 0xFF).toByte()
            return vtableLoc
        }

        private fun findExistingVtable(byteSize: Int): Int {
            val curStart = space
            for (existingLoc in vtableOffsets) {
                val idx = buf.size - existingLoc
                val len = (buf[idx].toInt() and 0xFF) or ((buf[idx + 1].toInt() and 0xFF) shl 8)
                if (len != byteSize) continue
                var same = true
                for (k in 0 until byteSize) {
                    if (buf[curStart + k] != buf[idx + k]) {
                        same = false
                        break
                    }
                }
                if (same) return existingLoc
            }
            return 0
        }

        fun finish(rootTable: Int, identifier: String): ByteArray {
            val idBytes = identifier.toByteArray(Charsets.US_ASCII)
            require(idBytes.size == 4)
            prep(max(minAlign, 16), 8)
            ensureSpace(8)
            for (i in 3 downTo 0) buf[--space] = idBytes[i]
            putOffset(rootTable)
            return buf.copyOfRange(space, buf.size)
        }
    }

    fun serialize(spec: ModelSpec): ByteArray {
        val fb = FlatBuilder()

        // 1. Buffers (0 must be empty)
        require(spec.buffers.isNotEmpty() && spec.buffers[0].isEmpty()) { "Buffer 0 must be empty sentinel" }
        val bufferVec = IntArray(spec.buffers.size) { i ->
            val raw = spec.buffers[i]
            val dataVec = if (raw.isNotEmpty()) fb.createByteVector(raw, align = 16) else 0
            fb.startTable(3)
            if (dataVec != 0) fb.addOffset(0, dataVec)
            fb.endTable()
        }
        val buffersOffset = fb.createOffsetVector(bufferVec)

        // 2. Description
        val descOffset = fb.createString(spec.description)
        val sgNameOffset = fb.createString("main")

        // 3. Unique OperatorCodes
        val opKeyList = spec.ops.map { it.builtinOp to it.version }.distinct()
        val opCodeOffsets = IntArray(opKeyList.size) { idx ->
            val (code, ver) = opKeyList[idx]
            fb.startTable(4)
            fb.addByte(0, code.toByte(), defaultVal = 0)
            fb.addInt(2, ver, defaultVal = 1)
            fb.addInt(3, code, defaultVal = 0)
            fb.endTable()
        }
        val opCodesVecOffset = fb.createOffsetVector(opCodeOffsets)

        // 4. Tensors
        val tensorOffsets = IntArray(spec.tensors.size) { idx ->
            val t = spec.tensors[idx]
            val nameOff = fb.createString(t.name)
            val shapeOff = fb.createIntVector(t.shape)
            fb.startTable(9)
            fb.addOffset(0, shapeOff)
            fb.addByte(1, t.type, defaultVal = 0)
            fb.addInt(2, t.bufferIndex, defaultVal = 0)
            fb.addOffset(3, nameOff)
            fb.endTable()
        }
        val tensorsVecOffset = fb.createOffsetVector(tensorOffsets)

        // 5. Operators
        val opOffsets = IntArray(spec.ops.size) { idx ->
            val op = spec.ops[idx]
            val inputsVec = fb.createIntVector(op.inputs)
            val outputsVec = fb.createIntVector(op.outputs)
            val opCodeIdx = opKeyList.indexOf(op.builtinOp to op.version)
            val (optType, optOff) = when (val opt = op.options) {
                is OpOptions.Conv2D -> {
                    fb.startTable(7)
                    fb.addByte(0, opt.padding, defaultVal = 0)
                    fb.addInt(1, opt.strideW, defaultVal = 0)
                    fb.addInt(2, opt.strideH, defaultVal = 0)
                    fb.addByte(3, opt.activation, defaultVal = 0)
                    fb.addInt(4, opt.dilationW, defaultVal = 1)
                    fb.addInt(5, opt.dilationH, defaultVal = 1)
                    OPT_CONV_2D to fb.endTable()
                }
                is OpOptions.DepthwiseConv2D -> {
                    fb.startTable(7)
                    fb.addByte(0, opt.padding, defaultVal = 0)
                    fb.addInt(1, opt.strideW, defaultVal = 0)
                    fb.addInt(2, opt.strideH, defaultVal = 0)
                    fb.addInt(3, opt.depthMultiplier, defaultVal = 0)
                    fb.addByte(4, opt.activation, defaultVal = 0)
                    fb.addInt(5, opt.dilationW, defaultVal = 1)
                    fb.addInt(6, opt.dilationH, defaultVal = 1)
                    OPT_DEPTHWISE_CONV_2D to fb.endTable()
                }
                is OpOptions.Add -> {
                    fb.startTable(2)
                    fb.addByte(0, opt.activation, defaultVal = 0)
                    // pot_scale_int16 defaults to true (1) in schema; only needed for int16 but omitted = default.
                    OPT_ADD to fb.endTable()
                }
                is OpOptions.ResizeBilinear -> {
                    fb.startTable(4)
                    fb.addBool(2, opt.alignCorners, defaultVal = false)
                    fb.addBool(3, opt.halfPixelCenters, defaultVal = false)
                    OPT_RESIZE_BILINEAR to fb.endTable()
                }
                is OpOptions.Logistic -> OPT_NONE to 0
            }

            fb.startTable(11)
            fb.addInt(0, opCodeIdx, defaultVal = 0)
            fb.addOffset(1, inputsVec)
            fb.addOffset(2, outputsVec)
            fb.addByte(3, optType, defaultVal = 0)
            if (optOff != 0) fb.addOffset(4, optOff)
            fb.endTable()
        }
        val opsVecOffset = fb.createOffsetVector(opOffsets)
        val sgInputsOffset = fb.createIntVector(spec.inputs)
        val sgOutputsOffset = fb.createIntVector(spec.outputs)

        // 6. SubGraph
        fb.startTable(6)
        fb.addOffset(0, tensorsVecOffset)
        fb.addOffset(1, sgInputsOffset)
        fb.addOffset(2, sgOutputsOffset)
        fb.addOffset(3, opsVecOffset)
        fb.addOffset(4, sgNameOffset)
        val sgOffset = fb.endTable()
        val sgsVecOffset = fb.createOffsetVector(intArrayOf(sgOffset))

        // 7. Root Model (version = 3)
        fb.startTable(10)
        fb.addInt(0, 3, defaultVal = 0)
        fb.addOffset(1, opCodesVecOffset)
        fb.addOffset(2, sgsVecOffset)
        fb.addOffset(3, descOffset)
        fb.addOffset(4, buffersOffset)
        val root = fb.endTable()

        return fb.finish(root, "TFL3")
    }

    /**
     * Parses a `.tflite` FlatBuffer and runs inference using its own encoded weights, tensors, and operator list.
     * Proves file integrity and lets `scripts/scan-bench` evaluate exact `.tflite` output bit-for-bit.
     */
    class ParsedModel(bytes: ByteArray) {
        private val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val version: Int
        val inputs: IntArray
        val outputs: IntArray
        val tensors: List<ParsedTensor>
        val ops: List<ParsedOp>

        class ParsedTensor(
            val shape: IntArray,
            val type: Byte,
            val bufferFloat: FloatArray?,
            val bufferInt: IntArray?,
            val name: String
        )

        class ParsedOp(
            val builtinOp: Int,
            val inputs: IntArray,
            val outputs: IntArray,
            val options: OpOptions
        )

        init {
            require(bytes.size >= 16) { "Truncated tflite file" }
            require(bytes[4] == 'T'.code.toByte() && bytes[5] == 'F'.code.toByte() &&
                bytes[6] == 'L'.code.toByte() && bytes[7] == '3'.code.toByte()) { "Invalid TFL3 identifier" }
            val rootPos = bb.getInt(0)
            version = readInt(rootPos, 0, 0)
            require(version == 3) { "Unsupported TFLite schema version $version" }

            val buffersVec = readOffsetField(rootPos, 4)
            val buffersCount = if (buffersVec == 0) 0 else bb.getInt(buffersVec)
            val buffers = ArrayList<ByteArray>(buffersCount)
            for (i in 0 until buffersCount) {
                val bTable = indirect(buffersVec + 4 + i * 4)
                val dataVec = readOffsetField(bTable, 0)
                if (dataVec == 0) {
                    buffers += ByteArray(0)
                } else {
                    val len = bb.getInt(dataVec)
                    val arr = ByteArray(len)
                    bb.position(dataVec + 4)
                    bb.get(arr)
                    buffers += arr
                }
            }

            val opCodesVec = readOffsetField(rootPos, 1)
            val opCodesCount = bb.getInt(opCodesVec)
            val opCodes = IntArray(opCodesCount) { i ->
                val tbl = indirect(opCodesVec + 4 + i * 4)
                val ext = readInt(tbl, 3, 0)
                val dep = readByte(tbl, 0, 0).toInt() and 0xFF
                if (ext != 0) ext else dep
            }

            val sgsVec = readOffsetField(rootPos, 2)
            val sgTable = indirect(sgsVec + 4)

            val tensorsVec = readOffsetField(sgTable, 0)
            val tensorCount = bb.getInt(tensorsVec)
            val tList = ArrayList<ParsedTensor>(tensorCount)
            for (i in 0 until tensorCount) {
                val tbl = indirect(tensorsVec + 4 + i * 4)
                val shapeVec = readOffsetField(tbl, 0)
                val shape = readIntVec(shapeVec)
                val type = readByte(tbl, 1, 0)
                val bufIdx = readInt(tbl, 2, 0)
                val nameOff = readOffsetField(tbl, 3)
                val tName = if (nameOff == 0) "" else {
                    val len = bb.getInt(nameOff)
                    val sBytes = ByteArray(len)
                    bb.position(nameOff + 4)
                    bb.get(sBytes)
                    String(sBytes, Charsets.UTF_8)
                }
                val raw = if (bufIdx > 0 && bufIdx < buffers.size) buffers[bufIdx] else ByteArray(0)
                val fArr = if (raw.isNotEmpty() && type == TENSOR_FLOAT32) {
                    FloatArray(raw.size / 4).also {
                        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it)
                    }
                } else if (raw.isNotEmpty() && type == TENSOR_FLOAT16) {
                    val half = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    FloatArray(raw.size / 2) { java.lang.Float.float16ToFloat(half.get(it)) }
                } else null
                val iArr = if (raw.isNotEmpty() && type == TENSOR_INT32) {
                    IntArray(raw.size / 4).also {
                        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(it)
                    }
                } else null
                tList += ParsedTensor(shape, type, fArr, iArr, tName)
            }
            tensors = tList

            inputs = readIntVec(readOffsetField(sgTable, 1))
            outputs = readIntVec(readOffsetField(sgTable, 2))

            val opsVec = readOffsetField(sgTable, 3)
            val opCount = bb.getInt(opsVec)
            val oList = ArrayList<ParsedOp>(opCount)
            for (i in 0 until opCount) {
                val tbl = indirect(opsVec + 4 + i * 4)
                val codeIdx = readInt(tbl, 0, 0)
                val opInputs = readIntVec(readOffsetField(tbl, 1))
                val opOutputs = readIntVec(readOffsetField(tbl, 2))
                val optType = readByte(tbl, 3, 0)
                val optTbl = readOffsetField(tbl, 4)
                val options: OpOptions = when (optType) {
                    OPT_CONV_2D -> OpOptions.Conv2D(
                        padding = readByte(optTbl, 0, 0),
                        strideW = readInt(optTbl, 1, 0),
                        strideH = readInt(optTbl, 2, 0),
                        activation = readByte(optTbl, 3, 0),
                        dilationW = readInt(optTbl, 4, 1),
                        dilationH = readInt(optTbl, 5, 1)
                    )
                    OPT_DEPTHWISE_CONV_2D -> OpOptions.DepthwiseConv2D(
                        padding = readByte(optTbl, 0, 0),
                        strideW = readInt(optTbl, 1, 0),
                        strideH = readInt(optTbl, 2, 0),
                        depthMultiplier = readInt(optTbl, 3, 1),
                        activation = readByte(optTbl, 4, 0),
                        dilationW = readInt(optTbl, 5, 1),
                        dilationH = readInt(optTbl, 6, 1)
                    )
                    OPT_ADD -> OpOptions.Add(activation = if (optTbl != 0) readByte(optTbl, 0, 0) else ACT_NONE)
                    OPT_RESIZE_BILINEAR -> OpOptions.ResizeBilinear(
                        alignCorners = if (optTbl != 0) readByte(optTbl, 2, 0) != 0.toByte() else false,
                        halfPixelCenters = if (optTbl != 0) readByte(optTbl, 3, 0) != 0.toByte() else false
                    )
                    else -> OpOptions.Logistic
                }
                oList += ParsedOp(opCodes[codeIdx], opInputs, opOutputs, options)
            }
            ops = oList
        }

        private fun fieldPos(tablePos: Int, slot: Int): Int {
            val vtablePos = tablePos - bb.getInt(tablePos)
            val vtableSize = bb.getShort(vtablePos).toInt() and 0xFFFF
            val offsetSlot = 4 + slot * 2
            if (offsetSlot >= vtableSize) return 0
            val rel = bb.getShort(vtablePos + offsetSlot).toInt() and 0xFFFF
            return if (rel == 0) 0 else tablePos + rel
        }

        private fun indirect(offsetPos: Int): Int = offsetPos + bb.getInt(offsetPos)
        private fun readOffsetField(tablePos: Int, slot: Int): Int {
            val pos = fieldPos(tablePos, slot)
            return if (pos == 0) 0 else indirect(pos)
        }
        private fun readInt(tablePos: Int, slot: Int, default: Int): Int {
            val pos = fieldPos(tablePos, slot)
            return if (pos == 0) default else bb.getInt(pos)
        }
        private fun readByte(tablePos: Int, slot: Int, default: Byte): Byte {
            val pos = fieldPos(tablePos, slot)
            return if (pos == 0) default else bb.get(pos)
        }
        private fun readIntVec(vecPos: Int): IntArray {
            if (vecPos == 0) return IntArray(0)
            val len = bb.getInt(vecPos)
            return IntArray(len) { i -> bb.getInt(vecPos + 4 + i * 4) }
        }

        /** Thread-local execution workspace reused across calls. */
        fun run(inputData: FloatArray): FloatArray {
            val data = Array<FloatArray?>(tensors.size) { i -> tensors[i].bufferFloat }
            data[inputs[0]] = inputData

            fun activate(v: Float, act: Byte): Float = when (act) {
                ACT_RELU -> if (v > 0f) v else 0f
                ACT_RELU6 -> when {
                    v <= 0f -> 0f
                    v >= 6f -> 6f
                    else -> v
                }
                else -> v
            }

            for (op in ops) {
                when (op.builtinOp) {
                    OP_CONV_2D -> {
                        val opt = op.options as OpOptions.Conv2D
                        val x = data[op.inputs[0]]!!
                        val w = data[op.inputs[1]]!!
                        val b = data[op.inputs[2]]!!
                        val inS = tensors[op.inputs[0]].shape
                        val wS = tensors[op.inputs[1]].shape
                        val outS = tensors[op.outputs[0]].shape
                        val hIn = inS[1]; val wIn = inS[2]; val cIn = inS[3]
                        val cOut = wS[0]; val kH = wS[1]; val kW = wS[2]
                        val hOut = outS[1]; val wOut = outS[2]
                        val padH = if (opt.padding == PADDING_SAME) ((hOut - 1) * opt.strideH + kH - hIn).coerceAtLeast(0) / 2 else 0
                        val padW = if (opt.padding == PADDING_SAME) ((wOut - 1) * opt.strideW + kW - wIn).coerceAtLeast(0) / 2 else 0
                        val y = FloatArray(hOut * wOut * cOut)
                        for (oh in 0 until hOut) {
                            for (ow in 0 until wOut) {
                                val outBase = (oh * wOut + ow) * cOut
                                val ihBase = oh * opt.strideH - padH
                                val iwBase = ow * opt.strideW - padW
                                for (oc in 0 until cOut) {
                                    var sum = b[oc]
                                    val wOcBase = oc * kH * kW * cIn
                                    for (kh in 0 until kH) {
                                        val ih = ihBase + kh
                                        if (ih < 0 || ih >= hIn) continue
                                        val inRowBase = ih * wIn * cIn
                                        val wKhBase = wOcBase + kh * kW * cIn
                                        for (kw in 0 until kW) {
                                            val iw = iwBase + kw
                                            if (iw < 0 || iw >= wIn) continue
                                            val inOff = inRowBase + iw * cIn
                                            val wOff = wKhBase + kw * cIn
                                            for (ic in 0 until cIn) {
                                                sum += x[inOff + ic] * w[wOff + ic]
                                            }
                                        }
                                    }
                                    y[outBase + oc] = activate(sum, opt.activation)
                                }
                            }
                        }
                        data[op.outputs[0]] = y
                    }
                    OP_DEPTHWISE_CONV_2D -> {
                        val opt = op.options as OpOptions.DepthwiseConv2D
                        val x = data[op.inputs[0]]!!
                        val w = data[op.inputs[1]]!!
                        val b = data[op.inputs[2]]!!
                        val inS = tensors[op.inputs[0]].shape
                        val wS = tensors[op.inputs[1]].shape
                        val outS = tensors[op.outputs[0]].shape
                        val hIn = inS[1]; val wIn = inS[2]; val cIn = inS[3]
                        val kH = wS[1]; val kW = wS[2]
                        val hOut = outS[1]; val wOut = outS[2]
                        val padH = if (opt.padding == PADDING_SAME) ((hOut - 1) * opt.strideH + kH - hIn).coerceAtLeast(0) / 2 else 0
                        val padW = if (opt.padding == PADDING_SAME) ((wOut - 1) * opt.strideW + kW - wIn).coerceAtLeast(0) / 2 else 0
                        val y = FloatArray(hOut * wOut * cIn)
                        for (oh in 0 until hOut) {
                            for (ow in 0 until wOut) {
                                val outBase = (oh * wOut + ow) * cIn
                                val ihBase = oh * opt.strideH - padH
                                val iwBase = ow * opt.strideW - padW
                                for (c in 0 until cIn) {
                                    var sum = b[c]
                                    for (kh in 0 until kH) {
                                        val ih = ihBase + kh
                                        if (ih < 0 || ih >= hIn) continue
                                        val inRowBase = ih * wIn * cIn
                                        val wKhBase = kh * kW * cIn
                                        for (kw in 0 until kW) {
                                            val iw = iwBase + kw
                                            if (iw < 0 || iw >= wIn) continue
                                            sum += x[inRowBase + iw * cIn + c] * w[wKhBase + kw * cIn + c]
                                        }
                                    }
                                    y[outBase + c] = activate(sum, opt.activation)
                                }
                            }
                        }
                        data[op.outputs[0]] = y
                    }
                    OP_DEQUANTIZE -> data[op.outputs[0]] = data[op.inputs[0]]
                    OP_PAD -> {
                        val x = data[op.inputs[0]]!!
                        val by = tensors[op.inputs[1]].bufferInt!!
                        val inS = tensors[op.inputs[0]].shape
                        val hOut = inS[1] + by[2] + by[3]; val wOut = inS[2] + by[4] + by[5]
                        val y = FloatArray(hOut * wOut * inS[3])
                        for (h in 0 until inS[1]) System.arraycopy(x, h * inS[2] * inS[3], y, ((h + by[2]) * wOut + by[4]) * inS[3], inS[2] * inS[3])
                        data[op.outputs[0]] = y
                    }
                    OP_ADD -> {
                        val opt = op.options as OpOptions.Add
                        val a = data[op.inputs[0]]!!
                        val b = data[op.inputs[1]]!!
                        val y = FloatArray(a.size)
                        for (i in y.indices) y[i] = activate(a[i] + b[i], opt.activation)
                        data[op.outputs[0]] = y
                    }
                    OP_RESIZE_BILINEAR -> {
                        val x = data[op.inputs[0]]!!
                        val inS = tensors[op.inputs[0]].shape
                        val newSize = tensors[op.inputs[1]].bufferInt!!
                        val hIn = inS[1]; val wIn = inS[2]; val c = inS[3]
                        val hOut = newSize[0]; val wOut = newSize[1]
                        // T82: honour align_corners and half_pixel_centers (Keras UpSampling2D exports half-pixel).
                        val ro = op.options as? OpOptions.ResizeBilinear
                        val half = ro?.halfPixelCenters == true
                        val scaleH = if (ro?.alignCorners == true && hOut > 1) (hIn - 1).toFloat() / (hOut - 1) else hIn.toFloat() / hOut.toFloat()
                        val scaleW = if (ro?.alignCorners == true && wOut > 1) (wIn - 1).toFloat() / (wOut - 1) else wIn.toFloat() / wOut.toFloat()
                        val y = FloatArray(hOut * wOut * c)
                        for (oh in 0 until hOut) {
                            val fy = if (half) max(0f, (oh + 0.5f) * scaleH - 0.5f) else oh * scaleH
                            val y0 = floor(fy).toInt()
                            val y1 = min(y0 + 1, hIn - 1)
                            val dy = fy - y0
                            val idy = 1f - dy
                            for (ow in 0 until wOut) {
                                val fx = if (half) max(0f, (ow + 0.5f) * scaleW - 0.5f) else ow * scaleW
                                val x0 = floor(fx).toInt()
                                val x1 = min(x0 + 1, wIn - 1)
                                val dx = fx - x0
                                val idx = 1f - dx
                                val p00 = (y0 * wIn + x0) * c
                                val p01 = (y0 * wIn + x1) * c
                                val p10 = (y1 * wIn + x0) * c
                                val p11 = (y1 * wIn + x1) * c
                                val outOff = (oh * wOut + ow) * c
                                for (k in 0 until c) {
                                    val top = x[p00 + k] * idx + x[p01 + k] * dx
                                    val bot = x[p10 + k] * idx + x[p11 + k] * dx
                                    y[outOff + k] = top * idy + bot * dy
                                }
                            }
                        }
                        data[op.outputs[0]] = y
                    }
                    OP_LOGISTIC -> {
                        val x = data[op.inputs[0]]!!
                        val y = FloatArray(x.size)
                        for (i in y.indices) {
                            val v = x[i]
                            y[i] = if (v >= 0f) {
                                val e = exp(-v)
                                1f / (1f + e)
                            } else {
                                val e = exp(v)
                                e / (1f + e)
                            }
                        }
                        data[op.outputs[0]] = y
                    }
                    else -> error("Unsupported op ${op.builtinOp}")
                }
            }
            return data[outputs[0]]!!
        }
    }
}
