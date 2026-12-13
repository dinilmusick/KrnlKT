package com.dinilmusick.ultrstarmada.krnl

data class KrnlError(
    val code: String,
    val message: String
)

sealed class KrnlResult<out T> {
    data class Ok<T>(val value: T) : KrnlResult<T>()
    data class Err(val error: KrnlError) : KrnlResult<Nothing>()
}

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

class ServiceLifecycle {
    var state: ServiceState = ServiceState.UNINITIALIZED
        private set

    private val _history = mutableListOf<StateTransition>()
    val history: List<StateTransition> get() = _history.toList()

    fun initialize(): KrnlResult<ServiceState> = transition(
        allowedFrom = setOf(ServiceState.UNINITIALIZED, ServiceState.STOPPED, ServiceState.FAILED),
        target = ServiceState.INITIALIZING,
        reason = "initialize"
    )

    fun markReady(): KrnlResult<ServiceState> = transition(
        allowedFrom = setOf(ServiceState.INITIALIZING),
        target = ServiceState.READY,
        reason = "ready"
    )

    fun start(): KrnlResult<ServiceState> = transition(
        allowedFrom = setOf(ServiceState.READY, ServiceState.STOPPED),
        target = ServiceState.STARTING,
        reason = "start"
    ).let { res ->
        if (res is KrnlResult.Ok) {
            transition(setOf(ServiceState.STARTING), ServiceState.RUNNING, "running")
        } else {
            res
        }
    }

    fun stop(): KrnlResult<ServiceState> = transition(
        allowedFrom = setOf(ServiceState.RUNNING, ServiceState.STARTING, ServiceState.READY),
        target = ServiceState.STOPPING,
        reason = "stop"
    ).let { res ->
        if (res is KrnlResult.Ok) {
            transition(setOf(ServiceState.STOPPING), ServiceState.STOPPED, "stopped")
        } else {
            res
        }
    }

    fun restart(): KrnlResult<ServiceState> {
        if (state == ServiceState.RUNNING) {
            val stopped = stop()
            if (stopped is KrnlResult.Err) return stopped
        }
        if (state != ServiceState.STOPPED && state != ServiceState.FAILED && state != ServiceState.READY) {
            return KrnlResult.Err(
                KrnlError("INVALID_TRANSITION", "Cannot restart from state $state")
            )
        }
        if (state != ServiceState.READY) {
            val initRes = initialize()
            if (initRes is KrnlResult.Err) return initRes
            val readyRes = markReady()
            if (readyRes is KrnlResult.Err) return readyRes
        }
        return start()
    }

    fun fail(reason: String): KrnlResult<ServiceState> {
        val prev = state
        state = ServiceState.FAILED
        _history.add(StateTransition(prev, ServiceState.FAILED, reason))
        return KrnlResult.Ok(state)
    }

    private fun transition(
        allowedFrom: Set<ServiceState>,
        target: ServiceState,
        reason: String
    ): KrnlResult<ServiceState> {
        if (state !in allowedFrom) {
            return KrnlResult.Err(
                KrnlError("INVALID_TRANSITION", "Cannot transition from $state to $target")
            )
        }
        val prev = state
        state = target
        _history.add(StateTransition(prev, target, reason))
        return KrnlResult.Ok(state)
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

    fun register(operation: ServiceOperation): KrnlResult<ServiceOperation> {
        if (operation.name.isBlank()) {
            return KrnlResult.Err(KrnlError("INVALID_OPERATION", "Operation name must not be blank"))
        }
        operations[operation.name] = operation
        return KrnlResult.Ok(operation)
    }

    fun unregister(name: String): Boolean = operations.remove(name) != null

    fun get(name: String): ServiceOperation? = operations[name]

    fun list(): List<ServiceOperation> = operations.values.toList()
}
