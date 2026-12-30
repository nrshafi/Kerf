package io.github.nrshafi.kerf.tools.checksum

data class MagicFileMatch(
    val detectedType: String,
    val mimeType: String,
    val expectedExtensions: List<String>,
    val extensionMatches: Boolean?,
)

data class ChecksumReport(
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val sha512: String,
    val sha1: String,
    val md5: String,
    val crc32: String,
    val magicMatch: MagicFileMatch,
)

sealed interface HashVerificationState {
    data object None : HashVerificationState
    data class Match(val algorithm: String) : HashVerificationState
    data object Mismatch : HashVerificationState
}

data class ChecksumUiState(
    val selectedUri: String? = null,
    val isHashing: Boolean = false,
    val progressFraction: Float = 0f,
    val report: ChecksumReport? = null,
    val expectedHashInput: String = "",
    val verification: HashVerificationState = HashVerificationState.None,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)
