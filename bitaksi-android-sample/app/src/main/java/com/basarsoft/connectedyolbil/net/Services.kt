package com.basarsoft.connectedyolbil.net

// Uygulamanin temel ag istemcisi ve servis tanimlarini icerir.

import com.basarsoft.yolbil.navigationui.modal.PoiResult
import com.basarsoft.yolbil.navigationui.modal.PoiSearchRequest
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

interface Services {
    @POST("api/v1/POI/AdvancedPoiSearch")
    @Headers("Content-Type: application/json")
    fun getPoi(@Body request: PoiSearchRequest): Call<PoiResult>


}
