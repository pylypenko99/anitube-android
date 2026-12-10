package io.github.pylypenko99.anitube.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.pylypenko99.anitube.MainActivity
import io.github.pylypenko99.anitube.R
import io.github.pylypenko99.anitube.appContainer
import io.github.pylypenko99.anitube.data.BookmarkStatus

class NewEpisodeWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = applicationContext.appContainer
        val watching = container.bookmarkStore.entries.value
            .filter { it.status == BookmarkStatus.WATCHING }
            .take(20)
        if (watching.isEmpty()) return Result.success()

        EpisodeNotificationScheduler.ensureChannel(applicationContext)
        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

        for (entry in watching) {
            val page = runCatching { container.siteClient.anime(entry.url) }.getOrNull() ?: continue
            val bestGroup = page.groups.maxByOrNull { it.episodes.size } ?: continue
            val count = bestGroup.episodes.size
            val lastTitle = bestGroup.episodes.lastOrNull()?.title
            if (count <= 0) continue

            if (canNotify && entry.lastKnownEpisodes > 0 && count > entry.lastKnownEpisodes) {
                val intent = Intent(applicationContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_OPEN_URL, entry.url)
                    putExtra(MainActivity.EXTRA_OPEN_TITLE, entry.title)
                    putExtra(MainActivity.EXTRA_OPEN_POSTER, entry.posterUrl)
                }
                val pending = PendingIntent.getActivity(
                    applicationContext,
                    entry.url.hashCode(),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val body = if (lastTitle != null) {
                    "Доступно: $lastTitle (всього $count)"
                } else {
                    "Доступно серій: $count"
                }
                val notification = NotificationCompat.Builder(
                    applicationContext,
                    EpisodeNotificationScheduler.CHANNEL_ID,
                )
                    .setSmallIcon(R.drawable.ic_launcher_foreground)
                    .setContentTitle("Нова серія: ${entry.title}")
                    .setContentText(body)
                    .setContentIntent(pending)
                    .setAutoCancel(true)
                    .build()
                NotificationManagerCompat.from(applicationContext)
                    .notify(entry.url.hashCode(), notification)
            }
            container.bookmarkStore.updateEpisodeSnapshot(entry.url, count, lastTitle)
        }
        return Result.success()
    }
}
