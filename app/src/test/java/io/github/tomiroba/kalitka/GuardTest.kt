package io.github.tomiroba.kalitka

import android.accessibilityservice.AccessibilityService
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.ApplicationInfo
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import io.github.tomiroba.kalitka.core.*
import io.github.tomiroba.kalitka.guard.GateActivity
import io.github.tomiroba.kalitka.guard.GuardService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Process
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.lang.reflect.Proxy
import io.github.tomiroba.kalitka.guard.SessionTile
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowUsageStatsManager

fun installFake(pkg: String, label: String) {
    val pm = shadowOf(ApplicationProvider.getApplicationContext<App>().packageManager)
    pm.installPackage(PackageInfo().apply {
        packageName = pkg
        applicationInfo = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label }
    })
    val main = ComponentName(pkg, "$pkg.Main")
    pm.addActivityIfNotPresent(main)
    pm.addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
}

/** An app comes to the front, and the gate either appears or does not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GuardTest {
    private val app get() = ApplicationProvider.getApplicationContext<App>()
    private val limit = Rule("1", apps = setOf("feed"), minutes = 10)

    @Before fun setUp() = installFake("feed", "Feed").also { installFake("notes", "Notes") }

    private fun used(pkg: String, minutes: Long) {
        val stats = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        val now = System.currentTimeMillis()
        fun add(at: Long, type: Int) = stats.addEvent(
            ShadowUsageStatsManager.EventBuilder.buildEvent().setPackage(pkg).setClass("Main").setTimeStamp(at).setEventType(type).build(),
        )
        // Close to now, so that the test also works shortly after midnight.
        add(now - minutes * 60_000 - 1000, UsageEvents.Event.ACTIVITY_RESUMED)
        add(now - 1000, UsageEvents.Event.ACTIVITY_PAUSED)
    }

    private fun gateAfterOpening(pkg: String): String? {
        val service = Robolectric.buildService(GuardService::class.java).create().get()
        AccessibilityService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        settle()
        while (shadowOf(app).nextStartedActivity != null) Unit
        service.onAccessibilityEvent(AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = pkg })
        settle()
        val started = shadowOf(app).nextStartedActivity ?: return null
        assertEquals(GateActivity::class.java.name, started.component?.className)
        return started.getStringExtra("reason")
    }

    private fun settle() = repeat(20) { Thread.sleep(10); ShadowLooper.idleMainLooper() }

    /** Stands in for the system's notification shade and returns the names of the calls it receives. */
    private fun attachToShade(tile: TileService): List<String> {
        val calls = mutableListOf<String>()
        val type = Class.forName("android.service.quicksettings.IQSService")
        val shade = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ -> calls += method.name; null }
        val face = Tile::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        fun put(owner: Class<*>, target: Any, field: String, value: Any) = owner.getDeclaredField(field).apply { isAccessible = true }.set(target, value)
        put(Tile::class.java, face, "mService", shade)
        put(TileService::class.java, tile, "mService", shade)
        put(TileService::class.java, tile, "mTile", face)
        return calls
    }

    @Test fun `the tile starts a session and does not end it`() {
        app.store.update { AppState(rules = listOf(limit)) }
        val tile = Robolectric.buildService(SessionTile::class.java).create().get()
        val calls = attachToShade(tile)
        tile.onClick()
        assertEquals("no access yet", null, app.store.state.value.session)
        assertEquals(listOf("startActivity"), calls)

        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED)
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, ComponentName(app, GuardService::class.java).flattenToString())
        tile.onClick()
        val session = app.store.state.value.session
        assertEquals(setOf("feed"), session?.setup?.apps)
        tile.onStartListening()
        assertEquals(Tile.STATE_ACTIVE, tile.qsTile.state)
        tile.onClick()
        assertEquals(session, app.store.state.value.session)
        assertEquals(2, calls.count { it == "startActivity" })
        assertEquals("SESSION", gateAfterOpening("feed"))
    }

    @Test fun `openings used up`() {
        val stats = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        val now = System.currentTimeMillis()
        fun add(at: Long, type: Int) = stats.addEvent(
            ShadowUsageStatsManager.EventBuilder.buildEvent().setPackage("feed").setClass("Main").setTimeStamp(at).setEventType(type).build(),
        )
        for (ago in listOf(150_000L, 100_000L, 50_000L)) { add(now - ago, UsageEvents.Event.ACTIVITY_RESUMED); add(now - ago + 5_000, UsageEvents.Event.ACTIVITY_PAUSED) }
        add(now - 200, UsageEvents.Event.ACTIVITY_RESUMED)
        app.store.update { AppState(rules = listOf(limit.copy(kind = RuleKind.OPENS, opens = 4))) }
        assertEquals(null, gateAfterOpening("feed"))
        app.store.update { AppState(rules = listOf(limit.copy(kind = RuleKind.OPENS, opens = 3))) }
        assertEquals("OPENS", gateAfterOpening("feed"))
    }

    @Test fun `limit reached`() {
        app.store.update { AppState(rules = listOf(limit)) }
        used("feed", 11)
        assertEquals("LIMIT", gateAfterOpening("feed"))
    }

    @Test fun `limit not reached`() {
        app.store.update { AppState(rules = listOf(limit)) }
        used("feed", 3)
        assertNull(gateAfterOpening("feed"))
    }

    @Test fun `other apps are left alone`() {
        app.store.update { AppState(rules = listOf(limit)) }
        used("feed", 11)
        assertNull(gateAfterOpening("notes"))
    }

    @Test fun `pass opens the gate`() {
        app.store.update { AppState(rules = listOf(limit), passes = listOf(Pass("feed", System.currentTimeMillis() + 60_000))) }
        used("feed", 11)
        assertNull(gateAfterOpening("feed"))
    }

    @Test fun session() {
        app.store.update { AppState(session = Session(System.currentTimeMillis(), SessionSetup(setOf("feed")))) }
        assertEquals("SESSION", gateAfterOpening("feed"))
    }
}
