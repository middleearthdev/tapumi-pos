package id.tapumi.pos.onboarding

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.sync.DevicePairing
import kotlinx.coroutines.launch

/** Set up device: scan the QR from backoffice → Devices, or type its 6-character code. */
@Composable
fun PairingScreen(
    onPair: suspend (String) -> DevicePairing.Outcome,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var cameraAllowed by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cameraAllowed = it }
    LaunchedEffect(Unit) { if (!cameraAllowed) askCamera.launch(Manifest.permission.CAMERA) }

    fun submit(raw: String) {
        val normalized = PairingCode.normalize(raw)
        if (busy || !PairingCode.isComplete(normalized)) {
            if (!busy) error = R.string.pairing_error_format
            return
        }
        busy = true
        error = null
        scope.launch {
            val outcome = onPair(normalized)
            busy = false
            error =
                when (outcome) {
                    DevicePairing.Outcome.Paired -> null
                    DevicePairing.Outcome.Offline -> R.string.pairing_error_offline
                    DevicePairing.Outcome.CodeNotFound -> R.string.pairing_error_not_found
                    DevicePairing.Outcome.TooManyAttempts -> R.string.pairing_error_rate_limited
                    is DevicePairing.Outcome.Failed -> R.string.pairing_error_failed
                }
        }
    }

    Row(modifier.fillMaxSize().padding(32.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().clip(MaterialTheme.shapes.large), contentAlignment = Alignment.Center) {
            if (cameraAllowed) {
                QrScanner(onText = { text -> PairingCode.fromQr(text)?.let { if (!busy) submit(it) } }, modifier = Modifier.fillMaxSize())
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.pairing_camera_off), style = MaterialTheme.typography.bodyLarge)
                    Button(onClick = {
                        askCamera.launch(Manifest.permission.CAMERA)
                    }) { Text(stringResource(R.string.pairing_allow_camera)) }
                }
            }
        }
        Column(Modifier.weight(1f).widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.pairing_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.pairing_steps), style = MaterialTheme.typography.bodyLarge)
            OutlinedTextField(
                value = code,
                // no case change while typing: rewriting IME text drops keystrokes; submit normalizes
                onValueChange = { code = it.take(PairingCode.LENGTH + 4) },
                label = { Text(stringResource(R.string.pairing_code_label)) },
                singleLine = true,
                enabled = !busy,
                isError = error != null,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submit(code) }),
                modifier = Modifier.fillMaxWidth()
            )
            error?.let { Text(stringResource(it), color = PosColors.unavailable, style = MaterialTheme.typography.bodyMedium) }
            Button(onClick = { submit(code) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                if (busy) {
                    CircularProgressIndicator(
                        Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(stringResource(R.string.pairing_connect))
                }
            }
            Text(stringResource(R.string.pairing_online_only), style = MaterialTheme.typography.bodySmall)
        }
    }
}
