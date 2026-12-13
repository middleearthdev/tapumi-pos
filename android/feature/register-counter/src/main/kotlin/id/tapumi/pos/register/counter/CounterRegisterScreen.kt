package id.tapumi.pos.register.counter

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.register.RegisterLayout

/** Counter edition: order and pay first (docs/MARKET_RESEARCH.md §5); catalog and cart arrive in P2. */
@Composable
fun CounterRegisterScreen(outletName: String, modifier: Modifier = Modifier) {
    RegisterLayout(
        modifier = modifier,
        catalog = { EmptyState(outletName, stringResource(R.string.counter_catalog_empty)) },
        cart = { EmptyState(stringResource(R.string.counter_cart_title), stringResource(R.string.counter_cart_empty)) }
    )
}
