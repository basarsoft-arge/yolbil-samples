package com.basarsoft.connectedyolbil.auto.ui

import android.graphics.Color
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SectionedItemList
import androidx.car.app.model.Template
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.screens.map.logic.startRoutingToSavedAddressOnAA

class AAMyPlacesScreen(
    carContext: CarContext,
    private val sharedPreferencesManager: SharedPreferencesManager?
) : Screen(carContext) {
    private val homeIcon by lazy {
        createBadgeCarIcon(carContext, R.drawable.ic_home_white, Color.rgb(0, 137, 123))
    }
    private val workIcon by lazy {
        createBadgeCarIcon(carContext, R.drawable.ic_work_white, Color.rgb(63, 81, 181))
    }

    override fun onGetTemplate(): Template {
        val home = sharedPreferencesManager?.getItem("home")?.firstOrNull()
        val work = sharedPreferencesManager?.getItem("work")?.firstOrNull()

        val savedPlaces = ItemList.Builder()
            .addItem(savedPlaceRow(SavedPlaceType.HOME, home))
            .addItem(savedPlaceRow(SavedPlaceType.WORK, work))
            .build()

        return ListTemplate.Builder()
            .setHeader(
                Header.Builder()
                    .setStartHeaderAction(Action.BACK)
                    .setTitle(carContext.getString(R.string.txt_aa_my_places))
                    .build()
            )
            .addSectionedList(
                SectionedItemList.create(
                    savedPlaces,
                    carContext.getString(R.string.txt_aa_saved_places)
                )
            )
            .build()
    }

    private fun savedPlaceRow(type: SavedPlaceType, addressInfo: DTOAddressInfo?): Row {
        val titleRes = when (type) {
            SavedPlaceType.HOME -> R.string.txt_aa_home
            SavedPlaceType.WORK -> R.string.txt_aa_work
        }
        val icon = when (type) {
            SavedPlaceType.HOME -> homeIcon
            SavedPlaceType.WORK -> workIcon
        }
        val subtitle = addressInfo?.let(::formatAddress)
            ?.takeIf(String::isNotBlank)
            ?: carContext.getString(R.string.txt_aa_set_address_on_phone)

        return Row.Builder()
            .setTitle(carContext.getString(titleRes))
            .addText(subtitle)
            .setImage(icon)
            .setOnClickListener {
                if (addressInfo == null) {
                    screenManager.push(AAMissingSavedPlaceScreen(carContext, type))
                } else {
                    startRoute(addressInfo)
                }
            }
            .build()
    }

    private fun formatAddress(info: DTOAddressInfo): String {
        val base = info.poiadi.orEmpty()
            .ifBlank { info.adres.orEmpty() }
            .ifBlank { info.mahalle.orEmpty() }
            .trim()

        val district = info.ilce.orEmpty().ifBlank { info.Ilce_Adi.orEmpty() }.trim()
        val city = info.il.orEmpty().ifBlank { info.Il_Adi.orEmpty() }.trim()
        val region = listOf(district, city)
            .filter { it.isNotBlank() && !base.contains(it, ignoreCase = true) }
            .joinToString("/")

        return listOf(base, region)
            .filter(String::isNotBlank)
            .joinToString(", ")
    }

    private fun startRoute(info: DTOAddressInfo) {
        val vm = MapVMProvider.get() ?: return
        val settings = MapVMProvider.getSettings() ?: return
        if (!startRoutingToSavedAddressOnAA(info, vm, settings)) return
        screenManager.popToRoot()
    }
}

private class AAMissingSavedPlaceScreen(
    carContext: CarContext,
    private val type: SavedPlaceType
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val messageRes = when (type) {
            SavedPlaceType.HOME -> R.string.txt_aa_add_home_on_phone_message
            SavedPlaceType.WORK -> R.string.txt_aa_add_work_on_phone_message
        }

        return MessageTemplate.Builder(carContext.getString(messageRes))
            .setHeader(
                Header.Builder()
                    .setStartHeaderAction(Action.BACK)
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.txt_aa_understood))
                    .setOnClickListener { screenManager.pop() }
                    .build()
            )
            .build()
    }
}

private enum class SavedPlaceType {
    HOME,
    WORK
}
