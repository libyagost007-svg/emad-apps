package com.statusmonitor.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.statusmonitor.app.R
import com.statusmonitor.app.core.model.ServiceStatus
import com.statusmonitor.app.ui.theme.StatusColors

@Composable
fun StatusBadge(status: ServiceStatus, modifier: Modifier = Modifier) {
    val color: Color = when (status) {
        ServiceStatus.ONLINE -> StatusColors.online()
        ServiceStatus.OFFLINE -> StatusColors.offline()
        ServiceStatus.UNKNOWN -> StatusColors.unknown()
    }
    val label = when (status) {
        ServiceStatus.ONLINE -> stringResource(R.string.status_online)
        ServiceStatus.OFFLINE -> stringResource(R.string.status_offline)
        ServiceStatus.UNKNOWN -> stringResource(R.string.status_unknown)
    }
    Box(
        modifier = modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text = label, color = color, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    }
}
