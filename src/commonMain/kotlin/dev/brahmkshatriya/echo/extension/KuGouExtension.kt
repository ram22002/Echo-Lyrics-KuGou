package dev.brahmkshatriya.echo.extension

import dev.brahmkshatriya.echo.Extension
import dev.brahmkshatriya.echo.dsl.extension
import dev.brahmkshatriya.echo.models.toFeedPage

/**
 * Echo Wasm entry point for KuGou Music.
 */
@Extension("echo_lyrics_kugou")
val echo_lyrics_kugou = extension {
    val preferWord by settings.switch(
        key = KuGouSource.KEY_PREFER_WORD,
        title = "Prefer word timing",
        default = true,
        summary = "Use KRC syllable timings when the payload has them.",
    )
    val lyricsSettings = LyricsSettings(
        strings = emptyMap(),
        booleans = mapOf(KuGouSource.KEY_PREFER_WORD to { preferWord.value }),
        ints = emptyMap(),
    )
    val source: LyricsSource = KuGouSource()

    lyrics {
        forTrack { track, _ ->
            source.search(http, track, lyricsSettings).toFeedPage()
        }
        load { lyrics ->
            val loaded = source.load(http, lyrics, lyricsSettings)
            if (loaded.content == null) throw LyricsException("No lyrics available for this candidate")
            loaded
        }
    }
}
