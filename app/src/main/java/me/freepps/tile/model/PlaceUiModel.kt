package me.freepps.tile.model

data class PlaceUiModel(
    val id: String,
    val name: String,
    val ssid: String,
    val bssids: List<String>,
    val bssidCheck: Boolean = true,
)
