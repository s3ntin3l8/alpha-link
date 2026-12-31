package dev.alpharemote.app.ui

internal fun exposureScaleCommit(
    ordered: Boolean,
    enabled: Boolean,
    moved: Boolean,
    draft: String,
    current: String,
    alreadySent: String?,
): String? {
    if (!ordered || !enabled || !moved) return null
    if (draft == current || draft == alreadySent) return null
    return draft
}
