package app.esc.hell.data

import app.esc.hell.model.CheckIn
import app.esc.hell.model.DailyStat
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.ExtraLock
import app.esc.hell.model.LooseningChange
import app.esc.hell.model.LooseningRequest
import app.esc.hell.model.ProtectionGap
import app.esc.hell.model.SlipEntry
import app.esc.hell.model.SlipTrigger
import app.esc.hell.model.TamperEvent
import app.esc.hell.model.TamperKind
import app.esc.hell.model.UrgeEntry
import app.esc.hell.model.UrgeTool
import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON codecs for the list-shaped data in [EscStorage]. Decoding is lenient: a broken entry is
 * skipped, a broken list reads as empty, so bad data can never crash startup.
 */
internal object EscJson {

    private inline fun <T> decodeList(raw: String?, item: (JSONObject) -> T?): List<T> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                runCatching { item(o) }.getOrNull()?.let(::add)
            }
        }
    }

    private inline fun <T> encodeList(items: List<T>, item: (T) -> JSONObject): String =
        JSONArray().apply { items.forEach { put(item(it)) } }.toString()

    fun encodeStrings(items: List<String>): String = JSONArray(items).toString()

    fun decodeStrings(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it, null) }
    }

    // --- Daily stats ---

    fun encodeDailyStats(stats: Collection<DailyStat>): String = encodeList(stats.toList()) {
        JSONObject()
            .put("date", it.dateIso)
            .put("urges", it.urgesResisted)
            .put("contentBlocked", it.contentBlockedCount)
            .put("tamperBlocked", it.tamperBlockedCount)
    }

    fun decodeDailyStats(raw: String?): Map<String, DailyStat> = decodeList(raw) { o ->
        DailyStat(
            dateIso = o.getString("date"),
            urgesResisted = o.optInt("urges", 0),
            contentBlockedCount = o.optInt("contentBlocked", 0),
            tamperBlockedCount = o.optInt("tamperBlocked", 0)
        )
    }.associateBy { it.dateIso }

    // --- Logs ---

    fun encodeSlips(items: List<SlipEntry>): String = encodeList(items) {
        JSONObject()
            .put("at", it.atMs)
            .put("triggers", JSONArray(it.triggers.map { t -> t.name }))
            .put("note", it.note)
    }

    fun decodeSlips(raw: String?): List<SlipEntry> = decodeList(raw) { o ->
        val tags = o.optJSONArray("triggers")
        SlipEntry(
            atMs = o.getLong("at"),
            triggers = (0 until (tags?.length() ?: 0)).mapNotNull { SlipTrigger.fromName(tags?.optString(it)) }.toSet(),
            note = o.optString("note", "")
        )
    }

    fun encodeCheckIns(items: List<CheckIn>): String = encodeList(items) {
        JSONObject()
            .put("date", it.dateIso)
            .put("pledged", it.pledgedAtMs)
            .put("checked", it.checkedInAtMs)
            .put("note", it.note)
            .apply {
                it.mood?.let { m -> put("mood", m) }
                it.urges?.let { u -> put("urges", u) }
            }
    }

    fun decodeCheckIns(raw: String?): List<CheckIn> = decodeList(raw) { o ->
        CheckIn(
            dateIso = o.getString("date"),
            pledgedAtMs = o.optLong("pledged", 0L),
            mood = if (o.has("mood")) o.getInt("mood") else null,
            urges = if (o.has("urges")) o.getInt("urges") else null,
            note = o.optString("note", ""),
            checkedInAtMs = o.optLong("checked", 0L)
        )
    }

    fun encodeUrges(items: List<UrgeEntry>): String = encodeList(items) {
        JSONObject().put("at", it.atMs).apply { it.helped?.let { h -> put("helped", h.name) } }
    }

    fun decodeUrges(raw: String?): List<UrgeEntry> = decodeList(raw) { o ->
        UrgeEntry(atMs = o.getLong("at"), helped = UrgeTool.fromName(o.optString("helped", "")))
    }

    fun encodeTamperEvents(items: List<TamperEvent>): String = encodeList(items) {
        JSONObject().put("at", it.atMs).put("kind", it.kind.name).put("detail", it.detail)
    }

    fun decodeTamperEvents(raw: String?): List<TamperEvent> = decodeList(raw) { o ->
        TamperKind.fromName(o.optString("kind"))?.let { kind ->
            TamperEvent(atMs = o.getLong("at"), kind = kind, detail = o.optString("detail", ""))
        }
    }

    fun encodeGaps(items: List<ProtectionGap>): String = encodeList(items) {
        JSONObject().put("start", it.startMs).put("end", it.endMs)
    }

    fun decodeGaps(raw: String?): List<ProtectionGap> = decodeList(raw) { o ->
        ProtectionGap(startMs = o.getLong("start"), endMs = o.getLong("end"))
    }

    // --- Loosening requests ---

    fun encodeLoosening(items: List<LooseningRequest>): String = encodeList(items) { r ->
        JSONObject()
            .put("id", r.id)
            .put("at", r.requestedAtMs)
            .put("mono", r.requestedMonoMs)
            .apply {
                when (val c = r.change) {
                    is LooseningChange.RemoveWords -> put("type", "words").put("words", JSONArray(c.words.toList()))
                    is LooseningChange.ChangeDns -> put("type", "dns").put("dns", c.filter.name)
                    is LooseningChange.ExtraLockOff -> put("type", "lock").put("lock", c.lock.name)
                    is LooseningChange.KeepSocialOpen -> put("type", "social").put("platforms", JSONArray(c.platforms.toList()))
                }
            }
    }

    fun decodeLoosening(raw: String?): List<LooseningRequest> = decodeList(raw) { o ->
        val change: LooseningChange? = when (o.optString("type")) {
            "words" -> {
                val arr = o.optJSONArray("words")
                LooseningChange.RemoveWords((0 until (arr?.length() ?: 0)).mapNotNull { arr?.optString(it) }.toSet())
            }
            "dns" -> DnsFilter.entries.firstOrNull { it.name == o.optString("dns") }?.let { LooseningChange.ChangeDns(it) }
            "lock" -> ExtraLock.fromName(o.optString("lock"))?.let { LooseningChange.ExtraLockOff(it) }
            "social" -> {
                val arr = o.optJSONArray("platforms")
                LooseningChange.KeepSocialOpen((0 until (arr?.length() ?: 0)).mapNotNull { arr?.optString(it) }.toSet())
            }
            else -> null
        }
        change?.let {
            LooseningRequest(
                id = o.getLong("id"),
                change = it,
                requestedAtMs = o.getLong("at"),
                requestedMonoMs = o.optLong("mono", -1L)
            )
        }
    }
}
