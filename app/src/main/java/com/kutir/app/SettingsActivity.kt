package com.kutir.app

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.R as M
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/** Kutir's own settings. Every change is saved at once; apps pick it up the next time they open. */
class SettingsActivity : AppCompatActivity() {
    private lateinit var ui: SettingsUi
    private lateinit var s: Settings
    private lateinit var listsHint: TextView
    private lateinit var rulesHint: TextView
    private lateinit var browserHint: TextView
    private var lockSwitch: com.google.android.material.materialswitch.MaterialSwitch? = null
    private var silent = false

    private val presetNames = arrayOf(
        "EasyList (ads)", "EasyPrivacy (trackers)", "StevenBlack Unified (ads and malware)",
        "AdAway", "Peter Lowe's list", "AdGuard DNS filter"
    )
    private val presetUrls = arrayOf(
        EASYLIST_URL,
        "https://easylist.to/easylist/easyprivacy.txt",
        STEVENBLACK_URL,
        "https://adaway.org/hosts.txt",
        "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
        "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt"
    )

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
    private fun save(n: Settings) { s = n; Store.saveSettings(this, n) }
    private fun urls() = s.listUrl.lines().map { it.trim() }.filter { it.startsWith("http") }.distinct()

    private val backupLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { it.write(Backup.export(this).toByteArray()) }
            toast("Backup saved")
        } catch (e: Exception) { toast("Backup failed") }
    }

    private val restoreLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val text = try { contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } } catch (_: Exception) { null }
        val n = text?.let { Backup.import(this, it) } ?: -1
        if (n < 0) toast("This is not a Kutir backup")
        else { toast("Restored $n app(s)"); KutirApp.applyTheme(Store.settings(this).theme); finish() }
    }

    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { refreshBrowserHint() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        s = Store.settings(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
        ui = SettingsUi(this, col)
        col.setPadding(ui.dp(20), ui.dp(28), ui.dp(20), ui.dp(32))
        setContentView(ScrollView(this).apply { addView(col) })

        col.addView(TextView(this).apply {
            text = "Settings"
            setTextAppearance(M.style.TextAppearance_Material3_HeadlineMedium)
            setTextColor(ui.color(M.attr.colorOnSurface))
        })

        // Appearance
        ui.section("Appearance")
        val themes = arrayOf("Follow the phone", "Light", "Dark")
        var themeHint: TextView? = null
        themeHint = ui.action("Theme", themes[s.theme]) {
            MaterialAlertDialogBuilder(this).setTitle("Theme")
                .setSingleChoiceItems(themes, s.theme) { d, i ->
                    save(s.copy(theme = i)); themeHint?.text = themes[i]; d.dismiss()
                    KutirApp.applyTheme(i)
                }.show()
        }

        // New apps
        ui.section("New apps")
        ui.note("Settings every new app starts with. You can still change each app on its own page.")
        fun d(f: (LiteApp) -> LiteApp): Boolean { save(s.copy(defaults = f(s.defaults))); return true }
        ui.switch("Block ads", null, s.defaults.adblock) { v -> d { it.copy(adblock = v) } }
        val modes = arrayOf("Follow the theme", "Always dark", "Always light")
        var modeHint: TextView? = null
        modeHint = ui.action("Dark mode", modes[s.defaults.darkMode]) {
            MaterialAlertDialogBuilder(this).setTitle("Dark mode for new apps")
                .setSingleChoiceItems(modes, s.defaults.darkMode) { dlg, i ->
                    d { it.copy(darkMode = i) }; modeHint?.text = modes[i]; dlg.dismiss()
                }.show()
        }
        ui.switch("Toolbar", null, s.defaults.toolbar) { v -> d { it.copy(toolbar = v) } }
        ui.switch("Hide toolbar while scrolling", null, s.defaults.autoHideBar) { v -> d { it.copy(autoHideBar = v) } }
        ui.switch("Site colour", null, s.defaults.siteColor) { v -> d { it.copy(siteColor = v) } }
        ui.switch("Open other sites in browser", null, s.defaults.externalLinks) { v -> d { it.copy(externalLinks = v) } }
        ui.switch("Open as Chrome", null, s.defaults.chromeUA) { v -> d { it.copy(chromeUA = v) } }
        ui.switch("Desktop site", null, s.defaults.desktop) { v -> d { it.copy(desktop = v) } }
        ui.switch("Pull to refresh", null, s.defaults.pullRefresh) { v -> d { it.copy(pullRefresh = v) } }
        ui.action("Apply to all apps", "Use these settings for the apps you already have") {
            MaterialAlertDialogBuilder(this).setTitle("Apply to all apps?")
                .setMessage("The switches above will replace the same settings in every app. Lock, text size and custom CSS stay as they are.")
                .setPositiveButton("Apply") { _, _ ->
                    val x = s.defaults
                    Store.save(this, Store.load(this).map {
                        it.copy(adblock = x.adblock, darkMode = x.darkMode, toolbar = x.toolbar, autoHideBar = x.autoHideBar, siteColor = x.siteColor,
                            externalLinks = x.externalLinks, chromeUA = x.chromeUA, desktop = x.desktop,
                            pullRefresh = x.pullRefresh)
                    })
                    toast("Applied. Takes effect next time each app opens")
                }
                .setNegativeButton("Cancel", null).show()
        }

        // Links
        ui.section("Links")
        browserHint = ui.action("Open web links with Kutir", "") { askBrowserRole() }
        refreshBrowserHint()

        // Ad block
        ui.section("Ad block")
        ui.switch("Built-in list", "A small list of the biggest ad and tracking networks", s.builtin) { v ->
            save(s.copy(builtin = v)); true
        }
        listsHint = ui.action("Filter lists", "") { listsDialog() }
        ui.action("Update lists now", "Download the chosen lists again") { download() }
        rulesHint = ui.action("Custom rules", "") { rulesDialog() }
        ui.action("Turn off filter lists", "Remove the downloaded lists; the built-in list still works") {
            save(s.copy(listUrl = "")); AdBlock.listFile(this).delete(); refreshAdHints()
        }
        refreshAdHints()

        // Privacy and security
        ui.section("Privacy and security")
        lockSwitch = ui.switch("Lock Kutir", "Fingerprint or screen lock to open the app list", s.lockMain) { v ->
            if (silent) {
                true
            } else if (v && !Lock.available(this)) {
                toast("Set up a fingerprint or screen lock in phone settings first"); false
            } else if (!v && Lock.available(this)) {
                // Turning the lock off must be confirmed by the owner; the switch flips only after unlocking.
                Lock.prompt(this, "Unlock to turn off the lock",
                    { save(s.copy(lockMain = false)); silent = true; lockSwitch?.isChecked = false; silent = false }, {})
                false
            } else { save(s.copy(lockMain = v)); true }
        }
        ui.action("Clear cookies of all apps", "Signs you out of every app") {
            MaterialAlertDialogBuilder(this)
                .setTitle("Clear cookies of all apps?")
                .setMessage("You will be signed out of every app.")
                .setPositiveButton("Clear") { _, _ ->
                    for (i in 0 until Store.MAX) Store.markClear(this, i)
                    toast("Cookies will be cleared next time each app opens")
                }
                .setNegativeButton("Cancel", null).show()
        }

        // Backup
        ui.section("Backup")
        ui.action("Back up", "Save your apps, their settings and ad block rules to a file. Logins are not included.") {
            backupLauncher.launch("kutir-backup.json")
        }
        ui.action("Restore", "Replace your apps and settings with a backup file") {
            val locked = s.lockMain || Store.load(this).any { it.lock }
            Lock.require(this, "Unlock to restore", locked) {
                restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        }

        col.addView(TextView(this).apply {
            text = "Kutir"
            setTextAppearance(M.style.TextAppearance_Material3_TitleSmall)
            setTextColor(ui.color(M.attr.colorOnSurface))
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ui.dp(32) })
        col.addView(TextView(this).apply {
            text = "Version " + packageManager.getPackageInfo(packageName, 0).versionName +
                "\nDeveloped by Mostakim Alam"
            setTextAppearance(M.style.TextAppearance_Material3_BodySmall)
            setTextColor(ui.color(M.attr.colorOnSurfaceVariant))
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ui.dp(2); bottomMargin = ui.dp(16) })
    }

    override fun onResume() { super.onResume(); if (::browserHint.isInitialized) refreshBrowserHint() }

    private fun isDefaultBrowser(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            return rm?.isRoleHeld(RoleManager.ROLE_BROWSER) == true
        }
        val r = packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")),
            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        return r?.activityInfo?.packageName == packageName
    }

    private fun refreshBrowserHint() {
        browserHint.visibility = android.view.View.VISIBLE
        browserHint.text = if (isDefaultBrowser())
            "On. Links of your apps' sites open in them; other links go to your browser"
        else "Off. Make Kutir the default browser app so links of your apps' sites open in them"
    }

    private fun askBrowserRole() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !isDefaultBrowser()) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                    roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER)); return
                }
            }
            roleLauncher.launch(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (_: Exception) {
            toast("Open phone Settings › Apps › Default apps › Browser app")
        }
    }

    private fun refreshAdHints() {
        val f = AdBlock.listFile(this)
        val n = urls().size
        listsHint.visibility = android.view.View.VISIBLE
        listsHint.text = "$n list(s) chosen · " +
            if (f.exists()) "%,d domains downloaded".format(f.useLines { it.count() }) else "not downloaded yet"
        val r = s.rules.lines().count { it.isNotBlank() && !it.trim().startsWith("#") }
        rulesHint.visibility = android.view.View.VISIBLE
        rulesHint.text = if (r == 0) "None. Block or allow sites yourself" else "$r rule(s)"
    }

    private fun download() {
        val u = urls()
        if (u.isEmpty()) { AdBlock.listFile(this).delete(); refreshAdHints(); toast("No filter lists"); return }
        listsHint.text = "Downloading ${u.size} list(s)…"
        AdBlock.download(this, u) { total, failed ->
            toast(if (total == 0) "Download failed"
                  else "%,d domains".format(total) + if (failed > 0) " ($failed list(s) failed)" else "")
            refreshAdHints()
        }
    }

    private fun listsDialog() {
        val custom = urls().filter { it !in presetUrls }
        val names = presetNames + custom.toTypedArray()
        val all = presetUrls + custom.toTypedArray()
        val have = urls()
        val on = BooleanArray(all.size) { all[it] in have }
        MaterialAlertDialogBuilder(this)
            .setTitle("Filter lists")
            .setMultiChoiceItems(names, on) { _, i, v -> on[i] = v }
            .setPositiveButton("Save and download") { _, _ ->
                save(s.copy(listUrl = all.filterIndexed { i, _ -> on[i] }.joinToString("\n")))
                refreshAdHints(); download()
            }
            .setNeutralButton("Add URL") { _, _ -> addListUrl() }
            .setNegativeButton("Cancel", null).show()
    }

    private fun addListUrl() {
        val (til, et) = outlined()
        et.inputType = InputType.TYPE_TEXT_VARIATION_URI; et.isSingleLine = true
        til.hint = "List URL"; til.helperText = "A hosts file or a domain list"
        val box = LinearLayout(this).apply { setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0); addView(til, MATCH_PARENT, WRAP_CONTENT) }
        MaterialAlertDialogBuilder(this).setTitle("Add a filter list").setView(box)
            .setPositiveButton("Add") { _, _ ->
                val u = et.text?.toString()?.trim() ?: ""
                if (!u.startsWith("http")) { toast("Enter a full link starting with https://"); return@setPositiveButton }
                save(s.copy(listUrl = (urls() + u).distinct().joinToString("\n")))
                refreshAdHints(); listsDialog()
            }
            .setNegativeButton("Cancel") { _, _ -> listsDialog() }.show()
    }

    /** An outlined text box from XML (Material styles are not fully applied to boxes made in code). */
    private fun outlined(): Pair<TextInputLayout, TextInputEditText> {
        val til = layoutInflater.inflate(R.layout.view_text_box, null) as TextInputLayout
        return til to til.findViewById(R.id.text)
    }

    private fun rulesDialog() {
        val (til, et) = outlined()
        til.hint = "One rule per line"
        et.apply {
            setText(s.rules); minLines = 6; maxLines = 12; gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            typeface = android.graphics.Typeface.MONOSPACE; textSize = 13f
        }
        val help = TextView(this).apply {
            text = "example.com  blocks a site and its subdomains\n*word*  blocks addresses that contain the word\n@@example.com  never blocks this site\n# comment"
            typeface = android.graphics.Typeface.MONOSPACE; textSize = 12f
            setTextColor(ui.color(M.attr.colorOnSurfaceVariant))
            setPadding(0, ui.dp(10), 0, 0)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0)
            addView(til, MATCH_PARENT, WRAP_CONTENT); addView(help)
        }
        MaterialAlertDialogBuilder(this).setTitle("Custom rules").setView(box)
            .setPositiveButton("Save") { _, _ ->
                save(s.copy(rules = et.text?.toString() ?: "")); refreshAdHints()
                toast("Saved. Applies next time you open an app")
            }
            .setNegativeButton("Cancel", null).show()
    }
}
