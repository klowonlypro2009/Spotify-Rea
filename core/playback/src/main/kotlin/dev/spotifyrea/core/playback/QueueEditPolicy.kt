package dev.spotifyrea.core.playback

/**
 * Boundary rules for the queue's one-step edit controls.
 *
 * These helpers do not hold queue state. The Media3 Player remains the
 * source of truth; this object only decides which controls are valid.
 */
object QueueEditPolicy {

    fun canMoveUp(index: Int, itemCount: Int): Boolean =
        itemCount > 1 && index in 1 until itemCount

    fun canMoveDown(index: Int, itemCount: Int): Boolean =
        itemCount > 1 && index >= 0 && index < itemCount - 1

    fun canRemove(index: Int, itemCount: Int): Boolean =
        itemCount > 0 && index in 0 until itemCount

    /**
     * Resolves a row's captured position against the live queue before applying an edit.
     * The preferred index wins when it still identifies the same media item; otherwise
     * the first matching media ID is used. Duplicate IDs represent the same underlying
     * local media item, so choosing another occurrence remains semantically equivalent.
     */
    fun resolveIndex(mediaIds: List<String>, expectedMediaId: String, preferredIndex: Int): Int? {
        if (expectedMediaId.isBlank()) return null
        if (preferredIndex in mediaIds.indices && mediaIds[preferredIndex] == expectedMediaId) {
            return preferredIndex
        }
        return mediaIds.indexOfFirst { it == expectedMediaId }.takeIf { it >= 0 }
    }

    /** Returns a valid destination for a dropped queue item, or null for a no-op/invalid drop. */
    fun dropTarget(fromIndex: Int, targetIndex: Int, itemCount: Int): Int? {
        if (!canRemove(fromIndex, itemCount) || !canRemove(targetIndex, itemCount)) return null
        return targetIndex.takeIf { it != fromIndex }
    }
}
