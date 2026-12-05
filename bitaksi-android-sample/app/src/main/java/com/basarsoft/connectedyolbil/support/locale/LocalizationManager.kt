package com.basarsoft.connectedyolbil.support.locale

// SDK lokalizasyonu: harita yazıları (radar/koridor etiketleri, trafik olayı başlıkları, düşük doğruluk uyarısı), manevra
// metinleri ve sesli yönlendirme uygulama diliyle aynı dilde gösterilir. Uygulama genelinde tek servis tutulur.
import android.content.Context
import android.util.Log
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.yolbil.localization.YolbilLocalizationService
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

object LocalizationManager {
    private const val TAG = "LocalizationManager"

    @Volatile
    private var service: YolbilLocalizationService? = null

    // Yükleme çağrıları bloklayıcıdır: tek bir arka plan thread'inde sırayla çalışır.
    private val worker = Executors.newSingleThreadExecutor()

    // Diğer dillerin önceden indirilmesi ayrı ve düşük öncelikli: yeni dil seçimi onu beklemez.
    private val preloadWorker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "sdk-localization-preload").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }
    }

    fun service(context: Context): YolbilLocalizationService =
        service ?: synchronized(this) {
            service ?: run {
                val cacheDir = File(context.applicationContext.filesDir, "yolbil-localization").apply { mkdirs() }
                YolbilLocalizationService(BaseSettings.NAVIGATION_GATEWAY_BASE_URL, cacheDir.absolutePath)
            }.also { service = it }
        }

    /**
     * Servis, SDK sözlüğü uygulama dilindeyse; değilse null (SDK'nın Türkçe yedeği). İnternetsiz dil değişiminde SDK
     * önceki dilin sözlüğünde kalabilir: manevra yazısı ve sesli cümle uygulamanın diliyle karışmasın.
     */
    fun serviceInAppLanguage(context: Context): YolbilLocalizationService? {
        // Paylaşılan tercih yöneticisi; panel ve anons sık çağırdığı için her seferinde yenisi oluşturulmaz.
        val prefs = runCatching { SharedPreferencesManager.get() }.getOrElse { SharedPreferencesManager(context) }
        val saved = prefs.getUserLanguage().orEmpty()
        val appLanguage = languageCode(saved.ifBlank { Locale.getDefault().language })
        return service(context).takeIf { languageCode(it.activeLanguage) == appLanguage }
    }

    /** Metni [serviceInAppLanguage] ile çözer; SDK'nın dili tam o sırada değişirse bir kez daha dener. */
    fun <T> resolveInAppLanguage(context: Context, resolve: (YolbilLocalizationService?) -> T): T {
        repeat(2) {
            val localization = serviceInAppLanguage(context)
            val before = localization?.activeLanguage
            val value = resolve(localization)
            if (localization == null || localization.activeLanguage == before) return value
        }
        return resolve(null)
    }

    private fun languageCode(tag: String): String = tag.trim().lowercase().split('-', '_').first()

    /** Uygulama dili (ör. "tr", "en", "tr-TR"); boşsa cihaz dili kullanılır. */
    fun setLanguage(context: Context, languageTag: String) {
        val language = languageTag.ifBlank { Locale.getDefault().language }
        val localization = service(context)
        worker.execute {
            val result = localization.setActiveLanguage(language)
            Log.d(TAG, "setActiveLanguage($language): success=${result.isSuccess} active=${result.activeLanguage} " +
                    "source=${result.dataSource} error=${result.error?.message}")
            // Uygulamanın diğer dilleri de indirilir: internet yokken dil değişirse SDK metinleri kayıtlı sözlükten gelir.
            // Taze kayıt varsa istek atılmaz.
            val loaded = setOf(result.requestedLanguage, result.activeLanguage)
            preloadWorker.execute {
                LanguageChangeHelper().allLanguages.map { it.code }.filter { it !in loaded }.forEach { other ->
                    val preload = localization.loadTranslations(other)
                    Log.d(TAG, "loadTranslations($other): success=${preload.isSuccess} source=${preload.dataSource} error=${preload.error?.message}")
                }
            }
        }
    }
}
