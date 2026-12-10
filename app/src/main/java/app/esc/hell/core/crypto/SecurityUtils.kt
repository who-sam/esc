package app.esc.hell.core.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The friend code, one-time codes and their hashing.
 *
 * Hashing is PBKDF2 and deliberately slow (tens of milliseconds): never call [hashSecret] or
 * [verifySecret] on the main thread.
 *
 * Hash format: `pbkdf2$<iterations>$<saltB64>$<hashB64>` (PBKDF2-HMAC-SHA256).
 */
object SecurityUtils {
    private const val SALT_LENGTH = 16
    private const val KEY_LENGTH_BITS = 256
    private const val ITERATIONS = 40_000
    private const val PREFIX = "pbkdf2"

    fun generateSalt(): ByteArray = ByteArray(SALT_LENGTH).also { SecureRandom().nextBytes(it) }

    // --- Friend code (long random secret held by someone else) ---

    /** No 0/O/1/I to avoid misreading. 32 symbols = 5 bits each; 20 symbols = 100 bits. */
    const val FRIEND_CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    const val FRIEND_CODE_LENGTH = 20

    fun generateFriendCode(): String {
        val rnd = SecureRandom()
        val raw = CharArray(FRIEND_CODE_LENGTH) { FRIEND_CODE_ALPHABET[rnd.nextInt(FRIEND_CODE_ALPHABET.length)] }
        return formatFriendCode(String(raw))
    }

    /** Uppercases and drops separators / whitespace / anything outside the alphabet. */
    fun normalizeFriendCode(input: String): String = input.uppercase().filter { it in FRIEND_CODE_ALPHABET }

    fun formatFriendCode(code: String): String = normalizeFriendCode(code).chunked(5).joinToString("-")

    // --- One-time codes (single-use, open a short loose window) ---

    /** 10 symbols = 50 bits: plenty for a hashed, throttled, single-use code. */
    const val ONE_TIME_CODE_LENGTH = 10

    /** A fresh one-time code, formatted like `ABCDE-FGHJK`. Same alphabet as the friend code. */
    fun generateOneTimeCode(): String {
        val rnd = SecureRandom()
        val raw = CharArray(ONE_TIME_CODE_LENGTH) { FRIEND_CODE_ALPHABET[rnd.nextInt(FRIEND_CODE_ALPHABET.length)] }
        return formatFriendCode(String(raw))
    }

    /** True when [input], normalized, has the length of a one-time code. */
    fun looksLikeOneTimeCode(input: String): Boolean = normalizeFriendCode(input).length == ONE_TIME_CODE_LENGTH

    /** True when [input], normalized, has the length of the friend code. */
    fun looksLikeFriendCode(input: String): Boolean = normalizeFriendCode(input).length == FRIEND_CODE_LENGTH

    fun hashSecret(secret: String, salt: ByteArray = generateSalt(), iterations: Int = ITERATIONS): String {
        val digest = pbkdf2(secret, salt, iterations)
        val enc = Base64.getEncoder()
        return "$PREFIX$$iterations$${enc.encodeToString(salt)}$${enc.encodeToString(digest)}"
    }

    fun verifySecret(secret: String, stored: String?): Boolean {
        if (stored.isNullOrBlank() || secret.isEmpty()) return false
        return try {
            val parts = stored.split('$')
            if (parts.size != 4 || parts[0] != PREFIX) return false
            val dec = Base64.getDecoder()
            MessageDigest.isEqual(pbkdf2(secret, dec.decode(parts[2]), parts[1].toInt()), dec.decode(parts[3]))
        } catch (_: Exception) {
            false
        }
    }

    private fun pbkdf2(secret: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
