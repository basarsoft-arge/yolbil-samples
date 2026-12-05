package com.basarsoft.connectedyolbil.screens.map.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel

data class BetterRouteOffer(val id: Int, val savingsSeconds: Double)

object BetterRoutePromptState {
    var offer by mutableStateOf<BetterRouteOffer?>(null)
        private set

    private var nextId = 0

    fun show(savingsSeconds: Double) {
        offer = BetterRouteOffer(++nextId, savingsSeconds)
    }

    fun hide() {
        offer = null
    }
}

@Composable
fun BetterRoutePrompt(
    mapViewModel: MapViewModel,
    visible: Boolean = true
) {
    val offer = BetterRoutePromptState.offer ?: return
    val navigationUsage = mapViewModel.runtime.navigationUsage ?: return
    var handled by remember(offer.id) { mutableStateOf(false) }
    val timeoutProgress = remember(offer.id) { Animatable(0f) }

    LaunchedEffect(offer.id) {
        timeoutProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(BETTER_ROUTE_OFFER_TIMEOUT_MILLIS.toInt(), easing = LinearEasing)
        )
        // Süre doldu: öneri kabul edilmez, çarpıya basılmış gibi kapanır; mevcut rota sürer.
        if (!handled) {
            handled = true
            navigationUsage.dismissBetterRoute()
        }
    }

    // PiP'te karti cizme; yukaridaki sayaç ve otomatik kapanma akisi devam etsin.
    if (!visible) return

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = Color.White,
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (offer.savingsSeconds > 0) {
                                stringResource(
                                    R.string.better_route_found_with_savings,
                                    formatBetterRouteSavings(offer.savingsSeconds)
                                )
                            } else {
                                stringResource(R.string.better_route_found)
                            },
                            color = Color(0xFF111827),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.better_route_prompt_description),
                            color = Color(0xFF6B7280),
                            fontSize = 13.sp
                        )
                    }
                    // Kapat (X): teklifi kabul etmeden kapatır; mevcut rota sürer. Çevresindeki halka
                    // 15 sn'de dolar; süre bitince öneri çarpıya basılmış gibi kapanır.
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color(0xFFF3F4F6), CircleShape)
                            .drawWithContent {
                                drawContent()
                                val stroke = 3.dp.toPx()
                                drawArc(
                                    color = Color(0xFF374151),
                                    startAngle = -90f,
                                    sweepAngle = 360f * timeoutProgress.value.coerceIn(0f, 1f),
                                    useCenter = false,
                                    topLeft = Offset(stroke / 2, stroke / 2),
                                    size = Size(size.width - stroke, size.height - stroke),
                                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                                )
                            }
                            .clip(CircleShape)
                            .clickable {
                                if (!handled) {
                                    handled = true
                                    navigationUsage.dismissBetterRoute()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.txt_close),
                            tint = Color(0xFF374151),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PromptButton(
                        text = stringResource(R.string.better_route_reject),
                        background = Color(0xFFF3F4F6),
                        textColor = Color(0xFF374151),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (!handled) {
                            handled = true
                            navigationUsage.dismissBetterRoute()
                        }
                    }
                    PromptButton(
                        text = stringResource(R.string.better_route_accept),
                        background = Color(0xFF0A3D91),
                        textColor = Color.White,
                        modifier = Modifier.weight(1.4f)
                    ) {
                        if (!handled) {
                            handled = true
                            BetterRoutePromptState.hide()
                            navigationUsage.acceptBetterRoute()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PromptButton(
    text: String,
    background: Color,
    textColor: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(52.dp)
            .background(background, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = textColor, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
