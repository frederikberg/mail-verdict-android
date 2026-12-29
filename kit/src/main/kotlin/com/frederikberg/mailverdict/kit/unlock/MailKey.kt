package com.frederikberg.mailverdict.kit.unlock

import java.security.MessageDigest

/**
 * The 25 characters a person keeps: 24 of Crockford's base32 and a check character. Read here before anything is
 * sent, so a typing mistake is told apart from a key that is not the right one.
 */
class MailKey private constructor(
    /** Without the dashes: what the QR code holds. */
    val compact: String,
) {
    /** In five groups, the way it is shown and saved. */
    val text: String get() = compact.chunked(GROUP).joinToString("-")

    override fun equals(other: Any?): Boolean = other is MailKey && other.compact == compact

    override fun hashCode(): Int = compact.hashCode()

    override fun toString(): String = "MailKey"

    sealed interface Reading {
        class Read(
            val key: MailKey,
        ) : Reading

        /** [message] is for the person; null when nothing was typed. */
        class Problem(
            val message: String?,
        ) : Reading
    }

    companion object {
        const val LENGTH = 25
        private const val GROUP = 5
        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        private const val MISTYPED = "This is not quite a Mail Key. Compare it with the one you saved."

        /** Any case, with or without dashes and spaces; letters the alphabet leaves out are read as the digit they are mistaken for. */
        fun read(typed: String): Reading {
            val plain =
                typed
                    .uppercase()
                    .filterNot { it.isWhitespace() || it == '-' }
                    .replace('O', '0')
                    .replace('I', '1')
                    .replace('L', '1')
            if (plain.isEmpty()) return Reading.Problem(null)
            if (plain.length < LENGTH) {
                val missing = LENGTH - plain.length
                return Reading.Problem(
                    "A Mail Key has $LENGTH characters. $missing ${if (missing == 1) "is" else "are"} missing.",
                )
            }
            if (plain.length > LENGTH) {
                return Reading.Problem("A Mail Key has $LENGTH characters. This has ${plain.length}.")
            }
            val values = plain.map(ALPHABET::indexOf)
            if (values.any { it < 0 } || check(values.dropLast(1)) != values.last()) return Reading.Problem(MISTYPED)
            return Reading.Read(MailKey(plain))
        }

        fun orNull(typed: String?): MailKey? = (typed?.let(::read) as? Reading.Read)?.key

        /** The last character: five bits of the hash of the 15 bytes the 24 before it stand for. */
        private fun check(values: List<Int>): Int {
            val bits = values.joinToString("") { it.toString(2).padStart(5, '0') }
            val bytes = bits.chunked(8).map { it.toInt(2).toByte() }.toByteArray()
            return MessageDigest.getInstance("SHA-256").digest(bytes)[0].toInt() and 31
        }
    }
}
