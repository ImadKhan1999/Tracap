package com.tracap.app.ui.brand

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tracap.app.R
import com.tracap.app.ui.theme.CyberMint
import com.tracap.app.ui.theme.DeepVoid
import com.tracap.app.ui.theme.TextPrimary
import com.tracap.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay

private const val TELEGRAM_URL = "https://t.me/ImadLabs"

fun openImadLabsTelegram(context: Context) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_URL))) }
}

private fun wordmark(prefix: String = ""): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = TextSecondary)) { append(prefix) }
    withStyle(SpanStyle(color = TextPrimary)) { append("Imad") }
    withStyle(SpanStyle(color = CyberMint)) { append("Labs") }
}

/** The ImadLabs symbol with its wordmark. */
@Composable
fun ImadLabsMark(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.imadlabs_symbol), contentDescription = null, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(8.dp))
        Text(wordmark(), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** Opening screen: the Tracap icon and "by ImadLabs", fading into the app. */
@Composable
fun SplashOverlay(onFinished: () -> Unit) {
    val appear = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(450))
        delay(650)
        fade.animateTo(0f, tween(300))
        onFinished()
    }
    Box(Modifier.fillMaxSize().alpha(fade.value).background(DeepVoid), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painterResource(R.drawable.tracap_logo), contentDescription = null,
                modifier = Modifier.size(140.dp).scale(0.8f + 0.2f * appear.value).alpha(appear.value),
            )
            Spacer(Modifier.height(12.dp))
            Text("Tracap", color = TextPrimary, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
            Text(wordmark("by "), Modifier.alpha(appear.value), fontWeight = FontWeight.SemiBold)
        }
    }
}
