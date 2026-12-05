package com.basarsoft.connectedyolbil.license

// Lisans kontrolu ve lisans sonuc modelini yoneten siniflari icerir.

enum class LicenseResult {
    OK,
    NOT_FOUND,
    UNAUTHORIZED,
    NETWORK_ERROR,
    SERVER_ERROR,
    PERMISSION_DENIED,
    INVALID_HASH,
    ERROR
}
