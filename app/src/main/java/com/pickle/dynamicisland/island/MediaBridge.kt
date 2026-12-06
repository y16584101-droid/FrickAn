package com.pickle.dynamicisland.island

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri

/**
 * Bridge over the system MediaSessionManager. Reading active sessions (and driving their transport
 * controls) is allowed once the app holds notification listener access, so every call is defensive.
 */
object MediaBridge {

    private const val MAX_ART_PX = 320

    fun activeController(context: Context): MediaController? {
        val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return null
        return try {
            val component = ComponentName(context, IslandNotificationListener::class.java)
            val sessions = manager.getActiveSessions(component)
            sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull { session ->
                    session.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) != null
                }
        } catch (t: Throwable) {
            null
        }
    }

    fun playPause(context: Context, play: Boolean) {
        val controller = activeController(context) ?: return
        try {
            if (play) controller.transportControls.play() else controller.transportControls.pause()
        } catch (_: Throwable) {
            // The session may disappear between lookup and the transport call.
        }
    }

    fun skipNext(context: Context) {
        try {
            activeController(context)?.transportControls?.skipToNext()
        } catch (_: Throwable) {
        }
    }

    fun skipPrevious(context: Context) {
        try {
            activeController(context)?.transportControls?.skipToPrevious()
        } catch (_: Throwable) {
        }
    }

    fun seekTo(context: Context, positionMs: Long) {
        try {
            activeController(context)?.transportControls?.seekTo(positionMs)
        } catch (_: Throwable) {
        }
    }

    /** Returns the currently active track with artwork, or null when nothing is loaded. */
    fun snapshot(context: Context): TrackInfo? {
        val controller = activeController(context) ?: return null
        val metadata = try {
            controller.metadata
        } catch (t: Throwable) {
            null
        } ?: return null
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: return null
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: "再生中"
        val playing = try {
            controller.playbackState?.state == PlaybackState.STATE_PLAYING
        } catch (t: Throwable) {
            false
        }
        var position = try {
            controller.playbackState?.position ?: 0L
        } catch (t: Throwable) {
            0L
        }
        if (position < 0L || position == PlaybackState.PLAYBACK_POSITION_UNKNOWN) position = 0L
        val duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)

        return TrackInfo(
            title = title,
            artist = artist,
            playing = playing,
            isDemo = false,
            packageName = try {
                controller.packageName
            } catch (t: Throwable) {
                ""
            },
            art = artwork(context, metadata),
            positionMs = position,
            durationMs = duration
        )
    }

    /** Current position of the active session, refreshed on every poll while playing. */
    fun positionMs(context: Context): Long = try {
        activeController(context)?.playbackState?.position ?: 0L
    } catch (t: Throwable) {
        0L
    }

    private fun artwork(context: Context, metadata: MediaMetadata): Bitmap? {
        try {
            metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)?.let { return it }
            metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)?.let { return it }
            metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)?.let { return it }
        } catch (_: Throwable) {
        }
        val uri: Uri = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)?.let(Uri::parse)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)?.let(Uri::parse)
            ?: return null
        return decodeBounded(context, uri)
    }

    private fun decodeBounded(context: Context, uri: Uri): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= MAX_ART_PX &&
                bounds.outHeight / (sample * 2) >= MAX_ART_PX
            ) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        } catch (t: Throwable) {
            null
        }
    }
}
