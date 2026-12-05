package com.basarsoft.connectedyolbil.screens.map.navigation

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.yolbil.core.IntVector
import com.basarsoft.yolbil.graphics.Color
import com.basarsoft.yolbil.navigation.GatewayNavigationBundleBuilder
import com.basarsoft.yolbil.navigation.NavigationAlertFilter
import com.basarsoft.yolbil.navigation.NavigationAlertStyle
import com.basarsoft.yolbil.navigation.RouteType
import com.basarsoft.yolbil.navigation.YolbilNavigationBundle
import com.basarsoft.yolbil.navigation.YolbilNavigationBundleBuilder
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.styles.BillboardScaling
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import android.graphics.Bitmap as AndroidBitmap
import com.basarsoft.yolbil.graphics.Bitmap as SdkBitmap

/** Rota üzerindeki uyarıların filtre ve stil ayarlarını aktif paketlere uygular. */
object DriverAlertConfigurer {

    // --- Kod üzerinden tanımlanan ayarlar --------------------------------

    @Volatile private var visible = true
    @Volatile private var minRemainingDistanceMeters: Double? = null
    /** Üst mesafe sınırı dahildir. */
    @Volatile private var maxRemainingDistanceMeters: Double? = 100.0
    @Volatile private var filterCodes: List<Int>? = listOf(
        20, 21,             // okul geçidi (B-14b, T-12)
        16,                 // kasisli yol
        145,                // ışıklı işaret cihazı
        33, 34, 35, 90, 91  // yan yol bağlantıları
    )
    @Volatile private var filterCategories: List<Int>? = null
    @Volatile private var customStyle = true

    enum class Target { PHONE, ANDROID_AUTO }

    private var appearance = DriverAlertAppearance()
    private val categoryAppearances = mutableMapOf<Int, DriverAlertAppearance>()
    private val codeAppearances = mutableMapOf<Int, DriverAlertAppearance>()

    /** Telefon ve Android Auto paketlerine, sonraki rotalar dahil uygulanır. */
    @Synchronized
    fun setAppearance(value: DriverAlertAppearance) {
        appearance = value
        pushToActiveBundles(refreshStyles = true)
    }

    @Synchronized
    fun setCategoryAppearance(category: Int, value: DriverAlertAppearance?) {
        if (value == null) categoryAppearances.remove(category) else categoryAppearances[category] = value
        pushToActiveBundles(refreshStyles = true)
    }

    @Synchronized
    fun setCodeAppearance(code: Int, value: DriverAlertAppearance?) {
        if (value == null) codeAppearances.remove(code) else codeAppearances[code] = value
        pushToActiveBundles(refreshStyles = true)
    }

    @Synchronized
    fun resetAppearance() {
        appearance = DriverAlertAppearance()
        categoryAppearances.clear()
        codeAppearances.clear()
        pushToActiveBundles(refreshStyles = true)
    }

    // --- Görünüm ----------------------------------------------------------

    private const val PHONE_ICON_SIZE = 34
    private const val ANDROID_AUTO_ICON_SIZE = 42
    private const val CATEGORY_DANGER = 1

    /** SDK ikonu kare boyuta ölçekler; levhalar bu kare tuvale oranı korunarak oturtulur. */
    private const val ICON_CANVAS_SIDE = 128

    /** Levha tuvalin bu oranını kaplar; kalan pay beyaz kenar ve gölgeye ayrılır, kesilmez. */
    private const val SIGN_FILL_RATIO = 0.78f

    /** Levhanın şeklini izleyen beyaz kenarın kalınlığı (tuval oranı; 34 dp ikonda ~1.5 dp). */
    private const val OUTLINE_RATIO = 0.045f

    /** Kenar, beyaz silüetin bu kadar yöne kaydırılmasıyla oluşur; 16 yön düzgün bir kontur verir. */
    private const val OUTLINE_STEPS = 16

    /** Işıklı işaret cihazı; haritada levha yerine sade bir lamba çizilir. */
    private const val TRAFFIC_LIGHT_CODE = 145

