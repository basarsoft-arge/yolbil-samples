package com.basarsoft.connectedyolbil.application

// AppContainer nesnesine uygulama genelinden kisa erisim saglayan yardimcilari icerir.

import android.content.Context

val Context.appContainer: AppContainer
    get() = (applicationContext as MyApplication).appContainer
