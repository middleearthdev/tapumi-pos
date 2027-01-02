package id.tapumi.pos.onboarding

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import id.tapumi.pos.designsystem.NoticeBar
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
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

    Row(modifier.fillMaxSize().background(PosColors.surface)) {
        Box(
            Modifier.weight(1f).fillMaxHeight().padding(32.dp).clip(RoundedCornerShape(28.dp)).background(PosColors.ink),
            contentAlignment = Alignment.Center
        ) {
            if (cameraAllowed) {
                QrScanner(onText = { text -> PairingCode.fromQr(text)?.let { if (!busy) submit(it) } }, modifier = Modifier.fillMaxSize())
                Box(Modifier.size(280.dp).border(4.dp, PosColors.highlight, RoundedCornerShape(24.dp)))
                Text(
                    stringResource(R.string.pairing_scan_hint),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp)
                        .background(Color(0x99000000), RoundedCornerShape(50)).padding(horizontal = 18.dp, vertical = 8.dp)
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(PosIcons.Scan, contentDescription = null, tint = Color.White, modifier = Modifier.size(64.dp))
                    Text(
                        stringResource(R.string.pairing_camera_off),
                        color = Color.White,
                        fontSize = 17.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 360.dp)
                    )
                    Button(
                        onClick = { askCamera.launch(Manifest.permission.CAMERA) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.highlight, contentColor = PosColors.onHighlight),
                        modifier = Modifier.height(52.dp)
                    ) { Text(stringResource(R.string.pairing_allow_camera), fontWeight = FontWeight.Bold) }
                }
            }
        }
        Column(
            Modifier.width(560.dp).fillMaxHeight().background(Color.White).padding(horizontal = 48.dp, vertical = 40.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
        ) {
            Box(Modifier.size(56.dp).background(PosColors.highlight, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Text("T", color = PosColors.onHighlight, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
            }
            Text(stringResource(R.string.pairing_title), fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.ink)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(R.string.pairing_step1, R.string.pairing_step2, R.string.pairing_step3).forEachIndexed { i, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(30.dp).background(PosColors.primaryTint, CircleShape), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", color = PosColors.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(stringResource(step), fontSize = 16.sp, color = PosColors.ink, lineHeight = 21.sp)
                    }
                }
            }
            OutlinedTextField(
                value = code,
                // no case change while typing: rewriting IME text drops keystrokes; submit normalizes
                onValueChange = { code = it.take(PairingCode.LENGTH + 4) },
                label = { Text(stringResource(R.string.pairing_code_label)) },
                singleLine = true,
                enabled = !busy,
                isError = error != null,
                shape = RoundedCornerShape(14.dp),
                textStyle = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp, color = PosColors.ink),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submit(code) }),
                modifier = Modifier.fillMaxWidth()
            )
            error?.let { NoticeBar(stringResource(it), PillTone.Danger) }
            Button(
                onClick = { submit(code) },
                enabled = !busy,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(60.dp)
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text(stringResource(R.string.pairing_connect), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PosIcons.Sync, contentDescription = null, tint = PosColors.muted, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.pairing_online_only), fontSize = 14.sp, color = PosColors.muted, lineHeight = 19.sp)
            }
        }
    }
}
