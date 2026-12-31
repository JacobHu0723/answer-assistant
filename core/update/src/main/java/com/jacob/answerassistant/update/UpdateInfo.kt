package com.jacob.answerassistant.update

/**
 * One downloadable release. Both URLs must refer to the same signed APK.
 *
 * @param versionName release tag without a leading `v` (for example `0.2.0`).
 * @param releaseNotes plain release body without the digest footer.
 * @param apkUrl download URL of the preferred source.
 * @param apkSize asset size in bytes, or 0 when absent.
 * @param sha256 hex digest when the release publishes one.
 */
data class UpdateInfo(
    val versionName: String,
    val releaseNotes: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256: String? = null,
    val alternateApkUrl: String? = null,
)
