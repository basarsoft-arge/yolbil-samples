package com.basarsoft.connectedyolbil.auto.ui

// Android Auto arayuzunde kullanilan ekran composable ve ekran siniflarini icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.IconCompat
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.screens.map.components.getDefaultCategories
import com.basarsoft.connectedyolbil.auto.map.drawPoiDatasAA
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.navigationui.modal.Poi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AAPoiPickerScreen(
    carContext: CarContext,
    private val mapViewModel: MapViewModel,
    private val mapSettingsViewModel: MapSettingsViewModel,
    private val fetchPoiResults: suspend (
        String,
        Int,
        (List<Poi>) -> Unit,
        MapViewModel,
        MapSettingsViewModel
    ) -> Unit
) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun tintedCarIcon(resId: Int, color: Int): CarIcon {
        val drawable = carContext.getDrawable(resId)?.mutate()
        drawable?.setTint(color)

        val sizePx = carContext.resources.displayMetrics.density.times(96).toInt()
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable?.setBounds(0, 0, sizePx, sizePx)
        drawable?.draw(canvas)

        return CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build()
    }


    override fun onGetTemplate(): Template {
        val categories = getDefaultCategories(mapSettingsViewModel)

        // Grid görünüm: büyük, kolay dokunulur öğeler
        val grid = ItemList.Builder().apply {
            categories.forEach { cat ->
                val item = GridItem.Builder()
                    .setTitle(cat.label)
                    .setImage(tintedCarIcon(cat.iconResId, cat.backgroundColor.toArgb()))
                    .setOnClickListener {
                            // Overlay'leri ilk çizimde güvenceye al (AA görünürlüğü)
                            runCatching {
                                if (mapViewModel.runtime.mapViewAA != null) {
                                    com.basarsoft.connectedyolbil.auto.map.attachOverlaysToAA(
                                        mapViewModel.runtime.mapViewAA!!,
                                        carContext,
                                        mapViewModel,
                                        mapSettingsViewModel
                                    )
                                }
                            }
                            // Kategori seçildi: ikon ve renkleri ayarla, POI'leri getir ve AA'ya/telefona çiz
                            mapViewModel.clusterIconResId.value = cat.iconResId
                            mapViewModel.selectedCategoryColor.value = cat.backgroundColor

                            scope.launch {
                                try {
                                    fetchPoiResults(cat.catId, cat.iconResId, { poiList ->
                                        scope.launch {
                                            // AA çizimi fetchPoiResults içinde yönetiliyor (pending + attach + draw)
                                            // Sonuç durumuna göre mesaj
                                            if (poiList.isEmpty()) {
                                                CarToast.makeText(
                                                    carContext,
                                                    carContext.getString(R.string.txt_start_poi_list, cat.label),
                                                    CarToast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                CarToast.makeText(
                                                    carContext,
                                                    carContext.getString(R.string.txt_poi_loaded, cat.label),
                                                    CarToast.LENGTH_SHORT
                                                ).show()

                                            }
                                            screenManager.pop()
                                        }
                                    }, mapViewModel, mapSettingsViewModel)
                                } catch (_: Exception) {
                                    CarToast.makeText(
                                        carContext,
                                        carContext.getString(R.string.txt_poi_not_loaded),
                                        CarToast.LENGTH_SHORT
                                    ).show()                                }
                            }
                    }
                    .build()
                addItem(item)
            }
        }.build()

        return GridTemplate.Builder()
            .setSingleList(grid)
            .setTitle(carContext.getString(R.string.app_name))
            .setHeaderAction(Action.BACK)
            .build()
    }
}
