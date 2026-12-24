package id.tapumi.pos.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Nothing to show yet: an icon, a short title and one helpful sentence. */
@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon?.let {
            Box(Modifier.size(88.dp).background(PosColors.primaryTint, CircleShape), contentAlignment = Alignment.Center) {
                Icon(it, contentDescription = null, tint = PosColors.primary, modifier = Modifier.size(40.dp))
            }
        }
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = PosColors.ink, textAlign = TextAlign.Center)
        Text(
            message,
            modifier = Modifier.widthIn(max = 460.dp),
            fontSize = 16.sp,
            lineHeight = 22.sp,
            color = PosColors.muted,
            textAlign = TextAlign.Center
        )
    }
}
