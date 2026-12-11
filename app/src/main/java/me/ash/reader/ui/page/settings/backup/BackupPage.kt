package me.ash.reader.ui.page.settings.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import me.ash.reader.R
import me.ash.reader.ui.component.base.Banner
import me.ash.reader.ui.component.base.DisplayText
import me.ash.reader.ui.component.base.FeedbackIconButton
import me.ash.reader.ui.component.base.RYDialog
import me.ash.reader.ui.component.base.RYScaffold
import me.ash.reader.ui.component.base.Subtitle
import me.ash.reader.ui.ext.MimeType
import me.ash.reader.ui.ext.collectAsStateValue
import me.ash.reader.ui.ext.showToast
import me.ash.reader.ui.theme.palette.onLight

@Composable
fun BackupPage(
    onBack: () -> Unit,
    viewModel: BackupViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState = viewModel.uiState.collectAsStateValue()
    var restorePreferences by remember { mutableStateOf(true) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(MimeType.JSON)
    ) { uri ->
        if (uri != null) {
            viewModel.createBackup(context) { json ->
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot open output file")
                }.onFailure { error ->
                    context.showToast(
                        context.getString(
                            R.string.backup_failed,
                            error.message ?: error.javaClass.simpleName,
                        )
                    )
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            runCatching {
                context.contentResolver.openInputStream(it)?.use { input ->
                    input.readBytes().toString(Charsets.UTF_8)
                } ?: error("Cannot open input file")
            }.onSuccess { raw ->
                viewModel.prepareImport(context, raw)
            }.onFailure { error ->
                context.showToast(
                    context.getString(
                        R.string.backup_invalid_file,
                        error.message ?: error.javaClass.simpleName,
                    )
                )
            }
        }
    }

    LaunchedEffect(uiState.pendingPreview) {
        if (uiState.pendingPreview != null) restorePreferences = true
    }

    LaunchedEffect(uiState.toastMessage) {
        uiState.toastMessage?.let {
            context.showToast(it)
            viewModel.consumeToast()
        }
    }

    RYScaffold(
        containerColor =
            MaterialTheme.colorScheme.surface onLight MaterialTheme.colorScheme.inverseOnSurface,
        navigationIcon = {
            FeedbackIconButton(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.back),
                tint = MaterialTheme.colorScheme.onSurface,
                onClick = onBack,
            )
        },
        content = {
            LazyColumn {
                item {
                    DisplayText(
                        text = stringResource(R.string.account_backup),
                        desc = stringResource(R.string.account_backup_desc),
                    )
                }
                item {
                    Banner(
                        title = stringResource(R.string.backup_scope_title),
                        desc = stringResource(R.string.backup_scope_desc),
                        icon = Icons.Outlined.Info,
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                }
                item {
                    val summary = uiState.summary
                    Subtitle(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        text = stringResource(R.string.backup_current_account),
                    )
                    Text(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                        text = summary?.let {
                            stringResource(
                                R.string.backup_summary,
                                it.accountName,
                                it.groupCount,
                                it.feedCount,
                                it.articleStateCount,
                            )
                        } ?: stringResource(R.string.loading),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                item {
                    SettingItemForBackup(
                        title = stringResource(R.string.export_account_backup),
                        desc = stringResource(R.string.export_account_backup_desc),
                        icon = Icons.Outlined.Save,
                        enabled = !uiState.isLoading && uiState.summary != null,
                    ) {
                        exportLauncher.launch(defaultBackupFileName())
                    }
                    SettingItemForBackup(
                        title = stringResource(R.string.restore_account_backup),
                        desc = stringResource(R.string.restore_account_backup_desc),
                        icon = Icons.Outlined.Restore,
                        enabled = !uiState.isLoading,
                    ) {
                        importLauncher.launch(arrayOf(MimeType.JSON))
                    }
                }
                if (uiState.isLoading) {
                    item {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .padding(horizontal = 24.dp, vertical = 12.dp)
                        )
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(24.dp))
                    Spacer(
                        modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)
                    )
                }
            }
        },
    )

    uiState.pendingPreview?.let { preview ->
        RYDialog(
            visible = true,
            onDismissRequest = viewModel::cancelImport,
            icon = {
                Icon(
                    imageVector = Icons.Outlined.Restore,
                    contentDescription = stringResource(R.string.restore_account_backup),
                )
            },
            title = { Text(text = stringResource(R.string.restore_account_backup)) },
            text = {
                Column {
                    Text(
                        text = stringResource(
                            R.string.backup_restore_summary,
                            preview.sourceAccountName,
                            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                                .format(Date(preview.exportedAtMillis)),
                            preview.groupCount,
                            preview.feedCount,
                            preview.articleStateCount,
                        )
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.backup_restore_merge_notice),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (preview.hasPreferences) {
                        Row(modifier = Modifier.padding(top = 10.dp)) {
                            Checkbox(
                                checked = restorePreferences,
                                onCheckedChange = { restorePreferences = it },
                            )
                            Text(
                                modifier = Modifier.padding(start = 4.dp, top = 12.dp),
                                text = stringResource(R.string.backup_restore_preferences),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.confirmImport(context, restorePreferences)
                    }
                ) {
                    Text(text = stringResource(R.string.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelImport) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun SettingItemForBackup(
    title: String,
    desc: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    me.ash.reader.ui.page.settings.SettingItem(
        title = title,
        desc = desc,
        icon = icon,
        enabled = enabled,
        onClick = onClick,
    )
}

private fun defaultBackupFileName(): String {
    val timestamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date())
    return "ReadYou-account-backup-$timestamp.json"
}
