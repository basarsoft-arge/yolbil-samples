package com.basarsoft.connectedyolbil.net

// Uygulamanin temel ag istemcisi ve servis tanimlarini icerir.

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkInfo
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.google.gson.ExclusionStrategy
import com.google.gson.FieldAttributes
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.annotations.Expose
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {
    private var retrofit: Retrofit? = null
    private var longRetrofit: Retrofit? = null

    fun getRetrofitInstance(): Retrofit {
        if (retrofit == null) {
            val httpClient = OkHttpClient.Builder()
                .callTimeout(1, TimeUnit.MINUTES)
                .connectTimeout(1, TimeUnit.MINUTES)
                .readTimeout(1, TimeUnit.MINUTES)
                .writeTimeout(1, TimeUnit.MINUTES)

            retrofit = Retrofit.Builder()
                .baseUrl(BaseSettings.BASE_URL_SERVICE)
                .addConverterFactory(GsonConverterFactory.create(getCustomGson()))
                .client(httpClient.build())
                .build()
        }
        return retrofit!!
    }

    fun getLongRetrofitInstance(): Retrofit {//Uzun sürebilecek işlemler için gerekebiliyor
        if (longRetrofit == null) {
            val httpClient = OkHttpClient.Builder()
                .callTimeout(5, TimeUnit.MINUTES)
                .connectTimeout(5, TimeUnit.MINUTES)
                .readTimeout(5, TimeUnit.MINUTES)
                .writeTimeout(5, TimeUnit.MINUTES)

            longRetrofit = Retrofit.Builder()
                .baseUrl(BaseSettings.BASE_URL_SERVICE)
                .addConverterFactory(GsonConverterFactory.create(getCustomGson()))
                .client(httpClient.build())
                .build()
        }
        return longRetrofit!!
    }

    fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork: NetworkInfo? = cm.activeNetworkInfo
        return activeNetwork != null && activeNetwork.isConnectedOrConnecting
    }

    fun getCustomGson(): Gson {
        return GsonBuilder().setDateFormat("yyyy-MM-dd'T'HH:mm:ss")
            .addSerializationExclusionStrategy(object : ExclusionStrategy {
                override fun shouldSkipField(fieldAttributes: FieldAttributes): Boolean {
                    val expose = fieldAttributes.getAnnotation(Expose::class.java)
                    return expose != null && !expose.serialize
                }

                override fun shouldSkipClass(aClass: Class<*>): Boolean {
                    return false
                }
            })
            .addDeserializationExclusionStrategy(object : ExclusionStrategy {
                override fun shouldSkipField(fieldAttributes: FieldAttributes): Boolean {
                    return false
                }

                override fun shouldSkipClass(aClass: Class<*>): Boolean {
                    return false
                }
            }).create()
    }
}
