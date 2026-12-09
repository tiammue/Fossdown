package com.fossdown.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.fossdown.FossdownApp
import com.fossdown.R
import com.fossdown.data.ProgressEvent
import com.fossdown.data.ProgressStyle
import com.fossdown.data.ThemeStyle
import com.fossdown.domain.ProgressCalculator
import com.fossdown.domain.ProgressSnapshot
import com.fossdown.notifications.NotificationHelper
import com.fossdown.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class CountdownWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            try {
                appWidgetIds.forEach { id ->
                    updateAppWidgetSuspend(appContext, appWidgetManager, id)
                }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetPrefs.delete(context, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_REFRESH) {
            val pending = goAsync()
            val appContext = context.applicationContext
            CoroutineScope(Dispatchers.Default).launch {
                try {
                    WidgetUpdater.refreshAllSuspend(appContext)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?
    ) {
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            try {
                updateAppWidgetSuspend(appContext, appWidgetManager, appWidgetId)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_REFRESH = "com.fossdown.ACTION_WIDGET_REFRESH"

        suspend fun updateAppWidgetSuspend(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) = withContext(Dispatchers.Default) {
            val eventId = WidgetPrefs.getEventId(context, appWidgetId)
            val app = context.applicationContext as? FossdownApp
            val event = if (eventId > 0L && app != null) {
                withContext(Dispatchers.IO) {
                    runCatching { app.repository.getById(eventId) }.getOrNull()
                }
            } else {
                null
            }

            val isDots = event?.progressStyle == ProgressStyle.DOTS
            val layoutId = if (isDots) R.layout.widget_countdown_dots else R.layout.widget_countdown
            val views = RemoteViews(context.packageName, layoutId)

            val clickIntent = if (event == null) {
                Intent(context, CountdownWidgetConfigureActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
            } else {
                Intent(context, MainActivity::class.java).apply {
                    putExtra(NotificationHelper.EXTRA_EVENT_ID, event.id)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
            }
            val openPending = PendingIntent.getActivity(
                context,
                appWidgetId,
                clickIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPending)

            val (widthDp, heightDp) = widgetSizeDp(context, appWidgetManager, appWidgetId)

            if (eventId <= 0L) {
                bindCardMessage(
                    context = context,
                    views = views,
                    title = context.getString(R.string.app_name),
                    primary = context.getString(R.string.widget_tap_configure),
                    widthDp = widthDp,
                    heightDp = heightDp
                )
                appWidgetManager.updateAppWidget(appWidgetId, views)
                return@withContext
            }

            if (event == null) {
                bindCardMessage(
                    context = context,
                    views = views,
                    title = context.getString(R.string.widget_missing_title),
                    primary = context.getString(R.string.widget_tap_reconfigure),
                    widthDp = widthDp,
                    heightDp = heightDp
                )
                appWidgetManager.updateAppWidget(appWidgetId, views)
                return@withContext
            }

            val snap = ProgressCalculator.snapshot(event)
            if (isDots) {
                bindDotsEvent(context, views, event, snap, widthDp, heightDp)
            } else {
                bindCardEvent(context, views, event, snap, widthDp, heightDp)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun bindCardMessage(
            context: Context,
            views: RemoteViews,
            title: String,
            primary: String,
            widthDp: Float,
            heightDp: Float
        ) {
            val bgColor = context.getColor(R.color.widget_default_bg)
            val accentColor = context.getColor(R.color.widget_default_accent)
            val textColor = context.getColor(R.color.widget_default_text)
            val metrics = WidgetLayoutMetrics.computeCardMetrics(
                widthDp = widthDp,
                heightDp = heightDp,
                theme = ThemeStyle.MINIMAL,
                style = ProgressStyle.BAR,
                secondaryLineCount = 0
            )
            applyPadding(context, views, metrics.padHDp, metrics.padVDp, metrics.padVDp)
            views.setImageViewBitmap(
                R.id.widget_bg,
                WidgetProgressRenderer.renderCardBackground(
                    context = context,
                    theme = ThemeStyle.MINIMAL,
                    backgroundColor = bgColor,
                    accentColor = accentColor,
                    textColor = textColor,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    padHDp = metrics.padHDp,
                    padVDp = metrics.padVDp
                )
            )
            views.setViewVisibility(R.id.widget_icon, View.GONE)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextColor(R.id.widget_title, withAlpha(textColor, 0.9f))
            views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, metrics.titleSp)

            val primarySp = fitTextSizeSp(
                context = context,
                text = primary,
                targetSp = metrics.primarySp,
                minSp = 15f,
                maxWidthDp = metrics.contentWidthDp,
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            )
            views.setTextViewText(R.id.widget_primary, primary)
            views.setTextColor(R.id.widget_primary, textColor)
            views.setTextViewTextSize(R.id.widget_primary, TypedValue.COMPLEX_UNIT_SP, primarySp)

            views.setViewVisibility(R.id.widget_secondary1, View.GONE)
            views.setViewVisibility(R.id.widget_secondary2, View.GONE)
            views.setViewVisibility(R.id.widget_progress_circle, View.GONE)
            views.setViewVisibility(R.id.widget_progress_bar, View.VISIBLE)
            views.setImageViewBitmap(
                R.id.widget_progress_bar,
                WidgetProgressRenderer.render(
                    context = context,
                    style = ProgressStyle.BAR,
                    fraction = 0f,
                    accentColor = accentColor,
                    theme = ThemeStyle.MINIMAL,
                    rounded = true,
                    widthDp = metrics.contentWidthDp,
                    heightDp = WidgetLayoutMetrics.BAR_HEIGHT_DP
                )
            )
        }

        private fun bindCardEvent(
            context: Context,
            views: RemoteViews,
            event: ProgressEvent,
            snap: ProgressSnapshot,
            widthDp: Float,
            heightDp: Float
        ) {
            val bgColor = event.backgroundColor.toInt()
            val accentColor = event.accentColor.toInt()
            val textColor = event.textColor.toInt()
            val secondaryLines = WidgetLayoutMetrics.secondaryLines(snap)
            val metrics = WidgetLayoutMetrics.computeCardMetrics(
                widthDp = widthDp,
                heightDp = heightDp,
                theme = event.theme,
                style = event.progressStyle,
                secondaryLineCount = secondaryLines.size
            )
            val topPadDp = if (event.theme == ThemeStyle.RETRO) metrics.padVDp + 10f else metrics.padVDp

            applyPadding(context, views, metrics.padHDp, topPadDp, metrics.padVDp)
            views.setImageViewBitmap(
                R.id.widget_bg,
                WidgetProgressRenderer.renderCardBackground(
                    context = context,
                    theme = event.theme,
                    backgroundColor = bgColor,
                    accentColor = accentColor,
                    textColor = textColor,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    padHDp = metrics.padHDp,
                    padVDp = metrics.padVDp
                )
            )

            bindIcon(views, event, accentColor)

            val titleFont = if (event.theme == ThemeStyle.RETRO) "monospace" else "sans-serif"
            views.setTextViewText(R.id.widget_title, styledText(event.title, titleFont))
            views.setTextColor(R.id.widget_title, withAlpha(textColor, 0.9f))
            views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, metrics.titleSp)

            val primaryFont = when (event.theme) {
                ThemeStyle.SWISS -> "serif"
                ThemeStyle.RETRO -> "monospace"
                else -> "sans-serif"
            }
            val primaryTypeface = when (event.theme) {
                ThemeStyle.SWISS -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
                ThemeStyle.RETRO -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val primarySp = fitTextSizeSp(
                context = context,
                text = snap.primaryLabel,
                targetSp = metrics.primarySp,
                minSp = 16f,
                maxWidthDp = metrics.contentWidthDp,
                typeface = primaryTypeface
            )
            views.setTextViewText(R.id.widget_primary, styledText(snap.primaryLabel, primaryFont))
            views.setTextColor(R.id.widget_primary, textColor)
            views.setTextViewTextSize(R.id.widget_primary, TypedValue.COMPLEX_UNIT_SP, primarySp)

            val secondaryColor = withAlpha(textColor, 0.7f)
            val secondaryIds = intArrayOf(R.id.widget_secondary1, R.id.widget_secondary2)
            secondaryIds.forEachIndexed { index, id ->
                val label = secondaryLines.getOrNull(index)
                if (label.isNullOrBlank()) {
                    views.setViewVisibility(id, View.GONE)
                    views.setTextViewText(id, "")
                } else {
                    val fittedSp = fitTextSizeSp(
                        context = context,
                        text = label,
                        targetSp = metrics.secondarySp,
                        minSp = 12f,
                        maxWidthDp = metrics.contentWidthDp,
                        typeface = Typeface.SANS_SERIF
                    )
                    views.setViewVisibility(id, View.VISIBLE)
                    views.setTextViewText(id, label)
                    views.setTextColor(id, secondaryColor)
                    views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, fittedSp)
                }
            }

            if (event.progressStyle == ProgressStyle.CIRCLE) {
                views.setViewVisibility(R.id.widget_progress_bar, View.GONE)
                views.setViewVisibility(R.id.widget_progress_circle, View.VISIBLE)
                views.setImageViewBitmap(
                    R.id.widget_progress_circle,
                    WidgetProgressRenderer.render(
                        context = context,
                        style = ProgressStyle.CIRCLE,
                        fraction = snap.progressFraction,
                        accentColor = accentColor,
                        theme = event.theme,
                        rounded = event.barRounded,
                        widthDp = metrics.circleDp,
                        heightDp = metrics.circleDp
                    )
                )
            } else {
                views.setViewVisibility(R.id.widget_progress_circle, View.GONE)
                views.setViewVisibility(R.id.widget_progress_bar, View.VISIBLE)
                views.setImageViewBitmap(
                    R.id.widget_progress_bar,
                    WidgetProgressRenderer.render(
                        context = context,
                        style = event.progressStyle,
                        fraction = snap.progressFraction,
                        accentColor = accentColor,
                        theme = event.theme,
                        rounded = event.barRounded,
                        widthDp = metrics.contentWidthDp,
                        heightDp = WidgetLayoutMetrics.BAR_HEIGHT_DP
                    )
                )
            }
        }

        private fun bindDotsEvent(
            context: Context,
            views: RemoteViews,
            event: ProgressEvent,
            snap: ProgressSnapshot,
            widthDp: Float,
            heightDp: Float
        ) {
            val bgColor = event.backgroundColor.toInt()
            val accentColor = event.accentColor.toInt()
            val textColor = event.textColor.toInt()
            val retroExtraTop = if (event.theme == ThemeStyle.RETRO) 12f else 0f
            val metrics = WidgetLayoutMetrics.computeDotsMetrics(
                widthDp = widthDp,
                heightDp = (heightDp - retroExtraTop).coerceAtLeast(80f),
                remainingLineCount = snap.remainingLabels.size
            )

            applyPadding(context, views, metrics.padHDp, metrics.padVDp + retroExtraTop, metrics.padVDp)
            views.setImageViewBitmap(
                R.id.widget_bg,
                WidgetProgressRenderer.renderCardBackground(
                    context = context,
                    theme = event.theme,
                    backgroundColor = bgColor,
                    accentColor = accentColor,
                    textColor = textColor,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    padHDp = metrics.padHDp,
                    padVDp = metrics.padVDp
                )
            )

            bindIcon(views, event, accentColor)

            val titleFont = if (event.theme == ThemeStyle.RETRO) "monospace" else "sans-serif"
            views.setTextViewText(R.id.widget_title, styledText(event.title, titleFont))
            views.setTextColor(R.id.widget_title, textColor)
            views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, metrics.titleSp)

            val lineIds = intArrayOf(R.id.widget_line1, R.id.widget_line2, R.id.widget_line3)
            lineIds.forEachIndexed { index, id ->
                val label = snap.remainingLabels.getOrNull(index)
                if (label.isNullOrBlank()) {
                    views.setViewVisibility(id, View.GONE)
                    views.setTextViewText(id, "")
                } else {
                    views.setViewVisibility(id, View.VISIBLE)
                    views.setTextViewText(id, label)
                    views.setTextColor(
                        id,
                        withAlpha(textColor, if (index == 0) 0.72f else 0.55f)
                    )
                    views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, metrics.lineSp)
                }
            }

            val bitmap = WidgetProgressRenderer.render(
                context = context,
                style = ProgressStyle.DOTS,
                fraction = snap.progressFraction,
                accentColor = accentColor,
                theme = event.theme,
                rounded = event.barRounded,
                widthDp = metrics.gridWidthDp,
                heightDp = metrics.gridHeightDp,
                event = event,
                snapshot = snap
            )
            views.setImageViewBitmap(R.id.widget_progress_visual, bitmap)
        }

        private fun bindIcon(views: RemoteViews, event: ProgressEvent, accentColor: Int) {
            if (event.showIcon) {
                views.setViewVisibility(R.id.widget_icon, View.VISIBLE)
                views.setImageViewResource(R.id.widget_icon, iconResForKey(event.iconKey))
                views.setInt(R.id.widget_icon, "setColorFilter", accentColor)
            } else {
                views.setViewVisibility(R.id.widget_icon, View.GONE)
            }
        }

        private fun iconResForKey(key: String): Int = when (key) {
            "calendar" -> R.drawable.ic_calendar
            "gift" -> R.drawable.ic_gift
            "plane" -> R.drawable.ic_plane
            "star" -> R.drawable.ic_star
            "heart" -> R.drawable.ic_heart
            "trophy" -> R.drawable.ic_trophy
            "work" -> R.drawable.ic_work
            "fitness" -> R.drawable.ic_fitness
            "rocket" -> R.drawable.ic_rocket
            else -> R.drawable.ic_flag
        }

        private fun applyPadding(
            context: Context,
            views: RemoteViews,
            padHDp: Float,
            padTopDp: Float,
            padBottomDp: Float
        ) {
            val density = context.resources.displayMetrics.density
            val hPx = (padHDp * density).roundToInt()
            val topPx = (padTopDp * density).roundToInt()
            val bottomPx = (padBottomDp * density).roundToInt()
            views.setViewPadding(R.id.widget_content, hPx, topPx, hPx, bottomPx)
        }

        private fun styledText(text: String, family: String): CharSequence {
            if (family == "sans-serif") return text
            return SpannableString(text).apply {
                setSpan(TypefaceSpan(family), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        private fun fitTextSizeSp(
            context: Context,
            text: String,
            targetSp: Float,
            minSp: Float,
            maxWidthDp: Float,
            typeface: Typeface
        ): Float {
            if (text.isBlank()) return targetSp
            val metrics = context.resources.displayMetrics
            val availablePx = maxWidthDp * metrics.density * 0.96f
            if (availablePx <= 0f) return targetSp
            val paint = TextPaint().apply {
                this.typeface = typeface
                textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, targetSp, metrics)
            }
            val measured = paint.measureText(text)
            if (measured <= availablePx || measured <= 0f) return targetSp
            return (targetSp * (availablePx / measured)).coerceIn(minSp, targetSp)
        }

        private fun withAlpha(color: Int, alpha: Float): Int {
            val a = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
            return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
        }

        private fun widgetSizeDp(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ): Pair<Float, Float> {
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            return WidgetLayoutMetrics.resolveWidgetSizeDp(
                minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
                maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0),
                minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0),
                maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
                isLandscape = isLandscape
            )
        }
    }
}

object WidgetUpdater {
    fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        val scope = (appContext as? FossdownApp)?.appScope ?: CoroutineScope(Dispatchers.Default)
        scope.launch {
            refreshAllSuspend(appContext)
        }
    }

    suspend fun refreshAllSuspend(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext) ?: return
        val ids = manager.getAppWidgetIds(
            ComponentName(appContext, CountdownWidgetProvider::class.java)
        )
        ids.forEach { id ->
            CountdownWidgetProvider.updateAppWidgetSuspend(appContext, manager, id)
        }
    }
}

object WidgetPrefs {
    private const val PREFS = "fossdown_widgets"
    private fun key(id: Int) = "event_$id"

    fun saveEventId(context: Context, appWidgetId: Int, eventId: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(key(appWidgetId), eventId)
            .apply()
    }

    fun getEventId(context: Context, appWidgetId: Int): Long {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(key(appWidgetId), -1L)
    }

    fun delete(context: Context, appWidgetId: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(key(appWidgetId))
            .apply()
    }
}
