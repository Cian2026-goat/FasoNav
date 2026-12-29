package com.fasonav.app.routing

import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Opens a stream that may or may not be gzip-compressed, by looking at the two magic bytes.
 * Build tools sometimes touch `.gz` assets, so we must not assume the file is still compressed.
 */
internal fun openMaybeGzip(input: InputStream): InputStream {
    val buffered = BufferedInputStream(input, 1 shl 16)
    buffered.mark(2)
    val b0 = buffered.read()
    val b1 = buffered.read()
    buffered.reset()
    return if (b0 == 0x1f && b1 == 0x8b) GZIPInputStream(buffered, 1 shl 16) else buffered
}
