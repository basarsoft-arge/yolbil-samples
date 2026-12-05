package com.basarsoft.connectedyolbil.infrastructure.runtime.measurement

// Olcum moduna ait runtime ve kontrol yardimcilarini icerir.

import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.ui.MapClickInfo
import com.basarsoft.yolbil.ui.MapEventListener
import com.basarsoft.yolbil.ui.MapMeasureTool
import com.basarsoft.yolbil.ui.MeasureMode as SdkMeasureMode
import com.basarsoft.yolbil.datasources.LocalVectorDataSource
import java.util.Locale
import kotlin.math.roundToLong
import com.basarsoft.connectedyolbil.R

// Ölçüm modunun tüm SDK bağımlı akışını burada toplar.
// Böylece ViewModel yalnızca state tutar; MapMeasureTool, layer ve stil kurulumları runtime katmanında kalır.
object MapMeasurementController {
    fun activate(mapViewModel: MapViewModel, mode: Enums.MeasureMode) {
        val runtime = mapViewModel.runtime
        // Harita henüz hazır değilse isteği beklemeye alıyoruz; ekran hazır olduğunda tekrar denenir.
        val mapView = runtime.mapView ?: run {
            mapViewModel.pendingMeasureMode.value = mode
            return
        }

        if (mode == Enums.MeasureMode.NONE) {
            deactivate(mapViewModel)
            return
        }

        mapViewModel.suppressAutoSearchSheet.value = true
        mapViewModel.activeMeasureMode.value = mode

        val dataSource = (runtime.measureDataSource ?: LocalVectorDataSource(EPSG4326())).also {
            // Ölçüm sırasında oluşan nokta/çizgi/polygon verisini taşıyan kaynak.
            runtime.measureDataSource = it
        }
        val layer = (runtime.measureLayer ?: VectorLayer(dataSource)).also {
            // Ölçüm elemanlarını haritaya basan layer.
            runtime.measureLayer = it
        }
        runCatching { mapView.layers?.add(layer) }

        val tool = (runtime.measureTool ?: MapMeasureTool(dataSource, EPSG4326())).also {
            // SDK'nın gerçek ölçüm motoru.
            runtime.measureTool = it
        }

        // Nokta, çizgi, etiket ve alan görselleri SDK varsayılanlarından gelir (Yol Bil V2 tasarımı).

        val sdkMode = when (mode) {
            Enums.MeasureMode.DISTANCE -> SdkMeasureMode.MEASURE_DISTANCE
            Enums.MeasureMode.AREA -> SdkMeasureMode.MEASURE_AREA
            Enums.MeasureMode.NONE -> null
        }
        if (sdkMode != null) {
            tool.startMeasurement(sdkMode)
        }

        if (runtime.measureEventListener == null) {
            runtime.measureEventListener = object : MapEventListener() {
                // Ölçüm modunda tıklamaları standart harita davranışından ayırıp ölçüm akışına yönlendirir.
                override fun onMapClicked(mapClickInfo: MapClickInfo) {
                    handleMapClick(mapViewModel, mapClickInfo)
                }
            }
        }
        if (runtime.measurePrevEventListener == null) {
            // Ölçüm bitince eski dinleyiciyi geri yüklemek için önceki listener saklanır.
            runtime.measurePrevEventListener = mapView.mapEventListener
        }
        mapView.mapEventListener = runtime.measureEventListener

        mapViewModel.pendingMeasureMode.value = Enums.MeasureMode.NONE
        updateUi(mapViewModel)
    }

