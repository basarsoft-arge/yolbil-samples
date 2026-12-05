package com.basarsoft.connectedyolbil.net

// Uygulamanin temel ag istemcisi ve servis tanimlarini icerir.

interface ApiRequestListener<T> {
    fun onResponse(response: T)
    fun onFailure(t: Throwable)
}
