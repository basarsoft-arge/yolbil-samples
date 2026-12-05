package com.basarsoft.connectedyolbil.screens.map.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.basarsoft.connectedyolbil.screens.map.navigation.*

// Design-only data. Runtime always uses NavigationCommand.gatewayGuidance.
@Preview(name = "Tabela · gündüz", widthDp = 390, showBackground = true)
@Composable
private fun GuidanceDayPreview() = GuidancePreview(false, false)

@Preview(name = "Tabela · gece", widthDp = 390, showBackground = true)
@Composable
private fun GuidanceNightPreview() = GuidancePreview(true, false)

@Preview(name = "Tabela · kompakt", widthDp = 360, showBackground = true)
@Composable
private fun GuidanceCompactPreview() = GuidancePreview(true, true)

@Composable
private fun GuidancePreview(dark: Boolean, compact: Boolean) {
    val sign = GatewaySign("green", "12", listOf(
        listOf(GatewaySignPart("O-20", true), GatewaySignPart("E90", true)),
        listOf(GatewaySignPart("Havalimanı", false), GatewaySignPart("", false, "airport")),
        listOf(GatewaySignPart("Eskişehir · İstanbul", false))
    ))
    val data = GatewayGuidance("Sağda kalın", "slight_right", listOf(sign), listOf(
        GatewayLane(listOf("straight"), false), GatewayLane(listOf("straight"), false),
        GatewayLane(listOf("straight", "slight_right"), true), GatewayLane(listOf("slight_right"), true)
    ), 4, listOf(GatewayRoadAlert(152, 4, "Radar", 350.0), GatewayRoadAlert(13, 1, "Gizli Buzlanma", 460.0)))
    MaterialTheme {
        Column(Modifier.fillMaxWidth().background(if (dark) Color(0xFF0C1521) else Color(0xFFE0E9E7)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)) {
            GatewaySignboards(data.signs, "450 m", android.R.drawable.ic_media_next, data.modifier, dark, compact)
            GatewayLaneStrip(data, compact)
        }
    }
}

@Preview(name = "Manevraya bağlı şeritler", widthDp = 360, showBackground = true)
@Composable
private fun FocusedLanePreview() {
    val data = GatewayGuidance("Sağda kalın", "slight_right", emptyList(), listOf(
        GatewayLane(listOf("straight"), false), GatewayLane(listOf("slight_right"), true)
    ), 2, emptyList())
    Column {
        GatewayManeuverCard("Çevre Yolu", "Sağda kalın", "250 m", android.R.drawable.ic_media_next, true)
        GatewayLaneStrip(data, true)
    }
}

@Preview(name = "Tek alan · radar", widthDp = 360, showBackground = true)
@Composable
private fun FocusedRadarPreview() {
    val data = GatewayGuidance("", "", emptyList(), emptyList(), null,
        listOf(GatewayRoadAlert(152, 4, "Radar", 200.0)))
    GatewayRoadGuidance(data, true, true)
}

@Preview(name = "Yeni manevra · dar ekran", widthDp = 280, showBackground = true)
@Composable
private fun NarrowManeuverPreview() {
    GatewayManeuverCard("Şehit Turgut Burkay Korkmaz Bulvarı", "Sağa dönün", "900 m", android.R.drawable.ic_media_next, true)
}

@Preview(name = "Çoklu tabela · yan yana", widthDp = 390, showBackground = true)
@Preview(name = "Çoklu tabela · dar ekran", widthDp = 280, showBackground = true)
@Preview(name = "Çoklu tabela · büyük yazı", widthDp = 390, fontScale = 1.5f, showBackground = true)
@Composable
private fun MultipleSignsPreview() {
    val signs = listOf(
        GatewaySign("green", "K.3", listOf(
            listOf(GatewaySignPart("İstanbul Havalimanı", false), GatewaySignPart("", false, "airport")),
            listOf(GatewaySignPart("O-20", true), GatewaySignPart("E90", true)))),
        GatewaySign("blue", "", listOf(listOf(GatewaySignPart("Şehit Turgut Burkay Korkmaz Bulvarı", false)))),
        GatewaySign("brown", "", listOf(listOf(GatewaySignPart("Tarihi Kent Merkezi", false))))
    )
    MaterialTheme {
        GatewaySignboards(signs, "120 m", android.R.drawable.ic_media_next, "right", false, false,
            Modifier.padding(8.dp), maneuverText = "Sağa dönün")
    }
}

@Preview(name = "Yatay pano · 2 tabela", widthDp = 390, showBackground = true)
@Composable
private fun TwoPanelBoardPreview() = HorizontalBoardPreview(2)

@Preview(name = "Yatay pano · 4 tabela", widthDp = 700, showBackground = true)
@Composable
private fun FourPanelBoardPreview() = HorizontalBoardPreview(4)

@Preview(name = "Yatay pano · 5 tabela · dar", widthDp = 360, showBackground = true)
@Preview(name = "Yatay pano · 5 tabela · büyük yazı", widthDp = 390, fontScale = 1.5f, showBackground = true)
@Composable
private fun FivePanelBoardPreview() = HorizontalBoardPreview(5)

@Composable
private fun HorizontalBoardPreview(count: Int) {
    val signs = listOf(
        GatewaySign("green", "", listOf(listOf(GatewaySignPart("Samsun", false)), listOf(GatewaySignPart("İstanbul", false)))),
        GatewaySign("blue", "", listOf(listOf(GatewaySignPart("Ankara", false)), listOf(GatewaySignPart("Eskişehir", false)))),
        GatewaySign("white", "", listOf(listOf(GatewaySignPart("Havalimanı", false), GatewaySignPart("", false, "airport")), listOf(GatewaySignPart("Kızılay", false)))),
        GatewaySign("blue", "", listOf(listOf(GatewaySignPart("Konya", false)), listOf(GatewaySignPart("Niğde", false)))),
        GatewaySign("brown", "", listOf(listOf(GatewaySignPart("Tarihi Kent Merkezi", false))))
    )
    MaterialTheme {
        GatewaySignboards(signs.take(count), "", android.R.drawable.ic_media_next, "right", false, false,
            Modifier.padding(8.dp), showDetails = false)
    }
}
