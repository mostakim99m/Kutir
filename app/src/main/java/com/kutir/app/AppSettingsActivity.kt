package com.kutir.app

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/** All settings of one lite app on one page, grouped. Changes apply the next time the app opens. */
class AppSettingsActivity : AppCompatActivity() {
    private lateinit var app: LiteApp
    private lateinit var col: LinearLayout
    private var guard: LockGuard? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int) = MaterialColors.getColor(this, attr, 0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val found = Store.find(this, intent.getIntExtra(EXTRA_SLOT, -1))
        if (found == null) { finish(); return }
        app = found

        col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(32))
        }
        val scroll = ScrollView(this).apply { addView(col) }
        setContentView(scroll)
        if (app.lock && Lock.available(this)) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            guard = LockGuard(this, "Unlock ${app.name} settings").also { it.enabled = true; it.content = scroll }
        }

        // Header: icon, name, site
        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(context).apply { setImageBitmap(Icons.avatar(context, app, 144)) },
                LinearLayout.LayoutParams(dp(52), dp(52)))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0)
                addView(TextView(context).apply {
                    text = app.name; setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall)
                    setTextColor(color(com.google.android.material.R.attr.colorOnSurface))
                })
                addView(TextView(context).apply {
                    text = app.url.removePrefix("https://").removePrefix("http://")
                    setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                    setTextColor(color(com.google.android.material.R.attr.colorOnSurfaceVariant))
                })
            })
        })

        section("Appearance")
        darkModeRow()
        switch("Toolbar", "Title, reload and menu at the top", app.toolbar) { app = app.copy(toolbar = it); true }
        switch("Hide toolbar while scrolling", "It slides away as you read and comes back when you scroll up",
            app.autoHideBar) { app = app.copy(autoHideBar = it); true }
        switch("Site colour", "Colour the status bar and toolbar like the site", app.siteColor) { app = app.copy(siteColor = it); true }
        switch("Fullscreen", "Hide the status bar and toolbar", app.fullscreen) { app = app.copy(fullscreen = it); true }
        textSize()

        section("Browsing")
        switch("Open other sites in browser", "Links to other websites open in your browser; sign-in pages stay here",
            app.externalLinks) { app = app.copy(externalLinks = it); true }
        switch("Desktop site", "Ask for the computer version of the site", app.desktop) { app = app.copy(desktop = it); true }
        switch("Open as Chrome", "For sites that block in-app browsers", app.chromeUA) { app = app.copy(chromeUA = it); true }
        switch("Pull to refresh", "Swipe down at the top of the page to reload", app.pullRefresh) { app = app.copy(pullRefresh = it); true }
        switch("Keep screen on", "The screen doesn't turn off while the app is open", app.keepOn) { app = app.copy(keepOn = it); true }
        switch("Data saver", "Don't load images", app.blockImages) { app = app.copy(blockImages = it); true }

        section("Privacy")
        switch("Block ads", "Uses the lists in Kutir settings", app.adblock) { app = app.copy(adblock = it); true }
        switch("Lock", "Fingerprint or screen lock to open this app", app.lock) { on ->
            if (on && !Lock.available(this)) {
                Toast.makeText(this, "Set up a fingerprint or screen lock in phone settings first", Toast.LENGTH_LONG).show()
                false
            } else { app = app.copy(lock = on); true }
        }
        col.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Clear cookies and data"
            setOnClickListener {
                MaterialAlertDialogBuilder(context)
                    .setTitle("Clear cookies and data?")
                    .setMessage("You will be signed out of ${app.name}.")
                    .setPositiveButton("Clear") { _, _ ->
                        Store.markClear(context, app.slot)
                        Toast.makeText(context, "Cleared next time you open it", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Cancel", null).show()
            }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8) })

        section("Advanced")
        val cssBox = layoutInflater.inflate(R.layout.view_text_box, col, false) as TextInputLayout
        cssBox.hint = "Custom CSS"
        cssBox.helperText = "Added to every page of this app"
        val css = cssBox.findViewById<TextInputEditText>(R.id.text).apply {
            setText(app.css); minLines = 3; gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            typeface = android.graphics.Typeface.MONOSPACE; textSize = 13f
        }
        col.addView(cssBox, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })

        val jsBox = layoutInflater.inflate(R.layout.view_text_box, col, false) as TextInputLayout
        jsBox.hint = "User script (JavaScript)"
        jsBox.helperText = "Runs on every page of this app after it loads"
        val js = jsBox.findViewById<TextInputEditText>(R.id.text).apply {
            setText(app.js); minLines = 3; gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            typeface = android.graphics.Typeface.MONOSPACE; textSize = 13f
        }
        col.addView(jsBox, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(16) })

        col.addView(MaterialButton(this).apply {
            text = "Save"
            setOnClickListener {
                app = app.copy(css = css.text?.toString() ?: "", js = js.text?.toString() ?: "")
                Store.update(context, app)
                Toast.makeText(context, "Saved. Applies next time you open ${app.name}", Toast.LENGTH_SHORT).show()
                finish()
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(28) })
    }

    private fun section(title: String) {
        col.addView(TextView(this).apply {
            text = title
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(color(com.google.android.material.R.attr.colorPrimary))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(28); bottomMargin = dp(4) })
    }

    /** A row with a title, a hint and a switch. onChange returns false to refuse the change. */
    private fun switch(title: String, hint: String, on: Boolean, onChange: (Boolean) -> Boolean) {
        val sw = MaterialSwitch(this).apply { isChecked = on }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = title
                    setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
                    setTextColor(color(com.google.android.material.R.attr.colorOnSurface))
                })
                addView(TextView(context).apply {
                    text = hint
                    setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                    setTextColor(color(com.google.android.material.R.attr.colorOnSurfaceVariant))
                })
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
            addView(sw)
            isClickable = true
            setOnClickListener { sw.toggle() }
        }
        sw.setOnCheckedChangeListener { b, v ->
            if (!onChange(v)) { b.isChecked = !v }
        }
        col.addView(row)
    }

    /** Follow Kutir's theme / always dark / always light. Dark darkens sites that have no dark theme. */
    private fun darkModeRow() {
        val modes = arrayOf("Follow the theme", "Always dark", "Always light")
        val sub = TextView(this).apply {
            text = modes[app.darkMode]
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(color(com.google.android.material.R.attr.colorOnSurfaceVariant))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(TextView(context).apply {
                text = "Dark mode"
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
                setTextColor(color(com.google.android.material.R.attr.colorOnSurface))
            })
            addView(sub)
            val tv = android.util.TypedValue()
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) setBackgroundResource(tv.resourceId)
            setOnClickListener {
                MaterialAlertDialogBuilder(context).setTitle("Dark mode")
                    .setSingleChoiceItems(modes, app.darkMode) { d, i ->
                        app = app.copy(darkMode = i); sub.text = modes[i]; d.dismiss()
                    }.show()
            }
        }
        col.addView(row)
    }

    private fun textSize() {
        val label = TextView(this).apply {
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
            setTextColor(color(com.google.android.material.R.attr.colorOnSurface))
            text = "Text size: ${app.textZoom}%"
        }
        val slider = Slider(this).apply {
            valueFrom = 50f; valueTo = 200f; stepSize = 10f; value = app.textZoom.toFloat()
            addOnChangeListener { _, v, _ -> label.text = "Text size: ${v.toInt()}%"; app = app.copy(textZoom = v.toInt()) }
        }
        col.addView(label, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
        col.addView(slider)
        col.addView(View(this), LinearLayout.LayoutParams(1, dp(2)))
    }

    override fun onStart() { super.onStart(); guard?.onStart() }
    override fun onStop() { super.onStop(); guard?.onStop() }

    companion object { const val EXTRA_SLOT = "slot" }
}
