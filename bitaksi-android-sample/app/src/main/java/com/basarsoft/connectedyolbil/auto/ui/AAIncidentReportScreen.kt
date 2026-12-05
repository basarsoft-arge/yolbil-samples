package com.basarsoft.connectedyolbil.auto.ui



import androidx.activity.OnBackPressedCallback
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Template
import com.basarsoft.connectedyolbil.model.IncidentType

class AAIncidentReportScreen(
    carContext: CarContext,
    onTypeSelected: (IncidentType) -> Unit
) : Screen(carContext) {

    private val panel = AAIncidentReportPanel(
        carContext = carContext,
        onTypeSelected = onTypeSelected,
        onClose = { screenManager.pop() },
        onContentChanged = { invalidate() }
    )

    init {
        carContext.onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = panel.back()
        })
    }

    override fun onGetTemplate(): Template = panel.buildContent()
}
