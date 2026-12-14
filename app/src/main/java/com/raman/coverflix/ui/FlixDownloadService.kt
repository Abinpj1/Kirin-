package com.raman.coverflix.ui

import android.app.Notification
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import com.raman.coverflix.R

/** Keeps downloads running (with a progress notification) while the app is in the background. */
class FlixDownloadService : DownloadService(41, 1000L, "downloads", R.string.downloads_channel, 0) {
    override fun getDownloadManager(): DownloadManager = DownloadStore.manager(this)

    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(downloads: MutableList<Download>, notMetRequirements: Int): Notification {
        val active = downloads.filter { it.state == Download.STATE_DOWNLOADING }
        val percent = active.map { it.percentDownloaded }.filter { it >= 0 }.average()
        return Notification.Builder(this, "downloads")
            .setSmallIcon(com.raman.coverflix.R.drawable.ic_stat_download)
            .setContentTitle(if (active.size > 1) "Downloading ${active.size} videos" else "Downloading")
            .setProgress(100, if (percent.isNaN()) 0 else percent.toInt(), percent.isNaN())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }
}
