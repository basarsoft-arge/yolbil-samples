package com.basarsoft.connectedyolbil.net

// Uygulamanin temel ag istemcisi ve servis tanimlarini icerir.


import com.basarsoft.yolbil.navigationui.modal.PoiResult
import com.basarsoft.yolbil.navigationui.modal.PoiSearchRequest
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response


object ApiRequest {
    private val services: Services = ApiClient.getRetrofitInstance().create(Services::class.java)

    fun getPoiSearch(poiSearchRequest: PoiSearchRequest, listener: ApiRequestListener<PoiResult>) {
        val call: Call<PoiResult> = services.getPoi(poiSearchRequest)
       // Log.d("POI_REQUEST_JSON", Gson().toJson(poiSearchRequest))

        call.enqueue(object : Callback<PoiResult> {
            override fun onResponse(call: Call<PoiResult>, response: Response<PoiResult>) {
                if (response.isSuccessful && response.body() != null) {
                    listener.onResponse(response.body()!!)
                } else {
                    listener.onFailure(Throwable("Sunucu hatası: ${response.code()}"))
                }
            }

            override fun onFailure(call: Call<PoiResult>, t: Throwable) {
                listener.onFailure(t)
            }
        })
    }



}
