package com.kevinplayvr.snowfall.content

import android.media.MediaPlayer
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinplayvr.snowfall.R
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.attachmentPanelComponent
import com.pico.spatial.ui.foundation.gesture.*
import kotlinx.coroutines.isActive

@Composable
fun HomeStage() {
    val context = LocalContext.current
    val winter = remember { Winter() }
    var village by remember { mutableStateOf<Village?>(null) }
    var uiTick by remember { mutableIntStateOf(0) }
    var musicOn by remember { mutableStateOf(true) }

    // Polyphonic Music-Box Winter Lullaby Loop BGM
    val bgm = remember {
        runCatching {
            MediaPlayer.create(context, R.raw.bgm_musicbox)?.apply {
                isLooping = true
                setVolume(0.36f, 0.36f)
                start()
            }
        }.getOrNull()
    }

    // Spatial Magical SFX Pool
    val sound = remember { SoundPool.Builder().setMaxStreams(5).build() }
    val sfxChime = remember { sound.load(context, R.raw.chime, 1) }
    val sfxFlurry = remember { sound.load(context, R.raw.sfx_flurry, 1) }
    val sfxGift = remember { sound.load(context, R.raw.sfx_gift, 1) }
    val sfxSnowman = remember { sound.load(context, R.raw.sfx_snowman, 1) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { bgm?.stop(); bgm?.release() }
            sound.release()
        }
    }

    fun playFeedback() {
        uiTick++
        when (winter.lastCue) {
            SoundCue.FLURRY -> sound.play(sfxFlurry, 0.62f, 0.62f, 1, 0, 1.0f)
            SoundCue.LIGHTS -> sound.play(sfxGift, 0.58f, 0.58f, 1, 0, 1.08f)
            SoundCue.GIFT -> sound.play(sfxGift, 0.66f, 0.66f, 1, 0, 1.0f)
            SoundCue.SNOWMAN -> sound.play(sfxSnowman, 0.68f, 0.68f, 1, 0, 1.0f)
            else -> sound.play(sfxChime, 0.50f, 0.50f, 1, 0, 1.15f)
        }
    }

    val panel = attachmentPanelComponent {
        // Read uiTick to recompose panel cleanly on any spatial or chip interaction
        val tick = uiTick
        val phase = winter.phase
        val pillShape = RoundedCornerShape(28.dp)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top warm narrative whisper banner + wonders counter
            val badge = if (phase >= Phase.LIGHTS) "  ·  奇境 ${winter.openedCount}/3" else ""
            Text(
                text = winter.prompt() + badge + (if (tick < 0) "" else ""),
                color = Color(0xFFFFEFC8),
                fontSize = 16.sp,
                modifier = Modifier
                    .background(Color(0xE8132230), pillShape)
                    .border(1.dp, Color(0x77F3CE82), pillShape)
                    .padding(horizontal = 22.dp, vertical = 10.dp)
            )

            // Action & Spatial Control Chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                @Composable
                fun Chip(label: String, fill: Color, rim: Color, onClick: () -> Unit) {
                    Text(
                        text = label,
                        color = Color(0xFFFFF3D6),
                        fontSize = 17.sp,
                        modifier = Modifier
                            .background(fill, pillShape)
                            .border(1.1.dp, rim, pillShape)
                            .clickable(role = Role.Button, onClick = onClick)
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                    )
                }

                when (phase) {
                    Phase.VILLAGE -> {
                        Chip("摇一摇水晶球", Color(0xF2172B3D), Color(0x99F5D28A)) {
                            if (winter.tap(Hit.GLOBE, SystemClock.uptimeMillis())) playFeedback()
                        }
                    }

                    Phase.FLURRY -> {
                        Chip("点亮雪松 · 启动小火车", Color(0xF0156B54), Color(0xAA7FE8C8)) {
                            if (winter.tap(Hit.TREE, SystemClock.uptimeMillis())) playFeedback()
                        }
                    }

                    Phase.LIGHTS, Phase.WISH -> {
                        if (!winter.rubyOpened) {
                            Chip("拆红盒 · 召唤雪人", Color(0xF0A82438), Color(0xAAFFA0AC)) {
                                if (winter.tap(Hit.RUBY, SystemClock.uptimeMillis())) playFeedback()
                            }
                        } else {
                            Chip("逗逗小雪人", Color(0xF08B2E42), Color(0xAAFFB5C0)) {
                                if (winter.tap(Hit.SNOWMAN, SystemClock.uptimeMillis())) playFeedback()
                            }
                        }

                        if (!winter.mintOpened) {
                            Chip("拆绿盒 · 麋鹿雪橇", Color(0xF0137A5E), Color(0xAA7CE5C5)) {
                                if (winter.tap(Hit.MINT, SystemClock.uptimeMillis())) playFeedback()
                            }
                        }

                        if (!winter.azureOpened) {
                            Chip("拆蓝盒 · 冬夜极光", Color(0xF01D3F8A), Color(0xAA92B8FF)) {
                                if (winter.tap(Hit.AZURE, SystemClock.uptimeMillis())) playFeedback()
                            }
                        } else {
                            Chip(
                                if (winter.skyDomeVisible) "天幕:开" else "天幕:关",
                                Color(0xEB183268),
                                Color(0x998AB4FF)
                            ) {
                                winter.toggleSkyDome()
                                sound.play(sfxChime, 0.48f, 0.48f, 1, 0, 1.2f)
                                uiTick++
                            }
                        }

                        Chip("换灯效", Color(0xEB1A2E40), Color(0x77F5D28A)) {
                            if (winter.tap(Hit.TREE, SystemClock.uptimeMillis())) playFeedback()
                        }
                    }
                }

                // Utility controls: Table Height, Music-Box Toggle, Reset
                if (phase != Phase.VILLAGE) {
                    Chip("桌面高度", Color(0xE6182836), Color(0x66BFD8EE)) {
                        winter.cycleTableHeight()
                        sound.play(sfxChime, 0.45f, 0.45f, 1, 0, 1.25f)
                        uiTick++
                    }
                }

                Chip(if (musicOn) "八音盒:开" else "八音盒:关", Color(0xE6182836), Color(0x66BFD8EE)) {
                    musicOn = !musicOn
                    runCatching {
                        val v = if (musicOn) 0.36f else 0f
                        bgm?.setVolume(v, v)
                    }
                    uiTick++
                }

                if (phase != Phase.VILLAGE) {
                    Chip("收回球中", Color(0xE6222834), Color(0x66D8C29D)) {
                        if (winter.tap(Hit.RESET, SystemClock.uptimeMillis())) playFeedback()
                    }
                }
            }
        }
    }

    SpatialView(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(context) {
                detectSpatialTapGesture(context, TargetEntity.any()) { event ->
                    village?.hit(event.targetEntity)?.let {
                        if (winter.tap(it, SystemClock.uptimeMillis())) playFeedback()
                    }
                }
            }
            .pointerInput(context) {
                detectSpatialDragGesture(context = context, targetedToEntity = TargetEntity.any()) { event ->
                    val hitType = village?.hit(event.targetEntity)
                    if (winter.phase == Phase.VILLAGE) {
                        if (hitType == Hit.GLOBE && winter.drag(event.dragAmount.x, SystemClock.uptimeMillis())) {
                            playFeedback()
                        }
                    } else if (hitType == Hit.GLOBE || hitType == Hit.TREE) {
                        winter.drag(event.dragAmount.x, SystemClock.uptimeMillis(), event.dragAmount.y)
                    }
                }
            },
        initial = { content, _ ->
            val v = Village(context)
            v.root.components[TransformComponent::class.java]?.setPosition(Vector3(0f, .27f, -.22f))
            v.frame(winter, SystemClock.uptimeMillis())
            content.addEntity(v.root)
            val caption = Entity()
            caption.components.set(panel)
            caption.components[TransformComponent::class.java]?.setPosition(Vector3(0f, 1.185f, -0.86f))
            content.addEntity(caption)
            village = v
        }
    )

    LaunchedEffect(village) {
        val scene = village ?: return@LaunchedEffect
        var last = 0L
        while (isActive) {
            withFrameNanos {
                val now = SystemClock.uptimeMillis()
                if (now - last >= 16L) {
                    scene.frame(winter, now)
                    last = now
                }
            }
        }
    }
}
