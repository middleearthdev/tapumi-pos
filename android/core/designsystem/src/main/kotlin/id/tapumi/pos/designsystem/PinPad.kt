package id.tapumi.pos.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Six dots and a large keypad; digits never appear on screen. Shared by staff sign-in and manager approval. */
@Composable
fun PinPad(
    length: Int,
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(PIN_LENGTH) { i ->
                Box(
                    Modifier
                        .size(18.dp)
                        .border(2.dp, PosColors.primary, CircleShape)
                        .background(if (i < length) PosColors.primary else PosColors.surface, CircleShape)
                )
            }
        }
        val rows = listOf("123", "456", "789", "C0<")
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { key ->
                    FilledTonalButton(
                        onClick = {
                            when (key) {
                                'C' -> onClear()
                                '<' -> onBackspace()
                                else -> onDigit(key)
                            }
                        },
                        enabled = enabled,
                        modifier = Modifier.size(width = 96.dp, height = 72.dp)
                    ) {
                        Text(
                            when (key) {
                                'C' -> "Clear"
                                '<' -> "⌫"
                                else -> key.toString()
                            },
                            fontSize = if (key.isDigit()) 28.sp else 18.sp
                        )
                    }
                }
            }
        }
    }
}

const val PIN_LENGTH = 6
