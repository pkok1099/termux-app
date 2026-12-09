package com.termux.app.api.file

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileReceiverActivityTest {

    @Test
    fun testIsSharedTextAnUrl() {
        val validUrls = listOf(
            "http://example.com",
            "https://example.com",
            "https://example.com/path/parameter=foo",
            "magnet:?xt=urn:btih:d540fc48eb12f2833163eed6421d449dd8f1ce1f&dn=Ubuntu+desktop+19.04+%2864bit%29&tr=udp%3A%2F%2Ftracker.openbittorrent.com%3A80&tr=udp%3A%2F%2Ftracker.publicbt.com%3A80&tr=udp%3A%2F%2Ftracker.ccc.de%3A80"
        )
        for (url in validUrls) {
            assertTrue(FileReceiverActivity.isSharedTextAnUrl(url))
        }

        val invalidUrls = listOf(
            "a test with example.com",
            ""
        )
        for (url in invalidUrls) {
            assertFalse(FileReceiverActivity.isSharedTextAnUrl(url))
        }
        assertFalse(FileReceiverActivity.isSharedTextAnUrl(null))
    }
}
