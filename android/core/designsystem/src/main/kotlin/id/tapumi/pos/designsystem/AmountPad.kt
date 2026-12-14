package id.tapumi.pos.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Whole-rupiah keypad: digits, 000 and backspace; the value is a Long, never a float (CLAUDE.md rule 1). */
@Composable
fun AmountPad(
    value: Long,
    onChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
    max: Long = 999_999_999_999L
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("123", "456", "789", "K0<").forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    FilledTonalButton(
                        onClick = {
                            val next =
                                when (key) {
                                    '<' -> value / 10
                                    'K' -> value * 1000
                                    else -> value * 10 + (key - '0')
                                }
                            if (next <= max) onChange(next)
                        },
                        modifier = Modifier.weight(1f).height(64.dp)
                    ) {
                        Text(
                            when (key) {
                                'K' -> "000"
                                '<' -> "⌫"
                                else -> key.toString()
                            },
                            fontSize = 24.sp
                        )
                    }
                }
            }
        }
    }
}
