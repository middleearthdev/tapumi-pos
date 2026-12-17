package id.tapumi.pos.register

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.tapumi.pos.designsystem.PosColors

/** Landscape register frame: catalog fills the left, the cart keeps a fixed width on the right (docs/ANDROID.md). */
@Composable
fun RegisterLayout(catalog: @Composable () -> Unit, cart: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxHeight()) { catalog() }
        VerticalDivider(color = PosColors.line)
        Box(Modifier.width(CART_WIDTH).fillMaxHeight()) { cart() }
    }
}

val CART_WIDTH = 440.dp
