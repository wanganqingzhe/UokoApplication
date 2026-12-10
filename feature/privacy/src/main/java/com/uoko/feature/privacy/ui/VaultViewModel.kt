package com.uoko.feature.privacy.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import com.uoko.core.data.crypto.CryptoBox
import com.uoko.core.data.repository.VaultEntry
import com.uoko.core.data.repository.VaultLog
import com.uoko.core.data.repository.VaultRepository
import com.uoko.feature.privacy.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VaultUiState(
    val loading: Boolean = true,
    val cryptoAvailable: Boolean = false,
    val introDone: Boolean = false,
    val unlocked: Boolean = false,
    val entries: List<VaultEntry> = emptyList(),
    val logs: List<VaultLog> = emptyList()
)

class VaultViewModel(private val container: AppContainer) : ViewModel() {

    private val repo: VaultRepository = container.vault

    private val _state = MutableStateFlow(VaultUiState())
    val state: StateFlow<VaultUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val events: SharedFlow<Int> = _events.asSharedFlow()

    init {
        refresh()
    }

    private data class Snapshot(
        val cryptoAvailable: Boolean,
        val introDone: Boolean,
        val entries: List<VaultEntry>,
        val logs: List<VaultLog>
    )

    fun refresh() {
        viewModelScope.launch {
            val unlocked = _state.value.unlocked
            val snapshot = withContext(Dispatchers.IO) {
                Snapshot(
                    cryptoAvailable = runCatching { CryptoBox.isAvailable() }.getOrDefault(false),
                    introDone = runCatching { repo.isIntroDone() }.getOrDefault(false),
                    entries = if (unlocked) runCatching { repo.entries() }.getOrDefault(emptyList()) else emptyList(),
                    logs = if (unlocked) runCatching { repo.logs() }.getOrDefault(emptyList()) else emptyList()
                )
            }
            _state.value = _state.value.copy(
                loading = false,
                cryptoAvailable = snapshot.cryptoAvailable,
                introDone = snapshot.introDone,
                entries = snapshot.entries,
                logs = snapshot.logs
            )
        }
    }

    fun markIntroDone() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { repo.markIntroDone() } }
            _state.value = _state.value.copy(introDone = true)
        }
    }

    fun setUnlocked(value: Boolean) {
        _state.value = _state.value.copy(unlocked = value)
        if (value) refresh()
    }

    fun importFiles(inputs: List<Pair<Uri, String>>) {
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                inputs.count { (uri, name) ->
                    runCatching { repo.addFromUri(uri, name, DEFAULT_MIME) }.getOrNull() != null
                }
            }
            refresh()
            _events.tryEmit(if (added > 0) R.string.vault_import_ok else R.string.vault_import_failed)
        }
    }

    fun exportPackage(target: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { repo.exportTo(target) }.getOrDefault(-1)
            }
            refresh()
            _events.tryEmit(
                when {
                    result > 0 -> R.string.vault_export_ok
                    result == 0 -> R.string.vault_export_empty
                    else -> R.string.vault_export_failed
                }
            )
        }
    }

    fun importPackage(source: Uri, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { repo.importPackage(source) }.getOrDefault(-1)
            }
            refresh()
            onResult(result)
        }
    }

    fun writePlainCopy(id: String, target: Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { repo.writePlainTo(id, target) }.getOrDefault(false)
            }
            onResult(ok)
        }
    }

    fun removeVaultCopy(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { repo.remove(id) } }
            refresh()
            _events.tryEmit(R.string.vault_remove_copy_done)
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching { repo.clearAll() }.getOrDefault(0)
            }
            refresh()
            _events.tryEmit(if (count > 0) R.string.vault_clear_ok else R.string.vault_clear_empty)
        }
    }

    private companion object {
        const val DEFAULT_MIME = "application/octet-stream"
    }
}
