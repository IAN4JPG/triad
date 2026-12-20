package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MikuDuo061TopBarTest {
    @Test
    fun topBarItemsKeepUsableWidthAtPhoneWidths() {
        val expected = mapOf(
            320 to 40,
            360 to 44,
            390 to 48,
            412 to 48,
            430 to 48
        )
        expected.forEach { (width, icon) ->
            val metrics = AccountLayoutSpec.topBarMetrics(width)
            assertEquals(icon, metrics.iconButtonDp)
            assertTrue("item too narrow at $width: ${metrics.itemDp}", metrics.itemDp >= 42f)
            assertEquals(
                width,
                metrics.outerPaddingDp * 2 + metrics.iconButtonDp * 2 +
                    metrics.gapDp * 3 + metrics.serviceShellDp + metrics.roleShellDp
            )
        }
    }

    @Test
    fun largeFontScaleReducesLabelCapWithoutChangingLayoutBudget() {
        val normal = AccountLayoutSpec.topBarMetrics(360, 1f)
        val large = AccountLayoutSpec.topBarMetrics(360, 1.5f)
        assertEquals(normal.itemDp, large.itemDp, 0.01f)
        assertTrue(large.labelMaxSp < normal.labelMaxSp)
        assertTrue(large.labelMaxSp >= 9f)
    }

    @Test
    fun minimalGroupsKeepTouchTargetsAndSeparation() {
        assertEquals(56, AccountLayoutSpec.topBarHeightDp)
        assertEquals(48, AccountLayoutSpec.selectorHeightDp)
        assertEquals(0, AccountLayoutSpec.selectorLabelHeightDp)
        listOf(320, 360, 390, 412, 430).forEach { width ->
            val metrics = AccountLayoutSpec.topBarMetrics(width, 1.5f)
            assertTrue("gap too small at $width", metrics.gapDp >= 6)
            assertTrue("icon target too small at $width", metrics.iconButtonDp >= 40)
            assertTrue("selector item too narrow at $width", metrics.itemDp >= 42f)
            assertTrue("large font label cap unsafe at $width", metrics.labelMaxSp in 9f..12.5f)
        }
    }

    @Test
    fun transitionDirectionFollowsSlotOrder() {
        assertEquals(1, AccountLayoutSpec.transitionDirection(null, 0))
        assertEquals(1, AccountLayoutSpec.transitionDirection(0, 1))
        assertEquals(-1, AccountLayoutSpec.transitionDirection(1, 0))
        assertEquals(1, AccountLayoutSpec.transitionDirection(1, 3))
        assertEquals(-1, AccountLayoutSpec.transitionDirection(3, 1))
    }
}
