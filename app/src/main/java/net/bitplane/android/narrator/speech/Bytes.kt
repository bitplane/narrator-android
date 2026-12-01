package net.bitplane.android.narrator.speech

/*
 * C's narrow integer types, for a line-for-line port. Kotlin does all arithmetic in Int, as C
 * promotes uint8_t and uint16_t to int; what differs is the store, which C truncates. These do
 * that truncation in one place, so a missed mask can't hide in the middle of an expression.
 */

/** A `uint8_t[]`: reads 0..255, writes keep the low eight bits. */
@JvmInline
value class U8Array(val bytes: ByteArray) {
    constructor(size: Int) : this(ByteArray(size))

    val size: Int get() = bytes.size

    operator fun get(i: Int): Int = bytes[i].toInt() and 0xff

    operator fun set(i: Int, value: Int) {
        bytes[i] = value.toByte()
    }

    fun fill(value: Int, from: Int = 0, to: Int = bytes.size) = bytes.fill(value.toByte(), from, to)
}

/** `(uint8_t)v` */
internal fun u8(v: Int): Int = v and 0xff

/** `(int8_t)v` */
internal fun s8(v: Int): Int = v.toByte().toInt()

/** `(uint16_t)v` */
internal fun u16(v: Int): Int = v and 0xffff

/** `(int16_t)v` */
internal fun s16(v: Int): Int = v.toShort().toInt()