    /** Radar ve kırmızı ışık kamerası; levha koyu zeminle çizilip diğerlerinden ayrışır. */
    private val ENFORCEMENT_CODES = setOf(152, 177)

    // Yalnız ana thread'de erişilir; iki haritanın paketleri bağımsız tutulur.
    private val activeBundles = mutableMapOf<Target, WeakReference<YolbilNavigationBundle>>()
    private val pedestrianTargets = mutableSetOf<Target>()
    // Yalnız ana thread: görünürlük/filtre değişiminde stilleri tekrar kurma.
    private val styledTargets = mutableSetOf<Target>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private const val TAG = "DriverAlerts"

    /** Kod -> rota üstü levha ikonu. Zip okunduğu için arka planda bir kez hazırlanır. */
    @Volatile private var signIcons: Map<Int, SdkBitmap>? = null
    private val signIconsRequested = AtomicBoolean(false)

    /**
     * Aktif ve sonraki rotaları günceller; verilmeyen ayarlar korunur.
     * Kod/kategori listesinde null kısıtı kaldırır, boş liste tüm uyarıları gizler.
     * Görseller hazır değilken veya customStyle kapalıyken uyarı çizilmez.
     */
    @Synchronized
    fun configure(
        visible: Boolean = this.visible,
        minRemainingDistanceMeters: Double? = this.minRemainingDistanceMeters,
        maxRemainingDistanceMeters: Double? = this.maxRemainingDistanceMeters,
        codes: List<Int>? = this.filterCodes,
        categories: List<Int>? = this.filterCategories,
        customStyle: Boolean = this.customStyle
    ) {
        val styleChanged = this.customStyle != customStyle
        this.visible = visible
        this.minRemainingDistanceMeters = minRemainingDistanceMeters
        this.maxRemainingDistanceMeters = maxRemainingDistanceMeters
        this.filterCodes = codes?.toList()
        this.filterCategories = categories?.toList()
        this.customStyle = customStyle
        pushToActiveBundles(refreshStyles = styleChanged)
    }

    // --- Uygulama --------------------------------------------------------

    fun apply(builder: YolbilNavigationBundleBuilder, routeType: RouteType) {
        // Uyarı verisi, harita görünürlüğünden bağımsız istenir.
        if (builder is GatewayNavigationBundleBuilder) builder.setGetDriverAlerts(true)
        builder.setDriverAlertsEnabled(visible && routeType != RouteType.Pedestrian)
        requestSignIcons()
    }

    fun apply(bundle: YolbilNavigationBundle, routeType: RouteType, target: Target = Target.PHONE) {
        onMain {
            activeBundles[target] = WeakReference(bundle)
            styledTargets.remove(target)
            if (routeType == RouteType.Pedestrian) pedestrianTargets.add(target) else pedestrianTargets.remove(target)
            pushSettings(bundle, target)
        }
    }

    fun onNavigationStopped(bundle: YolbilNavigationBundle?, target: Target = Target.PHONE) {
        onMain {
            if (activeBundles[target]?.get() === bundle) {
                activeBundles.remove(target)
                pedestrianTargets.remove(target)
                styledTargets.remove(target)
            }
        }
    }

    private fun pushToActiveBundles(refreshStyles: Boolean = false) {
        onMain {
            if (refreshStyles) styledTargets.clear()
            activeBundles.forEach { (target, reference) -> reference.get()?.let { pushSettings(it, target) } }
        }
    }

