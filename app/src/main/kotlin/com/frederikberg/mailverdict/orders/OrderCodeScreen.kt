package com.frederikberg.mailverdict.orders

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.OrderFactOut
import com.frederikberg.mailverdict.kit.orders.BrightnessHold
import com.frederikberg.mailverdict.kit.orders.displayLabel
import com.frederikberg.mailverdict.kit.session.Connection

/** One code of an order, from the store the detail shares, so it opens from the offline copy too. */
@Composable
fun OrderCodeRoute(
    graph: AppGraph,
    connection: Connection,
    orderId: String,
    factId: String,
    onClose: () -> Unit,
) {
    val store = remember(connection, orderId) { graph.orderDetailStore(connection, orderId) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { if (store.state.value.order == null) store.load() }
    val fact = state.order?.facts?.firstOrNull { it.id == factId }
    if (fact == null) {
        Box(Modifier.fillMaxSize().background(Color.White))
        return
    }
    OrderCodeScreen(fact, state.order?.merchant, store::codeImage, onClose)
}

/**
 * One code as large as the screen allows, on white, at full brightness with the screen kept on: what a
 * person holds up to a scanner. The brightness they had comes back when the code goes away.
 */
@Composable
fun OrderCodeScreen(
    fact: OrderFactOut,
    merchant: String?,
    codeImage: suspend (OrderFactOut) -> ByteArray?,
    onClose: () -> Unit,
) {
    FullBrightness()
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.White).testTag(OrdersTags.CODE_SCREEN)) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(fact.displayLabel, style = MaterialTheme.typography.titleLarge, color = Color.Black)
            merchant?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.DarkGray) }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight)
                Box(Modifier.size(side), contentAlignment = Alignment.Center) {
                    CodeImage(fact, codeImage, failedText = stringResource(R.string.orders_code_failed))
                }
            }
            val printed = fact.code?.payloadText?.takeIf { it.isNotEmpty() } ?: fact.value.takeIf { it.isNotEmpty() }
            printed?.let {
                SelectionContainer {
                    Text(
                        it,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        color = Color.Black,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        IconButton(
            onClick = onClose,
            modifier =
                Modifier
                    .align(
                        Alignment.TopEnd,
                    ).safeDrawingPadding()
                    .padding(8.dp)
                    .testTag(OrdersTags.CODE_CLOSE),
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(R.string.orders_code_close),
                tint = Color.Black,
            )
        }
    }
}

/**
 * Raises this window to full brightness and keeps the screen on while composed, then puts back what the
 * window had. Window settings, so the system's own brightness is never touched and leaving the app ends
 * them by itself.
 */
@Composable
private fun FullBrightness() {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        val window = activity.window
        val hold = BrightnessHold()
        val attributes = window.attributes
        hold.engage(attributes.screenBrightness)?.let {
            attributes.screenBrightness = it
            window.attributes = attributes
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            hold.release()?.let { previous ->
                window.attributes = window.attributes.also { it.screenBrightness = previous }
            }
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
