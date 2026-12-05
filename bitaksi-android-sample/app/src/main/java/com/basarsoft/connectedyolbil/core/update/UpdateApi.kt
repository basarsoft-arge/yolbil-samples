package com.basarsoft.connectedyolbil.core.update

// Uzak sürüm konfigürasyonunu çekmek için kullanılan Retrofit API sözleşmesini tanımlar.

import retrofit2.http.GET
import retrofit2.http.Url

data class VersionConfigDto(
    val version: String,
    val versionCode: Long? = null,
    val forceUpdate: Boolean,
    val description: String?,
    val releaseDate: String?,
    val redirectUrl: String?
)

data class ReleaseNoteDto(
    val id: String = "",
    val version: String = "",
    val publishedAt: String? = null,
    val enabled: Boolean = false,
    val showOncePerVersion: Boolean = true,
    val title: String = "",
    val items: List<String> = emptyList()
)

interface UpdateApi {
    @GET
    suspend fun getVersionConfig(@Url url: String): VersionConfigDto

    @GET
    suspend fun getReleaseNotes(@Url url: String): ReleaseNoteDto
}
