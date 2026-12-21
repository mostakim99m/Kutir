package com.kutir.app

import android.os.Bundle
import android.view.View
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : AppCompatActivity() {
    private lateinit var status: TextView

    private val presetNames = arrayOf(
        "StevenBlack Unified (ads and malware)", "AdAway", "Peter Lowe's list", "AdGuard DNS filter"
    )
    private val presetUrls = arrayOf(
        DEFAULT_LIST_URL,
        "https://adaway.org/hosts.txt",
        "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
        "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt"
    )

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    private fun refreshStatus() {
        val f = AdBlock.listFile(this)
        status.text = if (f.exists()) "Downloaded lists: ${f.useLines { it.count() }} domains" else "No downloaded lists"
    }

    private fun urlsOf(et: EditText) =
        et.text.toString().lines().map { it.trim() }.filter { it.startsWith("http") }.distinct()

    private val backupLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { it.write(Backup.export(this).toByteArray()) }
            toast("Backup saved")
        } catch (e: Exception) { toast("Backup failed") }
    }

    private val restoreLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val text = try { contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } } catch (_: Exception) { null }
        val n = text?.let { Backup.import(this, it) } ?: -1
        if (n < 0) toast("This is not a Kutir backup")
        else { toast("Restored $n app(s)"); finish() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        findViewById<android.widget.TextView>(R.id.tv_version).text =
            "Kutir " + packageManager.getPackageInfo(packageName, 0).versionName
        val s = Store.settings(this)
        val sw = findViewById<CompoundButton>(R.id.sw_builtin)
        val swLock = findViewById<CompoundButton>(R.id.sw_lock)
        val etUrl = findViewById<EditText>(R.id.et_list_url)
        val etRules = findViewById<EditText>(R.id.et_rules)
        status = findViewById(R.id.tv_list_status)
        sw.isChecked = s.builtin
        swLock.isChecked = s.lockMain
        etUrl.setText(s.listUrl)
        etRules.setText(s.rules)
        refreshStatus()

        findViewById<View>(R.id.btn_presets).setOnClickListener {
            val have = urlsOf(etUrl)
            val on = BooleanArray(presetUrls.size) { presetUrls[it] in have }
            MaterialAlertDialogBuilder(this)
                .setTitle("Popular filter lists")
                .setMultiChoiceItems(presetNames, on) { _, i, c -> on[i] = c }
                .setPositiveButton("Add") { _, _ ->
                    val all = have.toMutableList()
                    for (i in presetUrls.indices) if (on[i] && presetUrls[i] !in all) all.add(presetUrls[i])
                    etUrl.setText(all.joinToString("\n"))
                }
                .setNegativeButton("Cancel", null).show()
        }
        findViewById<View>(R.id.btn_import).setOnClickListener {
            val urls = urlsOf(etUrl)
            if (urls.isEmpty()) { toast("Add at least one list URL"); return@setOnClickListener }
            status.text = "Downloading ${urls.size} list(s)..."
            AdBlock.download(this, urls) { total, failed ->
                toast(if (total == 0) "Download failed"
                      else "Imported $total domains" + if (failed > 0) " ($failed list(s) failed)" else "")
                refreshStatus()
            }
        }
        findViewById<View>(R.id.btn_remove).setOnClickListener {
            AdBlock.listFile(this).delete()
            refreshStatus()
        }
        findViewById<View>(R.id.btn_clear_all).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Clear cookies of all apps?")
                .setMessage("You will be signed out of every app.")
                .setPositiveButton("Clear") { _, _ ->
                    for (i in 0 until Store.MAX) Store.markClear(this, i)
                    toast("Cookies will be cleared next time each app opens")
                }
                .setNegativeButton("Cancel", null).show()
        }
        findViewById<View>(R.id.btn_backup).setOnClickListener { backupLauncher.launch("kutir-backup.json") }
        findViewById<View>(R.id.btn_restore).setOnClickListener {
            restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
        findViewById<View>(R.id.btn_save).setOnClickListener {
            if (swLock.isChecked && !Lock.available(this)) {
                toast("Set up a fingerprint or screen lock in phone settings first")
                return@setOnClickListener
            }
            val urls = urlsOf(etUrl).ifEmpty { listOf(DEFAULT_LIST_URL) }
            Store.saveSettings(this, Store.settings(this).copy(builtin = sw.isChecked,
                listUrl = urls.joinToString("\n"), rules = etRules.text.toString(), lockMain = swLock.isChecked))
            toast("Saved. Applies next time you open an app")
            finish()
        }
    }
}
