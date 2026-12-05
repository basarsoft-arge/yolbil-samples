package com.basarsoft.connectedyolbil.streetview

import android.util.Log
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.infrastructure.map.MapEventDispatcher
import com.basarsoft.connectedyolbil.infrastructure.map.events
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.datasources.BlueDotDataSource
import com.basarsoft.yolbil.location.Location
import com.basarsoft.yolbil.streetview.StreetViewCoverage
import com.basarsoft.yolbil.streetview.StreetViewErrorKind
import com.basarsoft.yolbil.streetview.StreetViewPanorama
import com.basarsoft.yolbil.streetview.StreetViewController
import com.basarsoft.yolbil.streetview.StreetViewBinding
import com.basarsoft.yolbil.streetview.StreetViewMode
import com.basarsoft.yolbil.streetview.StreetViewControllerListener
import com.basarsoft.yolbil.streetview.StreetViewSessionState
import com.basarsoft.yolbil.streetview.StreetViewPanoramaView
import com.basarsoft.yolbil.ui.ClickType
import com.basarsoft.yolbil.ui.MapClickInfo
import com.basarsoft.yolbil.ui.MapView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import com.basarsoft.connectedyolbil.R

/**
 * Örnek uygulamanın Street View oturumu.
 *
 * Üç kip var:
 *  - [Mode.OFF]      Street View kapalı, harita normal.
 *  - [Mode.PICKING]  Kapsama çizgileri haritada; kullanıcı bir sokağa dokunacak.
 *  - [Mode.OPEN]     Panorama açık; ekranın yarısı Street View, yarısı harita.
 *
 * SDK haritayı devralmaz: dokunma yakalayıcısı harita olay dağıtıcısına eklenir,
 * kapsama katmanını da uygulama ekler.
 *
 * Konum göstergesi için **ayrı bir işaretçi kullanılmaz**: uygulamanın kendi mavi
 * noktası panoramanın konumuna ve bakış yönüne sürülür (bkz. [showOnMap]).
 */
