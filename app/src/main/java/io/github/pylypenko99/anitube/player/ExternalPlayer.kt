package io.github.pylypenko99.anitube.player

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.Stream

object ExternalPlayer {
    fun buildIntent(stream: Stream, title: String): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(stream.url), "video/*")
            putExtra("title", title)
            if (stream.headers.isNotEmpty()) {
                val alternating = ArrayList<String>(stream.headers.size * 2)
                val lines = ArrayList<String>(stream.headers.size)
                for ((k, v) in stream.headers) {
                    alternating.add(k)
                    alternating.add(v)
                    lines.add("$k: $v")
                }
                putExtra("headers", alternating.toTypedArray())
                putExtra("http_headers", lines.toTypedArray())
            }
            if (stream.subtitles.isNotEmpty()) {
                putExtra("subs", stream.subtitles.map { Uri.parse(it) }.toTypedArray())
                putExtra("subtitles_location", stream.subtitles.first())
            }
        }

    fun launch(context: Context, stream: Stream, title: String): Result<Unit> = try {
        val intent = buildIntent(stream, title)
        val chooser = Intent.createChooser(intent, "Відкрити у плеєрі").apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
        Result.success(Unit)
    } catch (_: ActivityNotFoundException) {
        Result.failure(SiteException("Не знайдено стороннього відеоплеєра"))
    }
}
