package com.pumperly.app

import android.view.View
import android.widget.ProgressBar

/**
 * Decides when the loading bar over the page is visible. Only [start] begins a load, so the
 * progress the WebView reports for `history.replaceState` or a cancelled link does not show it.
 * A load that ends within [revealDelayMs] never shows it either.
 */
internal class PageLoadBar(private val bar: ProgressBar, private val revealDelayMs: Long = 300L) {
    private var loading = false
    private val reveal = Runnable { bar.visibility = View.VISIBLE }

    fun start() {
        if (loading) return
        loading = true
        bar.progress = 0
        bar.postDelayed(reveal, revealDelayMs)
    }

    fun progress(value: Int) {
        if (!loading) return
        if (value >= 100) {
            stop()
        } else if (value > bar.progress) {
            bar.progress = value
        }
    }

    fun stop() {
        loading = false
        bar.removeCallbacks(reveal)
        bar.visibility = View.GONE
    }
}
