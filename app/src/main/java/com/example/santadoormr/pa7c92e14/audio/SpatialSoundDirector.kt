package com.example.santadoormr.pa7c92e14.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.util.Log
import com.example.santadoormr.pa7c92e14.scene.SnowMode
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.AudioResourceConfig
import com.pico.spatial.core.ecs.resource.AudioResource
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Manages 3D spatialized sound effects (ObjectAudioComponent attached to physical door,
 * Santa's head, and the gift box) alongside warm TTS voice greeting ("Ho Ho Ho! 圣诞快乐！").
 *
 * Custom asset override hook:
 * Place `santa_voice.wav` under `app/src/main/assets/Audio/` to use a studio-recorded
 * spatial voiceover instead of system TTS.
 */
class SpatialSoundDirector(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext

    private var knockResource: AudioResource? = null
    private var doorOpenResource: AudioResource? = null
    private var santaChimeResource: AudioResource? = null
    private var santaVoiceOverrideResource: AudioResource? = null
    private var giftUnwrapResource: AudioResource? = null
    private var snowHeartResource: AudioResource? = null
    private var snowRiseResource: AudioResource? = null
    private var snowFallResource: AudioResource? = null

    private var knockController: AudioPlayerController? = null
    private var doorOpenController: AudioPlayerController? = null
    private var santaChimeController: AudioPlayerController? = null
    private var santaVoiceController: AudioPlayerController? = null
    private var giftUnwrapController: AudioPlayerController? = null
    private var snowHeartController: AudioPlayerController? = null
    private var snowRiseController: AudioPlayerController? = null
    private var snowFallController: AudioPlayerController? = null
    private var bgmCelebrating: Boolean = false
    private var characterIsGirl: Boolean = true
    private var lastSnowChimeAtMs: Long = 0L

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    // Persistent looping Christmas music-box BGM (starts when door opens; stays playing until user mutes or backgrounds app)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var bgmPlayer: MediaPlayer? = null
    private var bgmPrepared = false
    private var bgmStartedByExperience = false
    private var bgmPausedByBackground = false
    private var bgmPausedByAudioFocus = false
    private val audioFocusRequest: AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS,
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                        runCatching {
                            val p = bgmPlayer
                            if (p != null && bgmPrepared && p.isPlaying) {
                                p.pause()
                                bgmPausedByAudioFocus = true
                            }
                        }
                    }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                        runCatching {
                            val p = bgmPlayer
                            if (p != null && bgmPrepared && p.isPlaying) {
                                val duck = currentTargetBgmVolume() * 0.35f
                                p.setVolume(duck, duck)
                            }
                        }
                    }
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        runCatching {
                            val p = bgmPlayer ?: return@runCatching
                            if (bgmPrepared && bgmStartedByExperience && bgmUserEnabled && !bgmPausedByBackground) {
                                val vol = currentTargetBgmVolume()
                                p.setVolume(vol, vol)
                                if (bgmPausedByAudioFocus && !p.isPlaying) {
                                    p.start()
                                }
                            }
                            bgmPausedByAudioFocus = false
                        }
                    }
                }
            }
            .build()
    var bgmUserEnabled: Boolean = true
        private set

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts ?: return@TextToSpeech
                    val zhResult = engine.setLanguage(Locale.CHINA)
                    if (
                        zhResult == TextToSpeech.LANG_MISSING_DATA ||
                            zhResult == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        engine.setLanguage(Locale.US)
                    }
                    engine.setPitch(0.86f)
                    engine.setSpeechRate(0.94f)
                    ttsReady = true
                }
            }
        }.onFailure {
            Log.w(TAG, "TextToSpeech unavailable on this runtime: ${it.message}")
        }
    }

    suspend fun loadResources() {
        val oneShotConfig =
            AudioResourceConfig("SantaDoorSfx", randomStart = false, loopEnable = false)
        withContext(Dispatchers.IO) {
            knockResource = loadAssetSafely("door_knock", "Audio/door_knock.wav", oneShotConfig)
            doorOpenResource = loadAssetSafely("door_open", "Audio/door_open.wav", oneShotConfig)
            santaChimeResource =
                loadAssetSafely("santa_chime", "Audio/santa_chime.wav", oneShotConfig)
            giftUnwrapResource =
                loadAssetSafely("gift_unwrap", "Audio/gift_unwrap.wav", oneShotConfig)
            snowHeartResource =
                loadAssetSafely("snow_heart", "Audio/snow_heart.wav", oneShotConfig)
            snowRiseResource =
                loadAssetSafely("snow_rise", "Audio/snow_rise.wav", oneShotConfig)
            snowFallResource =
                loadAssetSafely("snow_fall", "Audio/snow_fall.wav", oneShotConfig)

            val hasVoiceOverride =
                runCatching {
                    appContext.assets.list("Audio")?.contains("santa_voice.wav") == true
                }.getOrDefault(false)
            if (hasVoiceOverride) {
                santaVoiceOverrideResource =
                    loadAssetSafely("santa_voice", "Audio/santa_voice.wav", oneShotConfig)
            }
            prepareLoopingChristmasBgm()
        }
    }

    private fun prepareLoopingChristmasBgm() {
        runCatching {
            val afd = appContext.assets.openFd("Audio/christmas_bgm.wav")
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                isLooping = true
                setVolume(currentTargetBgmVolume(), currentTargetBgmVolume())
                prepare()
            }
            afd.close()
            bgmPlayer = player
            bgmPrepared = true
            if (bgmStartedByExperience && bgmUserEnabled) {
                val vol = currentTargetBgmVolume()
                player.setVolume(vol, vol)
                player.start()
            }
            Log.i(TAG, "Prepared seamless looping Christmas BGM (Audio/christmas_bgm.wav)")
        }.onFailure {
            Log.w(TAG, "Failed to prepare Christmas BGM: ${it.message}")
        }
    }

    /** Starts persistent looping Christmas music when the door opens (continues until user disables it). */
    fun startChristmasBgmIfAllowed() {
        bgmStartedByExperience = true
        if (!bgmUserEnabled) return
        runCatching {
            audioManager?.requestAudioFocus(audioFocusRequest)
            val player = bgmPlayer ?: return
            if (bgmPrepared && !player.isPlaying) {
                player.setVolume(currentTargetBgmVolume(), currentTargetBgmVolume())
                player.start()
            }
        }
    }

    /** User-controlled music toggle from the SpatialUI HUD. */
    fun setChristmasBgmEnabled(enabled: Boolean) {
        bgmUserEnabled = enabled
        runCatching {
            val player = bgmPlayer ?: return
            if (!bgmPrepared) return
            if (enabled) {
                if (bgmStartedByExperience && !player.isPlaying) {
                    player.setVolume(currentTargetBgmVolume(), currentTargetBgmVolume())
                    player.start()
                }
            } else {
                if (player.isPlaying) {
                    player.pause()
                }
            }
        }
    }

    /** Pauses all audio cleanly when the app moves into the background (ON_PAUSE / ON_STOP). */
    fun onAppBackgrounded() {
        runCatching {
            val player = bgmPlayer
            if (player != null && bgmPrepared && player.isPlaying) {
                player.pause()
                bgmPausedByBackground = true
            }
        }
        runCatching { tts?.stop() }
        stopOneShotSfx()
    }

    /** Resumes looping Christmas BGM when returning to foreground if user had music enabled. */
    fun onAppForegrounded() {
        if (!bgmPausedByBackground) return
        bgmPausedByBackground = false
        if (!bgmStartedByExperience || !bgmUserEnabled) return
        runCatching {
            val player = bgmPlayer ?: return
            if (bgmPrepared && !player.isPlaying) {
                player.start()
            }
        }
    }

    private fun currentTargetBgmVolume(): Float =
        if (bgmCelebrating) BGM_CELEBRATION_VOLUME else BGM_NORMAL_VOLUME

    /** Boosts BGM slightly when the room dims into the magical Christmas celebration! */
    fun setCelebrationBgmMood(celebrating: Boolean) {
        bgmCelebrating = celebrating
        runCatching {
            val player = bgmPlayer ?: return
            if (bgmPrepared && player.isPlaying) {
                val vol = currentTargetBgmVolume()
                player.setVolume(vol, vol)
            }
        }
    }

    private fun loadAssetSafely(
        name: String,
        relativeAssetPath: String,
        config: AudioResourceConfig,
    ): AudioResource? =
        runCatching {
            AudioResource.load(
                name,
                "asset://$relativeAssetPath",
                loadType = LoadType.FROM_ASSETS,
                config,
            )
        }.onFailure {
            Log.w(TAG, "Failed to load spatial audio $relativeAssetPath: ${it.message}")
        }.getOrNull()

    /** Must be called on MainThread after entities are created in SpatialView. */
    fun bindSpatialEmitters(
        doorCenterEmitter: Entity,
        santaHeadEmitter: Entity,
        giftEmitter: Entity,
    ) {
        runCatching {
            doorCenterEmitter.components.set(ObjectAudioComponent())
            santaHeadEmitter.components.set(ObjectAudioComponent())
            giftEmitter.components.set(ObjectAudioComponent())

            knockResource?.takeIf { it.valid }?.let {
                knockController = doorCenterEmitter.prepareAudio(it)
            }
            doorOpenResource?.takeIf { it.valid }?.let {
                doorOpenController = doorCenterEmitter.prepareAudio(it)
            }
            santaChimeResource?.takeIf { it.valid }?.let {
                santaChimeController = santaHeadEmitter.prepareAudio(it)
            }
            santaVoiceOverrideResource?.takeIf { it.valid }?.let {
                santaVoiceController = santaHeadEmitter.prepareAudio(it)
            }
            giftUnwrapResource?.takeIf { it.valid }?.let {
                giftUnwrapController = giftEmitter.prepareAudio(it)
            }
            (snowHeartResource ?: santaChimeResource)?.takeIf { it.valid }?.let {
                snowHeartController = giftEmitter.prepareAudio(it)
            }
            (snowRiseResource ?: santaChimeResource)?.takeIf { it.valid }?.let {
                snowRiseController = giftEmitter.prepareAudio(it)
            }
            (snowFallResource ?: santaChimeResource)?.takeIf { it.valid }?.let {
                snowFallController = giftEmitter.prepareAudio(it)
            }
        }.onFailure {
            Log.w(TAG, "Spatial audio emitter binding warning: ${it.message}")
        }
    }

    fun setCharacterVoiceProfile(isGirl: Boolean) {
        characterIsGirl = isGirl
    }

    private fun applyTtsVoiceProfile(isGirl: Boolean) {
        val engine = tts ?: return
        if (isGirl) {
            engine.setPitch(1.15f)
            engine.setSpeechRate(1.00f)
        } else {
            engine.setPitch(0.86f)
            engine.setSpeechRate(0.94f)
        }
    }

    fun playDoorKnock() {
        playController(knockController)
    }

    fun playDoorOpen() {
        stopController(knockController)
        playController(doorOpenController)
        startChristmasBgmIfAllowed()
    }

    fun playSantaGreeting(isGirl: Boolean = characterIsGirl) {
        characterIsGirl = isGirl
        playController(santaChimeController)
        val customVoice = santaVoiceController
        if (!isGirl && customVoice != null && customVoice.valid) {
            playController(customVoice)
        } else if (ttsReady) {
            runCatching {
                applyTtsVoiceProfile(isGirl)
                val line =
                    if (isGirl) {
                        "圣诞快乐！平安夜惊喜来啦，快伸手收下这份闪耀的圣诞礼物吧！"
                    } else {
                        "Ho Ho Ho！圣诞快乐！很高兴在平安夜来到你家，快伸手收下这份圣诞礼物吧！"
                    }
                tts?.speak(
                    line,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "santa_greeting",
                )
            }
        }
    }

    fun playGiftUnwrap(isGirl: Boolean = characterIsGirl) {
        characterIsGirl = isGirl
        playController(giftUnwrapController)
        startChristmasBgmIfAllowed()
        setCelebrationBgmMood(celebrating = true)
        if (ttsReady && (isGirl || santaVoiceController == null)) {
            runCatching {
                applyTtsVoiceProfile(isGirl)
                val blessing =
                    if (isGirl) {
                        "愿掌心的星雪与温暖常伴你左右，圣诞快乐！"
                    } else {
                        "愿你拥有一个温暖闪耀的圣诞夜，圣诞快乐！"
                    }
                tts?.speak(
                    blessing,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "santa_blessing",
                )
            }
        }
    }

    /** Mode-specific natural-decay crystal music-box chime with 260ms rapid-tap anti-stacking. */
    fun playSnowModeChime(mode: SnowMode) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSnowChimeAtMs < 260L) return
        lastSnowChimeAtMs = now
        stopController(snowHeartController)
        stopController(snowRiseController)
        stopController(snowFallController)
        val target =
            when (mode) {
                SnowMode.HEART -> snowHeartController
                SnowMode.RISE -> snowRiseController
                SnowMode.FALL -> snowFallController
            }
        playController(target)
    }

    /** Stops one-shot SFX & TTS during replays while preserving persistent Christmas BGM if enabled. */
    fun stopOneShotSfx() {
        stopController(knockController)
        stopController(doorOpenController)
        stopController(santaChimeController)
        stopController(santaVoiceController)
        stopController(giftUnwrapController)
        stopController(snowHeartController)
        stopController(snowRiseController)
        stopController(snowFallController)
        runCatching { tts?.stop() }
        setCelebrationBgmMood(celebrating = false)
    }

    fun stopAll() {
        stopOneShotSfx()
        runCatching {
            bgmPlayer?.let {
                if (it.isPlaying) it.stop()
            }
        }
    }

    private fun playController(controller: AudioPlayerController?) {
        runCatching {
            if (controller != null && controller.valid) {
                if (controller.isPlaying()) {
                    controller.stop()
                }
                controller.play()
            }
        }
    }

    private fun stopController(controller: AudioPlayerController?) {
        runCatching {
            if (controller != null && controller.valid && controller.isPlaying()) {
                controller.stop()
            }
        }
    }

    override fun close() {
        stopAll()
        runCatching { audioManager?.abandonAudioFocusRequest(audioFocusRequest) }
        runCatching { bgmPlayer?.release() }
        bgmPlayer = null
        bgmPrepared = false
        runCatching { knockResource?.close() }
        runCatching { doorOpenResource?.close() }
        runCatching { santaChimeResource?.close() }
        runCatching { santaVoiceOverrideResource?.close() }
        runCatching { giftUnwrapResource?.close() }
        runCatching { snowHeartResource?.close() }
        runCatching { snowRiseResource?.close() }
        runCatching { snowFallResource?.close() }
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }

    companion object {
        private const val TAG = "SpatialSoundDirector"
        private const val BGM_NORMAL_VOLUME = 0.38f
        private const val BGM_CELEBRATION_VOLUME = 0.48f
    }
}
