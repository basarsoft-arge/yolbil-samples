package com.basarsoft.connectedyolbil.core.network

// Cihazın aktif ağ bağlantısı ve internet erişimi durumunu kontrol eden yardımcıları barındırır.

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.widget.Toast
import com.basarsoft.connectedyolbil.R
import java.io.IOException

object NetworkUtils {

    /**
     * Gerçek internet bağlantısını kontrol eder.
     * @param context Uygulamanın context'i
     * @return İnternet bağlantısı varsa true, yoksa false
     */
    fun isInternetAvailable(context: Context): Boolean {
        val connectivityManager =
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return showNoInternetToastAndReturnFalse(context)

        val isConnected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val network = connectivityManager.activeNetwork ?: return showNoInternetToastAndReturnFalse(context)
            val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return showNoInternetToastAndReturnFalse(context)

            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } else {
            @Suppress("DEPRECATION")
            val activeNetworkInfo = connectivityManager.activeNetworkInfo
            activeNetworkInfo != null && activeNetworkInfo.isConnected
        }

        if (!isConnected) showNoInternetToast(context)
        return isConnected
    }

    private fun showNoInternetToastAndReturnFalse(context: Context): Boolean {
        showNoInternetToast(context)
        return false
    }


    /**
     * Google'a ping atarak gerçek internet bağlantısını kontrol eder.
     * @return İnternet bağlantısı varsa true, yoksa false
     */
    private fun pingGoogle(): Boolean {
        return try {
            val process = Runtime.getRuntime().exec("ping -c 1 www.google.com")
            val returnVal = process.waitFor()
            return returnVal == 0
        } catch (e: IOException) {
            false
        } catch (e: InterruptedException) {
            false
        }
    }

    /**
     * İnternet yoksa kullanıcıya Toast ile uyarı gösterir.
     */
    private fun showNoInternetToast(context: Context) {
        Toast.makeText(context, R.string.txt_network, Toast.LENGTH_SHORT).show()
    }
}
