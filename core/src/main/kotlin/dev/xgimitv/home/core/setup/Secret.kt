package dev.xgimitv.home.core.setup

/** A value that must not reach a log: a key, or an address that may hold a login. It does not print. */
class Secret(val value: String) {
    override fun toString(): String = "***"

    override fun equals(other: Any?): Boolean = other is Secret && other.value == value

    override fun hashCode(): Int = value.hashCode()
}

/** Whether a submitted value works; only [ACCEPTED] is saved. */
enum class CheckResult { ACCEPTED, REJECTED, UNCHECKED }

object SetupCode {
    private const val ALPHABET = "abcdefghijkmnpqrstuvwxyz23456789"
    private const val LENGTH = 8

    /** A one-time code without look-alike characters; pass a `SecureRandom` outside tests. */
    fun generate(random: java.util.Random): String =
        String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
}
