package com.basarsoft.connectedyolbil.search

import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo

// Decimal degrees, in latitude/longitude order. Decimal separator is always a dot.
private val coordinatePattern = Regex(
    """^([+-]?\d+(?:\.\d+)?)\s*(?:,\s*|\s+)([+-]?\d+(?:\.\d+)?)$"""
)

internal fun parseCoordinateSearch(query: String): DTOAddressInfo? {
    val match = coordinatePattern.matchEntire(query.trim()) ?: return null
    val latitude = match.groupValues[1].toDoubleOrNull() ?: return null
    val longitude = match.groupValues[2].toDoubleOrNull() ?: return null
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null

    return DTOAddressInfo(
        adres = "$latitude, $longitude",
        enlem = latitude,
        boylam = longitude,
        searchSource = "coordinate"
    )
}
