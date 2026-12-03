package com.jacob.answerassistant.update

/** Numeric `major.minor.patch` identity of a release tag. */
internal data class SemanticVersion(val major: Int, val minor: Int, val patch: Int)

/**
 * Parses a release tag or app version into a comparable triple. A leading `v` and any
 * `-suffix` / `+suffix` are ignored; missing components count as 0 (`0.1` equals `0.1.0`).
 * Returns null when a component is not a plain number.
 */
internal fun parseVersion(raw: String): SemanticVersion? {
    val stripped = raw.trim().removePrefix("v").removePrefix("V")
    val numeric = stripped.substringBefore('-').substringBefore('+').trim()
    if (numeric.isEmpty()) return null
    val parts = numeric.split('.')
    if (parts.size !in 1..3) return null
    val numbers = parts.map { part ->
        if (part.isEmpty() || !part.all { it in '0'..'9' }) return null
        part.toIntOrNull() ?: return null
    }
    return SemanticVersion(
        major = numbers[0],
        minor = numbers.getOrElse(1) { 0 },
        patch = numbers.getOrElse(2) { 0 },
    )
}

/** Positive when [remote] is newer than [current], 0 when equal, negative when older. */
internal fun compareVersions(remote: String, current: String): Int? {
    val remoteVersion = parseVersion(remote) ?: return null
    val currentVersion = parseVersion(current) ?: return null
    return compareValuesBy(
        remoteVersion,
        currentVersion,
        { it.major },
        { it.minor },
        { it.patch },
    )
}
