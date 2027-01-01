plugins {
    id("dev.brahmkshatriya.echo.wasm") version "1.1.1"
}

echoExtensionRepo {
    packageId = "dev.brahmkshatriya.echo.extension.echo_lyrics_kugou"
    version = "1.1.1"
    versionCode = 2
    minEchoVersion = "0.1.0"
    author("ram22002", "https://github.com/ram22002")
    repoUrl = "https://github.com/ram22002/Echo-Lyrics-KuGou"
    license = "GPL-3.0"

    extension("echo_lyrics_kugou") {
        name = "KuGou Music"
        description = "KuGou lyrics with KRC word timing and LRC fallback."
        icon = "icon.png"
        tags("lyrics")

        permissions {
            http("mobiles.kugou.com", "lyrics.kugou.com")
        }
    }
}
