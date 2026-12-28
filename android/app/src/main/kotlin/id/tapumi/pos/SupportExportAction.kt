package id.tapumi.pos

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import id.tapumi.pos.settings.ExportState
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SupportExportAction(
    val state: ExportState,
    val start: () -> Unit
)

/** Asks where to save with the system file picker (no storage permission, works offline), then writes the encrypted export. */
@Composable
fun rememberSupportExport(app: PosApplication): SupportExportAction {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(ExportState.Idle) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            state = ExportState.Working
            scope.launch {
                state =
                    try {
                        val file = app.supportExport.build()
                        withContext(Dispatchers.IO) {
                            val out = app.contentResolver.openOutputStream(uri) ?: throw IOException("no stream")
                            out.use { it.write(file) }
                        }
                        ExportState.Saved
                    } catch (_: IOException) {
                        ExportState.Failed
                    } catch (_: SecurityException) {
                        ExportState.Failed
                    }
            }
        }
    return SupportExportAction(state) { scope.launch { picker.launch(app.supportExport.fileName()) } }
}