    fun deactivate(mapViewModel: MapViewModel, resetSheet: Boolean = true) {
        val runtime = mapViewModel.runtime
        val mapView = runtime.mapView

        runCatching {
            runtime.measureTool?.apply {
                clearMeasurement()
                finishMeasurement()
                delete()
            }
        }
        runtime.measureTool = null

        runCatching { runtime.measureDataSource?.clear() }
        runtime.measureDataSource = null

        runtime.measureLayer?.let { layer ->
            runCatching { mapView?.layers?.remove(layer) }
        }
        runtime.measureLayer = null

        if (mapView != null && mapView.mapEventListener === runtime.measureEventListener) {
            mapView.mapEventListener = runtime.measurePrevEventListener
        }
        runtime.measurePrevEventListener = null

        mapViewModel.activeMeasureMode.value = Enums.MeasureMode.NONE
        mapViewModel.pendingMeasureMode.value = Enums.MeasureMode.NONE
        mapViewModel.measureResultText.value = ""
        mapViewModel.suppressAutoSearchSheet.value = false

        if (resetSheet) {
            mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
        }
    }

    fun undoLastPoint(mapViewModel: MapViewModel) {
        val tool = mapViewModel.runtime.measureTool ?: return
        if (!tool.isActive()) return
        // Son eklenen ölçüm noktasını geri alır ve UI özetini yeniler.
        tool.undoLastPoint()
        updateUi(mapViewModel)
    }

    private fun handleMapClick(mapViewModel: MapViewModel, mapClickInfo: MapClickInfo) {
        val runtime = mapViewModel.runtime
        val tool = runtime.measureTool ?: return
        val mapView = runtime.mapView ?: return
        if (!tool.isActive()) return

        val mode = mapViewModel.activeMeasureMode.value

        if (mode == Enums.MeasureMode.AREA && tool.isPolygonClosed()) {
            updateUi(mapViewModel)
            return
        }

        if (mode == Enums.MeasureMode.AREA && !tool.isPolygonClosed() && tool.getPointCount() >= 3) {
            val points = runCatching { tool.getPoints() }.getOrNull()
            val first = points?.takeIf { it.size() > 0 }?.get(0)
            if (first != null) {
                val density = MyApplication.instance.resources.displayMetrics.density
                val firstScreen = mapView.mapToScreen(first)
                val clickScreen = mapView.mapToScreen(mapClickInfo.clickPos)
                
                // 1. Doğrudan Yakınlık Kontrolü (İlk noktaya yakın tıklama)
                val strictThresholdPx = 64f * density
                val dx = firstScreen.x - clickScreen.x
                val dy = firstScreen.y - clickScreen.y
                var isClosingIntent = (dx * dx + dy * dy) <= (strictThresholdPx * strictThresholdPx)
                
                // 2. Segman Kesişme Kontrolü (Bu çizgi ilk noktanın üzerinden geçiyor mu?)
                if (!isClosingIntent && tool.getPointCount() >= 3) {
                    val prevLast = points.get((points.size() - 1).toInt())
                    val prevLastScreen = mapView.mapToScreen(prevLast)
                    val crossingThresholdPx = 24f * density
                    
                    if (isSegmentCrossingStartPoint(firstScreen.x, firstScreen.y, prevLastScreen.x, prevLastScreen.y, clickScreen.x, clickScreen.y, crossingThresholdPx)) {
                        isClosingIntent = true
                    }
                }

                if (isClosingIntent) {
                    tool.closePolygon()
                    updateUi(mapViewModel)
                    return // Checkpoint eklemeden doğrudan kapat
                }
            }
        }

        tool.addPoint(mapClickInfo.clickPos)
        updateUi(mapViewModel)
    }

