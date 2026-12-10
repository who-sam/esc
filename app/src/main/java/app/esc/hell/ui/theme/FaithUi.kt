package app.esc.hell.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.esc.hell.R
import app.esc.hell.domain.Verse
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Amiri Quran (SIL Open Font License, see docs/licenses/Amiri-OFL.txt): draws every Qur'anic mark. */
val QuranFont = FontFamily(Font(R.font.amiri_quran))

object FaithType {
    /** A verse in Arabic. Amiri Quran needs generous line height for its stacked marks. */
    val verse = TextStyle(
        fontFamily = QuranFont,
        fontSize = 24.sp,
        lineHeight = 50.sp,
        textAlign = TextAlign.Center,
        textDirection = TextDirection.Rtl
    )
    val verseLarge = verse.copy(fontSize = 30.sp, lineHeight = 60.sp)
    val verseSmall = verse.copy(fontSize = 20.sp, lineHeight = 42.sp)
}

/**
 * An eight-pointed star (two overlapping squares, the khatam of Islamic geometric art), drawn as
 * a line so it stays quiet next to the monochrome UI.
 */
@Composable
fun StarOrnament(modifier: Modifier = Modifier, size: Dp = 22.dp, color: Color = EscTheme.colors.growth) {
    Canvas(modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension / 2f * 0.92f
        val path = Path()
        for (k in 0 until 16) {
            // Alternate outer points and inner corners: an 8-point star.
            val radius = if (k % 2 == 0) r else r * 0.62f
            val a = PI * k / 8 - PI / 2
            val p = Offset(c.x + (radius * cos(a)).toFloat(), c.y + (radius * sin(a)).toFloat())
            if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
        drawPath(path, color, style = Stroke(width = 1.4.dp.toPx()))
        drawCircle(color, radius = r * 0.16f, center = c)
    }
}

/** A thin rule with a star in the middle, to open or close a verse. */
@Composable
fun StarDivider(modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Rule(Modifier.weight(1f), c.hairline)
        StarOrnament(Modifier.padding(horizontal = 10.dp), size = 18.dp)
        Rule(Modifier.weight(1f), c.hairline)
    }
}

@Composable
private fun Rule(modifier: Modifier, color: Color) {
    Canvas(modifier.height(1.dp)) { drawLine(color, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = size.height) }
}

/**
 * A verse: Arabic in Amiri Quran, its meaning in English, and the reference. TalkBack reads the
 * meaning and reference (screen readers rarely voice Uthmani marks well).
 */
@Composable
fun VerseBlock(
    verse: Verse,
    modifier: Modifier = Modifier,
    arabicStyle: TextStyle = FaithType.verse,
    showMeaning: Boolean = true
) {
    val c = EscTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = "${verse.english} Qur'an, ${verse.citation}." },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(verse.arabic, style = arabicStyle, color = c.ink, modifier = Modifier.fillMaxWidth())
        if (showMeaning) {
            Spacer(Modifier.height(EscSpacing.s))
            Text(
                "“${verse.english}”",
                style = EscType.body,
                color = c.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            verse.citation.uppercase(),
            style = EscType.label,
            color = c.growth,
            textAlign = TextAlign.Center
        )
    }
}

/** A card holding one verse under a star rule, with an optional small label on top. */
@Composable
fun VerseCard(
    verse: Verse,
    modifier: Modifier = Modifier,
    label: String? = null,
    onClick: (() -> Unit)? = null
) {
    EscCard(modifier, onClick = onClick) {
        if (label != null) {
            SectionLabel(label)
            Spacer(Modifier.height(EscSpacing.m))
        }
        StarDivider()
        Spacer(Modifier.height(EscSpacing.m))
        VerseBlock(verse)
    }
}
