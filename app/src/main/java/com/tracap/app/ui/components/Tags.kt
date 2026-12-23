package com.tracap.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tracap.app.ui.theme.MethodDelete
import com.tracap.app.ui.theme.MethodGet
import com.tracap.app.ui.theme.MethodOther
import com.tracap.app.ui.theme.MethodPatch
import com.tracap.app.ui.theme.MethodPost
import com.tracap.app.ui.theme.MethodPut
import com.tracap.app.ui.theme.StatusWarning
import com.tracap.app.ui.theme.StatusSuccess
import com.tracap.app.ui.theme.StatusError

fun methodColor(method: String): Color = when (method.uppercase()) {
    "GET" -> MethodGet
    "POST" -> MethodPost
    "PUT" -> MethodPut
    "DELETE" -> MethodDelete
    "PATCH" -> MethodPatch
    else -> MethodOther
}

fun statusColor(code: Int): Color = when (code) {
    in 200..299 -> StatusSuccess
    in 300..399 -> StatusWarning
    in 400..599 -> StatusError
    else -> MethodOther
}

@Composable
fun MethodTag(method: String, modifier: Modifier = Modifier) {
    Text(
        text = method.uppercase(),
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(methodColor(method))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun StatusTag(code: Int, modifier: Modifier = Modifier) {
    val label = if (code == 0) "—" else code.toString()
    Text(
        text = label,
        color = if (code == 0) MaterialTheme.colorScheme.onSurfaceVariant else statusColor(code),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier,
    )
}
