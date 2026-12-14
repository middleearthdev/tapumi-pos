package id.tapumi.pos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.PosTheme
import id.tapumi.pos.register.counter.CounterRegisterScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val outlets = (application as PosApplication).database.outletSettings()
        setContent {
            PosTheme {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val outlet by outlets.observe().collectAsStateWithLifecycle(initialValue = null)
                    EditionShell(outlet)
                }
            }
        }
    }
}

/** Opens only the register of the outlet's edition; other editions never render (docs/ANDROID.md). */
@Composable
private fun EditionShell(outlet: OutletSettingsEntity?) {
    when (outlet?.edition) {
        null -> EmptyState(stringResource(R.string.setup_title), stringResource(R.string.setup_message))
        "counter" -> CounterRegisterScreen(outletName = outlet.name)
        else -> EmptyState(stringResource(R.string.edition_unsupported_title), stringResource(R.string.edition_unsupported_message))
    }
}
