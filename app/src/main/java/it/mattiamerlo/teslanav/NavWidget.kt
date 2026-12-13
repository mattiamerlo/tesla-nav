package it.mattiamerlo.teslanav

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import kotlin.concurrent.thread

class NavWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(context, manager, it) }
    }

    override fun onEnabled(context: Context) {
        Sync.schedule(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Sync.ACTION_SYNC) {
            super.onReceive(context, intent)
            return
        }
        val app = context.applicationContext
        val pending = goAsync()
        thread {
            try {
                Sync.sync(app)
            } catch (_: Exception) {
            } finally {
                updateAll(app)
                pending.finish()
            }
        }
    }

    companion object {
        const val MAPS_PKG = "com.google.android.apps.maps"

        fun mapsIntent(): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps"))
                .setPackage(MAPS_PKG)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun updateAll(c: Context) {
            val mgr = AppWidgetManager.getInstance(c)
            val ids = mgr.getAppWidgetIds(ComponentName(c, NavWidget::class.java))
            ids.forEach { update(c, mgr, it) }
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.grid)
        }

        private fun pi(c: Context, req: Int, intent: Intent): PendingIntent =
            PendingIntent.getActivity(
                c, req, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        fun update(c: Context, mgr: AppWidgetManager, id: Int) {
            val rv = RemoteViews(c.packageName, R.layout.widget_nav)
            val favs = Store.favorites(c)

            // Griglia scorrevole dei preferiti
            val svc = Intent(c, NavWidgetService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            svc.data = Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            rv.setRemoteAdapter(R.id.grid, svc)
            rv.setEmptyView(R.id.grid, R.id.empty)
            rv.setPendingIntentTemplate(
                R.id.grid,
                PendingIntent.getActivity(
                    c, 10,
                    Intent(c, TripActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
            )
            rv.setOnClickPendingIntent(R.id.empty, pi(c, 99, Intent(c, MainActivity::class.java)))

            // Con preferiti dispari "Nuova destinazione" è una casella della griglia
            rv.setViewVisibility(R.id.btn_new, if (favs.size % 2 == 1) View.GONE else View.VISIBLE)

            val summary = Store.summary(c)
            rv.setTextViewText(R.id.summary, summary.ifBlank { "Dove andiamo?" })
            rv.setOnClickPendingIntent(R.id.header, pi(c, 1, TripActivity.statusIntent(c)))
            rv.setOnClickPendingIntent(R.id.settings, pi(c, 2, Intent(c, MainActivity::class.java)))
            rv.setOnClickPendingIntent(R.id.btn_new, pi(c, 3, mapsIntent()))

            mgr.updateAppWidget(id, rv)
        }
    }
}
