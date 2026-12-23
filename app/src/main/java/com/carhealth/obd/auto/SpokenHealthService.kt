package com.carhealth.obd.auto

import android.os.Bundle
import android.os.Process
import android.support.v4.media.MediaBrowserCompat.MediaItem
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.MediaBrowserServiceCompat
import com.carhealth.obd.app
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Car health as something to listen to. Android Auto lists each line, and tapping one reads it aloud.
 * This is the surface that works on Android Auto without a Play Store install.
 */
class SpokenHealthService : MediaBrowserServiceCompat() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var session: MediaSessionCompat
    private var current = "verdict"

    override fun onCreate() {
        super.onCreate()
        session = MediaSessionCompat(this, "CarHealth").apply {
            setCallback(callback)
            isActive = true
        }
        sessionToken = session.sessionToken
        showPlaying(false)
        scope.launch {
            app.hub.state.collect {
                showLine()
                listOf(HEALTH, LIVE, TYRES).forEach(::notifyChildrenChanged)
                delay(3_000)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        session.release()
        super.onDestroy()
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot? {
        val owned = packageManager.getPackagesForUid(clientUid).orEmpty()
        val trusted = clientUid == Process.myUid() || clientUid == Process.SYSTEM_UID || owned.any { it in TRUSTED }
        if (!trusted) return null
        app.hub.connectLast()
        return BrowserRoot(ROOT, null)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaItem>>) {
        result.sendResult(
            when (parentId) {
                ROOT -> mutableListOf(folder(HEALTH, "Health"), folder(LIVE, "Live"), folder(TYRES, "Tyres"))
                else -> linesIn(parentId).map { MediaItem(describe(it.id, it.title, it.detail), MediaItem.FLAG_PLAYABLE) }.toMutableList()
            },
        )
    }

    private fun linesIn(parent: String): List<CarLine> {
        val state = app.hub.state.value
        return when (parent) {
            HEALTH -> CarLines.health(state)
            LIVE -> CarLines.gauges(state)
            TYRES -> CarLines.tyres(state, app.store.profile.value.targets, System.currentTimeMillis())
            else -> emptyList()
        }
    }

    private fun currentLine(): CarLine =
        listOf(HEALTH, LIVE, TYRES).flatMap(::linesIn).firstOrNull { it.id == current } ?: CarLines.verdict(app.hub.state.value)

    private val callback = object : MediaSessionCompat.Callback() {
        override fun onPlayFromMediaId(mediaId: String, extras: Bundle?) {
            current = mediaId
            onPlay()
        }

        /** "Play car health" reads the overall verdict, whatever else was asked for. */
        override fun onPlayFromSearch(query: String?, extras: Bundle?) {
            current = "verdict"
            onPlay()
        }

        override fun onPlay() {
            val line = currentLine()
            showLine()
            showPlaying(true)
            app.speaker.say(line.spoken) { showPlaying(false) }
        }

        override fun onPause() = app.speaker.stop()
        override fun onStop() = app.speaker.stop()
    }

    private fun showLine() {
        val line = currentLine()
        session.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, line.id)
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, line.title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, line.detail)
                .build(),
        )
    }

    private fun showPlaying(playing: Boolean) = session.setPlaybackState(
        PlaybackStateCompat.Builder()
            .setActions(PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_STOP or PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID or
                PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH)
            .setState(if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED, 0, if (playing) 1f else 0f)
            .build(),
    )

    private fun folder(id: String, title: String) = MediaItem(describe(id, title, null), MediaItem.FLAG_BROWSABLE)

    private fun describe(id: String, title: String, subtitle: String?) =
        MediaDescriptionCompat.Builder().setMediaId(id).setTitle(title).setSubtitle(subtitle).build()

    private companion object {
        const val ROOT = "root"
        const val HEALTH = "health"
        const val LIVE = "live"
        const val TYRES = "tyres"
        val TRUSTED = setOf(
            "com.google.android.projection.gearhead",
            "com.google.android.googlequicksearchbox",
            "com.google.android.carassistant",
        )
    }
}
