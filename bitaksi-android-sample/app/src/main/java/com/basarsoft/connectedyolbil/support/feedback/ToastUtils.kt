package com.basarsoft.connectedyolbil.support.feedback

// Arayuz katmaninda tekrar kullanilan kucuk yardimci bilesen ve fonksiyonlari icerir.

import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object ToastUtils {

    fun show(context: Context, message: String, duration: Int = Toast.LENGTH_LONG) {
        CoroutineScope(Dispatchers.Main).launch {
            Toast.makeText(context, message, duration).show()
        }
    }

    suspend fun showSuspend(context: Context, message: String, duration: Int = Toast.LENGTH_SHORT) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, message, duration).show()
        }
    }
}
