

// Uygulama genelinde kullanilan temel domain ve UI model tanimlarini icerir.
package com.basarsoft.connectedyolbil.model

import androidx.compose.ui.graphics.Color


data class CategoryItem(
    val iconResId: Int,
    val label: String,
    val catId: String,
    val onClick: () -> Unit,
    val backgroundColor: Color,
)
