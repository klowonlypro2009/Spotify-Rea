package dev.spotifyrea.app

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Temporary app entry point for the first native scaffold.
 *
 * Playback UI and background media controls will be connected after the
 * MediaSessionService lifecycle is implemented.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val spacing = (24 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(spacing, spacing, spacing, spacing)
            setBackgroundColor(Color.rgb(15, 15, 15))
        }

        val title = TextView(this).apply {
            text = "Spotify REA"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }

        val subtitle = TextView(this).apply {
            text = "Native Android player"
            textSize = 18f
            setTextColor(Color.rgb(190, 190, 190))
            setPadding(0, spacing / 3, 0, spacing)
        }

        val statusTitle = TextView(this).apply {
            text = "Project scaffold is ready"
            textSize = 16f
            setTextColor(Color.rgb(30, 215, 96))
            typeface = Typeface.DEFAULT_BOLD
        }

        val statusBody = TextView(this).apply {
            text = "The Android app module is connected to the playback core. " +
                "Media selection, background playback, and the playback interface " +
                "are the next implementation steps."
            textSize = 14f
            setTextColor(Color.rgb(215, 215, 215))
            setPadding(0, spacing / 2, 0, 0)
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(statusTitle)
        root.addView(statusBody)

        setContentView(root)
    }
}