    private fun pushSettings(bundle: YolbilNavigationBundle, target: Target) {
        synchronized(this) {
            runCatching {
                if (target !in styledTargets) {
                    bundle.clearDriverAlertCodeStyles()
                    bundle.clearDriverAlertCategoryStyles()
                    val general = if (customStyle) generalStyle(target) else NavigationAlertStyle()
                    if (customStyle) appearance.applyTo(general)
                    bundle.setDriverAlertStyle(general)
                    val categories = mutableMapOf<Int, NavigationAlertStyle>()
                    if (customStyle) categories[CATEGORY_DANGER] = dangerStyle()
                    if (customStyle) categoryAppearances.forEach { (category, override) ->
                        override.applyTo(categories.getOrPut(category) { NavigationAlertStyle() })
                    }
                    categories.forEach { (category, style) -> bundle.setDriverAlertCategoryStyle(category, style) }
                    val codes = mutableMapOf<Int, NavigationAlertStyle>()
                    if (customStyle) signIcons?.forEach { (code, icon) ->
                        codes[code] = if (code in ENFORCEMENT_CODES) enforcementStyle(icon) else signStyle(icon)
                    }
                    if (customStyle) codeAppearances.forEach { (code, override) ->
                        override.applyTo(codes.getOrPut(code) { NavigationAlertStyle() })
                    }
                    codes.forEach { (code, style) -> bundle.setDriverAlertCodeStyle(code, style) }
                    styledTargets.add(target)
                }
                val filter = alertFilter()
                if (filter != null) bundle.setDriverAlertFilter(filter) else bundle.clearDriverAlertFilter()
                bundle.setDriverAlertsVisible(visible && target !in pedestrianTargets)
            }.onFailure { Log.w(TAG, "driver alert ayarlari uygulanamadi", it) }
        }
    }

    /**
     * Tanımsız alan kısıtlama getirmez; farklı alanlar AND, aynı listedeki değerler OR
     * ile birleşir. Hiçbir alan verilmemişse filtre kurulmaz.
     */
    private fun alertFilter(): NavigationAlertFilter? {
        val minDistance = minRemainingDistanceMeters
        val maxDistance = maxRemainingDistanceMeters
        val codes = filterCodes
        val categories = filterCategories
        if (minDistance == null && maxDistance == null && codes == null && categories == null) return null
        return NavigationAlertFilter().apply {
            if (minDistance != null) setMinRemainingDistance(minDistance)
            if (maxDistance != null) setMaxRemainingDistance(maxDistance)
            if (codes != null) setCodes(codes.toIntVector())
            if (categories != null) setCategories(categories.toIntVector())
        }
    }

    private fun List<Int>.toIntVector(): IntVector =
        IntVector().also { vector -> forEach { vector.add(it) } }

    /** Kod ve kategori stillerinin ortak görünüm ayarları. */
    private fun generalStyle(target: Target): NavigationAlertStyle = NavigationAlertStyle().apply {
        setBackgroundColor(Color(0xFF3B82F6.toInt()))
        setBorderColor(Color(0xFFFFFFFF.toInt()))
        setBorderWidth(2)
        setIconSize(if (target == Target.ANDROID_AUTO) ANDROID_AUTO_ICON_SIZE else PHONE_ICON_SIZE)
        setTextVisible(false)
        setPinVisible(true)
        setScalingMode(BillboardScaling.BILLBOARD_SCALING_SCREEN_SIZE)
    }

    /** Kısmi stil: yalnız arka plan değişir, kalanı genel stilden gelir. */
    private fun dangerStyle(): NavigationAlertStyle = NavigationAlertStyle().apply {
        setBackgroundColor(Color(0xFFE53935.toInt()))
    }

    /** Kartsız levha stili; pin ve perspektif genel stilden gelir. */
    private fun signStyle(icon: SdkBitmap): NavigationAlertStyle = NavigationAlertStyle().apply {
        setIcon(icon)
        setBackgroundColor(Color(0))
        setIconOutlineVisible(true)
    }

    private fun enforcementStyle(icon: SdkBitmap): NavigationAlertStyle = NavigationAlertStyle().apply {
        setIcon(icon)
        setBackgroundColor(Color(0xFF181C26.toInt()))
    }

    // --- Levha ikonları ---------------------------------------------------

