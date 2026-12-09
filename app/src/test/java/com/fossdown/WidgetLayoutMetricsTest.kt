package com.fossdown

import com.fossdown.data.DisplayUnit
import com.fossdown.data.EventMode
import com.fossdown.data.ProgressEvent
import com.fossdown.data.ProgressStyle
import com.fossdown.data.ThemeStyle
import com.fossdown.domain.ProgressCalculator
import com.fossdown.widget.WidgetLayoutMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class WidgetLayoutMetricsTest {
    @Test
    fun resolveWidgetSizeUsesPortraitMinWidthAndMaxHeight() {
        val (w, h) = WidgetLayoutMetrics.resolveWidgetSizeDp(
            minWidth = 160,
            maxWidth = 320,
            minHeight = 110,
            maxHeight = 180,
            isLandscape = false
        )
        assertEquals(160f, w, 0.01f)
        assertEquals(180f, h, 0.01f)
    }

    @Test
    fun resolveWidgetSizeUsesLandscapeMaxWidthAndMinHeight() {
        val (w, h) = WidgetLayoutMetrics.resolveWidgetSizeDp(
            minWidth = 160,
            maxWidth = 320,
            minHeight = 110,
            maxHeight = 180,
            isLandscape = true
        )
        assertEquals(320f, w, 0.01f)
        assertEquals(110f, h, 0.01f)
    }

    @Test
    fun secondaryLinesMatchAppCardBehavior() {
        val start = 0L
        val end = TimeUnit.DAYS.toMillis(10)
        val now = TimeUnit.DAYS.toMillis(4)

        val singleUnit = ProgressEvent(
            title = "Trip",
            mode = EventMode.COUNTDOWN,
            startEpochMillis = start,
            endEpochMillis = end,
            displayUnit = DisplayUnit.DAYS
        )
        val singleSnap = ProgressCalculator.snapshot(singleUnit, now)
        assertEquals(listOf("40%"), WidgetLayoutMetrics.secondaryLines(singleSnap))

        val multiUnit = singleUnit.copy(
            remainingUnits = listOf(DisplayUnit.WEEKS, DisplayUnit.PERCENT),
            weeksOneDecimal = true
        )
        val multiSnap = ProgressCalculator.snapshot(multiUnit, now)
        assertEquals(listOf("0.9 weeks left", "40%"), WidgetLayoutMetrics.secondaryLines(multiSnap))
    }

    @Test
    fun standardCardMetricsMatchAppPreviewTypography() {
        val swiss = WidgetLayoutMetrics.computeCardMetrics(
            widthDp = 320f,
            heightDp = 170f,
            theme = ThemeStyle.SWISS,
            style = ProgressStyle.BAR,
            secondaryLineCount = 1
        )
        assertEquals(30f, swiss.primarySp, 0.01f)
        assertEquals(16f, swiss.secondarySp, 0.01f)
        assertEquals(14f, swiss.titleSp, 0.01f)
        assertEquals(18f, swiss.padHDp, 0.01f)

        val minimal = WidgetLayoutMetrics.computeCardMetrics(
            widthDp = 320f,
            heightDp = 170f,
            theme = ThemeStyle.MINIMAL,
            style = ProgressStyle.BAR,
            secondaryLineCount = 1
        )
        assertEquals(26f, minimal.primarySp, 0.01f)

        val aqua = WidgetLayoutMetrics.computeCardMetrics(
            widthDp = 320f,
            heightDp = 170f,
            theme = ThemeStyle.AQUA,
            style = ProgressStyle.SEGMENTS,
            secondaryLineCount = 1
        )
        assertEquals(24f, aqua.primarySp, 0.01f)
    }

    @Test
    fun shortWidgetScalesDownWithoutClipping() {
        val compact = WidgetLayoutMetrics.computeCardMetrics(
            widthDp = 160f,
            heightDp = 110f,
            theme = ThemeStyle.SWISS,
            style = ProgressStyle.BAR,
            secondaryLineCount = 2
        )
        assertTrue(compact.primarySp < 30f)
        assertTrue(compact.primarySp >= 18f)
        assertTrue(compact.secondarySp >= 12f)
    }

    @Test
    fun circleWidgetReservesReasonableDiameter() {
        val roomy = WidgetLayoutMetrics.computeCardMetrics(
            widthDp = 320f,
            heightDp = 220f,
            theme = ThemeStyle.MINIMAL,
            style = ProgressStyle.CIRCLE,
            secondaryLineCount = 1
        )
        assertEquals(56f, roomy.circleDp, 0.01f)

        val tight = WidgetLayoutMetrics.computeCardMetrics(
            widthDp = 160f,
            heightDp = 140f,
            theme = ThemeStyle.MINIMAL,
            style = ProgressStyle.CIRCLE,
            secondaryLineCount = 1
        )
        assertTrue(tight.circleDp in WidgetLayoutMetrics.CIRCLE_MIN_DP..WidgetLayoutMetrics.CIRCLE_MAX_DP)
    }
}
