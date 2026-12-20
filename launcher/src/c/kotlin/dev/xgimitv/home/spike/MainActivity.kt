package dev.xgimitv.home.spike

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Arm c: plain Views and RecyclerView, the Views fallback for Home only. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val entries = AppEntries.load(this)
        val onLaunch: (AppEntry) -> Unit = { AppEntries.launch(this, it) }

        val row = findViewById<RecyclerView>(R.id.row)
        row.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        row.adapter = TileAdapter(entries, onLaunch)
        row.setItemViewCacheSize(8)

        val dock = findViewById<LinearLayout>(R.id.dock)
        val inflater = LayoutInflater.from(this)
        entries.take(AppEntries.DOCK_SIZE).forEach { entry ->
            val tile = inflater.inflate(R.layout.tile, dock, false)
            bind(tile, entry, onLaunch)
            (tile.layoutParams as LinearLayout.LayoutParams).marginEnd = (16 * resources.displayMetrics.density).toInt()
            dock.addView(tile)
        }

        // Focus the first tile once it is laid out, then report fully drawn after that frame (same moment as arm a/b).
        row.post {
            row.getChildAt(0)?.requestFocus()
            row.viewTreeObserver.addOnDrawListener(object : android.view.ViewTreeObserver.OnDrawListener {
                private var done = false
                override fun onDraw() {
                    if (done) return
                    done = true
                    row.post {
                        reportFullyDrawn()
                        row.viewTreeObserver.removeOnDrawListener(this)
                    }
                }
            })
            row.invalidate()
        }
    }
}

private fun bind(tile: View, entry: AppEntry, onLaunch: (AppEntry) -> Unit) {
    // Same focus treatment as the Compose Card default (ring + 1.1x scale), so the arms animate comparable work.
    tile.setOnFocusChangeListener { v, hasFocus ->
        val scale = if (hasFocus) 1.1f else 1f
        v.animate().scaleX(scale).scaleY(scale).setDuration(150).start()
    }
    tile.findViewById<ImageView>(R.id.icon).setImageDrawable(entry.icon)
    tile.findViewById<TextView>(R.id.label).text = entry.label
    tile.setOnClickListener { onLaunch(entry) }
}

private class TileAdapter(private val entries: List<AppEntry>, private val onLaunch: (AppEntry) -> Unit) :
    RecyclerView.Adapter<TileAdapter.Holder>() {

    class Holder(view: View) : RecyclerView.ViewHolder(view)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.tile, parent, false)
        (view.layoutParams as ViewGroup.MarginLayoutParams).marginEnd = (16 * parent.resources.displayMetrics.density).toInt()
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = bind(holder.itemView, entries[position], onLaunch)

    override fun getItemCount() = entries.size
}
