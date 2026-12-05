package com.basarsoft.connectedyolbil.support.locale

// Arayuz katmaninda tekrar kullanilan kucuk yardimci bilesen ve fonksiyonlari icerir.
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.basarsoft.connectedyolbil.R
import java.util.Locale

class LanguageChangeHelper {
    val allLanguages = listOf(
        Language("en", "English", R.drawable.ic_flag_england),
        Language("tr", "Türkçe", R.drawable.ic_flag_turkey),
    )
    fun changeLanguage(context: Context, languageCode: String) {
        //if needed we can set in pref.
        //version >= 13
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                LocaleList.forLanguageTags(languageCode)
        } else {
            //version < 13
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageCode))
        }
    }

    fun getLanguageCode(context: Context): String {
        // Android 13 ve sonrasında LocaleManager kullanarak dil alımı
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java)
            val systemLocale = localeManager?.systemLocales?.get(0) ?: Locale.getDefault()
            systemLocale.language // Locale'den direkt language kodunu al
        } else {
            // Android 12 ve öncesinde Locale.getDefault() ile dil alınır
            Locale.getDefault().language // Türkçe için "tr" almalı
        }
    }


    data class Language(
        val code: String,
        val name: String,
        @DrawableRes val flag: Int
    )
}
