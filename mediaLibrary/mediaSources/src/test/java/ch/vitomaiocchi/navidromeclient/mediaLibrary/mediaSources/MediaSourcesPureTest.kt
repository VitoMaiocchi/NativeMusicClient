/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Unit tests the cover size bucket, memory key and safe file name helpers.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.mediaSources

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaSourcesPureTest {
    @Test
    fun coverSizesRoundUpToBuckets() {
        assertEquals(128, coverBucket(0))
        assertEquals(128, coverBucket(1))
        assertEquals(128, coverBucket(128))
        assertEquals(256, coverBucket(129))
        assertEquals(256, coverBucket(256))
        assertEquals(512, coverBucket(257))
        assertEquals(512, coverBucket(512))
        assertEquals(1024, coverBucket(513))
        assertEquals(1024, coverBucket(1024))
        assertEquals(1024, coverBucket(9999))
    }

    @Test
    fun memoryKeyCombinesIdAndBucket() {
        assertEquals("al-42@256", coverMemoryKey("al-42", 256))
    }

    @Test
    fun safeFileNameRemovesPathSeparators() {
        assertEquals("a_b_c", safeFileName("a/b\\c"))
    }
}