    private fun requestSignIcons() {
        if (verifiedDriverAlertIconCodes.isEmpty()) return
        if (!signIconsRequested.compareAndSet(false, true)) return
        thread(name = "DriverAlertSignIcons", isDaemon = true) {
            val context = MyApplication.instance.applicationContext
            val icons = runCatching {
                GatewayWarningAssetCache.codes(context)
                    .filter { it in verifiedDriverAlertIconCodes }
                    .mapNotNull { code ->
                    val sign = if (code == TRAFFIC_LIGHT_CODE) trafficLightBitmap()
                        else GatewayWarningAssetCache.androidBitmap(context, code) ?: return@mapNotNull null
                    val icon = squaredWithShadow(sign)
                    if (code == TRAFFIC_LIGHT_CODE) sign.recycle()
                    BitmapUtils.createBitmapFromAndroidBitmap(icon)?.let { code to it }
                }.toMap()
            }.onFailure { Log.w(TAG, "levha ikonlari hazirlanamadi", it) }.getOrNull()
            if (icons == null) {
                // Bir sonraki rotada yeniden denenir.
                signIconsRequested.set(false)
                return@thread
            }
            signIcons = icons
            pushToActiveBundles(refreshStyles = true)
        }
    }

    /** Koyu gövde üzerinde kırmızı, sarı, yeşil üç lamba; iOS ile aynı ölçü ve renkler. */
    private fun trafficLightBitmap(): AndroidBitmap {
        val width = 100f
        val height = width * 2.2f
        val bitmap = AndroidBitmap.createBitmap(width.toInt(), height.toInt(), AndroidBitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(bitmap).apply {
            paint.color = 0xFF212429.toInt()
            drawRoundRect(0f, 0f, width, height, width * 0.3f, width * 0.3f, paint)
            listOf(0xFFF26B54, 0xFFFACC40, 0xFF4DC74D).forEachIndexed { index, color ->
                paint.color = color.toInt()
                drawCircle(width / 2, height * (0.21f + 0.29f * index), width * 0.28f, paint)
            }
        }
        return bitmap
    }

    private fun squaredWithShadow(source: AndroidBitmap): AndroidBitmap {
        val side = ICON_CANVAS_SIDE
        val fitted = side * SIGN_FILL_RATIO
        val scale = minOf(fitted / source.width, fitted / source.height)
        val width = (source.width * scale).roundToInt().coerceAtLeast(1)
        val height = (source.height * scale).roundToInt().coerceAtLeast(1)
        val sign = AndroidBitmap.createScaledBitmap(source, width, height, true)
        val left = (side - width) / 2f
        val top = (side - height) / 2f

        // Beyaz kenar: levhanın silüeti her yöne biraz kaydırılarak beyaz çizilir, levha üstüne gelir.
        val outlined = AndroidBitmap.createBitmap(side, side, AndroidBitmap.Config.ARGB_8888)
        val silhouette = sign.extractAlpha()
        Canvas(outlined).apply {
            val white = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = 0xFFFFFFFF.toInt() }
            val outline = side * OUTLINE_RATIO
            for (step in 0 until OUTLINE_STEPS) {
                val angle = step * 2.0 * Math.PI / OUTLINE_STEPS
                drawBitmap(silhouette, left + (cos(angle) * outline).toFloat(), top + (sin(angle) * outline).toFloat(), white)
            }
            drawBitmap(sign, left, top, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        silhouette.recycle()

        // Gölge levhanın değil beyaz kenarın dışına düşer.
        val result = AndroidBitmap.createBitmap(side, side, AndroidBitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val blur = Paint().apply { maskFilter = BlurMaskFilter(side * 0.06f, BlurMaskFilter.Blur.NORMAL) }
        val shadowOffset = IntArray(2)
        val shadow = outlined.extractAlpha(blur, shadowOffset)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x59000000 }
        canvas.drawBitmap(shadow, shadowOffset[0].toFloat(), shadowOffset[1] + side * 0.02f, shadowPaint)
        canvas.drawBitmap(outlined, 0f, 0f, null)

        shadow.recycle()
        outlined.recycle()
        // Kaynak bitmap GatewayWarningAssetCache'e aittir; yalnız ölçeklenmiş kopya bırakılır.
        if (sign !== source) sign.recycle()
        return result
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else mainHandler.post(block)
    }
}
