package app.esc.hell

import app.esc.hell.domain.Faith
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

/**
 * Guards the Qur'an text in `domain/Faith.kt`. The hashes were taken from the verbatim
 * api.alquran.cloud Uthmani text when the catalogue was generated. If one fails, the Arabic was
 * edited: regenerate it from the source, never fix it by hand.
 */
class FaithTextTest {
    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private val expected = listOf(
        "7:201" to "52202de734ac3086bea42cc38e8a16f61334df63f5b82417c2d0b9675f4fea9f",
        "79:40-41" to "b8ed6f8f192354f09ed754dccac1a8443fabbc4b4e676404a28d300bcf8b60e5",
        "13:28" to "1c570853ab9e81002a6b6cff90414ea04fb9a9be4f78f1b2f151f6adb722c571",
        "2:153" to "0be918347156a72b04c1ab62f634261370b5529f3d1b7d047ce01ad15abc44cb",
        "50:16" to "630a7487b7aa89756a6cd2b8510ad2467eef81237242fae629ee47c1af68a885",
        "12:53" to "0fb50090185f60d4f99740aba50b522cba7966e74077be9e736fa8684a29c113",
        "29:69" to "68e590d86e48e0172390adebdf5d2527773e5cd50a54f2c93faefc4f8a1a325e",
        "39:53" to "9d11d1ee78b546ec67ea27110b6ac32c8180248c1a05d11ddc5af67a5c310d6e",
        "4:110" to "989024604102916d268ec142b8a11fa2a1bdd0b77f64119179f761cfb5ba2f2a",
        "25:70" to "581723461dfd27b194288c2226f8236e1888564267aa0c4b9d22ece8c3b2102a",
        "11:114" to "d62eecfffa3b502238a818e440ef666a065afc10146a88b3716730243587c81a",
        "2:222" to "d0bf50b7cb92635b31949288053eb1646b3ece3db3d8248bb4877f1c7d7e2c01",
        "94:5-6" to "3307cda62ec8c4878519251b5a3917a0e18ad8cf110cb822acb18e43608e94be",
        "2:286" to "d4981fbe3817edf857592e3186176b354555f87103fc06c701dcc6ced483896d",
        "3:139" to "57cb88b5bcac989ac4e9cb47bcfd29e199f150ba64d090b3704c5d2741a033a7",
        "3:200" to "5f7da57f4dff985833f4fc8dbb922fefc9fd0ee4a5b6331b6b92b5ba7e71af30",
        "16:128" to "cee4bc4b6909c62240fc2f2d35c7e9addb0414236a50d95d28a793daf8961795",
        "91:9-10" to "bcd9ab887f8ad843d6e02fc9201faaaecbbacf81a36eb8242d7f5e3ae0f013d2",
        "2:45" to "8e9b6275f13fe990dfba69fe86c00e6107a71ce63e827d0e64f3f287475ce2fb",
        "65:3" to "cf9816ddd68a36f1d6924980d392d3d7d4e106be6eadcf4372e2078286fbc4a2",
        "65:2" to "9491a4461b746f625ba9cd8e56fd63e7a6fa814fbdaaccea1053abb2f3f4eb4e"
    )

    @Test
    fun verseTextIsUnchanged() {
        val all = Faith.STRENGTH + Faith.URGE + Faith.SLIP + Faith.WAY_OUT
        // Same order as the generated file: URGE, SLIP, STRENGTH, WAY_OUT.
        val inFileOrder = Faith.URGE + Faith.SLIP + Faith.STRENGTH + Faith.WAY_OUT
        assertEquals(expected.size, all.size)
        inFileOrder.zip(expected).forEach { (v, e) ->
            assertEquals(e.first, v.ref)
            assertEquals("Text of ${v.ref} changed", e.second, sha(v.arabic))
        }
    }

    @Test
    fun bismillahIsUnchanged() {
        assertEquals("ac1e6f8f64c2e83d0b5087625a5e1eb0067b99d4a8962d3ad30528709dcf3dd6", sha(Faith.BISMILLAH))
    }

    @Test
    fun everyVerseHasMeaningAndReference() {
        (Faith.ALL + Faith.WAY_OUT).forEach {
            assertTrue(it.english.isNotBlank())
            assertTrue(it.ref.matches(Regex("\\d+:\\d+(-\\d+)?")))
        }
    }

    @Test
    fun verseOfTheDayIsStableAndCycles() {
        assertEquals(Faith.verseOfTheDay(20_000), Faith.verseOfTheDay(20_000))
        assertEquals(Faith.ALL.size, (0L until Faith.ALL.size).map { Faith.verseOfTheDay(it) }.toSet().size)
        assertEquals(Faith.verseOfTheDay(-1), Faith.ALL.last())
    }
}
