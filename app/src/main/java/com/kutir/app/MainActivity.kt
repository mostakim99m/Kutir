package com.kutir.app

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class VH(v: View) : RecyclerView.ViewHolder(v) {
    val icon: ImageView = v.findViewById(R.id.icon)
    val name: TextView = v.findViewById(R.id.name)
    val url: TextView = v.findViewById(R.id.url)
    val flags: TextView = v.findViewById(R.id.flags)
    val more: ImageButton = v.findViewById(R.id.more)
}

class MainActivity : AppCompatActivity() {
    private var apps = mutableListOf<LiteApp>()
    private lateinit var adapter: AppAdapter
    private lateinit var empty: View
    private val tried = mutableSetOf<Int>()
    private lateinit var guard: LockGuard

    inner class AppAdapter : RecyclerView.Adapter<VH>() {
        override fun onCreateViewHolder(p: ViewGroup, t: Int) =
            VH(LayoutInflater.from(p.context).inflate(R.layout.item_app, p, false))

        override fun getItemCount() = apps.size

        override fun onBindViewHolder(h: VH, i: Int) {
            val a = apps[i]
            h.name.text = a.name
            h.url.text = a.url.removePrefix("https://").removePrefix("http://")
            val f = listOfNotNull(
                if (a.dark) "Dark" else null,
                if (a.adblock) "Ad block" else null,
                if (a.desktop) "Desktop" else null,
                if (a.css.isNotBlank()) "Custom CSS" else null
            ).joinToString("  \u2022  ")
            h.flags.text = f
            h.flags.visibility = if (f.isEmpty()) View.GONE else View.VISIBLE
            h.icon.setImageBitmap(Icons.avatar(this@MainActivity, a, 144))
            h.itemView.setOnClickListener { open(a) }
            h.itemView.setOnLongClickListener { showMenu(h.more, a); true }
            h.more.setOnClickListener { showMenu(h.more, a) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        empty = findViewById(R.id.empty)
        guard = LockGuard(this, "Unlock Kutir")
        guard.content = findViewById(android.R.id.content)
        val rv = findViewById<RecyclerView>(R.id.list)
        rv.layoutManager = LinearLayoutManager(this)
        adapter = AppAdapter()
        rv.adapter = adapter
        findViewById<View>(R.id.fab).setOnClickListener { showEdit(null) }
        findViewById<View>(R.id.btn_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    override fun onStart() {
        super.onStart()
        guard.enabled = Store.settings(this).lockMain && Lock.available(this)
        if (guard.enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        guard.onStart()
    }

    override fun onStop() { super.onStop(); guard.onStop() }

    override fun onResume() { super.onResume(); reload() }

    private fun reload() {
        apps = Store.load(this)
        adapter.notifyDataSetChanged()
        empty.visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
        for (a in apps) {
            if (!Icons.has(this, a.slot) && tried.add(a.slot)) {
                Icons.fetch(this, a) { adapter.notifyDataSetChanged() }
            }
        }
    }

    private fun save() { Store.save(this, apps); reload() }

    private fun replace(old: LiteApp, new: LiteApp) {
        val i = apps.indexOfFirst { it.slot == old.slot }
        if (i >= 0) { apps[i] = new; save() }
    }

    private fun applied() =
        Toast.makeText(this, "Applies next time you open the app", Toast.LENGTH_SHORT).show()

    private fun showMenu(anchor: View, a: LiteApp) {
        val pm = PopupMenu(this, anchor)
        val m = pm.menu
        m.add(0, 1, 0, "Add to home screen")
        m.add(0, 2, 1, "Edit")
        m.add(0, 3, 2, "App settings")
        m.add(0, 4, 3, "Clear cookies and data")
        m.add(0, 5, 4, "Delete")
        pm.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> pin(a)
                2 -> showEdit(a)
                3 -> showAppSettings(a)
                4 -> MaterialAlertDialogBuilder(this)
                    .setTitle("Clear cookies and data?")
                    .setMessage("You will be signed out of ${a.name}.")
                    .setPositiveButton("Clear") { _, _ ->
                        Store.markClear(this, a.slot)
                        Toast.makeText(this, "Cleared next time you open it", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Cancel", null).show()
                5 -> confirmDelete(a)
            }
            true
        }
        pm.show()
    }

    private fun showAppSettings(a: LiteApp) {
        val labels = arrayOf(
            "Dark mode", "Block ads", "Desktop site", "Block images (save data)",
            "Keep screen on", "Fullscreen (hide status bar)", "Pull to refresh",
            "Lock with fingerprint or screen lock",
            "Open as Chrome (for sites that block in-app browsers)"
        )
        val on = booleanArrayOf(a.dark, a.adblock, a.desktop, a.blockImages, a.keepOn, a.fullscreen, a.pullRefresh, a.lock, a.chromeUA)
        MaterialAlertDialogBuilder(this)
            .setTitle(a.name)
            .setMultiChoiceItems(labels, on) { _, i, c -> on[i] = c }
            .setPositiveButton("Save") { _, _ ->
                if (on[7] && !Lock.available(this)) {
                    on[7] = false
                    Toast.makeText(this, "Set up a fingerprint or screen lock in phone settings first",
                        Toast.LENGTH_LONG).show()
                }
                replace(a, a.copy(dark = on[0], adblock = on[1], desktop = on[2], blockImages = on[3],
                    keepOn = on[4], fullscreen = on[5], pullRefresh = on[6], lock = on[7], chromeUA = on[8]))
                applied()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun confirmDelete(a: LiteApp) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete ${a.name}?")
            .setMessage("Its login session and data will be removed.")
            .setPositiveButton("Delete") { _, _ ->
                Store.markClear(this, a.slot)
                Icons.delete(this, a.slot)
                tried.remove(a.slot)
                apps.removeAll { it.slot == a.slot }
                save()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun showEdit(existing: LiteApp?) {
        val slot = existing?.slot ?: Store.freeSlot(apps)
        if (slot == null) {
            Toast.makeText(this, "Limit reached (${Store.MAX} apps). Delete one first.", Toast.LENGTH_LONG).show()
            return
        }
        val v = layoutInflater.inflate(R.layout.dialog_edit, null)
        val etName = v.findViewById<EditText>(R.id.et_name)
        val etUrl = v.findViewById<EditText>(R.id.et_url)
        val etCss = v.findViewById<EditText>(R.id.et_css)
        existing?.let { etName.setText(it.name); etUrl.setText(it.url); etCss.setText(it.css) }

        MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) "New app" else "Edit app")
            .setView(v)
            .setPositiveButton("Save") { _, _ ->
                var u = etUrl.text.toString().trim()
                if (u.isEmpty()) return@setPositiveButton
                if (!u.startsWith("http")) u = "https://$u"
                val n = etName.text.toString().trim().ifEmpty { android.net.Uri.parse(u).host ?: u }
                val css = etCss.text.toString()
                if (existing == null) {
                    Store.markClear(this, slot)
                    Icons.delete(this, slot)
                    tried.remove(slot)
                    apps.add(LiteApp(n, u, slot, css = css))
                    save()
                } else {
                    if (existing.url != u) { Icons.delete(this, slot); tried.remove(slot) }
                    replace(existing, existing.copy(name = n, url = u, css = css))
                    applied()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun intentFor(a: LiteApp) =
        Intent(this, WEB_CLASSES[a.slot]).setAction(Intent.ACTION_VIEW)

    private fun open(a: LiteApp) = startActivity(intentFor(a))

    private fun pin(a: LiteApp) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            Toast.makeText(this, "Your launcher does not support pinned shortcuts", Toast.LENGTH_SHORT).show()
            return
        }
        val s = ShortcutInfoCompat.Builder(this, "kutir_slot_${a.slot}")
            .setShortLabel(a.name)
            .setIcon(IconCompat.createWithBitmap(Icons.avatar(this, a, 192, true)))
            .setIntent(intentFor(a)).build()
        ShortcutManagerCompat.requestPinShortcut(this, s, null)
    }
}
