package com.basarsoft.connectedyolbil.ui.components

// Arayuz katmaninda tekrar kullanilan kucuk yardimci bilesen ve fonksiyonlari icerir.

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import kotlinx.coroutines.delay
import androidx.compose.ui.res.stringResource

@Composable
fun PermissionBanner(
    visible: Boolean,
    message: String = stringResource(R.string.txt_permission_banner_default),
    modifier: Modifier = Modifier,
    topMarginDp: Int = 32,
    autoDismissMs: Long = 3500,
    showCloseButton: Boolean = true,
    onDismiss: () -> Unit = {}
) {
    val shape = RoundedCornerShape(14.dp)

    if (visible && autoDismissMs > 0) {
        LaunchedEffect(key1 = visible) {
            delay(autoDismissMs)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = tween(280),
            initialOffsetY = { fullHeight -> -fullHeight }
        ) + fadeIn(animationSpec = tween(280)),
        exit = slideOutVertically(
            animationSpec = tween(250),
            targetOffsetY = { fullHeight -> -fullHeight }
        ) + fadeOut(animationSpec = tween(250))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
            modifier = modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = topMarginDp.dp)
                .background(color = colorResource(R.color.primaryBlue), shape = shape)
                .border(width = 1.dp, color = Color(0x26FFFFFF), shape = shape)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Icon(
                painter = painterResource(id = android.R.drawable.ic_dialog_alert),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )

            Spacer(modifier = Modifier.size(8.dp))

            Text(
                text = message,
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Start,
                    letterSpacing = 0.02.sp
                ),
                color = Color.White,
                modifier = Modifier.weight(1f)
            )

            if (showCloseButton) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        painter = painterResource(id = android.R.drawable.ic_menu_close_clear_cancel),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
