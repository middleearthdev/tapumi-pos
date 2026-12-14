package id.tapumi.pos.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

enum class SettingsTab { Printer, Sync }

/** Settings shell: Back plus one tab per area; the content of each tab comes from the app. */
@Composable
fun SettingsScreen(
    tab: SettingsTab,
    onTab: (SettingsTab) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (SettingsTab) -> Unit
) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.settings_back)) }
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)
        }
        TabRow(selectedTabIndex = tab.ordinal, modifier = Modifier.padding(horizontal = 24.dp).width(360.dp)) {
            SettingsTab.entries.forEach { t ->
                val label = if (t == SettingsTab.Printer) R.string.tab_printer else R.string.tab_sync
                Tab(selected = tab == t, onClick = { onTab(t) }, text = { Text(stringResource(label)) })
            }
        }
        content(tab)
    }
}
