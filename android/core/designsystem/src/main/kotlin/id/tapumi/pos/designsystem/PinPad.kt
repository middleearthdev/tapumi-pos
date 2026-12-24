package id.tapumi.pos.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Six dots and a large keypad; digits never appear on screen. Shared by staff sign-in and manager approval. */
@Composable
fun PinPad(
    length: Int,
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    keyWidth: Dp = 96.dp,
    keyHeight: Dp = 72.dp
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.width(keyWidth * 3)) {
            Box(Modifier.weight(1f))
            repeat(PIN_LENGTH) { i ->
                Box(
                    Modifier
                        .size(20.dp)
                        .border(2.dp, PosColors.primary, CircleShape)
                        .background(if (i < length) PosColors.primary else Color.White, CircleShape)
                )
            }
            Box(Modifier.weight(1f))
        }
        Box(Modifier.size(4.dp))
        listOf("123", "456", "789", "C0<").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { key ->
                    PadKey(
                        label =
                        when (key) {
                            'C' -> "Clear"
                            '<' -> "⌫"
                            else -> key.toString()
                        },
                        onClick = {
                            when (key) {
                                'C' -> onClear()
                                '<' -> onBackspace()
                                else -> onDigit(key)
                            }
                        },
                        enabled = enabled,
                        height = keyHeight,
                        modifier = Modifier.width(keyWidth)
                    )
                }
            }
        }
    }
}

const val PIN_LENGTH = 6
