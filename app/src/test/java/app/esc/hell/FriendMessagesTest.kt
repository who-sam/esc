package app.esc.hell

import app.esc.hell.core.friend.FriendMessenger
import app.esc.hell.data.EscRepository
import app.esc.hell.model.FriendChannel
import app.esc.hell.model.ProtectionState
import app.esc.hell.service.WhatsAppSender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FriendMessagesTest {

    @Test
    fun whatsAppNumberKeepsTheCountryCode() {
        val local: (String) -> String? = { "+20$it".replace("+200", "+20") }
        assertEquals("201033812345", FriendMessenger.internationalDigits("+20 10 3381 2345", local))
        assertEquals("201033812345", FriendMessenger.internationalDigits("0020 10 3381 2345", local))
        assertEquals("201033812345", FriendMessenger.internationalDigits("010 3381 2345", local))
        // No country known: the digits as typed.
        assertEquals("01033812345", FriendMessenger.internationalDigits("010 3381 2345") { null })
    }

    @Test
    fun bubbleMatchesTheSentTextOnly() {
        assertTrue(WhatsAppSender.matches(".   ‎", "."))
        assertTrue(WhatsAppSender.matches("Heads up: I started\nthe wait", "Heads up: I started the wait"))
        assertFalse(WhatsAppSender.matches("..", "."))
        assertFalse(WhatsAppSender.matches("", "."))
        assertFalse(WhatsAppSender.matches("anything", ""))
        val long = "x".repeat(50) + "y".repeat(50)
        assertTrue(WhatsAppSender.matches(long.take(80) + "… Read more", long))
    }

    @Test
    fun waitMessageIsDueUntilSentForThisWait() {
        val p = ProtectionState(active = true, friendPhone = "+20 10", exitRequestedAtMs = 1_000L)
        assertTrue(p.waitNoticePending)
        assertFalse(p.copy(waitNoticeForMs = 1_000L).waitNoticePending)
        // A new wait needs a new message.
        assertTrue(p.copy(waitNoticeForMs = 1_000L, exitRequestedAtMs = 5_000L).waitNoticePending)
        assertFalse(p.copy(friendPhone = "").waitNoticePending)
        assertFalse(p.copy(exitRequestedAtMs = 0L).waitNoticePending)
    }

    @Test
    fun numberAndChannelLockWhileProtectionIsOn() {
        val off = ProtectionState(active = false, friendPhone = "+20 10", friendChannel = FriendChannel.SMS)
        assertTrue(EscRepository.canChangeFriendPhone(off))
        assertTrue(EscRepository.canChangeFriendChannel(off))
        val on = off.copy(active = true)
        assertFalse(EscRepository.canChangeFriendPhone(on))
        assertFalse(EscRepository.canChangeFriendChannel(on))
        // Adding what's missing is fine: it only makes things stricter.
        assertTrue(EscRepository.canChangeFriendPhone(on.copy(friendPhone = "")))
        assertTrue(EscRepository.canChangeFriendChannel(on.copy(friendChannel = null)))
        assertEquals(FriendChannel.SMS, on.copy(friendChannel = null).friendChannelOrDefault)
    }
}
