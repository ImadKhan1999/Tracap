package com.tracap.app.ui.viewers

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tracap.app.ui.theme.MonoTextStyle
import com.tracap.core.util.BodyFormat

@Composable
fun HexViewer(body: ByteArray, modifier: Modifier = Modifier) {
    val text = remember(body) { BodyFormat.toHex(body) }
    SelectionContainer {
        Text(
            text = text,
            style = MonoTextStyle,
            modifier = modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
        )
    }
}
