package com.dinilmusick.ultrstarmada.krnl

import com.dinilmusick.ultrstarmada.gut.GutError
import com.dinilmusick.ultrstarmada.gut.GutResult
import com.dinilmusick.ultrstarmada.gut.GutStrings

typealias KrnlError = GutError
typealias KrnlResult<T> = GutResult<T>

enum class ServiceState {
    UNINITIALIZED,
    INITIALIZING,
    READY,
    STARTING,
    RUNNING,
    STOPPING,
    STOPPED,
    FAILED
}

data class StateTransition(
    val from: ServiceState,
    val to: ServiceState,
    val reason: String? = null
)

class ServiceLifecycle(
    private val telemetry: TelemetryController? = null
) {
    var state: ServiceState = ServiceState.UNINITIALIZED
        private set

    private val _history = mutableListOf<StateTransition>()
    val history: List<StateTransition> get() = _history.toList()

    fun initialize(): GutResult<ServiceState> = transition(
        allowedFrom = setOf(ServiceState.UNINITIALIZED, ServiceState.STOPPED, ServiceState.FAILED),
        target = ServiceState.INITIALIZING,
        reason = "initialize"
    )

    fun markReady(): GutResult<ServiceState> = transition(
        allowedFrom = setOf(ServiceState.INITIALIZING),
        target = ServiceState.READY,
        reason = "ready"
    )

    fun start(): GutResult<ServiceState> = transition(
        allowedFrom = setOf(ServiceState.READY, ServiceState.STOPPED),
        target = ServiceState.STARTING,
        reason = "start"
    ).flatMap {
        transition(setOf(ServiceState.STARTING), ServiceState.RUNNING, "running")
    }

    fun stop(): GutResult<ServiceState> = transition(
        allowedFrom = setOf(ServiceState.RUNNING, ServiceState.STARTING, ServiceState.READY),
        target = ServiceState.STOPPING,
        reason = "stop"
    ).flatMap {
        transition(setOf(ServiceState.STOPPING), ServiceState.STOPPED, "stopped")
    }

    fun restart(): GutResult<ServiceState> {
        if (state == ServiceState.RUNNING) {
            val stopped = stop()
            if (stopped is GutResult.Err) return stopped
        }
        if (state != ServiceState.STOPPED && state != ServiceState.FAILED && state != ServiceState.READY) {
            return GutResult.Err(
                GutError("INVALID_TRANSITION", "Cannot restart from state $state")
            )
        }
        if (state != ServiceState.READY) {
            val initRes = initialize()
            if (initRes is GutResult.Err) return initRes
            val readyRes = markReady()
            if (readyRes is GutResult.Err) return readyRes
        }
        return start()
    }

    fun fail(reason: String): GutResult<ServiceState> {
        val prev = state
        state = ServiceState.FAILED
        _history.add(StateTransition(prev, ServiceState.FAILED, reason))
        telemetry?.record(
            event = "lifecycle.failed",
            requiredLevel = TelemetryLevel.STANDARD,
            attributes = mapOf("from" to prev.name, "to" to ServiceState.FAILED.name, "reason" to reason)
        )
        return GutResult.Ok(state)
    }

    private fun transition(
        allowedFrom: Set<ServiceState>,
        target: ServiceState,
        reason: String
    ): GutResult<ServiceState> {
        if (state !in allowedFrom) {
            return GutResult.Err(
                GutError("INVALID_TRANSITION", "Cannot transition from $state to $target")
            )
        }
        val prev = state
        state = target
        _history.add(StateTransition(prev, target, reason))
        telemetry?.record(
            event = "lifecycle.transition",
            requiredLevel = TelemetryLevel.DETAILED,
            attributes = mapOf("from" to prev.name, "to" to target.name, "reason" to reason)
        )
        return GutResult.Ok(state)
    }
}

enum class TelemetryLevel(val weight: Int) {
    OFF(0),
    STANDARD(1),
    DETAILED(2),
    PROFILE(3)
}

data class TelemetryRecord(
    val event: String,
    val level: TelemetryLevel,
    val attributes: Map<String, String> = emptyMap()
)

class TelemetryController(initialLevel: TelemetryLevel = TelemetryLevel.STANDARD) {
    var level: TelemetryLevel = initialLevel
        private set

    private val _records = mutableListOf<TelemetryRecord>()

    fun setLevel(newLevel: TelemetryLevel) {
        level = newLevel
    }

    fun isEnabled(required: TelemetryLevel): Boolean =
        level != TelemetryLevel.OFF && level.weight >= required.weight

    fun record(
        event: String,
        requiredLevel: TelemetryLevel = TelemetryLevel.STANDARD,
        attributes: Map<String, String> = emptyMap()
    ): Boolean {
        if (!isEnabled(requiredLevel)) return false
        _records.add(TelemetryRecord(event, requiredLevel, attributes.toMap()))
        return true
    }

    fun records(): List<TelemetryRecord> = _records.toList()

    fun clear() {
        _records.clear()
    }
}

data class ServiceOperation(
    val name: String,
    val description: String,
    val requiredLevel: TelemetryLevel = TelemetryLevel.STANDARD
)

class ServiceRegistry {
    private val operations = linkedMapOf<String, ServiceOperation>()

    fun register(operation: ServiceOperation): GutResult<ServiceOperation> {
        if (GutStrings.isBlankOrEmpty(operation.name)) {
            return GutResult.Err(GutError("INVALID_OPERATION", "Operation name must not be blank"))
        }
        operations[operation.name] = operation
        return GutResult.Ok(operation)
    }

    fun unregister(name: String): Boolean = operations.remove(name) != null

    fun get(name: String): ServiceOperation? = operations[name]

    fun list(): List<ServiceOperation> = operations.values.toList()
}
