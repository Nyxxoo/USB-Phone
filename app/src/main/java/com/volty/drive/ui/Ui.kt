package com.volty.drive.ui

import android.content.Context
import android.graphics.Color
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

internal fun screen(context: Context): LinearLayout = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(18, 12, 18, 16)
    setBackgroundColor(Color.rgb(10, 14, 25))
}
internal fun title(context: Context, value: String): TextView = TextView(context).apply {
    text = value
    textSize = 21f
    setTextColor(Color.WHITE)
    setPadding(0, 10, 0, 8)
}
internal fun body(context: Context, value: String): TextView = TextView(context).apply {
    text = value
    textSize = 14f
    setTextColor(Color.rgb(190, 201, 218))
    setPadding(0, 7, 0, 12)
}
internal fun action(context: Context, value: String, onClick: () -> Unit): Button =
    Button(context).apply { text = value; setOnClickListener { onClick() } }
