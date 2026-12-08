package app.esc.hell.core.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN hashing.
 *
 * Current format: `pbkdf2$<iterations>$<saltB64>$<hashB64>` (PBKDF2-HMAC-SHA256).
 * Legacy format (still verified so existing installs keep working): `<saltB64>:<sha256B64>`.
 */
object SecurityUtils {
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 8

    private const val SALT_LENGTH = 16
    private const val KEY_LENGTH_BITS = 256
    private const val ITERATIONS = 40_000
    private const val PREFIX = "pbkdf2"

    fun sanitizePin(input: String): String = input.filter { it.isDigit() }.take(MAX_PIN_LENGTH)

    fun generateSalt(): ByteArray = ByteArray(SALT_LENGTH).also { SecureRandom().nextBytes(it) }

    fun hashPin(pin: String, salt: ByteArray = generateSalt(), iterations: Int = ITERATIONS): String {
        val digest = pbkdf2(sanitizePin(pin), salt, iterations)
        val enc = Base64.getEncoder()
        return "$PREFIX$$iterations$${enc.encodeToString(salt)}$${enc.encodeToString(digest)}"
    }

    fun verifyPin(inputPin: String, stored: String?): Boolean {
        if (stored.isNullOrBlank()) return false
        val clean = sanitizePin(inputPin)
        if (clean.length < MIN_PIN_LENGTH) return false
        return try {
            val dec = Base64.getDecoder()
            if (stored.startsWith("$PREFIX$")) {
                val parts = stored.split('$')
                if (parts.size != 4) return false
                val iterations = parts[1].toInt()
                val salt = dec.decode(parts[2])
                val expected = dec.decode(parts[3])
                MessageDigest.isEqual(pbkdf2(clean, salt, iterations), expected)
            } else {
                val parts = stored.split(':')
                if (parts.size != 2) return false
                val salt = dec.decode(parts[0])
                val expected = dec.decode(parts[1])
                val md = MessageDigest.getInstance("SHA-256")
                md.update(salt)
                MessageDigest.isEqual(md.digest(clean.toByteArray(Charsets.UTF_8)), expected)
            }
        } catch (_: Exception) {
            false
        }
    }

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

    /** True if [stored] should be re-hashed with the current scheme after a successful verify. */
    fun needsRehash(stored: String?): Boolean = stored != null && !stored.startsWith("$PREFIX$")

    private fun pbkdf2(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
