package app.esc.hell

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.esc.hell.ui.theme.capSp
import org.junit.Assert.assertEquals
import org.junit.Test

/** The font-scale cap is in rendered size: capped numbers never render smaller than at 1x. */
class FontScaleCapTest {

    private fun linear(scale: Float) = object : Density {
        override val density = 1f
        override val fontScale = scale
        override fun TextUnit.toDp(): Dp = (value * scale).dp
        override fun Dp.toSp(): TextUnit = (value / scale).sp
    }

    /** Like Android 14's non-linear scaling: large text grows by only 10% at any font scale. */
    private fun nonLinear(scale: Float) = object : Density {
        override val density = 1f
        override val fontScale = scale
        override fun TextUnit.toDp(): Dp = (value * 1.1f).dp
        override fun Dp.toSp(): TextUnit = (value / 1.1f).sp
    }

    @Test fun linearScalingIsCappedAtMaxScale() {
        val d = linear(2f)
        val capped = d.capSp(100.sp, 1.3f)
        assertEquals(130f, with(d) { capped.toDp().value }, 0.01f)
    }

    @Test fun nonLinearGrowthBelowTheCapIsLeftAlone() {
        val d = nonLinear(2f)
        assertEquals(100.sp, d.capSp(100.sp, 1.3f))
        // Never smaller than the 1x size.
        val rendered = with(d) { d.capSp(100.sp, 1.3f).toDp().value }
        assert(rendered >= 100f)
    }

    @Test fun nonSpSizesPassThrough() {
        assertEquals(0.1.em, linear(2f).capSp(0.1.em, 1.3f))
        assertEquals(TextUnit.Unspecified, linear(2f).capSp(TextUnit.Unspecified, 1.3f))
    }
}
