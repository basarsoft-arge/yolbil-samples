package com.basarsoft.connectedyolbil.traffic

// Rotada yaklaşılan trafik olayı için "Hâlâ var mı?" popup'ı ve tek seferlik mesajlar.
// Yeni durum bildirimi uygulamanın Durum Bildir ekranından yapılır (MapIncidentComponents).

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.basarsoft.connectedyolbil.R
import com.basarsoft.yolbil.navigation.TrafficEventAlert
import com.basarsoft.yolbil.navigation.TrafficEventPopup
import com.basarsoft.yolbil.navigation.TrafficEventPopupActions

/**
 * Toast mesajları ve trafik olayı popup'larının kabı. Popup'ı ne zaman açıp kapatacağına SDK karar
 * verir (TrafficEventPopups); kap, yalnız popup kadar yer kaplar ki haritanın dokunuşlarını almasın.
 */
@Composable
fun TrafficEventsUi(visible: Boolean) {
    val context = LocalContext.current
    // Kart SDK'nın kabında ayrı bir ComposeView'dur; uygulamanın açık/koyu temasını buradan alır.
    val colors = MaterialTheme.colorScheme
    SideEffect { sheetColors.value = colors }
    val message = TrafficEventsController.message.value
    LaunchedEffect(message) {
        if (message != null) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            TrafficEventsController.message.value = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { FrameLayout(it).also(TrafficEventsController::attachPopupContainer) },
            update = { it.visibility = if (visible) View.VISIBLE else View.GONE },
            // Alttan açılan sheet: ekranın altına yaslanır, navigasyon çubuğunun boşluğunu kendisi doldurur.
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .wrapContentHeight()
        )
    }
    DisposableEffect(Unit) {
        onDispose { TrafficEventsController.attachPopupContainer(null) }
    }
}

/** Uygulama teması (TrafficEventsUi günceller); tema değişince açık kart da güncellenir. */
private val sheetColors = mutableStateOf<ColorScheme?>(null)

/** Kartta gösterilenler; SDK'nın uyarı nesnesi yalnız oluşturma/güncelleme anında okunur. */
internal data class TrafficAlertContent(
    val id: Long,
    @StringRes val titleRes: Int,
    val distanceMeters: Int,
    val canVote: Boolean,
    // Android Auto uyarı ikonu önem rengini buradan alır.
    val severity: String
) {
    companion object {
        fun of(alert: TrafficEventAlert): TrafficAlertContent {
            val event = alert.event
            return TrafficAlertContent(
                id = alert.id,
                titleRes = TrafficEventLabels.titleRes(event),
                distanceMeters = alert.remainingDistance.coerceAtLeast(0.0).toInt(),
                canVote = alert.canVote(),
                severity = event.severity
            )
        }
    }
}

/** Uygulamanın tüm olay türleri için SDK'ya verdiği ortak popup. */
internal class TrafficAlertPopup : TrafficEventPopup {
    override fun createView(context: Context, alert: TrafficEventAlert, actions: TrafficEventPopupActions): View {
        val content = mutableStateOf(TrafficAlertContent.of(alert))
        return ComposeView(context).apply {
            tag = content
            setContent {
                MaterialTheme(colorScheme = sheetColors.value ?: MaterialTheme.colorScheme) {
                    TrafficAlertBanner(content.value, actions)
                }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    override fun updateView(view: View, alert: TrafficEventAlert) {
        (view.tag as? MutableState<TrafficAlertContent>)?.value = TrafficAlertContent.of(alert)
    }
}

/** Rotada yaklaşılan olay: mesafe ve "Hâlâ var mı?" sorusu. */
@Composable
private fun TrafficAlertBanner(alert: TrafficAlertContent, actions: TrafficEventPopupActions) {
    // Yeni bir olaya yaklaşınca bir kez titret.
    val context = LocalContext.current
    LaunchedEffect(alert.id) {
        runCatching {
            val vibrator = context.getSystemService(android.os.Vibrator::class.java)
            vibrator?.vibrate(android.os.VibrationEffect.createOneShot(300, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
    // Yeni uyarı alttan kayarak açılır (her uyarı için kart yeniden oluşturulur).
    val appear = remember { MutableTransitionState(false) }.apply { targetState = true }
    val sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    // Her uyarıda aynı, temaya uyan sabit renkler.
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(visibleState = appear, enter = slideInVertically { it } + fadeIn()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(12.dp, sheet)
                .background(colors.surface, sheet)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
        ) {
            // Sheet tutamacı
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .background(colors.onSurfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("!", color = colors.primary, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(alert.titleRes), color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (alert.distanceMeters > 0) stringResource(R.string.txt_traffic_alert_ahead, alert.distanceMeters)
                        else stringResource(R.string.txt_traffic_alert_here),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                TextButton(onClick = { actions.dismiss() }) {
                    Text(stringResource(R.string.txt_close), color = colors.primary)
                }
            }
            if (alert.canVote) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.txt_traffic_alert_question), color = colors.onSurface, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { actions.vote(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                        modifier = Modifier.weight(1f)
                    ) { Text(stringResource(R.string.txt_traffic_alert_yes)) }
                    OutlinedButton(
                        onClick = { actions.vote(false) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                        modifier = Modifier.weight(1f)
                    ) { Text(stringResource(R.string.txt_traffic_alert_no)) }
                }
            }
        }
    }
}
