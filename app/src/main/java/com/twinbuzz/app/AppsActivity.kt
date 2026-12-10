package com.twinbuzz.app

import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.materialswitch.MaterialSwitch

/** Every app installed on this phone, with a switch: forward its notifications or not. */
class AppsActivity : AppCompatActivity() {

    private class App(val pkg: String, val label: String, val icon: Drawable?)

    private var all: List<App> = emptyList()
    private var shown: List<App> = emptyList()
    private val muted = HashSet<String>()
    private lateinit var adapter: BaseAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_apps)
        muted += Prefs.mutedApps

        val list = findViewById<ListView>(R.id.list)
        adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(position: Int): Any = shown[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: layoutInflater.inflate(R.layout.row_app, parent, false)
                val app = shown[position]
                v.findViewById<ImageView>(R.id.icon).setImageDrawable(app.icon)
                v.findViewById<TextView>(R.id.label).text = app.label
                v.findViewById<MaterialSwitch>(R.id.sw).isChecked = app.pkg !in muted
                return v
            }
        }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            val pkg = shown[position].pkg
            if (!muted.remove(pkg)) muted += pkg
            Prefs.mutedApps = muted
            adapter.notifyDataSetChanged()
        }

        findViewById<EditText>(R.id.search).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = filter(s?.toString().orEmpty())
        })

        // Installed apps with a launcher entry, plus anything that already posted a notification
        // (system apps like Phone or Messages services). Loaded off the main thread: icons take a moment.
        Thread {
            val pm = packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            val pkgs = pm.queryIntentActivities(launcher, 0).map { it.activityInfo.packageName }.toMutableSet()
            pkgs += Prefs.seenApps
            pkgs -= packageName
            val apps = pkgs.mapNotNull { pkg ->
                try {
                    val info = pm.getApplicationInfo(pkg, 0)
                    App(pkg, pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info))
                } catch (e: Exception) {
                    null
                }
            }.sortedBy { it.label.lowercase() }
            runOnUiThread {
                all = apps
                findViewById<View>(R.id.loading).visibility = View.GONE
                filter(findViewById<EditText>(R.id.search).text.toString())
            }
        }.start()
    }

    private fun filter(q: String) {
        val query = q.trim().lowercase()
        shown = if (query.isEmpty()) all else all.filter { it.label.lowercase().contains(query) }
        adapter.notifyDataSetChanged()
    }
}
