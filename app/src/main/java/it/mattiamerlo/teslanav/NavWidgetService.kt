package it.mattiamerlo.teslanav

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService

/** Fornisce le caselle della griglia scorrevole del widget. */
class NavWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext)

    private class Factory(private val c: Context) : RemoteViewsFactory {
        private var favs: List<Favorite> = emptyList()

        /** Con un numero dispari di preferiti, l'ultima casella è "Nuova destinazione". */
        private val hasNewTile get() = favs.size % 2 == 1

        override fun onCreate() {}
        override fun onDestroy() {}

        override fun onDataSetChanged() {
            favs = Store.favorites(c)
        }

        override fun getCount(): Int = favs.size + if (hasNewTile) 1 else 0

        override fun getViewAt(position: Int): RemoteViews {
            val rv = RemoteViews(c.packageName, R.layout.widget_tile)
            if (position < favs.size) {
                val f = favs[position]
                val look = Icons.look(f.name)
                rv.setInt(R.id.tile, "setBackgroundResource", look.tile)
                rv.setTextViewText(R.id.tile_icon, look.icon)
                rv.setTextViewText(R.id.tile_name, look.label)
                rv.setTextColor(R.id.tile_name, 0xFFFFFFFF.toInt())
                rv.setOnClickFillInIntent(R.id.tile, TripActivity.fillSend(f))
            } else {
                rv.setInt(R.id.tile, "setBackgroundResource", R.drawable.widget_btn_alt)
                rv.setTextViewText(R.id.tile_icon, "＋")
                rv.setTextViewText(R.id.tile_name, "Nuova")
                rv.setTextColor(R.id.tile_name, 0xFF4FC3F7.toInt())
                rv.setOnClickFillInIntent(R.id.tile, TripActivity.fillMaps())
            }
            return rv
        }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long = position.toLong()
        override fun hasStableIds(): Boolean = false
    }
}
