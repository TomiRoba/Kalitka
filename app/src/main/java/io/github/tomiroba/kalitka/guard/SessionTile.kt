package io.github.tomiroba.kalitka.guard

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.tomiroba.kalitka.R
import io.github.tomiroba.kalitka.app
import io.github.tomiroba.kalitka.core.QUICK_MIN
import io.github.tomiroba.kalitka.core.endsAt
import io.github.tomiroba.kalitka.core.phase
import io.github.tomiroba.kalitka.core.quickSession
import io.github.tomiroba.kalitka.data.Access
import io.github.tomiroba.kalitka.ui.MainActivity
import io.github.tomiroba.kalitka.ui.clockOf

/**
 * One tap in the notification shade starts a short session. During a session the tap only opens the app:
 * ending it should take a little more than a stray touch.
 */
class SessionTile : TileService() {
    override fun onTileAdded() = app.store.update { it.copy(tileAdded = true) }
    override fun onTileRemoved() = app.store.update { it.copy(tileAdded = false) }
    override fun onStartListening() = show()

    override fun onClick() {
        val now = System.currentTimeMillis()
        val session = quickSession(app.store.state.value, now)
        if (session == null || !Access.of(this).ready) return openApp()
        app.store.update { it.copy(session = session) }
        show()
    }

    private fun show() {
        val tile = qsTile ?: return
        val session = app.store.state.value.session?.takeIf { it.phase(System.currentTimeMillis()) != null }
        tile.state = if (session != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tab_session)
        tile.subtitle = if (session != null) getString(R.string.ends_at, clockOf(session.endsAt)) else getString(R.string.dur_m, QUICK_MIN)
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = MainActivity.sessionIntent(this)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_IMMUTABLE))
        else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
    }
}
