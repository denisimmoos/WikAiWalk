package app.wikaiwalk.core.photo

/** A silent AAC file in pieces of 1024 samples, as the recorder writes it: 48,000 samples a second, stereo. */
fun recorded(seconds: Double): ByteArray {
    val size = 40
    val piece = ByteArray(size)
    byteArrayOf(0xFF.toByte(), 0xF1.toByte(), 0x4C, 0x80.toByte(), (size shr 3).toByte(), ((size and 7 shl 5) or 0x1F).toByte(), 0xFC.toByte()).copyInto(piece)
    val pieces = (seconds * 48_000 / 1024).toInt() + 1
    return ByteArray(pieces * size) { piece[it % size] }
}
