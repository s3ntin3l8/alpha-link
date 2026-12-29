package dev.alpharemote.app.camera

data class NearbyCamera(
    val address: String,
    val name: String,
    val pairing: Boolean,
    val locationEnabled: Boolean,
)

data class LocationLinkStatus(
    val enabled: Boolean = false,
    val scanning: Boolean = false,
    val cameras: List<NearbyCamera> = emptyList(),
    val cameraName: String? = null,
    val linked: Boolean = false,
    val lastSentAt: Long? = null,
    val message: String = "Location stays off until you send it.",
    val error: String? = null,
)
