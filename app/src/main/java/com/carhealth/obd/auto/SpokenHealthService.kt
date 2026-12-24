package com.carhealth.obd.auto

import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.support.v4.media.MediaBrowserCompat.MediaItem
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.annotation.DrawableRes
import androidx.media.MediaBrowserServiceCompat
import androidx.media.utils.MediaConstants
import com.carhealth.obd.R
import com.carhealth.obd.app
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/**
 * Car health as something to listen to. Android Auto lists each line, and tapping one reads it aloud.
 * This is the surface that works on Android Auto without a Play Store install.
 */
class SpokenHealthService : MediaBrowserServiceCompat() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var session: MediaSessionCompat
    private var current = "verdict"
    private var shown: Pair<CarLine, CarView>? = null
    private val sent = mutableMapOf<String, Pair<List<CarLine>, CarView?>>()

    override fun onCreate() {
        super.onCreate()
        session = MediaSessionCompat(this, "CarHealth").apply {
            setCallback(callback)
            isActive = true
        }
        sessionToken = session.sessionToken
        showPlaying(false)
        scope.launch {
            combine(app.hub.state, app.store.profile) { _, _ -> }.conflate().collect {
                showLine()
                // The pictures make a list heavy to send, so it goes out again only when it reads differently.
                listOf(HEALTH, LIVE, TYRES).forEach { parent ->
                    val lines = linesIn(parent)
                    val now = lines to lines.firstOrNull { it.id == "verdict" }?.let(::viewOf)
                    if (sent.put(parent, now) != now) notifyChildrenChanged(parent)
                }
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
        return BrowserRoot(ROOT, Bundle().apply {
            putInt(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        })
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaItem>>) {
        result.sendResult(items(parentId))
    }

    internal fun items(parentId: String): MutableList<MediaItem> = when (parentId) {
        ROOT -> mutableListOf(folder(HEALTH, "Health", R.drawable.auto_tab_health), folder(LIVE, "Live", R.drawable.auto_tab_live), folder(TYRES, "Tyres", R.drawable.auto_tab_tyres))
        else -> linesIn(parentId).map(::playable).toMutableList()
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

    private fun viewOf(line: CarLine): CarView = app.store.profile.value.let { CarLines.view(line, app.hub.state.value, it.body, it.targets, System.currentTimeMillis()) }

    private fun showLine() {
        val line = currentLine()
        val view = viewOf(line)
        if (shown == line to view) return
        shown = line to view
        session.setMetadata(metadata(line, view))
    }

    internal fun metadata(line: CarLine, view: CarView): MediaMetadataCompat = MediaMetadataCompat.Builder()
        .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, line.id)
        .putString(MediaMetadataCompat.METADATA_KEY_TITLE, line.title)
        .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, line.detail)
        .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, CarArt.cover(this, view))
        .build()

    private fun showPlaying(playing: Boolean) = session.setPlaybackState(
        PlaybackStateCompat.Builder()
            .setActions(PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_STOP or PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID or
                PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH)
            .setState(if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED, 0, if (playing) 1f else 0f)
            .build(),
    )

    private fun folder(id: String, title: String, @DrawableRes icon: Int) =
        MediaItem(MediaDescriptionCompat.Builder().setMediaId(id).setTitle(title).setIconUri(link(icon)).build(), MediaItem.FLAG_BROWSABLE)

    /** The verdict has the car beside it, every other line the sign of its state. */
    private fun playable(line: CarLine): MediaItem {
        val about = MediaDescriptionCompat.Builder().setMediaId(line.id).setTitle(line.title).setSubtitle(line.detail)
        if (line.id == "verdict") about.setIconBitmap(CarArt.tile(this, viewOf(line))) else about.setIconUri(link(line.mark.tile))
        return MediaItem(about.build(), MediaItem.FLAG_PLAYABLE)
    }

    private fun link(@DrawableRes picture: Int): Uri = Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE).authority(packageName)
        .appendPath(resources.getResourceTypeName(picture)).appendPath(resources.getResourceEntryName(picture)).build()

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
