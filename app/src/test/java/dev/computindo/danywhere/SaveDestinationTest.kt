package dev.computindo.danywhere

import dev.computindo.danywhere.download.SaveDestination
import org.junit.Assert.assertEquals
import org.junit.Test

class SaveDestinationTest {
    @Test
    fun normalizesSubfolderPaths() {
        assertEquals("Download/Danywhere", SaveDestination.normalizeSubfolder(""))
        assertEquals("Download/Danywhere", SaveDestination.normalizeSubfolder("   "))
        assertEquals("Download", SaveDestination.normalizeSubfolder("Download"))
        assertEquals("Download/Danywhere/Video", SaveDestination.normalizeSubfolder("Danywhere\\Video/"))
        assertEquals("Download/Danywhere/Audio", SaveDestination.normalizeSubfolder("/Download//Danywhere///Audio/"))
    }

    @Test
    fun stripsKnownExtensionsAndResolvesDisplayNames() {
        assertEquals("my video", SaveDestination.stripKnownExtension("my video.mp4", "mp4"))
        assertEquals("track.final", SaveDestination.stripKnownExtension("track.final.mp3", "mp3"))
        assertEquals("clip.v2", SaveDestination.stripKnownExtension("clip.v2", "mp4"))

        assertEquals(
            "Video Keren.mp4",
            SaveDestination.resolveDisplayName("Video Keren.mp4", "fallback", "mp4"),
        )
        assertEquals(
            "a_b_c_d.mp3",
            SaveDestination.resolveDisplayName("a/b:c*d", "fallback", ".MP3"),
        )
        assertEquals(
            "fallback_name.jpg",
            SaveDestination.resolveDisplayName("   ", "fallback_name.jpg", "jpg"),
        )
    }

    @Test
    fun resolvesCarouselFileNamesWithOneBasedIndex() {
        assertEquals(
            "liburan_bali_1.jpg",
            SaveDestination.resolveCarouselFileName("liburan_bali.jpg", "fallback", 1, "jpg"),
        )
        assertEquals(
            "post_ig_3.webp",
            SaveDestination.resolveCarouselFileName(null, "post_ig", 3, ".webp"),
        )
    }

    @Test
    fun formatsFolderDisplayLabelForRelativeAndTreeUri() {
        assertEquals(
            "Download/Danywhere/Foto",
            SaveDestination.folderDisplayLabel("Danywhere/Foto", null),
        )
        assertEquals(
            "Download/Danywhere",
            SaveDestination.folderDisplayLabel(
                "Danywhere/Video",
                "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FDanywhere",
            ),
        )
    }
}
