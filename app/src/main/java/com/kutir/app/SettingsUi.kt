package com.kutir.app

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.R as M
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch

/** Rows for settings pages: section titles, switch rows and tappable rows. */
class SettingsUi(private val c: Context, val col: LinearLayout) {
    fun dp(v: Int) = (v * c.resources.displayMetrics.density).toInt()
    fun color(attr: Int) = MaterialColors.getColor(c, attr, 0)

    fun section(title: String) {
        col.addView(TextView(c).apply {
            text = title
            setTextAppearance(M.style.TextAppearance_Material3_TitleSmall)
            setTextColor(color(M.attr.colorPrimary))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(28); bottomMargin = dp(4) })
    }

    fun note(text: String) {
        col.addView(TextView(c).apply {
            this.text = text
            setTextAppearance(M.style.TextAppearance_Material3_BodySmall)
            setTextColor(color(M.attr.colorOnSurfaceVariant))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(4) })
    }

    private fun texts(title: String, hint: String?): Pair<LinearLayout, TextView> {
        val sub = TextView(c).apply {
            text = hint ?: ""
            visibility = if (hint.isNullOrEmpty()) View.GONE else View.VISIBLE
            setTextAppearance(M.style.TextAppearance_Material3_BodySmall)
            setTextColor(color(M.attr.colorOnSurfaceVariant))
        }
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(c).apply {
                text = title
                setTextAppearance(M.style.TextAppearance_Material3_BodyLarge)
                setTextColor(color(M.attr.colorOnSurface))
            })
            addView(sub)
        }
        return box to sub
    }

    private fun rowBase(): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(12), 0, dp(12))
        isClickable = true; isFocusable = true
        val tv = android.util.TypedValue()
        if (c.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) setBackgroundResource(tv.resourceId)
    }

    /** A switch row. onChange returns false to refuse the change. */
    fun switch(title: String, hint: String?, on: Boolean, onChange: (Boolean) -> Boolean): MaterialSwitch {
        val sw = MaterialSwitch(c).apply { isChecked = on }
        val row = rowBase()
        row.addView(texts(title, hint).first, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
        row.addView(sw)
        row.setOnClickListener { sw.toggle() }
        sw.setOnCheckedChangeListener { b, v -> if (!onChange(v)) b.isChecked = !v }
        col.addView(row)
        return sw
    }

    /** A tappable row; returns its subtitle so the caller can update it. */
    fun action(title: String, hint: String?, onClick: () -> Unit): TextView {
        val row = rowBase()
        val (box, sub) = texts(title, hint)
        row.addView(box, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.setOnClickListener { onClick() }
        col.addView(row)
        return sub
    }
}
