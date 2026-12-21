package com.contoh.vidioeditor

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.EditText

/** Kolom isian dengan bingkai kotak (abu-abu, biru saat sedang diketik) di atas latar hitam. */
fun EditText.boxed() {
    val d = resources.displayMetrics.density
    fun box(stroke: String) = GradientDrawable().apply {
        setColor(Color.parseColor("#0B0F13"))
        cornerRadius = 6f * d
        setStroke((1.5f * d).toInt(), Color.parseColor(stroke))
    }
    background = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), box("#00C2FF"))
        addState(intArrayOf(), box("#5A6672"))
    }
    setTextColor(Color.WHITE)
    setHintTextColor(Color.parseColor("#6B7785"))
    setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
    textSize = 14f
}
