package com.dinilmusick.ultrstarmada.krnl

import com.dinilmusick.ultrstarmada.gut.GutResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KrnlTest {
    @Test
    fun `ServiceLifecycle follows valid transitions and blocks invalid ones`() {
        val telemetry = TelemetryController(TelemetryLevel.DETAILED)
        val lifecycle = ServiceLifecycle(telemetry)
        assertEquals(ServiceState.UNINITIALIZED, lifecycle.state)
        assertTrue(lifecycle.start() is GutResult.Err)

        assertTrue(lifecycle.initialize() is GutResult.Ok)
        assertTrue(lifecycle.markReady() is GutResult.Ok)
        assertTrue(lifecycle.start() is GutResult.Ok)
        assertEquals(ServiceState.RUNNING, lifecycle.state)
        assertTrue(telemetry.records().any { it.event == "lifecycle.transition" })

        assertTrue(lifecycle.restart() is GutResult.Ok)
        assertEquals(ServiceState.RUNNING, lifecycle.state)

        assertTrue(lifecycle.stop() is GutResult.Ok)
        assertEquals(ServiceState.STOPPED, lifecycle.state)

        assertTrue(lifecycle.fail("boom") is GutResult.Ok)
        assertEquals(ServiceState.FAILED, lifecycle.state)
        assertTrue(telemetry.records().any { it.event == "lifecycle.failed" })
    }

    @Test
    fun `TelemetryController respects level filtering`() {
        val telemetry = TelemetryController(TelemetryLevel.STANDARD)
        assertTrue(telemetry.record("boot", TelemetryLevel.STANDARD))
        assertFalse(telemetry.record("trace", TelemetryLevel.DETAILED))
        assertEquals(1, telemetry.records().size)

        telemetry.setLevel(TelemetryLevel.OFF)
        assertFalse(telemetry.record("boot", TelemetryLevel.STANDARD))
    }

    @Test
    fun `ServiceRegistry registers and lists operations`() {
        val registry = ServiceRegistry()
        val blankOp = ServiceOperation("   ", "Blank", TelemetryLevel.STANDARD)
        assertTrue(registry.register(blankOp) is GutResult.Err)

        val op = ServiceOperation("sync", "Sync state", TelemetryLevel.STANDARD)
        assertTrue(registry.register(op) is GutResult.Ok)
        assertEquals(op, registry.get("sync"))
        assertEquals(1, registry.list().size)
        assertTrue(registry.unregister("sync"))
    }
}
