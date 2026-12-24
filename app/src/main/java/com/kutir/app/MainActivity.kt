package com.kutir.app

import android.content.Intent
import android.net.Uri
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
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.R as M
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class VH(v: View) : RecyclerView.ViewHolder(v) {
    val icon: ImageView = v.findViewById(R.id.icon)
    val name: TextView = v.findViewById(R.id.name)
    val url: TextView? = v.findViewById(R.id.url)
    val flags: TextView? = v.findViewById(R.id.flags)
    val more: ImageButton? = v.findViewById(R.id.more)
}

class MainActivity : AppCompatActivity() {
    private var apps = mutableListOf<LiteApp>()
    private var shown = mutableListOf<LiteApp>()
    private var folder: String? = null   // null = all apps
    private var iconFor: LiteApp? = null
    private var query = ""
    private var grid = true
    private lateinit var adapter: AppAdapter
    private lateinit var rv: RecyclerView
    private lateinit var empty: TextView
    private val tried = mutableSetOf<Int>()
    private lateinit var guard: LockGuard

    inner class AppAdapter : RecyclerView.Adapter<VH>() {
        override fun getItemViewType(position: Int) = if (grid) 1 else 0

        override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context)
            .inflate(if (t == 1) R.layout.item_app_grid else R.layout.item_app, p, false))

        override fun getItemCount() = shown.size

        override fun onBindViewHolder(h: VH, i: Int) {
            val a = shown[i]
            h.name.text = a.name
            h.url?.text = a.url.removePrefix("https://").removePrefix("http://").removeSuffix("/")
            val f = listOfNotNull(
                if (a.lock) "Locked" else null,
                when (a.darkMode) { 1 -> "Dark"; 2 -> "Light"; else -> null },
                if (a.adblock) "Ad block" else null,
                if (a.desktop) "Desktop" else null,
                if (a.css.isNotBlank()) "Custom CSS" else null
            ).joinToString("  \u2022  ")
            h.flags?.text = f
            h.flags?.visibility = if (f.isEmpty()) View.GONE else View.VISIBLE
            h.icon.setImageBitmap(Icons.avatar(this@MainActivity, a, 144))
            h.itemView.setOnClickListener { open(a) }
            h.more?.setOnClickListener { showMenu(it, a) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        empty = findViewById(R.id.empty)
        guard = LockGuard(this, "Unlock Kutir")
        guard.content = findViewById(android.R.id.content)
        rv = findViewById(R.id.list)
        adapter = AppAdapter()
        rv.adapter = adapter
        grid = Store.settings(this).grid
        applyLayout()

        findViewById<View>(R.id.fab).setOnClickListener { showEdit(null) }
        findViewById<View>(R.id.btn_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<ImageButton>(R.id.btn_view).setOnClickListener {
            grid = !grid
            Store.saveSettings(this, Store.settings(this).copy(grid = grid))
            applyLayout()
        }
        val box = findViewById<View>(R.id.search_box)
        val et = findViewById<EditText>(R.id.et_search)
        findViewById<View>(R.id.btn_search).setOnClickListener {
            if (box.visibility == View.VISIBLE) {
                box.visibility = View.GONE; et.setText("")
            } else {
                box.visibility = View.VISIBLE; et.requestFocus()
            }
        }
        et.doAfterTextChanged { query = it?.toString()?.trim() ?: ""; filter() }
        dragHelper().attachToRecyclerView(rv)
        handleIntent(intent)
        firstRunAbout()
    }

    /** Shown once, the first time the app opens: what it is, its version and who made it. */
    private fun firstRunAbout() {
        val prefs = getSharedPreferences("about", MODE_PRIVATE)
        if (prefs.getBoolean("shown", false)) return
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp + 0.5f).toInt()
        fun attr(a: Int): Int {
            val tv = android.util.TypedValue(); theme.resolveAttribute(a, tv, true); return tv.data
        }
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(px(24), px(28), px(24), px(4))
        }
        fun line(t: String, style: Int, color: Int, top: Int) = box.addView(TextView(this).apply {
            text = t; setTextAppearance(style); setTextColor(attr(color)); gravity = android.view.Gravity.CENTER
        }, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(top) })
        box.addView(ImageView(this).apply { setImageDrawable(packageManager.getApplicationIcon(packageName)) },
            android.widget.LinearLayout.LayoutParams(px(72), px(72)))
        line("Kutir", M.style.TextAppearance_Material3_HeadlineSmall, M.attr.colorOnSurface, 14)
        line("Version " + packageManager.getPackageInfo(packageName, 0).versionName,
            M.style.TextAppearance_Material3_BodyMedium, M.attr.colorOnSurfaceVariant, 2)
        line("Turn any website into its own app, with a separate login, ad blocking and dark mode.",
            M.style.TextAppearance_Material3_BodyLarge, M.attr.colorOnSurface, 16)
        line("Developed by Mostakim Alam",
            M.style.TextAppearance_Material3_BodySmall, M.attr.colorOnSurfaceVariant, 16)
        MaterialAlertDialogBuilder(this)
            .setView(box)
            .setPositiveButton("Get started", null)
            .setOnDismissListener { prefs.edit().putBoolean("shown", true).apply() }
            .show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** A link shared to Kutir: open it in its app, or add it as a new one. */
    private fun handleIntent(i: Intent?) {
        val url = i?.getStringExtra(EXTRA_ADD_URL) ?: return
        i.removeExtra(EXTRA_ADD_URL)
        val name = i.getStringExtra(EXTRA_ADD_NAME)
        val existing = Links.appFor(this, Uri.parse(url))
        if (existing != null) {
            MaterialAlertDialogBuilder(this)
                .setTitle(existing.name)
                .setMessage("This link belongs to ${existing.name}.")
                .setPositiveButton("Open in ${existing.name}") { _, _ ->
                    startActivity(Links.appIntent(this, existing.slot, url))
                }
                .setNeutralButton("Add as new app") { _, _ -> showEdit(null, url, name) }
                .setNegativeButton("Cancel", null).show()
        } else {
            showEdit(null, url, name)
        }
    }

    private fun applyLayout() {
        rv.layoutManager = if (grid) GridLayoutManager(this, 4) else LinearLayoutManager(this)
        findViewById<ImageButton>(R.id.btn_view).setImageResource(if (grid) R.drawable.ic_list else R.drawable.ic_grid)
        adapter.notifyDataSetChanged()
    }

    override fun onStart() {
        super.onStart()
        guard.enabled = Store.settings(this).lockMain && Lock.available(this)
        if (guard.enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        guard.onStart()
    }

    override fun onStop() { super.onStop(); guard.onStop() }

    override fun onResume() { super.onResume(); reload(); AdBlock.refreshIfStale(this) }

    private fun filter() {
        val folders = apps.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted()
        if (folder != null && folder !in folders) folder = null
        shown = apps.filter {
            (folder == null || it.folder == folder) &&
                (query.isEmpty() || it.name.contains(query, true) || it.url.contains(query, true))
        }.toMutableList()
        adapter.notifyDataSetChanged()
        empty.visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
        showFolders(folders)
    }

    /** Folder chips: All + every folder in use. Hidden while there are no folders. */
    private fun showFolders(folders: List<String>) {
        findViewById<View>(R.id.folders_scroll).visibility = if (folders.isEmpty()) View.GONE else View.VISIBLE
        val g = findViewById<com.google.android.material.chip.ChipGroup>(R.id.folders)
        g.setOnCheckedStateChangeListener(null)
        g.removeAllViews()
        for (f in listOf<String?>(null) + folders) {
            val chip = com.google.android.material.chip.Chip(this).apply {
                setChipDrawable(com.google.android.material.chip.ChipDrawable.createFromAttributes(
                    context, null, 0, M.style.Widget_Material3_Chip_Filter))
                text = f ?: "All"
                id = View.generateViewId()
                tag = f
                isCheckable = true
                isChecked = f == folder
            }
            g.addView(chip)
        }
        g.setOnCheckedStateChangeListener { grp, ids ->
            folder = ids.firstOrNull()?.let { grp.findViewById<View>(it)?.tag as String? }
            filter()
        }
    }

    /** Long press: drag to move the app; let go without moving to open its menu. */
    private fun dragHelper() = androidx.recyclerview.widget.ItemTouchHelper(object :
        androidx.recyclerview.widget.ItemTouchHelper.Callback() {
        private var moved = false
        private var held: RecyclerView.ViewHolder? = null

        override fun getMovementFlags(r: RecyclerView, vh: RecyclerView.ViewHolder): Int {
            val all = androidx.recyclerview.widget.ItemTouchHelper.UP or androidx.recyclerview.widget.ItemTouchHelper.DOWN or
                androidx.recyclerview.widget.ItemTouchHelper.LEFT or androidx.recyclerview.widget.ItemTouchHelper.RIGHT
            return makeMovementFlags(all, 0)
        }

        override fun onMove(r: RecyclerView, a: RecyclerView.ViewHolder, b: RecyclerView.ViewHolder): Boolean {
            val from = a.bindingAdapterPosition; val to = b.bindingAdapterPosition
            if (from < 0 || to < 0) return false
            shown.add(to, shown.removeAt(from))
            adapter.notifyItemMoved(from, to)
            moved = true
            return true
        }

        override fun onSwiped(vh: RecyclerView.ViewHolder, d: Int) {}

        override fun onSelectedChanged(vh: RecyclerView.ViewHolder?, state: Int) {
            super.onSelectedChanged(vh, state)
            if (state == androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_DRAG && vh != null) {
                held = vh; moved = false
                vh.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                vh.itemView.animate().scaleX(1.06f).scaleY(1.06f).setDuration(120).start()
            }
        }

        override fun clearView(r: RecyclerView, vh: RecyclerView.ViewHolder) {
            super.clearView(r, vh)
            vh.itemView.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            if (moved) {
                saveOrder()
            } else {
                val p = vh.bindingAdapterPosition
                if (p >= 0 && p < shown.size) showMenu((vh as VH).more ?: vh.icon, shown[p])
            }
            held = null; moved = false
        }
    })

    /** The shown apps (maybe filtered) take their new order inside the full list. */
    private fun saveOrder() {
        val slots = shown.map { it.slot }.toSet()
        val positions = apps.indices.filter { apps[it].slot in slots }
        val reordered = apps.toMutableList()
        positions.forEachIndexed { i, pos -> reordered[pos] = shown[i] }
        apps = reordered
        Store.save(this, apps)
    }

    private fun reload() {
        apps = Store.load(this)
        filter()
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

    private fun showMenu(anchor: View, a: LiteApp) {
        val pm = PopupMenu(this, anchor)
        val m = pm.menu
        m.add(0, 1, 0, "Add to home screen")
        m.add(0, 2, 1, "Edit name or link")
        m.add(0, 3, 2, "App settings")
        m.add(0, 6, 3, if (a.folder.isBlank()) "Move to folder" else "Folder: ${a.folder}")
        m.add(0, 7, 4, "Change icon")
        m.add(0, 5, 5, "Delete")
        pm.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> pin(a)
                2 -> Lock.require(this, "Unlock ${a.name}", a.lock) { showEdit(a) }
                3 -> startActivity(Intent(this, AppSettingsActivity::class.java)
                    .putExtra(AppSettingsActivity.EXTRA_SLOT, a.slot))
                5 -> Lock.require(this, "Unlock ${a.name}", a.lock) { confirmDelete(a) }
                6 -> folderDialog(a)
                7 -> iconDialog(a)
            }
            true
        }
        pm.show()
    }

    private val pickIcon = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        val a = iconFor ?: return@registerForActivityResult
        iconFor = null
        if (uri == null) return@registerForActivityResult
        val bmp = try {
            contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
        } catch (_: Exception) { null }
        if (bmp == null || !Icons.setCustom(this, a.slot, bmp)) {
            Toast.makeText(this, "Couldn't use this picture", Toast.LENGTH_SHORT).show(); return@registerForActivityResult
        }
        adapter.notifyDataSetChanged(); updateShortcut(a)
    }

    private fun iconDialog(a: LiteApp) {
        val items = arrayOf("Choose a picture", "Use the site's icon")
        MaterialAlertDialogBuilder(this).setTitle("Icon of ${a.name}")
            .setItems(items) { _, i ->
                if (i == 0) { iconFor = a; pickIcon.launch("image/*") }
                else {
                    Icons.delete(this, a.slot); tried.remove(a.slot)
                    Icons.fetch(this, a) { adapter.notifyDataSetChanged(); updateShortcut(a) }
                    adapter.notifyDataSetChanged()
                }
            }.show()
    }

    private fun folderDialog(a: LiteApp) {
        val folders = apps.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted()
        val items = (folders + listOf("New folder…") + if (a.folder.isNotBlank()) listOf("Remove from folder") else emptyList()).toTypedArray()
        MaterialAlertDialogBuilder(this).setTitle("Move ${a.name} to")
            .setItems(items) { _, i ->
                when {
                    i < folders.size -> replace(a, a.copy(folder = folders[i]))
                    i == folders.size -> newFolder(a)
                    else -> replace(a, a.copy(folder = ""))
                }
            }.show()
    }

    private fun newFolder(a: LiteApp) {
        val box = layoutInflater.inflate(R.layout.view_text_box, null) as com.google.android.material.textfield.TextInputLayout
        box.hint = "Folder name"
        val et = box.findViewById<EditText>(R.id.text).apply { isSingleLine = true; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS }
        val pad = (24 * resources.displayMetrics.density).toInt()
        val wrap = android.widget.FrameLayout(this).apply { setPadding(pad, pad / 3, pad, 0); addView(box) }
        MaterialAlertDialogBuilder(this).setTitle("New folder").setView(wrap)
            .setPositiveButton("Create") { _, _ ->
                val n = et.text.toString().trim()
                if (n.isNotEmpty()) replace(a, a.copy(folder = n.take(24)))
            }
            .setNegativeButton("Cancel", null).show()
    }

    /** Pinned home-screen shortcuts follow name and icon changes. */
    private fun updateShortcut(a: LiteApp) {
        val cur = apps.firstOrNull { it.slot == a.slot } ?: a
        try {
            ShortcutManagerCompat.updateShortcuts(this, listOf(ShortcutInfoCompat.Builder(this, "kutir_slot_${cur.slot}")
                .setShortLabel(cur.name)
                .setIcon(IconCompat.createWithBitmap(Icons.avatar(this, cur, 192, true)))
                .setIntent(Links.appIntent(this, cur.slot)).build()))
        } catch (_: Exception) {}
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

    private fun showEdit(existing: LiteApp?, presetUrl: String? = null, presetName: String? = null) {
        val slot = existing?.slot ?: Store.freeSlot(apps)
        if (slot == null) {
            Toast.makeText(this, "Limit reached (${Store.MAX} apps). Delete one first.", Toast.LENGTH_LONG).show()
            return
        }
        val v = layoutInflater.inflate(R.layout.dialog_edit, null)
        val etName = v.findViewById<EditText>(R.id.et_name)
        val etUrl = v.findViewById<EditText>(R.id.et_url)
        existing?.let { etName.setText(it.name); etUrl.setText(it.url) }
        presetUrl?.let { etUrl.setText(it) }
        presetName?.takeIf { it.isNotBlank() && it.length < 40 }?.let { etName.setText(it) }

        MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) "New app" else "Edit app")
            .setView(v)
            .setPositiveButton("Save") { _, _ ->
                var u = etUrl.text.toString().trim()
                if (u.isEmpty()) return@setPositiveButton
                if (!u.startsWith("http")) u = "https://$u"
                val n = etName.text.toString().trim().ifEmpty {
                    (Uri.parse(u).host ?: u).removePrefix("www.").substringBefore('.').replaceFirstChar { it.uppercase() }
                }
                if (existing == null) {
                    Store.markClear(this, slot)
                    Icons.delete(this, slot)
                    tried.remove(slot)
                    apps.add(Store.newApp(this, n, u, slot))
                    save()
                } else {
                    // A new site gets its own icon, unless the user chose a picture.
                    if (!Links.sameSite(Uri.parse(existing.url).host, Uri.parse(u).host) && !Icons.isCustom(this, slot)) {
                        Icons.delete(this, slot); tried.remove(slot)
                    }
                    replace(existing, existing.copy(name = n, url = u))
                    updateShortcut(existing.copy(name = n, url = u))
                    Toast.makeText(this, "Applies next time you open the app", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun open(a: LiteApp) = startActivity(Links.appIntent(this, a.slot))

    private fun pin(a: LiteApp) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            Toast.makeText(this, "Your launcher does not support pinned shortcuts", Toast.LENGTH_SHORT).show()
            return
        }
        val s = ShortcutInfoCompat.Builder(this, "kutir_slot_${a.slot}")
            .setShortLabel(a.name)
            .setIcon(IconCompat.createWithBitmap(Icons.avatar(this, a, 192, true)))
            .setIntent(Links.appIntent(this, a.slot)).build()
        ShortcutManagerCompat.requestPinShortcut(this, s, null)
    }

    companion object {
        const val EXTRA_ADD_URL = "add_url"
        const val EXTRA_ADD_NAME = "add_name"
    }
}
