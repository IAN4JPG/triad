package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Test

class MikuDuo083KeyboardTopBarTest {
    @Test
    fun keyboardClosedKeepsOnlySystemBottomInset() {
        assertEquals(
            72,
            KeyboardInsetSpec.contentBottomPaddingPx(
                systemBottomPx = 72,
                imeBottomPx = 900,
                imeVisible = false
            )
        )
    }

    @Test
    fun keyboardOpenUsesImeHeightOnceNotSystemPlusIme() {
        // IME inset already includes the navigation-bar area.
        assertEquals(
            900,
            KeyboardInsetSpec.contentBottomPaddingPx(
                systemBottomPx = 72,
                imeBottomPx = 900,
                imeVisible = true
            )
        )
    }

    @Test
    fun animationFramesSetAbsolutePaddingWithoutAccumulating() {
        val frames = listOf(0, 180, 420, 700, 900, 900, 900)
        val paddings = frames.map { ime ->
            KeyboardInsetSpec.contentBottomPaddingPx(
                systemBottomPx = 72,
                imeBottomPx = ime,
                imeVisible = ime > 0
            )
        }
        assertEquals(listOf(72, 180, 420, 700, 900, 900, 900), paddings)
    }

    @Test
    fun rotationAndImeHeightChangeUseLatestAbsoluteInset() {
        assertEquals(
            620,
            KeyboardInsetSpec.contentBottomPaddingPx(
                systemBottomPx = 48,
                imeBottomPx = 620,
                imeVisible = true
            )
        )
        assertEquals(
            48,
            KeyboardInsetSpec.contentBottomPaddingPx(
                systemBottomPx = 48,
                imeBottomPx = 620,
                imeVisible = false
            )
        )
    }

    @Test
    fun negativeInsetsNeverShrinkContentBelowZero() {
        assertEquals(
            0,
            KeyboardInsetSpec.contentBottomPaddingPx(
                systemBottomPx = -10,
                imeBottomPx = -20,
                imeVisible = true
            )
        )
    }

    @Test
    fun topBarIsOneMinimalRowWithoutCaptionRow() {
        assertEquals(56, AccountLayoutSpec.topBarHeightDp)
        assertEquals(48, AccountLayoutSpec.selectorHeightDp)
        assertEquals(0, AccountLayoutSpec.selectorLabelHeightDp)
    }
}
