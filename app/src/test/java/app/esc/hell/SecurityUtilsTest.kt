package app.esc.hell

import app.esc.hell.core.crypto.SecurityUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityUtilsTest {

    @Test
    fun pinHashingUsesUniqueSaltAndVerifiesCorrectly() {
        val hash1 = SecurityUtils.hashPin("4829")
        val hash2 = SecurityUtils.hashPin("4829")

        assertNotEquals(hash1, hash2)
        assertTrue(SecurityUtils.verifyPin("4829", hash1))
        assertTrue(SecurityUtils.verifyPin("4829", hash2))
        assertFalse(SecurityUtils.verifyPin("4820", hash1))
        assertFalse(SecurityUtils.verifyPin("482", hash1))
    }

    @Test
    fun sanitizePinStripsNonDigitsAndCapsLength() {
        assertEquals("12345678", SecurityUtils.sanitizePin("12a34-567890"))
    }

    @Test
    fun legacySha256HashesStillVerify() {
        val salt = ByteArray(16) { it.toByte() }
        val md = java.security.MessageDigest.getInstance("SHA-256")
        md.update(salt)
        val digest = md.digest("1234".toByteArray())
        val enc = java.util.Base64.getEncoder()
        val legacy = enc.encodeToString(salt) + ":" + enc.encodeToString(digest)
        assertTrue(SecurityUtils.verifyPin("1234", legacy))
        assertFalse(SecurityUtils.verifyPin("1235", legacy))
        assertTrue(SecurityUtils.needsRehash(legacy))
        assertFalse(SecurityUtils.needsRehash(SecurityUtils.hashPin("1234")))
    }
}
