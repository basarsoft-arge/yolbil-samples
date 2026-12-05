package com.basarsoft.connectedyolbil.screens.map.logic

// Harita üzerinde offline indirilecek alanı çizme ve indirme dialogunu yönetir.

import com.basarsoft.connectedyolbil.core.network.NetworkUtils
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.*
import com.basarsoft.yolbil.datasources.*
import com.basarsoft.yolbil.graphics.Color
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.styles.*
import com.basarsoft.yolbil.ui.MapView
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.Polygon

class MapOfflineDraw(
    private val mapView: MapView,
    private val ybOfflineStoredDataSource: YBOfflineStoredDataSource
) {

    private var isDownloading by mutableStateOf(false)
    private val offlineDataSourcePolygon by lazy { LocalVectorDataSource(EPSG4326()) }
    private val polygonStyleBuilder = createPolygonStyleBuilder()
    private var offlineVectorLayerPolygon: VectorLayer? = null
    private val projection = ybOfflineStoredDataSource.projection

    fun downloadAreaInsideFrame(activity: MainActivity, mapViewModel: MapViewModel) {
        val mapWidth = mapView.width
        val mapHeight = mapView.height
        val marginX = mapWidth * 0.1f
        val marginY = mapHeight * 0.1f

        val screenMin = ScreenPos(marginX, marginY)
        val screenMax = ScreenPos(mapWidth - marginX, mapHeight - marginY)

        val mapMin = mapView.screenToMap(screenMin)
        val mapMax = mapView.screenToMap(screenMax)

        val boundsWgs = MapBounds(mapMin, mapMax)
        val boundsProjected = MapBounds(
            projection.fromWgs84(mapMin),
            projection.fromWgs84(mapMax)
        )

        // Buradaki çizimi kaldırıyoruz çünkü zaten ekranda çerçeve gösteriliyor
        // drawPolygon(boundsWgs)

        showDownloadConfirmationDialog(activity, boundsProjected, mapViewModel)
    }


    fun drawPolygon(bounds: MapBounds) {
        val polygonPoints = MapPosVector().apply {
            add(bounds.min)
            add(MapPos(bounds.max.x, bounds.min.y))
            add(bounds.max)
            add(MapPos(bounds.min.x, bounds.max.y))
            add(bounds.min)
        }

        val polygon = Polygon(polygonPoints, polygonStyleBuilder.buildStyle())
        offlineDataSourcePolygon.add(polygon)

        if (offlineVectorLayerPolygon == null) {
            offlineVectorLayerPolygon = VectorLayer(offlineDataSourcePolygon)
            mapView.layers.add(offlineVectorLayerPolygon)
        }
    }

    fun showDownloadConfirmationDialog(
        activity: MainActivity,
        bounds: MapBounds,
        mapViewModel: MapViewModel
    ) {
        Handler(Looper.getMainLooper()).postDelayed({
            val dialog = AlertDialog.Builder(activity, R.style.CustomAlertDialog)
                .setTitle(activity.getString(R.string.dialog_title))
                .setMessage(activity.getString(R.string.dialog_message))
                .setPositiveButton(activity.getString(R.string.positive_button)) { dialog, _ ->
                    if (NetworkUtils.isInternetAvailable(activity)) {
                        startTileDownload(bounds, 0, 15, activity)
                        clearLayers()
                        mapViewModel.updateIsOnlyMapVisible(false)
                    } else {
                        clearLayers()
                        mapViewModel.updateIsOnlyMapVisible(false)
                        dialog.dismiss()
                    }
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                }
                .setNegativeButton(activity.getString(R.string.negative_button)) { dialog, _ ->
                    dialog.dismiss()
                    clearLayers()
                    mapViewModel.updateIsOnlyMapVisible(false)
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                }
                .setCancelable(false)
                .create()

            dialog.show()

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ContextCompat.getColor(activity, R.color.black))
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(ContextCompat.getColor(activity, R.color.black))

        }, 500)
    }


    private fun startTileDownload(
        bounds: MapBounds,
        minZoom: Int,
        maxZoom: Int,
        activity: MainActivity
    ) {
        val layout = createProgressDialogLayout(activity)
        val progressDialog = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.dialog_download_title))
            .setView(layout)
            .setCancelable(false)
            .setNegativeButton(activity.getString(R.string.txt_cancel)) { dialog, _ ->
                ybOfflineStoredDataSource.stopAllDownloads()
                isDownloading = false
                dialog.dismiss()
            }.create()

        progressDialog.show()
        isDownloading = true

        ybOfflineStoredDataSource.startDownloadArea(
            bounds, minZoom, maxZoom, object : TileDownloadListener() {
                override fun onDownloadProgress(progress: Float) {
                    val progressPercentage = progress.toInt()
                    updateProgressDialog(layout, progressPercentage)
                }

                override fun onDownloadCompleted() {
                    isDownloading = false
                    progressDialog.dismiss()
                }
            })
    }

    @SuppressLint("SetTextI18n")
    private fun createProgressDialogLayout(activity: MainActivity): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 40, 40, 40)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            addView(ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            })
            addView(TextView(activity).apply {
                text = "${MyApplication.instance.getString(R.string.txt_progress)}: 0%"
                textSize = 16f
                setPadding(0, 20, 0, 0)
            })
        }
    }

    @SuppressLint("SetTextI18n")
    private fun updateProgressDialog(layout: LinearLayout, progressPercentage: Int) {
        val progressBar = layout.getChildAt(0) as ProgressBar
        val progressText = layout.getChildAt(1) as TextView
        progressBar.progress = progressPercentage
        progressText.text =
            "${MyApplication.instance.getString(R.string.txt_progress)}: $progressPercentage%"
    }

    fun clearLayers() {
        offlineDataSourcePolygon.clear()
    }

    private fun createPolygonStyleBuilder(): PolygonStyleBuilder {
        return PolygonStyleBuilder().apply {
            setColor(Color(0x00000000.toInt())) // Transparent fill
            val lineStyle = LineStyleBuilder().apply {
                setColor(Color(0xFF00B0FF.toInt())) // Blue border
                setWidth(6.0f)
            }.buildStyle()
            setLineStyle(lineStyle)
        }
    }
}