    /**
     * Kullanıcının harita üzerinde çizdiği son çizgi parçasının, poligonun başlangıç (ilk)
     * noktası üzerinden geçip geçmediğini (veya yeterince yaklaşıp yaklaşmadığını) piksel bazında 
     * matematiksel olarak hesaplar. SDK'nın coğrafi (alan/mesafe) hesaplamalarından tamamen bağımsızdır.
     */
    private fun isSegmentCrossingStartPoint(
        targetPx: Float, targetPy: Float,
        segmentStartX: Float, segmentStartY: Float,
        segmentEndX: Float, segmentEndY: Float,
        thresholdPx: Float
    ): Boolean {
        val dx = segmentEndX - segmentStartX
        val dy = segmentEndY - segmentStartY
        if (dx == 0f && dy == 0f) {
            val distX = targetPx - segmentStartX
            val distY = targetPy - segmentStartY
            return Math.sqrt((distX * distX + distY * distY).toDouble()) <= thresholdPx
        }
        
        val t = ((targetPx - segmentStartX) * dx + (targetPy - segmentStartY) * dy) / (dx * dx + dy * dy)
        val closestX: Float
        val closestY: Float

        when {
            t < 0 -> {
                closestX = segmentStartX
                closestY = segmentStartY
            }
            t > 1 -> {
                closestX = segmentEndX
                closestY = segmentEndY
            }
            else -> {
                closestX = segmentStartX + t * dx
                closestY = segmentStartY + t * dy
            }
        }

        val distX = targetPx - closestX
        val distY = targetPy - closestY
        return Math.sqrt((distX * distX + distY * distY).toDouble()) <= thresholdPx
    }

    private fun updateUi(mapViewModel: MapViewModel) {
        val tool = mapViewModel.runtime.measureTool
        val mode = mapViewModel.activeMeasureMode.value

        if (tool == null || mode == Enums.MeasureMode.NONE || !tool.isActive()) {
            mapViewModel.measureResultText.value = ""
            return
        }

        // Özet metni her nokta/geri al işleminde değişir; ölçüm paneli bununla yenilenir.
        val summary = summary(tool, mode)
        mapViewModel.measureResultText.value =
            "${summary.primaryLabel} : ${summary.primaryValue} | ${summary.secondaryLabel} : ${summary.secondaryValue}"
    }

    /** Ölçüm alt panelinde gösterilen başlık ve iki değer. */
    data class MeasurementSummary(
        val title: String,
        val primaryLabel: String,
        val primaryValue: String,
        val secondaryLabel: String,
        val secondaryValue: String
    )

    fun summary(tool: MapMeasureTool?, mode: Enums.MeasureMode): MeasurementSummary {
        val pointCount = runCatching { tool?.getPointCount() ?: 0 }.getOrDefault(0)
        return when (mode) {
            Enums.MeasureMode.AREA -> {
                // Alan ve çevre ancak poligon kapandığında anlamlı.
                val closed = runCatching { tool?.isPolygonClosed() ?: false }.getOrDefault(false)
                MeasurementSummary(
                    title = MyApplication.instance.getString(R.string.txt_measure_area_detail),
                    primaryLabel = MyApplication.instance.getString(R.string.txt_measure_area_label),
                    primaryValue = if (closed) formatArea(tool!!.getTotalArea()) else "—",
                    secondaryLabel = MyApplication.instance.getString(R.string.txt_measure_perimeter),
                    secondaryValue = if (closed) formatDistance(tool!!.getPerimeter()) else "—"
                )
            }
            else -> MeasurementSummary(
                title = MyApplication.instance.getString(R.string.txt_measure_distance_detail),
                primaryLabel = MyApplication.instance.getString(R.string.txt_measure_total_distance),
                primaryValue = formatDistance(runCatching { tool?.getTotalDistance() ?: 0.0 }.getOrDefault(0.0)),
                secondaryLabel = MyApplication.instance.getString(R.string.txt_measure_point_count),
                secondaryValue = pointCount.toString()
            )
        }
    }

    private fun formatDistance(meters: Double): String =
        if (meters < 1000.0) "${meters.coerceAtLeast(0.0).roundToLong()}m"
        else "${trimZeros(String.format(Locale.US, "%.2f", meters / 1000.0))}km"

    private fun formatArea(squareMeters: Double): String =
        if (squareMeters < 1_000_000.0) "${squareMeters.coerceAtLeast(0.0).roundToLong()}m²"
        else "${trimZeros(String.format(Locale.US, "%.2f", squareMeters / 1_000_000.0))}km²"

    private fun trimZeros(value: String): String =
        if (value.contains('.')) value.trimEnd('0').trimEnd('.') else value
}
