package com.basarsoft.connectedyolbil.constants

// Uygulama genelinde tekrar kullanilan sabitler ve enum tanimlarini icerir.

import androidx.compose.runtime.mutableStateOf
import com.basarsoft.connectedyolbil.application.AppSession
import androidx.annotation.StringRes
import com.basarsoft.connectedyolbil.R

class Enums {

    enum class SheetType {
        NONE,
        SHEET_SELECT_ADDRESS, // Nereden Nereye ekranı
        SHEET_SELECT_SEARCHBAR, // Poi Ekranı
        SHEET_SETTINGS, // Ayarlar ekranı
        SHEET_NAVIGATION_INFO, // Adres seçildikten sonra açılan sheet
        SHEET_MANIFEST_LIST, // Manifest listesi ekranı
        SHEET_SELECT_FAVORITE, // Favori konum seçim ekranı
        SHEET_LOCATION_ACTIONS, // Seçilen konum için Yol Tarifi / Başlat / Kaydet sheet'i
        SHEET_ROUTE_POI_RESULTS, // Navigasyon sırasında seçilen POI kategorisinin sonuç listesi
        SHEET_ROUTE_STOP_CONFIRM // Navigasyon sırasında ara durak onayı (10 sn sayaçlı)

    }

     enum class ThemeMode {
         LIGHT, DARK, SYSTEM
     }

    enum class MapType {
        DEFAULT,
        SATELLITE
    }

    enum class PoiVisibilityType(val settingKey: String, @StringRes val labelRes: Int) {
        PHARMACY("poi_pharmacy_visible", R.string.pharmacy),
        HOSPITAL("poi_hospital_visible", R.string.hospital),
        SCHOOL("poi_school_visible", R.string.school),
        PLACE_OF_WORSHIP("poi_place_of_worship_visible", R.string.txt_poi_mosque),
        FUEL("poi_fuel_visible", R.string.txt_poi_fuel),
        CHARGING_STATION("poi_charging_station_visible", R.string.charging_station),
        RESTAURANT("poi_restaurant_visible", R.string.txt_poi_restaurant),
        BANK("poi_bank_visible", R.string.bank),
        POLICE("poi_police_visible", R.string.police),
        BUS("poi_bus_visible", R.string.txt_poi_bus_stop),
        PARKING("poi_parking_visible", R.string.txt_poi_parking),
        HOTEL("poi_hotel_visible", R.string.hotel),
        PARK("poi_park_visible", R.string.park),
        CAFE("poi_cafe_visible", R.string.txt_poi_cafe)
    }

    enum class MeasureMode {
        NONE,
        DISTANCE,
        AREA
    }
    enum class OfflineDownloadPromptType {
        INITIAL,
        UPDATE
    }


    val themeMode = mutableStateOf(
        AppSession.getSharedPreferencesManager()?.getThemeMode() ?: ThemeMode.SYSTEM
    )

 }
