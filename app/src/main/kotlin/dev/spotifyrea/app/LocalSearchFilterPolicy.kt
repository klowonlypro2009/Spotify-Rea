package dev.spotifyrea.app

/** Scope for the local-library results shown on the Search page. */
internal enum class LocalSearchFilter(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    PLAYLISTS("Playlists")
}

/**
 * Applies a presentation scope to results already matched by [LocalLibraryFilter].
 *
 * Search matching and result scope are kept separate so catalog metadata results
 * are never mixed into, or treated as playable items from, the local library.
 */
internal object LocalSearchFilterPolicy {
    fun apply(
        matchingResults: LocalLibrarySnapshot,
        filter: LocalSearchFilter
    ): LocalLibrarySnapshot = when (filter) {
        LocalSearchFilter.ALL -> matchingResults
        LocalSearchFilter.SONGS -> matchingResults.copy(playlists = emptyList())
        LocalSearchFilter.PLAYLISTS -> matchingResults.copy(tracks = emptyList())
    }
}
