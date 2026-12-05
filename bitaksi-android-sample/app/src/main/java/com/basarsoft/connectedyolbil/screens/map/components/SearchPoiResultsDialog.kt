package com.basarsoft.connectedyolbil.screens.map.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.model.dto.displaySubtitle
import com.basarsoft.connectedyolbil.model.dto.displayTitle
import com.basarsoft.connectedyolbil.model.dto.searchSourceLabel
import com.basarsoft.connectedyolbil.model.dto.searchTypeLabel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.R
import androidx.compose.ui.res.stringResource

@Composable
fun SearchPoiResultsDialog(
    title: String,
    poiResults: List<DTOAddressInfo>,
    mapSettingsViewModel: MapSettingsViewModel,
    onDismiss: () -> Unit,
    onPoiSelected: (DTOAddressInfo) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = mapSettingsViewModel.appColors.Neutral50),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = mapSettingsViewModel.appColors.Neutral900
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.txt_locations_found, poiResults.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = mapSettingsViewModel.appColors.Neutral700
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 460.dp)) {
                    items(poiResults, key = { it.hashCode() }) { poi ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPoiSelected(poi)
                                    onDismiss()
                                }
                                .padding(vertical = 4.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = mapSettingsViewModel.appColors.Neutral50
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .height(38.dp)
                                        .width(38.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "\u2022",
                                        color = mapSettingsViewModel.appColors.AccentForeground,
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                }
                                Column(modifier = Modifier.fillMaxWidth(0.84f)) {
                                    val badge = listOfNotNull(
                                        poi.searchSourceLabel(),
                                        poi.searchTypeLabel().takeIf { it.isNotBlank() }
                                    ).joinToString(" • ")
                                    if (badge.isNotBlank()) {
                                        Text(
                                            text = badge,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mapSettingsViewModel.appColors.AccentForeground
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }
                                    Text(
                                        text = poi.displayTitle(),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = mapSettingsViewModel.appColors.Neutral900,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = poi.displaySubtitle(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = mapSettingsViewModel.appColors.Neutral700,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
