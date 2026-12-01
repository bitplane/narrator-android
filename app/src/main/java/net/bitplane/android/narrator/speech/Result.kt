package net.bitplane.android.narrator.speech

/** speechcore.h's result codes. */
object SC {
    const val OK = 0
    const val ERR_BAD_PHONEME = -20
    const val ERR_BAD_PARAM = -21
    const val ERR_NO_MEMORY = -22
    const val ERR_CANCELLED = -23
    const val ERR_OUTPUT = -24
    const val ERR_RESOURCE = -27

    const val PCM_BLOCK_SIZE = 512
    const val RESOURCE_VERSION = 1
    const val RESOURCE_MAX_SIZE = 1024 * 1024
}
