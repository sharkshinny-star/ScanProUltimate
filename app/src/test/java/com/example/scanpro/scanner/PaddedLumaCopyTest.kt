package com.example.scanpro.scanner

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.nio.ByteBuffer

/**
 * The live analyser's copy of a camera frame's luma when its rows are padded (row stride wider than the image): the
 * same bytes the old byte-at-a-time loop gave, including when the last row stops at its last pixel.
 */
class PaddedLumaCopyTest {
    private val width = 10
    private val height = 4
    private val rowStride = 16

    /** A Y plane of [size] bytes with [rowStride]-byte rows; the padding holds [PADDING]. */
    private fun plane(size: Int): ByteBuffer {
        val bytes = ByteArray(size) { i -> if (i % rowStride < width) (i % 101).toByte() else PADDING }
        return ByteBuffer.allocateDirect(size).apply { put(bytes); rewind() }
    }

    /** The image without its padding, a byte at a time as the analyser used to copy it; rows from [rows] on stay 0. */
    private fun unpadded(buffer: ByteBuffer, rows: Int = height) = ByteArray(width * height) { i ->
        if (i / width < rows) buffer.get((i / width) * rowStride + i % width) else 0
    }

    @Test fun paddedRowsAreCopiedWithoutThePadding() {
        val buffer = plane(rowStride * height)
        val out = ByteArray(width * height)
        copyPaddedLuma(buffer, width, height, rowStride, out)
        assertArrayEquals(unpadded(buffer), out)
    }

    @Test fun aLastRowThatStopsAtItsLastPixelIsCopiedWithoutThrowing() {
        // Camera planes usually end at the last pixel: there is no padding after the last row.
        val buffer = plane(rowStride * (height - 1) + width)
        val out = ByteArray(width * height)
        copyPaddedLuma(buffer, width, height, rowStride, out)
        assertArrayEquals(unpadded(buffer), out)
    }

    @Test fun theCopyStartsAtTheBufferStartWhereverItsPositionWasLeft() {
        val buffer = plane(rowStride * height).apply { position(limit()) }
        val out = ByteArray(width * height)
        copyPaddedLuma(buffer, width, height, rowStride, out)
        assertArrayEquals(unpadded(buffer), out)
    }

    @Test fun aBufferThatEndsEarlyIsCopiedAsFarAsItGoes() {
        // Not seen from a camera, but a short buffer must not throw: what it holds is copied, the rest left alone.
        val buffer = plane(rowStride * 2 + width / 2)
        val out = ByteArray(width * height)
        copyPaddedLuma(buffer, width, height, rowStride, out)
        val expected = unpadded(buffer, rows = 2)
        for (x in 0 until width / 2) expected[2 * width + x] = buffer.get(2 * rowStride + x)
        assertArrayEquals(expected, out)
    }

    private companion object {
        const val PADDING: Byte = 0x7F
    }
}
