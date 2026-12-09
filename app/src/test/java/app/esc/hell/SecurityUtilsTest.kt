package app.esc.hell

import app.esc.hell.core.crypto.SecurityUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityUtilsTest {

    @Test
    fun secretHashingUsesUniqueSaltAndVerifiesCorrectly() {
        val code = SecurityUtils.normalizeFriendCode(SecurityUtils.generateFriendCode())
        val hash1 = SecurityUtils.hashSecret(code)
        val hash2 = SecurityUtils.hashSecret(code)

        assertNotEquals(hash1, hash2)
        assertTrue(SecurityUtils.verifySecret(code, hash1))
        assertTrue(SecurityUtils.verifySecret(code, hash2))
        assertFalse(SecurityUtils.verifySecret(code.dropLast(1), hash1))
        assertFalse(SecurityUtils.verifySecret("", hash1))
        assertFalse(SecurityUtils.verifySecret(code, null))
    }

    @Test
    fun friendCodeHasExpectedShapeAndNormalizes() {
        val code = SecurityUtils.generateFriendCode()
        val raw = SecurityUtils.normalizeFriendCode(code)
        assertEquals(SecurityUtils.FRIEND_CODE_LENGTH, raw.length)
        assertTrue(raw.all { it in SecurityUtils.FRIEND_CODE_ALPHABET })
        assertEquals(raw, SecurityUtils.normalizeFriendCode(code.lowercase().replace("-", " ")))
        assertEquals(code, SecurityUtils.formatFriendCode(raw))
    }
}