class StreetViewSession(
    private val origin: String,
    /** Navigasyon sürüyor mu; sürüyorsa konum akışına hiç dokunulmaz. */
    private val isNavigating: () -> Boolean = { false }
) {

    enum class Mode { OFF, PICKING, OPEN }

    var mode by mutableStateOf(Mode.OFF)
        private set
    var panorama by mutableStateOf<StreetViewPanorama?>(null)
        private set
    var address by mutableStateOf<String?>(null)
        private set
    var displayStreetName by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    /** Panoramadaki canlı bakış açısı (derece, 0 = kuzey); pusulayı sürer. */
    var cameraHeading by mutableStateOf(0.0)
        private set

    /** Panorama tam ekran mı; harita yarısı gizlenir. */
    var expanded by mutableStateOf(false)
        private set

    // Ortak Android/iOS SDK oturumu karar verir; bu sinif UI ve harita adaptorudur.
    private val controller = StreetViewController(origin)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var released = false

    private var mapView: MapView? = null
    private var coverage: StreetViewCoverage? = null
    private var mapHandler: MapEventDispatcher.Handler? = null
    // Address presentation follows the former app reverse-geocode path; session management stays in SDK.
    private var addressJob: Job? = null
    private var addressEpoch = 0L
    private var addressPanoramaId: String? = null
    private var resolvedAddress: String? = null
    private var resolvedStreetName: String? = null

    private var blueDotDetached = false
    private var blueDotSmoothing: Boolean? = null
    private var blueDotUncertainVisual: Boolean? = null
    private var blueDotPedestrianCone: Boolean? = null
    private var locationPaused = false

    private var viewer: StreetViewPanoramaView? = null
    private var binding: StreetViewBinding? = null

    private val controllerListener = object : StreetViewControllerListener() {
        override fun onStateChanged(state: StreetViewSessionState) {
            applyState(state)
        }

        override fun onNoCoverage(state: StreetViewSessionState) {
            message = MyApplication.instance.getString(R.string.txt_street_view_no_coverage)
        }

        override fun onError(kind: StreetViewErrorKind, text: String?, state: StreetViewSessionState) {
            message = when (kind) {
                StreetViewErrorKind.STREET_VIEW_ERROR_NETWORK -> MyApplication.instance.getString(R.string.txt_street_view_network_error)
                StreetViewErrorKind.STREET_VIEW_ERROR_AUTH -> MyApplication.instance.getString(R.string.txt_street_view_auth_error)
                StreetViewErrorKind.STREET_VIEW_ERROR_CANCELLED -> null
                else -> MyApplication.instance.getString(R.string.txt_street_view_open_failed)
            }
            Log.w(TAG, "street view hatasi: $kind $text")
        }
    }

    init {
        // Address presentation uses the former app reverse-geocode path exclusively.
        controller.setAddressLookupEnabled(false)
    }

    private fun applyState(state: StreetViewSessionState) {
        val previousId = panorama?.panoramaId
        if (state.panorama?.panoramaId != previousId) clearAddressResolution()
        mode = when (state.mode) {
            StreetViewMode.STREET_VIEW_MODE_PICKING -> Mode.PICKING
            StreetViewMode.STREET_VIEW_MODE_OPEN -> Mode.OPEN
            else -> Mode.OFF
        }
        loading = state.isLoading
        panorama = state.panorama
        val committed = state.panorama
        if (committed != null && committed.panoramaId != previousId) {
            showOnMap(committed)
        } else if (committed == null && previousId != null) {
            releaseBlueDot()
            address = null
            displayStreetName = null
            viewer?.setStreetName("")
        }
        displayStreetName = resolvedStreetName ?: state.streetName.takeIf { it.isNotBlank() }
        address = resolvedAddress
        if (controller.state.pendingPanorama == null)
            resolvedStreetName?.let { viewer?.setStreetName(it) }
        if (committed != null && mode == Mode.OPEN) resolveAddress(committed)
        if (mode != Mode.OPEN) clearExpanded()
    }

    /** Görüntüleyici oluşturulduğunda bağlanır. */
    fun attachViewer(view: StreetViewPanoramaView) {
        binding?.close()
        viewer = view
        binding = StreetViewBinding(controller, view, controllerListener, object : StreetViewPanoramaView.Listener() {
            override fun onCameraChanged(heading: Double, pitch: Double, zoom: Double) {
                // Mavi noktanın yönü panoramadaki bakışı takip eder.
                if (isNavigating()) releaseBlueDot()
                if (mode == Mode.OPEN && blueDotDetached && !isNavigating() &&
                    controller.state.pendingPanorama == null)
                    blueDot()?.setDirectionInfo(coneRotation(heading), DIRECTION_ACCURACY_DEGREES)
                cameraHeading = heading
            }

            override fun onLinkSelected(panoramaId: String?, direction: String?) {
                if (mode == Mode.OPEN && panoramaId != null) {
                    message = null
                }
            }

            override fun onMarkerSelected(markerJson: String?) {
                if (mode != Mode.OPEN) return
                val marker = runCatching { JSONObject(markerJson.orEmpty()) }.getOrNull() ?: return
                if (marker.optString("targetPanoramaId").let { it.isNotBlank() && it != "null" }) return
                val uri = runCatching { Uri.parse(marker.optString("targetUrl")) }.getOrNull() ?: return
                if (uri.scheme != "https" && uri.scheme != "http") return
                runCatching {
                    MyApplication.instance.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { message = MyApplication.instance.getString(R.string.txt_link_open_failed) }
            }

        })
    }

    fun detachViewer() {
        binding?.close()
        binding = null
        viewer = null
    }

    /**
     * Görüntüleyiciyi ve kapsama katmanını önden hazırlar.
     *
     * Kapsama katmanı burada görünmez olarak kuruluyor: bağlantı ve gateway belirteci
     * ısıtılıyor, düğmeye basıldığında yapılacak tek iş katmanı görünür yapmak kalıyor.
     * Referans uygulamanın çizgileri anında göstermesinin sebebi de bu — katmanı her
     * açılışta kurup yıkmıyor.
     */
    fun prewarm(map: MapView?) {
        viewer?.prewarm()
        controller.prewarm()
        if (map != null) {
            ensureCoverage(map).prewarm()
        }
    }

    private fun ensureCoverage(map: MapView): StreetViewCoverage {
        coverage?.let { return it }
        val created = StreetViewCoverage(origin)
        created.setVisible(false)
        // Kapsama altliktan sonra, trafik ve konum isaretlerinden once cizilir.
        // En uste add etmek mavi noktayi ve harita overlay'lerini ortuyordu.
        val anchor = mapRuntimeController.trafficVectorLayer
            ?: mapRuntimeController.blueDotVectorLayer
        val anchorIndex = (0 until map.layers.count())
            .firstOrNull { map.layers.get(it) == anchor }
        if (anchorIndex != null) map.layers.insert(anchorIndex, created.layer)
        else map.layers.add(created.layer)
        coverage = created
        mapView = map
        return created
    }

    /** Street View düğmesi: kapsama kipini açar veya her şeyi kapatır. */
    fun toggle(map: MapView) {
        if (mode == Mode.OFF) startPicking(map) else stop()
    }

    private fun startPicking(map: MapView) {
        mapView = map
        message = null

        if (map.zoom < COVERAGE_MIN_ZOOM) {
            map.setZoom(16f, 0.4f)
        }

        // Katman bir kez kurulur ve haritada kalır; açıp kapamak yalnız görünürlük.
        ensureCoverage(map).setVisible(true)

        // Dokunma yakalayıcısı harita olay dağıtıcısına ekleniyor. Doğrudan
        // mapEventListener'a atamak işe yaramıyordu: adres seçimi gibi akışlar o alanı
        // yeniden atayınca Street View sessizce dokunma almaz oluyordu.
        val handler = object : MapEventDispatcher.Handler() {
            override val blocksLongPress: Boolean get() = mode != Mode.OFF

            override fun onMapClicked(mapClickInfo: MapClickInfo): Boolean {
                if (mode == Mode.OFF) return false
                if (mapClickInfo.clickType != ClickType.CLICK_TYPE_SINGLE) return false
                val wgs84 = map.options.baseProjection.toWgs84(mapClickInfo.clickPos)
                openAt(wgs84.y, wgs84.x)
                return true
            }
        }
        mapHandler = handler
        map.events().add(handler)
        controller.startPicking()
        viewer?.prewarm()
    }

    private fun openAt(latitude: Double, longitude: Double) {
        message = null
        controller.openAt(latitude, longitude)
    }

    private fun blueDot(): BlueDotDataSource? = mapRuntimeController.blueDotDataSource

    /**
     * Pusula açısını mavi noktanın beklediği ekran açısına çevirir.
     *
     * `setDirectionInfo` saat yönünün **tersine** dönen bir ekran açısı istiyor; pusula
     * açısı ise saat yönünde artıyor. Ham açı verilince huni aynalanıyor ve ters tarafa
     * bakıyor. SDK kendi noktasını beslerken de aynı çevrimi yapıyor
     * (`SnapLocationPublication.cpp`: `setDirectionInfo(normalizeAngle(360 - direction))`).
     */
    private fun coneRotation(bearingDegrees: Double): Float {
        val value = (360.0 - bearingDegrees) % 360.0
        return (if (value < 0) value + 360.0 else value).toFloat()
    }

    /**
     * Uygulamanın mavi noktasını panoramanın konumuna taşır.
     *
     * Ayrı bir işaretçi eklenmiyor. Mavi nokta normalde GPS kaynağını dinliyor; o
     * dinleyici bırakılmazsa bir sonraki konum düzeltmesi panorama konumunu hemen
     * eziyor. Bu yüzden kayıt kaldırılıyor ve Street View kapanınca `init()` ile geri
     * takılıyor — GPS'in kendisi durdurulmuyor, navigasyon etkilenmiyor.
     */
    private fun showOnMap(target: StreetViewPanorama) {
        val map = mapView ?: return
        if (isNavigating()) releaseBlueDot()
        val blueDot = blueDot()
        if (blueDot != null && !isNavigating()) {
            if (!blueDotDetached) {
                blueDotSmoothing = blueDot.isRotationSmoothingEnabled
                // Mavi noktayı serbest kipte native snap proxy sürüyor ve o da GPS'ten
                // besleniyor; yalnız veri kaynağının dinleyicisini bırakmak yetmiyor,
                // bir sonraki düzeltme panorama konumunu hemen eziyordu. Bu yüzden
                // panorama açıkken konum akışı duraklatılıyor. Navigasyon sürerken
                // buna hiç girilmiyor.
                mapRuntimeController.gpsLocationSource?.let { source ->
                    runCatching { source.stopLocationUpdates() }
                        .onSuccess { locationPaused = true }
                }
                blueDot.unregisterLocationChangeListener()
                // Panoramayı çevirdikçe yön gecikmesin.
                blueDot.isRotationSmoothingEnabled = false
                // Panorama konumu ölçülmüş bir konum kadar kesin; "konum güvenilmez"
                // görseli (yönsüz gri daire) burada yanıltıcı oluyor. Kapatılınca
                // nokta normal görselini ve yön hunisini gösteriyor.
                blueDotUncertainVisual = blueDot.isUncertainLocationVisualEnabled
                blueDot.isUncertainLocationVisualEnabled = false
                blueDotPedestrianCone = blueDot.isPedestrianDirectionConeEnabled
                blueDot.setPedestrianDirectionConeEnabled(true)
                blueDotDetached = true
            }
            // Haritaya oturtulmuş konum (mapLat/mapLng), kameranın ham konumu değil.
            // Konum nesnesi eksiksiz doldurulur: yalnız koordinat verilen bir düzeltme
            // zaman damgası ve doğruluğu olmadığı için güvenilmez sayılabiliyor.
            blueDot.updateBlueDot(Location().apply {
                coordinate = MapPos(target.longitude, target.latitude)
                horizontalAccuracy = 1.0
                verticalAccuracy = 1.0
                direction = cameraHeading
                directionAccuracy = DIRECTION_ACCURACY_DEGREES.toDouble()
                speed = 0.0
                timestamp = System.currentTimeMillis()
            })
            blueDot.setDirectionInfo(
                coneRotation(cameraHeading), DIRECTION_ACCURACY_DEGREES
            )
            Log.i(TAG, "mavi nokta surulduu: ${target.latitude},${target.longitude} " +
                    "yon=$cameraHeading")
        } else if (blueDot == null) {
            Log.w(TAG, "mavi nokta veri kaynagi yok; konum gosterilemiyor")
        }

        val position = map.options.baseProjection
            .fromWgs84(MapPos(target.longitude, target.latitude))
        map.setFocusPos(position, 0.3f)
        if (map.zoom < 17f) map.setZoom(17f, 0.3f)
    }

    private fun releaseBlueDot() {
        if (!blueDotDetached) return
        val blueDot = blueDot()
        blueDotSmoothing?.let { blueDot?.isRotationSmoothingEnabled = it }
        blueDotUncertainVisual?.let { blueDot?.isUncertainLocationVisualEnabled = it }
        blueDotPedestrianCone?.let { blueDot?.setPedestrianDirectionConeEnabled(it) }
        // Konum dinleyicisini geri tak; sonraki GPS düzeltmesi noktayı gerçek konuma alır.
        blueDot?.init()
        if (locationPaused) {
            runCatching { mapRuntimeController.gpsLocationSource?.startLocationUpdates() }
            locationPaused = false
        }
        blueDotDetached = false
        blueDotSmoothing = null
        blueDotUncertainVisual = null
        blueDotPedestrianCone = null
    }

    /** Navigasyon basladiginda Street View'un konum uzerindeki gecici etkisini birak. */
    fun onNavigationStarted() {
        releaseBlueDot()
    }

    /**
     * Pusula düğmesi: bakışı kuzeye çevirir.
     *
     * `resetHeading()` panoramanın kendi yönüne dönüyor; pusuladan beklenen ise
     * kuzey olduğu için kamera doğrudan 0°'a sürülüyor. Dikey açı ve yakınlaştırma
     * NaN verilerek korunuyor.
     */
    fun faceNorth() {
        viewer?.setCamera(0.0, Double.NaN, Double.NaN)
    }

    /** Genişletme düğmesi: panoramayı tam ekran yapar veya bölünmüş ekrana döner. */
    fun toggleExpanded() {
        expanded = !expanded
    }

    /** Panorama kapanırken tam ekran kipi de sıfırlanır. */
    private fun clearExpanded() {
        expanded = false
    }

    private fun clearAddressResolution() {
        ++addressEpoch
        addressJob?.cancel()
        addressJob = null
        addressPanoramaId = null
        resolvedAddress = null
        resolvedStreetName = null
    }

    private fun resolveAddress(target: StreetViewPanorama) {
        if (addressPanoramaId == target.panoramaId) return
        addressPanoramaId = target.panoramaId
        val epoch = addressEpoch
        addressJob = scope.launch {
            if (released || epoch != addressEpoch || panorama?.panoramaId != target.panoramaId ||
                mode != Mode.OPEN) return@launch
            val info = GatewaySearchService(MyApplication.instance).reverseGeocode(
                longitude = target.longitude,
                latitude = target.latitude,
                withGeometry = false,
                bufferMeters = 120.0
            )?.item ?: return@launch
            if (released || epoch != addressEpoch || panorama?.panoramaId != target.panoramaId ||
                mode != Mode.OPEN) return@launch
            val road = listOf(info.csb, info.Yol_Adi, target.streetName)
                .firstOrNull { !it.isNullOrBlank() }
            val district = listOf(info.Ilce_Adi, info.ilce).firstOrNull { !it.isNullOrBlank() }
            val province = listOf(info.Il_Adi, info.il).firstOrNull { !it.isNullOrBlank() }
            val neighbourhood = listOf(info.Mahalle_Adi, info.mahalle).firstOrNull { !it.isNullOrBlank() }
            val area = listOfNotNull(district, province).joinToString(" / ")
            val composed = listOfNotNull(
                neighbourhood, road,
                info.KapiNo?.takeIf { it.isNotBlank() }?.let { "No:$it" },
                area.takeIf { it.isNotBlank() }
            ).joinToString(" ")
            val resolved = info.adres?.takeIf { it.isNotBlank() && !it.trim().equals(road?.trim(), true) }
                ?: composed.takeIf { it.isNotBlank() }
            resolvedStreetName = road
            resolvedAddress = resolved
            displayStreetName = road ?: displayStreetName
            address = resolved
            if (controller.state.pendingPanorama == null)
                road?.let { viewer?.setStreetName(it) }
        }
    }

    /** X yalniz panorama panelini kapatir; haritadan yeni sokak secilebilir. */
    fun closePanorama() {
        clearAddressResolution()
        controller.closePanorama()
        message = null
    }

    /** Street View'u tamamen kapatır ve haritayı eski durumuna bırakır. */
    fun stop() {
        clearAddressResolution()
        controller.stop()
        releaseBlueDot()
        mapView?.let { map -> mapHandler?.let { map.events().remove(it) } }
        coverage?.setVisible(false)
        mapHandler = null
        message = null
    }

    fun dismissMessage() {
        message = null
    }

    /** Ekran kapanırken: kapsama katmanı haritadan çıkarılır ve kuyruk durdurulur. */
    fun release() {
        if (released) return
        stop()
        binding?.close()
        binding = null
        controller.close()
        released = true
        val map = mapView
        coverage?.let {
            map?.layers?.remove(it.layer)
            it.close()
        }
        coverage = null
        mapView = null
        controller.delete()
        scope.cancel()
    }

    companion object {
        private const val TAG = "StreetView"
        private const val COVERAGE_MIN_ZOOM = 13f
        private const val DIRECTION_ACCURACY_DEGREES = 1f
    }
}
