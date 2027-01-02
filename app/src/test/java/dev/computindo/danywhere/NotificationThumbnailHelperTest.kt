package dev.computindo.danywhere

import dev.computindo.danywhere.download.NotificationThumbnailHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationThumbnailHelperTest {

    @Test
    fun calculateInSampleSizeUsesPowersOfTwoAndHandlesBounds() {
        assertEquals(1, NotificationThumbnailHelper.calculateInSampleSize(500, 300))
        assertEquals(1, NotificationThumbnailHelper.calculateInSampleSize(1024, 768))
        assertEquals(1, NotificationThumbnailHelper.calculateInSampleSize(1920, 1080))
        assertEquals(2, NotificationThumbnailHelper.calculateInSampleSize(2048, 1152))
        assertEquals(2, NotificationThumbnailHelper.calculateInSampleSize(1152, 2048))
        assertEquals(2, NotificationThumbnailHelper.calculateInSampleSize(4000, 3000))
        assertEquals(4, NotificationThumbnailHelper.calculateInSampleSize(4096, 2160))
        assertEquals(4, NotificationThumbnailHelper.calculateInSampleSize(8000, 6000))
        assertEquals(4, NotificationThumbnailHelper.calculateInSampleSize(1024, 1024, maxDimPx = 256))
        assertEquals(1, NotificationThumbnailHelper.calculateInSampleSize(0, 100))
        assertEquals(1, NotificationThumbnailHelper.calculateInSampleSize(100, 0))
        assertEquals(1, NotificationThumbnailHelper.calculateInSampleSize(-50, 100))
        assertEquals(1, NotificationThumbnailHelper.calculateInSampleSize(1000, 1000, maxDimPx = 0))
        assertEquals(1, NotificationThumbnailHelper.calculateInSampleSize(1000, 1000, maxDimPx = -1))
    }

    @Test
    fun calculateScaledDimensionsPreservesAspectRatioWithoutUpscaling() {
        assertEquals(800 to 600, NotificationThumbnailHelper.calculateScaledDimensions(800, 600))
        assertEquals(1024 to 1024, NotificationThumbnailHelper.calculateScaledDimensions(1024, 1024))
        assertEquals(1024 to 576, NotificationThumbnailHelper.calculateScaledDimensions(1920, 1080))
        assertEquals(576 to 1024, NotificationThumbnailHelper.calculateScaledDimensions(1080, 1920))
        assertEquals(1024 to 1024, NotificationThumbnailHelper.calculateScaledDimensions(2048, 2048))
        assertEquals(1024 to 1, NotificationThumbnailHelper.calculateScaledDimensions(4000, 1))
        assertEquals(1 to 1024, NotificationThumbnailHelper.calculateScaledDimensions(1, 4000))
        assertEquals(500 to 250, NotificationThumbnailHelper.calculateScaledDimensions(2000, 1000, maxDimPx = 500))
        assertEquals(0 to 0, NotificationThumbnailHelper.calculateScaledDimensions(0, 100))
        assertEquals(0 to 0, NotificationThumbnailHelper.calculateScaledDimensions(100, 0))
        assertEquals(0 to 0, NotificationThumbnailHelper.calculateScaledDimensions(-10, 10))
        assertEquals(0 to 0, NotificationThumbnailHelper.calculateScaledDimensions(100, 100, maxDimPx = 0))
    }
}
