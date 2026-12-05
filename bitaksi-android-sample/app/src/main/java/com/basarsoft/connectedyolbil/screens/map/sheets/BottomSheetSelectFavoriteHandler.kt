package com.basarsoft.connectedyolbil.screens.map.sheets

// Haritadan seçilen noktayı favori olarak kaydetme onay sheet'ini içerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.logic.LifecycleAwareBackHandler
import com.basarsoft.connectedyolbil.screens.map.logic.stopNavigationAndClearData
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel

class BottomSheetSelectFavoriteHandler(
    private val addressText: String,
    private var saveFavorite: () -> Unit,
    private var mapViewModel: MapViewModel
) {
    @Composable
    fun BottomSheetContent() {
        LifecycleAwareBackHandler(
            enabled = true, onBack = {
                stopNavigationAndClearData(mapViewModel)
                mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                mapViewModel.isSelectingFavoriteLocation.value = false
            })
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(LocalConfiguration.current.screenHeightDp.dp / 5)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally, // Elemanları yatayda ortala
                verticalArrangement = Arrangement.SpaceBetween // Elemanlar arasında eşit boşluk bırak
            ) {
                // Üstte biraz boşluk
                Spacer(modifier = Modifier.height(4.dp))

                // Ana başlık metni
                Text(
                    text = stringResource(R.string.msg_tap_on_the_map),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center // Text'i yatayda ortala
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Alt başlık metni
                Text(
                    text = addressText,
                    color = Color.Gray,
                    fontWeight = FontWeight.Normal,
                    fontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center // Text'i yatayda ortala
                )

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = {
                        saveFavorite()
                    },
                    enabled = mapViewModel.favoriteAddress.value != null,
                    modifier = Modifier
                        .fillMaxWidth(0.6f) // Buton genişliği %80 olacak şekilde ayarlandı
                        .align(Alignment.CenterHorizontally) // Yatayda ortala
                        .clip(RoundedCornerShape(18.dp))
                        .padding(bottom = 4.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        backgroundColor = MaterialTheme.colorScheme.primary, // Butonun arka plan rengi
                        contentColor = MaterialTheme.colorScheme.onPrimary // Buton içeriği (text) rengi
                    )
                ) {
                    Text(
                        text = stringResource(R.string.txt_ok),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(16.dp)) // Alt tarafta boşluk
            }
        }

    }
}
