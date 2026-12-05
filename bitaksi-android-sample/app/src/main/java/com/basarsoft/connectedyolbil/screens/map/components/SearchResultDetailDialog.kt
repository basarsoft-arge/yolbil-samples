package com.basarsoft.connectedyolbil.screens.map.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.model.dto.displaySubtitle
import com.basarsoft.connectedyolbil.model.dto.displayTitle
import com.basarsoft.connectedyolbil.model.dto.searchSourceLabel
import com.basarsoft.connectedyolbil.model.dto.searchTypeLabel
import com.basarsoft.connectedyolbil.R
import androidx.compose.ui.res.stringResource

@Composable
fun SearchResultDetailDialog(
    item: DTOAddressInfo,
    detailJson: String?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onStartRoute: (() -> Unit)?
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = item.displayTitle(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.searchSourceLabel()?.let { DetailPill(it) }
                    item.searchTypeLabel().takeIf { it.isNotBlank() }?.let { DetailPill(it) }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    )
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = item.displaySubtitle(),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        item.searchWkt?.takeIf { it.isNotBlank() }?.let {
                            Spacer(modifier = Modifier.height(8.dp))
                            DetailField(stringResource(R.string.txt_detail_geometry), it)
                        }
                    }
                }
                item.searchHistoryDate?.takeIf { it.isNotBlank() }?.let {
                    DetailField(stringResource(R.string.txt_detail_history_time), it)
                }
                item.il?.takeIf { it.isNotBlank() }?.let { DetailField(stringResource(R.string.txt_province), it) }
                item.ilce?.takeIf { it.isNotBlank() }?.let { DetailField(stringResource(R.string.txt_district), it) }
                item.mahalle?.takeIf { it.isNotBlank() }?.let { DetailField(stringResource(R.string.txt_neighbourhood), it) }
                item.csb?.takeIf { it.isNotBlank() }?.let { DetailField("Cadde/Sokak", it) }
                when {
                    isLoading -> Text(stringResource(R.string.txt_detail_loading), style = MaterialTheme.typography.bodySmall)
                    !detailJson.isNullOrBlank() -> DetailField(stringResource(R.string.txt_detail_raw), detailJson)
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        },
        confirmButton = {
            if (onStartRoute != null) {
                Button(onClick = onStartRoute) {
                    Text(stringResource(R.string.txt_start_route))
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.txt_close))
            }
        }
    )
}

@Composable
private fun DetailField(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun DetailPill(text: String) {
    Box {
        Card(
            shape = RoundedCornerShape(999.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}
