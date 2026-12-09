package org.curodav.sound.music

import androidx.work.WorkInfo.State
import org.curodav.sound.music.DownloadQueue.Work
import org.curodav.sound.music.QueuedSong.Status
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadQueueTest {
    @Test fun downloadingComesFirstAndWaitingSaysWhatFor() {
        val (open, failed) = DownloadQueue.rows(listOf(Work("a", State.ENQUEUED, wifi = true), Work("b", State.BLOCKED, wifi = false), Work("c", State.RUNNING, wifi = true)))
        assertEquals(listOf("c" to Status.Downloading, "a" to Status.WaitingForWifi, "b" to Status.WaitingForConnection), open.map { it.path to it.status })
        assertEquals(emptyList<QueuedSong>(), failed)
    }

    @Test fun aFailedSongShowsOnlyWhileNothingNewerIsOnItsWay() {
        val (open, failed) = DownloadQueue.rows(listOf(Work("a", State.FAILED, false), Work("a", State.ENQUEUED, false), Work("b", State.FAILED, false),
            Work("b", State.FAILED, false), Work("c", State.FAILED, false), Work("c", State.SUCCEEDED, false), Work("d", State.CANCELLED, false)))
        assertEquals(listOf("a"), open.map { it.path })
        assertEquals(listOf("b"), failed.map { it.path })
    }
}
