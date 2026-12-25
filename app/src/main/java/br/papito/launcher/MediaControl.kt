package br.papito.launcher

import android.content.Context
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.view.KeyEvent

/** Play, pausa, próxima, volume. Usa a sessão de mídia ativa ou, sem ela, as teclas de mídia. */
class MediaControl(ctx: Context) {

    var controller: MediaController? = null
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun key(code: Int) {
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun isPlaying(): Boolean = controller?.playbackState?.state == PlaybackState.STATE_PLAYING

    fun play() {
        val c = controller
        if (c != null) c.transportControls.play() else key(KeyEvent.KEYCODE_MEDIA_PLAY)
    }

    fun pause() {
        val c = controller
        if (c != null) c.transportControls.pause() else key(KeyEvent.KEYCODE_MEDIA_PAUSE)
    }

    fun toggle() {
        val c = controller
        if (c == null) key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        else if (isPlaying()) c.transportControls.pause()
        else c.transportControls.play()
    }

    fun next() {
        val c = controller
        if (c != null) c.transportControls.skipToNext() else key(KeyEvent.KEYCODE_MEDIA_NEXT)
    }

    fun previous() {
        val c = controller
        if (c != null) c.transportControls.skipToPrevious() else key(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    fun volumeUp() = repeat(2) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI) }

    fun volumeDown() = repeat(2) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }

    fun toggleMute() = am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
}
