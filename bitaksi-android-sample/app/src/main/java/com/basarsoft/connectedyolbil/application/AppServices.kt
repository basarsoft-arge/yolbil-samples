package com.basarsoft.connectedyolbil.application

import com.basarsoft.connectedyolbil.infrastructure.runtime.MapRuntimeController

// AppContainer içindeki sık kullanılan servisleri kısa erişim noktası olarak dışarı açar.
// Bu dosya dependency kurmaz, yalnızca mevcut singleton benzeri nesnelere erişim verir.
val appRuntimeState: AppRuntimeState
    get() = MyApplication.instance.appContainer.appRuntimeState

val mapRuntimeController: MapRuntimeController
    get() = MyApplication.instance.appContainer.mapRuntimeController
