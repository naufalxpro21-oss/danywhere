package dev.computindo.danywhere

import dev.computindo.danywhere.download.ParallelDownloader
import dev.computindo.danywhere.download.RangeSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParallelDownloaderTest {
    @Test
    fun plansAlignedDisjointRangesCoveringWholeFile() {
        val total = 15L * 1024L * 1024L + 123L
        val segments = ParallelDownloader.planRanges(totalBytes = total, connections = 6)

        assertEquals(6, segments.size)
        assertEquals(0L, segments.first().start)
        assertEquals(total - 1L, segments.last().end)

        for (i in segments.indices) {
            val seg = segments[i]
            assertTrue(seg.start <= seg.end)
            if (i < segments.lastIndex) {
                assertEquals(0L, (seg.end + 1L) % ParallelDownloader.ALIGN_BYTES)
                assertEquals(seg.end + 1L, segments[i + 1].start)
            }
        }
    }

    @Test
    fun fallsBackToSingleRangeForSmallFiles() {
        val small = ParallelDownloader.planRanges(totalBytes = 1500L * 1024L, connections = 6)
        assertEquals(1, small.size)
        assertEquals(0L, small[0].start)
        assertEquals(1500L * 1024L - 1L, small[0].end)

        assertTrue(ParallelDownloader.planRanges(totalBytes = 0L, connections = 6).isEmpty())
    }

    @Test
    fun stealsSplitOnlyOutsideSafeZoneAndMinimumSize() {
        val active = RangeSegment(
            start = 0L,
            cursor = 100L * 1024L,
            end = 6L * 1024L * 1024L - 1L,
            active = true,
            done = false,
        )
        val list = mutableListOf(active)
        val stolen = ParallelDownloader.stealSplitLocked(list)

        assertNotNull(stolen)
        assertEquals(2, list.size)
        assertEquals(active.end + 1L, stolen!!.start)
        assertEquals(6L * 1024L * 1024L - 1L, stolen.end)
        assertTrue(stolen.start > active.cursor + 128L * 1024L)
        assertEquals(0L, stolen.start % ParallelDownloader.ALIGN_BYTES)

        val tooSmall = mutableListOf(
            RangeSegment(start = 0L, cursor = 0L, end = 1024L * 1024L, active = true, done = false),
        )
        assertNull(ParallelDownloader.stealSplitLocked(tooSmall))
    }

    @Test
    fun computesClampedAggregatePercent() {
        assertEquals(0, ParallelDownloader.aggregatePercent(50L, 0L))
        assertEquals(0, ParallelDownloader.aggregatePercent(-10L, 100L))
        assertEquals(50, ParallelDownloader.aggregatePercent(500L, 1000L))
        assertEquals(100, ParallelDownloader.aggregatePercent(1500L, 1000L))
    }
}
