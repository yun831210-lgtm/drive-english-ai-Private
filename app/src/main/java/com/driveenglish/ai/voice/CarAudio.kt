package com.driveenglish.ai.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState

/**
 * 차량 연동:
 *  - 오디오 포커스: 학습이 시작되면 음악 앱을 멈추고, 다른 앱이 소리를 완전히 가져가면 학습을 멈춘다.
 *  - 미디어 세션: 운전대·블루투스 버튼(재생/일시정지, 다음=건너뛰기, 이전=다시 듣기)을 받고,
 *    차 화면에 지금 문장을 제목으로 보여준다.
 *  - 전화 감지: 통화/벨소리 상태인지 확인 (권한 없이 AudioManager.mode 로 판단).
 */
class CarAudio(
    context: Context,
    private val onPlay: () -> Unit,
    private val onPause: () -> Unit,
    private val onNext: () -> Unit,
    private val onPrevious: () -> Unit,
) {
    private val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val session = MediaSession(context, "DriveEnglishAI")

    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener { change ->
            // 다른 미디어 앱이 재생을 시작하면(영구 손실) 학습을 멈춘다. 일시 손실(내비 안내, 음성인식)은 무시.
            if (change == AudioManager.AUDIOFOCUS_LOSS) onPause()
        }
        .build()

    init {
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = this@CarAudio.onPlay()
            override fun onPause() = this@CarAudio.onPause()
            override fun onStop() = this@CarAudio.onPause()
            override fun onSkipToNext() = onNext()
            override fun onSkipToPrevious() = onPrevious()
        })
    }

    fun begin() {
        am.requestAudioFocus(focus)
        session.isActive = true
        setPlaying(true)
    }

    fun end() {
        setPlaying(false)
        session.isActive = false
        am.abandonAudioFocusRequest(focus)
    }

    fun setPlaying(playing: Boolean) {
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP)
                .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build()
        )
    }

    /** 차 화면(블루투스 AVRCP)에 표시될 제목/부제. */
    fun show(title: String, subtitle: String) {
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title.ifBlank { "DRIVE ENGLISH AI" })
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "DRIVE ENGLISH AI")
                .build()
        )
    }

    val inCall: Boolean
        get() = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION || am.mode == AudioManager.MODE_RINGTONE

    fun release() { end(); session.release() }
}
