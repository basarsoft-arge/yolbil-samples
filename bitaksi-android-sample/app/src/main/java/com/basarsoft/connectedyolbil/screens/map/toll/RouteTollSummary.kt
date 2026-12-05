package com.basarsoft.connectedyolbil.screens.map.toll

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.basarsoft.connectedyolbil.R
import java.text.NumberFormat

@Composable
fun routeTollSummaryText(route: RouteTollAlternative?): String = routeTollSummaryText(LocalContext.current, route)

fun routeTollSummaryText(context: Context, route: RouteTollAlternative?): String = when (route?.status) {
    null -> ""
    RouteTollStatus.LOADING -> context.getString(R.string.route_toll_loading)
    RouteTollStatus.FREE -> ""
    RouteTollStatus.INCOMPLETE, RouteTollStatus.UNAVAILABLE -> context.getString(R.string.route_toll_unavailable)
    RouteTollStatus.PRICED -> {
        val price = NumberFormat.getNumberInstance().format(requireNotNull(route.totalPrice))
        context.getString(if (route.estimated) R.string.route_toll_estimated_price else R.string.route_toll_price, price)
    }
}
