package com.basarsoft.connectedyolbil.model.dto

// Ag ve servis katmaninda kullanilan DTO model tanimlarini icerir.

class DTOAddressInfoList {
    var addressInfoListData: List<List<DTOAddressInfo>>? = null

    fun getAddressInfoList(): List<List<DTOAddressInfo>>? {
        return addressInfoListData
    }
}
