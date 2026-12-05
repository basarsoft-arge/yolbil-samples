package com.basarsoft.connectedyolbil.infrastructure.runtime.measurement

// Olcum moduna ait runtime ve kontrol yardimcilarini icerir.

import com.basarsoft.yolbil.datasources.LocalVectorDataSource
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.ui.MapEventListener
import com.basarsoft.yolbil.ui.MapMeasureTool

object MeasurementRuntime {
    var measureTool: MapMeasureTool? = null
    var measureDataSource: LocalVectorDataSource? = null
    var measureLayer: VectorLayer? = null
    var measureEventListener: MapEventListener? = null
    var measurePrevEventListener: MapEventListener? = null
}
