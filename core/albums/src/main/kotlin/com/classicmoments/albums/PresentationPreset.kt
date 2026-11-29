package com.classicmoments.albums

/** Small reusable catalogue; full page-layout/media templates are a later milestone. */
enum class PresentationPreset(val storageId: String, val label: String,
    val theme: AlbumTheme, val transition: AlbumTransition) {
    CLASSIC_ELEGANCE("classic-elegance", "Classic Elegance", AlbumTheme.CLASSIC, AlbumTransition.FADE),
    MIDNIGHT_CINEMA("midnight-cinema", "Midnight Cinema", AlbumTheme.MIDNIGHT, AlbumTransition.SLIDE),
    GARDEN_MEMORIES("garden-memories", "Garden Memories", AlbumTheme.GARDEN, AlbumTransition.FADE);

    fun matches(album: Album) = album.theme == theme && album.transition == transition
    fun applyTo(album: Album) = album.copy(theme = theme, transition = transition)
}
