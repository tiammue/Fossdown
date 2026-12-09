package com.fossdown.widget

import com.fossdown.data.ProgressStyle
import com.fossdown.data.ThemeStyle
import com.fossdown.domain.ProgressSnapshot
import kotlin.math.max

data class CardWidgetMetrics(
    val padHDp: Float,
    val padVDp: Float,
    val contentWidthDp: Float,
    val contentHeightDp: Float,
    val titleSp: Float,
    val primarySp: Float,
    val secondarySp: Float,
    val circleDp: Float
)

data class DotsWidgetMetrics(
    val padHDp: Float,
    val padVDp: Float,
    val titleSp: Float,
    val lineSp: Float,
    val gridWidthDp: Float,
    val gridHeightDp: Float
)

object WidgetLayoutMetrics {
    const val BAR_HEIGHT_DP = 12f
    const val CIRCLE_MAX_DP = 56f
    const val CIRCLE_MIN_DP = 28f

    fun resolveWidgetSizeDp(
        minWidth: Int,
        maxWidth: Int,
        minHeight: Int,
        maxHeight: Int,
        isLandscape: Boolean
    ): Pair<Float, Float> {
        val width = if (isLandscape) {
            firstPositive(maxWidth, minWidth, 180)
        } else {
            firstPositive(minWidth, maxWidth, 180)
        }
        val height = if (isLandscape) {
            firstPositive(minHeight, maxHeight, 110)
        } else {
            firstPositive(maxHeight, minHeight, 150)
        }
        return width.toFloat() to height.toFloat()
    }

    fun secondaryLines(snapshot: ProgressSnapshot): List<String> {
        return if (snapshot.remainingLabels.size > 1) {
            snapshot.remainingLabels.drop(1).take(2)
        } else {
            listOf(snapshot.secondaryLabel)
        }
    }

    fun primaryBaseTextSizeSp(theme: ThemeStyle): Float = when (theme) {
        ThemeStyle.SWISS -> 30f
        ThemeStyle.MINIMAL -> 26f
        else -> 24f
    }

    fun computeCardMetrics(
        widthDp: Float,
        heightDp: Float,
        theme: ThemeStyle,
        style: ProgressStyle,
        secondaryLineCount: Int
    ): CardWidgetMetrics {
        val padHDp = if (widthDp >= 200f) 18f else 14f
        val padVDp = when {
            heightDp >= 150f -> 18f
            heightDp >= 125f -> 14f
            else -> 10f
        }
        val contentWidthDp = (widthDp - 2f * padHDp).coerceAtLeast(60f)
        val contentHeightDp = (heightDp - 2f * padVDp).coerceAtLeast(60f)

        val baseTitle = 14f
        val basePrimary = primaryBaseTextSizeSp(theme)
        val baseSecondary = 16f
        val lines = secondaryLineCount.coerceIn(0, 2)

        if (style == ProgressStyle.CIRCLE) {
            val baseText = estimateTextBlockDp(baseTitle, basePrimary, baseSecondary, lines)
            val available = contentHeightDp - baseText - 10f
            if (available >= 42f) {
                return CardWidgetMetrics(
                    padHDp = padHDp,
                    padVDp = padVDp,
                    contentWidthDp = contentWidthDp,
                    contentHeightDp = contentHeightDp,
                    titleSp = baseTitle,
                    primarySp = basePrimary,
                    secondarySp = baseSecondary,
                    circleDp = available.coerceIn(CIRCLE_MIN_DP, CIRCLE_MAX_DP)
                )
            }
            val targetTotal = baseText + 10f + 36f
            val scale = (contentHeightDp / targetTotal).coerceIn(0.72f, 1f)
            val titleSp = (baseTitle * scale).coerceAtLeast(12f)
            val primarySp = (basePrimary * scale).coerceAtLeast(18f)
            val secondarySp = (baseSecondary * scale).coerceAtLeast(12f)
            val scaledText = estimateTextBlockDp(titleSp, primarySp, secondarySp, lines)
            val circleDp = (contentHeightDp - scaledText - 10f).coerceIn(CIRCLE_MIN_DP, CIRCLE_MAX_DP)
            return CardWidgetMetrics(
                padHDp = padHDp,
                padVDp = padVDp,
                contentWidthDp = contentWidthDp,
                contentHeightDp = contentHeightDp,
                titleSp = titleSp,
                primarySp = primarySp,
                secondarySp = secondarySp,
                circleDp = circleDp
            )
        }

        val barVisualDp = 10f + BAR_HEIGHT_DP
        val needed = estimateTextBlockDp(baseTitle, basePrimary, baseSecondary, lines) + barVisualDp
        val scale = if (needed > contentHeightDp) {
            (contentHeightDp / needed).coerceIn(0.70f, 1f)
        } else {
            1f
        }
        return CardWidgetMetrics(
            padHDp = padHDp,
            padVDp = padVDp,
            contentWidthDp = contentWidthDp,
            contentHeightDp = contentHeightDp,
            titleSp = (baseTitle * scale).coerceAtLeast(12f),
            primarySp = (basePrimary * scale).coerceAtLeast(18f),
            secondarySp = (baseSecondary * scale).coerceAtLeast(12f),
            circleDp = CIRCLE_MAX_DP
        )
    }

    fun computeDotsMetrics(
        widthDp: Float,
        heightDp: Float,
        remainingLineCount: Int
    ): DotsWidgetMetrics {
        val padHDp = if (widthDp >= 200f) 18f else 14f
        val padVDp = if (heightDp >= 150f) 18f else 14f
        val titleSp = if (widthDp >= 180f) 16f else 14f
        val lineSp = if (widthDp >= 180f) 14f else 12f
        val lines = remainingLineCount.coerceIn(1, 3)
        val headerReserve = max(titleSp * 1.35f, lines * (lineSp * 1.25f + 2f)) + 14f
        val gridWidthDp = (widthDp - 2f * padHDp).coerceAtLeast(60f)
        val gridHeightDp = (heightDp - 2f * padVDp - headerReserve).coerceAtLeast(40f)
        return DotsWidgetMetrics(
            padHDp = padHDp,
            padVDp = padVDp,
            titleSp = titleSp,
            lineSp = lineSp,
            gridWidthDp = gridWidthDp,
            gridHeightDp = gridHeightDp
        )
    }

    private fun estimateTextBlockDp(
        titleSp: Float,
        primarySp: Float,
        secondarySp: Float,
        secondaryLines: Int
    ): Float {
        val titleRow = max(18f, titleSp * 1.2f)
        val primary = 8f + primarySp * 1.18f
        val secondaries = secondaryLines * (4f + secondarySp * 1.2f)
        return titleRow + primary + secondaries
    }

    private fun firstPositive(primary: Int, secondary: Int, fallback: Int): Int {
        return when {
            primary > 0 -> primary
            secondary > 0 -> secondary
            else -> fallback
        }
    }
}
