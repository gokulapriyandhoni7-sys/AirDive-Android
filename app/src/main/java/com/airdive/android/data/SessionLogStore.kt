package com.airdive.android.data

import com.airdive.android.model.LogKind
import com.airdive.android.model.SandboxState
import com.airdive.android.model.SessionLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

class SessionLogStore {

    private val _entries = MutableStateFlow<List<SessionLogEntry>>(emptyList())
    val entries: StateFlow<List<SessionLogEntry>> = _entries.asStateFlow()

    private val _sandboxState = MutableStateFlow(SandboxState())
    val sandboxState: StateFlow<SandboxState> = _sandboxState.asStateFlow()

    fun add(
        kind: LogKind,
        title: String,
        detail: String = "",
        latencyMs: Long? = null
    ) {
        val item = SessionLogEntry(
            id = UUID.randomUUID().toString(),
            timestampMs = System.currentTimeMillis(),
            kind = kind,
            title = title,
            detail = detail,
            latencyMs = latencyMs
        )
        _entries.update { current ->
            (listOf(item) + current).take(MAX_ENTRIES)
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }

    fun updateSandbox(transform: (SandboxState) -> SandboxState) {
        _sandboxState.update(transform)
    }

    companion object {
        private const val MAX_ENTRIES = 200
    }
}
