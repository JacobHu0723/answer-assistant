package com.jacob.answerassistant.update

/**
 * One downloadable release from GitHub.
 *
 * @param versionName release tag without a leading `v` (for example `0.2.0`).
 * @param releaseNotes plain release body as published on GitHub.
 * @param apkUrl browser download URL of the first `.apk` asset.
 * @param apkSize asset size in bytes as reported by GitHub; 0 when absent.
 * @param sha256 lowercase hex digest when the release publishes a `sha256:` digest.
 */
data class UpdateInfo(
    val versionName: String,
    val releaseNotes: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256: String? = null,
)
