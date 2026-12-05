package com.basarsoft.connectedyolbil.auto.ui

// Android Auto Durum Bildir paneli; telefondaki seçim ekranıyla aynı ayrım. Gönderimi çağıran yapar.

import androidx.annotation.StringRes
import androidx.car.app.CarContext
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.versioning.CarAppApiLevels
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.connectedyolbil.screens.map.components.incidentIconFor

internal class AAIncidentReportPanel(
    private val carContext: CarContext,
    private val onTypeSelected: (IncidentType) -> Unit,
    private val onClose: () -> Unit,
    private val onContentChanged: () -> Unit
) {
    private class Page(
        @StringRes val titleRes: Int,
        val types: List<IncidentType>,
        val moreTypes: List<IncidentType>
    )

    private val pages = ArrayDeque<Page>()

    private var selectionLocked = false

    // Bitmap'ler her yenilemede yeniden çizilmesin.
    private val iconCache = mutableMapOf<IncidentType, CarIcon?>()

    private val closeAction by lazy {
        Action.Builder()
            .setIcon(createActionCarIcon(carContext, R.drawable.ic_cancel))
            .setOnClickListener { onClose() }
            .build()
    }

    init {
        val (iconTypes, textTypes) = IncidentType.values().partition { incidentIconFor(it) != null }
        pages.addLast(Page(R.string.txt_incident_report_button, iconTypes, textTypes))
    }

    fun buildContent(): ListTemplate {
        val page = pages.last()
        val limit = listContentLimit()
        val reservedForMore = if (page.moreTypes.isNotEmpty()) 1 else 0
        val overflow = page.types.size + reservedForMore > limit
        val shownTypes = if (overflow) page.types.take(limit - 1) else page.types
        val nextTypes = if (overflow) page.types.drop(limit - 1) else page.moreTypes
        val nextMoreTypes = if (overflow) page.moreTypes else emptyList()

        val items = ItemList.Builder().apply {
            shownTypes.forEach { addItem(typeRow(it)) }
            if (nextTypes.isNotEmpty()) addItem(moreRow(nextTypes, nextMoreTypes))
        }.build()

        return ListTemplate.Builder()
            .setHeader(
                Header.Builder()
                    .setStartHeaderAction(Action.BACK)
                    .setTitle(carContext.getString(page.titleRes))
                    .addEndHeaderAction(closeAction)
                    .build()
            )
            .setSingleList(items)
            .build()
    }

    /** Alt sayfadaysa önceki sayfaya döner, değilse paneli kapatır. */
    fun back() {
        if (pages.size > 1) {
            pages.removeLast()
            onContentChanged()
        } else {
            onClose()
        }
    }

    private fun typeRow(type: IncidentType): Row {
        val icon = iconCache.getOrPut(type) { createIncidentCarIcon(carContext, type) }
        return Row.Builder()
            .setTitle(carContext.getString(type.titleRes))
            .apply { icon?.let { setImage(it) } }
            .setOnClickListener { select(type) }
            .build()
    }

    private fun moreRow(nextTypes: List<IncidentType>, nextMoreTypes: List<IncidentType>): Row =
        Row.Builder()
            .setTitle(carContext.getString(R.string.txt_incident_more_types))
            .setBrowsable(true)
            .setOnClickListener {
                pages.addLast(Page(R.string.txt_incident_more_types, nextTypes, nextMoreTypes))
                onContentChanged()
            }
            .build()

    private fun select(type: IncidentType) {
        // Panel kapanırken eski satırlar kısa süre tıklanabilir: ikinci seçim (ve gönderim) yok sayılır.
        if (selectionLocked) return
        selectionLocked = true
        onClose()
        onTypeSelected(type)
    }

    private fun listContentLimit(): Int {
        if (carContext.carAppApiLevel < CarAppApiLevels.LEVEL_2) return DEFAULT_LIST_LIMIT
        return runCatching {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        }.getOrDefault(DEFAULT_LIST_LIMIT).coerceAtLeast(MIN_LIST_LIMIT)
    }

    private companion object {
        const val DEFAULT_LIST_LIMIT = 6
        const val MIN_LIST_LIMIT = 2
    }
}
