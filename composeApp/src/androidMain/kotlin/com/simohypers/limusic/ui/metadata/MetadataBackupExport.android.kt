package com.simohypers.limusic.ui.metadata

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.simohypers.limusic.domain.data.model.metadata.*
import kotlinx.coroutines.*
import limusic.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
actual fun MetadataBackupExport(mirror: MirrorDisplay) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var frozen by remember { mutableStateOf<MirrorDisplay?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Boolean?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val snapshot = frozen
        frozen = null
        if (uri != null && snapshot != null) {
            busy = true
            scope.launch {
                try {
                    result = withContext(Dispatchers.IO) {
                        val value = MetadataSnapshot("limusic-plus-metadata", 1, 0,
                            snapshot.tracks.map { MetadataMirrorRow(it.key, it.value) },
                            snapshot.covers.map { MetadataArtworkRow(it.key, it.value) })
                        val json = encodePortableMetadataBackup(value)
                        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.encodeToByteArray()) } != null
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { result = false }
                finally { busy = false }
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        TextButton(enabled = mirror.revision.isNotBlank() && !busy && frozen == null, onClick = {
            frozen = mirror; result = null
            launcher.launch("limusic-plus-metadata.json")
        }) { Text(stringResource(Res.string.metadata_backup_export)) }
        Text(stringResource(Res.string.metadata_backup_export_hint), style = MaterialTheme.typography.bodySmall)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        result?.let { ok -> Text(stringResource(if (ok) Res.string.metadata_backup_ok else Res.string.metadata_backup_error),
            style = MaterialTheme.typography.bodySmall, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
    }
}
