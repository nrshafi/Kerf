package io.github.nrshafi.kerf.tools.codec

enum class CodecTab(val label: String) {
    BASE64("Base64"),
    URL("URL"),
    HEX("Hex"),
    JWT("JWT"),
}

data class JwtInspection(
    val headerJson: String = "",
    val payloadJson: String = "",
    val signatureBase64Url: String = "",
    val algorithm: String? = null,
    val issuedAtMillis: Long? = null,
    val notBeforeMillis: Long? = null,
    val expiresAtMillis: Long? = null,
    val isExpired: Boolean? = null,
    val errorMessage: String? = null,
)

data class CodecUiState(
    val activeTab: CodecTab = CodecTab.BASE64,
    val inputText: String = "",
    val outputText: String = "",
    val isDecodeMode: Boolean = false,
    val base64UrlSafe: Boolean = false,
    val base64NoPadding: Boolean = false,
    val urlUsePlusForSpace: Boolean = false,
    val hexSpacedUppercase: Boolean = false,
    val errorMessage: String? = null,
    val jwtInspection: JwtInspection? = null,
    val statusMessage: String? = null,
)
