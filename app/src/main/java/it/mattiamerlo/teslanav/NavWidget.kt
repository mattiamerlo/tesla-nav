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

        private val SLOTS = intArrayOf(R.id.fav0, R.id.fav1, R.id.fav2, R.id.fav3, R.id.fav4, R.id.fav5)
        private val ICONS = intArrayOf(R.id.fav0_icon, R.id.fav1_icon, R.id.fav2_icon, R.id.fav3_icon, R.id.fav4_icon, R.id.fav5_icon)
        private val NAMES = intArrayOf(R.id.fav0_name, R.id.fav1_name, R.id.fav2_name, R.id.fav3_name, R.id.fav4_name, R.id.fav5_name)
        private val ROWS = intArrayOf(R.id.row0, R.id.row1, R.id.row2)

        fun mapsIntent(): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps"))
                .setPackage(MAPS_PKG)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun updateAll(c: Context) {
            val mgr = AppWidgetManager.getInstance(c)
            val ids = mgr.getAppWidgetIds(ComponentName(c, NavWidget::class.java))
            ids.forEach { update(c, mgr, it) }
        }

        private fun pi(c: Context, req: Int, intent: Intent): PendingIntent =
            PendingIntent.getActivity(
                c, req, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        fun update(c: Context, mgr: AppWidgetManager, id: Int) {
            val rv = RemoteViews(c.packageName, R.layout.widget_nav)
            val favs = Store.favorites(c)

            SLOTS.forEachIndexed { i, vid ->
                if (i < favs.size) {
                    val look = Icons.look(favs[i].name)
                    rv.setViewVisibility(vid, View.VISIBLE)
                    rv.setInt(vid, "setBackgroundResource", look.tile)
                    rv.setTextViewText(ICONS[i], look.icon)
                    rv.setTextViewText(NAMES[i], look.label)
                    rv.setOnClickPendingIntent(vid, pi(c, 100 + i, TripActivity.sendIntent(c, favs[i])))
                } else {
                    rv.setViewVisibility(vid, View.GONE)
                }
            }
            ROWS.forEachIndexed { r, rowId ->
                val visible = favs.size > r * 2 || (r == 0 && favs.isEmpty())
                rv.setViewVisibility(rowId, if (visible) View.VISIBLE else View.GONE)
            }
            if (favs.isEmpty()) {
                rv.setViewVisibility(R.id.fav0, View.VISIBLE)
                rv.setTextViewText(R.id.fav0_icon, "⭐")
                rv.setTextViewText(R.id.fav0_name, "Aggiungi preferiti")
                rv.setOnClickPendingIntent(R.id.fav0, pi(c, 99, Intent(c, MainActivity::class.java)))
            }

            val summary = Store.summary(c)
            rv.setTextViewText(R.id.summary, summary.ifBlank { "Dove andiamo?" })
            rv.setOnClickPendingIntent(R.id.header, pi(c, 1, TripActivity.statusIntent(c)))
            rv.setOnClickPendingIntent(R.id.settings, pi(c, 2, Intent(c, MainActivity::class.java)))
            rv.setOnClickPendingIntent(R.id.btn_new, pi(c, 3, mapsIntent()))

            mgr.updateAppWidget(id, rv)
        }
    }
}
