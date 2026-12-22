package com.tracap.app.ui.viewers

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.tracap.app.ui.theme.MonoTextStyle
import com.tracap.app.util.Pretty
import com.tracap.core.util.BodyFormat

/**
 * Smart body viewer: classifies the body by content type and renders the appropriate
 * viewer (JSON, XML, HTML source/preview, image, hex, protobuf, form, plain text).
 */
@Composable
fun BodyViewer(contentType: String?, body: ByteArray?, modifier: Modifier = Modifier) {
    if (body == null || body.isEmpty()) {
        Text("No body", modifier = modifier.padding(12.dp))
        return
    }
    val kind = remember(contentType, body) { BodyFormat.classify(contentType, body) }
    when (kind) {
        BodyFormat.Kind.IMAGE -> AsyncImage(
            model = java.nio.ByteBuffer.wrap(body),
            contentDescription = "image body",
            modifier = modifier.fillMaxWidth(),
        )
        BodyFormat.Kind.JSON -> MonoBlock(Pretty.json(body.toString(Charsets.UTF_8)), modifier)
        BodyFormat.Kind.XML -> MonoBlock(Pretty.xml(body.toString(Charsets.UTF_8)), modifier)
        BodyFormat.Kind.FORM_URLENCODED -> MonoBlock(Pretty.formUrlEncoded(body.toString(Charsets.UTF_8)), modifier)
        BodyFormat.Kind.HTML -> HtmlViewer(body.toString(Charsets.UTF_8), modifier)
        BodyFormat.Kind.PROTOBUF, BodyFormat.Kind.BINARY -> MonoBlock(BodyFormat.toHex(body), modifier)
        BodyFormat.Kind.MULTIPART, BodyFormat.Kind.TEXT -> MonoBlock(body.toString(Charsets.UTF_8), modifier)
    }
}

@Composable
private fun MonoBlock(text: String, modifier: Modifier = Modifier) {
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

@Composable
private fun HtmlViewer(html: String, modifier: Modifier = Modifier) {
    var showSource by remember { mutableStateOf(true) }
    Column(modifier) {
        AssistChip(
            onClick = { showSource = !showSource },
            label = { Text(if (showSource) "Showing source — tap for text" else "Showing text — tap for source") },
            modifier = Modifier.padding(start = 12.dp, top = 8.dp),
        )
        val rendered = if (showSource) html else stripTags(html)
        MonoBlock(rendered)
    }
}

private fun stripTags(html: String): String =
    html.replace(Regex("<script[\\s\\S]*?</script>"), "")
        .replace(Regex("<style[\\s\\S]*?</style>"), "")
        .replace(Regex("<[^>]+>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
