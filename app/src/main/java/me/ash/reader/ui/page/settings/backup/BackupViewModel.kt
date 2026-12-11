package me.ash.reader.ui.page.settings.backup

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.ash.reader.R
import me.ash.reader.domain.model.backup.BackupDataSummary
import me.ash.reader.domain.model.backup.BackupPreview
import me.ash.reader.domain.service.AccountService
import me.ash.reader.domain.service.BackupService
import me.ash.reader.infrastructure.di.IODispatcher
import me.ash.reader.ui.ext.fromDataStoreToJSONString
import me.ash.reader.ui.ext.fromJSONStringToDataStore

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backupService: BackupService,
    private val accountService: AccountService,
    @IODispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    init {
        refreshSummary()
    }

    fun refreshSummary() {
        viewModelScope.launch(ioDispatcher) {
            runCatching {
                val accountId = accountService.currentAccountIdFlow.filterNotNull().first()
                backupService.getSummary(accountId)
            }.onSuccess { summary ->
                _uiState.update { it.copy(summary = summary) }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(toastMessage = error.message ?: error.javaClass.simpleName)
                }
            }
        }
    }

    fun createBackup(context: Context, onReady: (String) -> Unit) {
        viewModelScope.launch(ioDispatcher) {
            _uiState.update { it.copy(isLoading = true) }
            runCatching {
                val accountId = accountService.currentAccountIdFlow.filterNotNull().first()
                val preferences = context.fromDataStoreToJSONString()
                backupService.export(accountId, preferences)
            }.onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        summary = result.summary,
                        toastMessage = context.getString(R.string.backup_export_ready),
                    )
                }
                onReady(result.json)
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        toastMessage = context.getString(
                            R.string.backup_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    fun prepareImport(context: Context, raw: String) {
        viewModelScope.launch(ioDispatcher) {
            _uiState.update { it.copy(isLoading = true) }
            runCatching { backupService.preview(raw) }
                .onSuccess { preview ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            pendingRaw = raw,
                            pendingPreview = preview,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            toastMessage = context.getString(
                                R.string.backup_invalid_file,
                                error.message ?: error.javaClass.simpleName,
                            ),
                        )
                    }
                }
        }
    }

    fun cancelImport() {
        _uiState.update {
            it.copy(
                pendingRaw = null,
                pendingPreview = null,
            )
        }
    }

    fun confirmImport(context: Context, restorePreferences: Boolean) {
        val raw = _uiState.value.pendingRaw ?: return
        viewModelScope.launch(ioDispatcher) {
            _uiState.update { it.copy(isLoading = true) }
            runCatching {
                val accountId = accountService.currentAccountIdFlow.filterNotNull().first()
                val result = backupService.import(raw, accountId)
                if (restorePreferences && !result.preferencesJson.isNullOrBlank()) {
                    result.preferencesJson.fromJSONStringToDataStore(context)
                }
                result
            }.onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        pendingRaw = null,
                        pendingPreview = null,
                        toastMessage = context.getString(
                            R.string.backup_import_success,
                            result.groupsCreated,
                            result.feedsCreated,
                            result.articleStatesRestored,
                            result.articleStatesSkipped,
                        ),
                    )
                }
                refreshSummary()
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        toastMessage = context.getString(
                            R.string.backup_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}

data class BackupUiState(
    val isLoading: Boolean = false,
    val summary: BackupDataSummary? = null,
    val pendingRaw: String? = null,
    val pendingPreview: BackupPreview? = null,
    val toastMessage: String? = null,
)
