package com.voxguardian.app

import android.Manifest
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the real foreground service on an emulator. Does not claim RF or battery validation. */
@RunWith(AndroidJUnit4::class)
class MonitoringLifecycleTest {
    @Test fun visibleStartSweepAndStopLeaveNoRequestedMonitoring() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val permissions = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION) +
            if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
        permissions.forEach { instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val repo = context.guardian()
            await { repo.ready }
            assertNull(repo.state.value.storageError)
            try {
                scenario.onActivity { MonitoringService.start(it) }
                await { repo.state.value.monitoring }
                scenario.onActivity { MonitoringService.sweep(it) }
                await { repo.state.value.sweepUntil > System.currentTimeMillis() }
                assertTrue(repo.state.value.stored.monitoringRequested)
            } finally {
                scenario.onActivity { MonitoringService.stop(it) }
                await { !repo.state.value.monitoring }
            }
            assertFalse(repo.state.value.stored.monitoringRequested)
        }
    }
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 12_000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(50)
        assertTrue("Timed out waiting for foreground service state", condition())
    }
}
