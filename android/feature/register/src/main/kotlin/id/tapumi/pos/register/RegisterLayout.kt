package id.tapumi.pos.register

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Landscape register frame: catalog on the left, cart on the right (~38%, docs/ANDROID.md). */
@Composable
fun RegisterLayout(catalog: @Composable () -> Unit, cart: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxSize()) {
        Box(Modifier.weight(0.62f).fillMaxHeight()) { catalog() }
        Box(Modifier.weight(0.38f).fillMaxHeight().fillMaxWidth()) { cart() }
    }
}
