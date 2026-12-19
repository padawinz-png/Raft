package com.padawinz.raft

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.View

class MainActivity : Activity() {
    private val game = Game()
    private lateinit var view: GameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs().getString(SAVE_KEY, null)?.let { game.load(it) }
        view = GameView(this, game, Updater(this))
        setContentView(view)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    override fun onPause() {
        super.onPause()
        prefs().edit().putString(SAVE_KEY, game.save()).apply()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!view.onBack()) @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun prefs() = getSharedPreferences("raft", Context.MODE_PRIVATE)

    companion object { const val SAVE_KEY = "save_v1" }
}
