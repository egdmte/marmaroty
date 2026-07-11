package com.avtgelt.marmaroty.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.service.JourneyService
import com.avtgelt.marmaroty.ui.main.MainActivity

class JourneyWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        if (intent.action == JourneyService.ACTION_JOURNEY_UPDATE) {
            val currentStation = intent.getStringExtra(JourneyService.EXTRA_CURRENT_STATION) ?: "-"
            val nextStation = intent.getStringExtra(JourneyService.EXTRA_NEXT_STATION) ?: "-"
            val distance = intent.getFloatExtra(JourneyService.EXTRA_REMAINING_DISTANCE, 0f)

            updateAllWidgets(context, currentStation, nextStation, distance)
        }
    }

    private fun updateAllWidgets(context: Context, current: String, next: String, distance: Float) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val thisWidget = ComponentName(context, JourneyWidget::class.java)
        val allWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget)

        // Widgets are a Marmarotay+ (Pro) perk per the pricing page — free
        // users see an upsell instead of live journey data.
        val isPro = BillingRepository(context).getLocalPlan() != "free"

        for (widgetId in allWidgetIds) {
            val views = getRemoteViews(context)
            if (isPro) {
                views.setTextViewText(R.id.widget_tv_current, current)
                views.setTextViewText(
                    R.id.widget_tv_next,
                    context.getString(R.string.widget_next_format, next, distance.toInt())
                )
            } else {
                views.setTextViewText(R.id.widget_tv_current, context.getString(R.string.widget_pro_locked_title))
                views.setTextViewText(R.id.widget_tv_next, context.getString(R.string.widget_pro_locked_desc))
            }

            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    companion object {
        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val isPro = BillingRepository(context).getLocalPlan() != "free"
            val views = getRemoteViews(context)

            if (!isPro) {
                views.setTextViewText(R.id.widget_tv_current, context.getString(R.string.widget_pro_locked_title))
                views.setTextViewText(R.id.widget_tv_next, context.getString(R.string.widget_pro_locked_desc))
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun getRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.journey_widget)
            val intent = Intent(context, MainActivity::class.java)
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            return views
        }
    }
}
