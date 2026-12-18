package com.example.santadoormr.pa7c92e14.content

import android.app.Activity
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.santadoormr.pa7c92e14.mr.ExperiencePhase
import com.example.santadoormr.pa7c92e14.mr.SantaDoorExperienceController
import com.example.santadoormr.pa7c92e14.scene.SantaCharacterType
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.AccessibilityComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hmd.HMDPose
import com.pico.spatial.tracking.hmd.HMDTrackingData
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.design.Badge
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Divider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.SpatialViewAttachments
import com.pico.spatial.ui.foundation.content.setAccessibilityActions
import com.pico.spatial.ui.foundation.gesture.SpatialPointerInfo
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val SPATIAL_DATA_PERMISSION = "com.picovr.permission.SPATIAL_DATA"

private const val ATTACHMENT_HUD = "mr-hud-panel"
private const val ATTACHMENT_GREETING = "santa-greeting-bubble"
private const val ATTACHMENT_SKY_GREETING = "sky-merry-christmas"

private const val SEMANTIC_ID_DOOR_CANDIDATE = "scene.door_candidate"
private const val SEMANTIC_ID_DOOR_HANDLE = "scene.door_handle"
private const val SEMANTIC_ID_GIFT_BOX = "scene.gift_box"
private const val SEMANTIC_ID_HUD_PANEL = "scene.hud_panel"
private const val SEMANTIC_ID_GREETING_PANEL = "scene.greeting_panel"
private const val SEMANTIC_ID_SKY_GREETING = "scene.sky_merry_christmas"

@Composable
fun HomeStage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { SantaDoorExperienceController(context, scope) }

    // 1. Live HMD head-tracking provider for real eye-contact (LookAt) & gaze door placement
    val hmdProvider = remember { HMDTrackingProvider() }
    val hmdData by
        hmdProvider.dataFlow.collectAsState(
            initial = HMDTrackingData(HMDPose(Vector3.ZERO, Quat.identity()), 0L)
        )

    // 2. Runtime spatial perception permission request (required on Pico Space Pro for PlaneTrackingManager)
    LaunchedEffect(Unit) {
        val initiallyGranted =
            ContextCompat.checkSelfPermission(context, SPATIAL_DATA_PERMISSION) ==
                PackageManager.PERMISSION_GRANTED
        if (initiallyGranted) {
            controller.onSpatialPermissionResult(true)
        } else {
            val activity = context as? Activity
            if (activity != null) {
                runCatching {
                    ActivityCompat.requestPermissions(
                        activity,
                        arrayOf(SPATIAL_DATA_PERMISSION),
                        1001,
                    )
                }
                // Observe grant after system permission dialog returns
                repeat(20) {
                    delay(500L)
                    if (
                        ContextCompat.checkSelfPermission(context, SPATIAL_DATA_PERMISSION) ==
                            PackageManager.PERMISSION_GRANTED
                    ) {
                        controller.onSpatialPermissionResult(true)
                        return@LaunchedEffect
                    }
                }
            }
            controller.onSpatialPermissionResult(
                ContextCompat.checkSelfPermission(context, SPATIAL_DATA_PERMISSION) ==
                    PackageManager.PERMISSION_GRANTED
            )
        }
    }

    LaunchedEffect(hmdData) {
        controller.updateHmdPose(hmdData.hmdPose)
    }

    // 3. 90fps frame-accurate MR animation & portal-crossing loop
    LaunchedEffect(controller) {
        var lastNanos = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { nowNanos ->
                val dt = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 1f / 12f)
                lastNanos = nowNanos
                controller.tick(dt)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> controller.onAppBackgrounded()
                Lifecycle.Event.ON_RESUME -> controller.onAppForegrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        runCatching { hmdProvider.start() }
        onDispose {
            runCatching { hmdProvider.stop() }
            controller.close()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SpatialView(
            modifier =
                Modifier.fillMaxSize().pointerInput(controller) {
                    detectSpatialPointerEvent(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onEvent =
                            object : (List<SpatialPointerInfo>) -> Boolean {
                                override fun invoke(events: List<SpatialPointerInfo>): Boolean {
                                    val first = events.firstOrNull() ?: return false
                                    if (first.isUpEvent()) {
                                        controller.onEntityTapped(first.targetedEntity)
                                    }
                                    return true
                                }
                            },
                    )
                },
            attachments = {
                AttachmentPanel(ATTACHMENT_HUD) {
                    PicoTheme {
                        SantaDoorHudPanel(controller = controller)
                    }
                }
                AttachmentPanel(ATTACHMENT_GREETING) {
                    PicoTheme {
                        SantaGreetingBubble(
                            phase = controller.phase,
                            characterType = controller.selectedCharacter,
                        )
                    }
                }
                AttachmentPanel(ATTACHMENT_SKY_GREETING) {
                    PicoTheme {
                        SkyMerryChristmasBanner()
                    }
                }
            },
            initial = { content, attachments ->
                controller.initializeSceneGraph()
                content.addEntity(controller.sceneRoot)
                attachWorldPanelsAndAccessibility(content, attachments, controller)
            },
            update = { _, _ ->
                syncDynamicAccessibilityAndGreeting(controller)
            },
        )
    }
}

private fun attachWorldPanelsAndAccessibility(
    content: SpatialViewContent,
    attachments: SpatialViewAttachments,
    controller: SantaDoorExperienceController,
) {
    // Side companion SpatialUI panel: kept to the left of user's central doorway view
    attachments.entity(ATTACHMENT_HUD)?.let { hudEntity ->
        hudEntity.setName("SantaDoorControlHud")
        hudEntity.components.get<TransformComponent>()?.apply {
            setPosition(Vector3(-0.62f, 1.12f, -1.45f))
            setEulerAngles(EulerAngles(0f, 20f, 0f))
            setScaleVector(Vector3(0.85f))
        }
        hudEntity.components.set(com.pico.spatial.core.ecs.OpacityControllerComponent(1.0f))
        hudEntity.components.set(
            AccessibilityComponent(
                label = "平安夜圣诞传送门控制面板",
                value = controller.phase.name,
            ).apply {
                isAccessibilityElement = true
            }
        )
        content.addEntity(hudEntity)
        controller.hudAttachmentEntity = hudEntity
        content.setAccessibilityActions(hudEntity, SEMANTIC_ID_HUD_PANEL) {
            customActions =
                listOf(
                    CustomAccessibilityAction("对齐眼前墙面放置门框") {
                        controller.alignDoorToCurrentGaze()
                        true
                    },
                    CustomAccessibilityAction("切换圣诞角色") {
                        controller.toggleCharacterType()
                        true
                    },
                    CustomAccessibilityAction("重新选门") {
                        controller.resetToDoorSelection()
                        true
                    },
                )
        }
    }

    // Floating festive speech bubble anchored beside Santa inside the room
    attachments.entity(ATTACHMENT_GREETING)?.let { bubbleEntity ->
        bubbleEntity.setName("SantaSpeechBubble")
        bubbleEntity.components.get<TransformComponent>()?.apply {
            setPosition(Vector3(0.46f, 1.66f, 0.16f))
            setEulerAngles(EulerAngles(0f, -14f, 0f))
            setScaleVector(Vector3(0.62f))
        }
        bubbleEntity.components.set(
            AccessibilityComponent(
                label = "圣诞老人祝福语面板",
                value = "Ho Ho Ho 圣诞快乐",
            ).apply {
                isAccessibilityElement = true
            }
        )
        bubbleEntity.enabled = false
        controller.santaRig.root.addChild(bubbleEntity)
        controller.greetingAttachmentEntity = bubbleEntity
        content.setAccessibilityActions(bubbleEntity, SEMANTIC_ID_GREETING_PANEL) {
            customActions =
                listOf(
                    CustomAccessibilityAction("重播祝福语音") {
                        controller.soundDirector.playSantaGreeting()
                        true
                    }
                )
        }
    }

    // Radiant festive red "Merry Christmas" floating high in the sky when the gift box opens
    attachments.entity(ATTACHMENT_SKY_GREETING)?.let { skyEntity ->
        skyEntity.setName("SkyMerryChristmasBanner")
        skyEntity.components.get<TransformComponent>()?.apply {
            setPosition(Vector3(0f, 2.36f, 0.18f))
            setEulerAngles(EulerAngles(-10f, 0f, 0f))
            setScaleVector(Vector3(1.1f))
        }
        skyEntity.components.set(
            AccessibilityComponent(
                label = "天空圣诞快乐红色英文字样",
                value = "Merry Christmas",
            ).apply {
                isAccessibilityElement = true
            }
        )
        skyEntity.enabled = false
        controller.doorRig.root.addChild(skyEntity)
        controller.skyGreetingAttachmentEntity = skyEntity
        content.setAccessibilityActions(skyEntity, SEMANTIC_ID_SKY_GREETING) {
            customActions =
                listOf(
                    CustomAccessibilityAction("重播圣诞祝福") {
                        controller.soundDirector.playSantaGreeting()
                        true
                    }
                )
        }
    }

    // 3D Interaction & Accessibility semantics for the Physical Door Candidate
    val doorCandidate = controller.doorRig.doorSelectTarget
    doorCandidate.components.set(InteractableComponent())
    doorCandidate.components.set(HoverEffectComponent())
    doorCandidate.components.set(
        AccessibilityComponent(
            label = "现实房间门框锚点",
            value = "待选定",
        ).apply {
            isAccessibilityElement = true
        }
    )
    content.setAccessibilityActions(doorCandidate, SEMANTIC_ID_DOOR_CANDIDATE) {
        onClick(label = "选定这扇门") {
            controller.confirmSelectedDoor()
            true
        }
    }

    // 3D Interaction & Accessibility semantics for the Brass Door Handle
    val doorHandle = controller.doorRig.doorHandleTarget
    doorHandle.components.set(InteractableComponent())
    doorHandle.components.set(HoverEffectComponent())
    doorHandle.components.set(
        AccessibilityComponent(
            label = "发光黄铜门把手",
            value = "已关闭",
        ).apply {
            isAccessibilityElement = true
        }
    )
    content.setAccessibilityActions(doorHandle, SEMANTIC_ID_DOOR_HANDLE) {
        onClick(label = "转动把手开门") {
            controller.openDoorByHandle()
            true
        }
    }

    // 3D Interaction & Accessibility semantics for the Christmas Gift Box in Santa's hands
    val giftBox = controller.santaRig.giftInteractTarget
    giftBox.components.set(InteractableComponent())
    giftBox.components.set(HoverEffectComponent())
    giftBox.components.set(
        AccessibilityComponent(
            label = "圣诞老人的平安夜礼盒",
            value = "未拆封",
        ).apply {
            isAccessibilityElement = true
        }
    )
    content.setAccessibilityActions(giftBox, SEMANTIC_ID_GIFT_BOX) {
        onClick(label = "接过并拆开圣诞礼盒") {
            if (controller.phase == ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION) controller.changeSnow()
            else controller.receiveAndUnwrapGift()
            true
        }
    }
}

private fun syncDynamicAccessibilityAndGreeting(
    controller: SantaDoorExperienceController,
) {
    val phase = controller.phase
    controller.greetingAttachmentEntity?.enabled =
        phase == ExperiencePhase.SANTA_GREETING_OFFERING_GIFT ||
            phase == ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION

    controller.hudAttachmentEntity
        ?.components
        ?.get<AccessibilityComponent>()
        ?.value = phase.name

    controller.doorRig.doorSelectTarget
        .components
        .get<AccessibilityComponent>()
        ?.value = if (phase == ExperiencePhase.SCANNING_DOORS) "待选定" else "已锁定"

    controller.doorRig.doorHandleTarget
        .components
        .get<AccessibilityComponent>()
        ?.value =
        when (phase) {
            ExperiencePhase.WAITING_FOR_OPEN,
            ExperiencePhase.KNOCKING_ANTICIPATION -> "等待开门"
            ExperiencePhase.SCANNING_DOORS -> "未激活"
            else -> "已打开"
        }

    controller.santaRig.giftInteractTarget
        .components
        .get<AccessibilityComponent>()
        ?.value =
        when (phase) {
            ExperiencePhase.SANTA_GREETING_OFFERING_GIFT -> "等待接收"
            ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION -> "已拆开祝福"
            else -> "准备中"
        }
}

@Composable
private fun SantaDoorHudPanel(controller: SantaDoorExperienceController) {
    val phase = controller.phase
    Column(
        modifier =
            Modifier.width(560.dp)
                .clip(RoundedCornerShape(28.dp))
                .backgroundMaterial(true)
                .background(PicoTheme.colorScheme.fillSecondary)
                .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "平安夜·圣诞敲门奇遇",
                style = PicoTheme.typography.titleLarge,
                color = PicoTheme.colorScheme.labelPrimary,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    modifier =
                        Modifier.semantics {
                            contentDescription =
                                if (controller.selectedCharacter == SantaCharacterType.SANTA_GIRL) {
                                    "当前角色为圣诞少女，点击切换为经典圣诞老人"
                                } else {
                                    "当前角色为经典圣诞老人，点击切换为圣诞少女"
                                }
                        },
                    onClick = { controller.toggleCharacterType() },
                ) {
                    Text(
                        text =
                            if (controller.selectedCharacter == SantaCharacterType.SANTA_GIRL) {
                                "角色：圣诞少女"
                            } else {
                                "角色：经典老人"
                            },
                        style = PicoTheme.typography.labelSmall,
                    )
                }
                Button(
                    modifier =
                        Modifier.semantics {
                            contentDescription =
                                if (controller.bgmEnabled) "关闭圣诞音乐" else "开启圣诞音乐"
                        },
                    onClick = { controller.toggleChristmasBgm() },
                ) {
                    Text(
                        text = if (controller.bgmEnabled) "音乐：开" else "音乐：关",
                        style = PicoTheme.typography.labelSmall,
                    )
                }
                Badge {
                    Text(
                        text = phaseBadgeText(phase),
                        style = PicoTheme.typography.labelSmall,
                        color = PicoTheme.colorScheme.labelPrimaryLight,
                    )
                }
            }
        }

        Text(
            text = controller.statusTitle,
            style = PicoTheme.typography.titleMedium,
            color = PicoTheme.colorScheme.labelPrimary,
        )
        Text(
            text = controller.statusSubtitle,
            style = PicoTheme.typography.bodyMedium,
            color = PicoTheme.colorScheme.labelSecondary,
        )

        Divider()

        // Environment perception & grounding status row
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "空间锚定：${controller.doorSourceLabel}",
                style = PicoTheme.typography.bodySmall,
                color = PicoTheme.colorScheme.labelSecondary,
            )
            Text(
                text =
                    "环境识别：真实门 ${controller.detectedDoorCount} 扇 · 墙面 ${controller.detectedWallCount} 面 · " +
                        if (controller.floorAnchored) "真实地板已锁死" else "基准地面 Y=0.00m 已锁死",
                style = PicoTheme.typography.bodySmall,
                color = PicoTheme.colorScheme.labelTertiary,
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Context-aware primary & secondary SpatialUI controls
        when (phase) {
            ExperiencePhase.SCANNING_DOORS -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        modifier =
                            Modifier.weight(1f).semantics {
                                contentDescription = "选定这扇门"
                            },
                        onClick = { controller.confirmSelectedDoor() },
                    ) {
                        Text(
                            text = "选定这扇门",
                            style = PicoTheme.typography.labelLarge,
                        )
                    }
                    Button(
                        modifier =
                            Modifier.weight(1f).semantics {
                                contentDescription = "对齐眼前墙面放置门框"
                            },
                        onClick = { controller.alignDoorToCurrentGaze() },
                    ) {
                        Text(
                            text = "对齐眼前墙面",
                            style = PicoTheme.typography.labelLarge,
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (controller.globeUnlocked) {
                        Button(modifier = Modifier.weight(1f), onClick = { controller.revisitGlobe() }) {
                            Text(text = "直达水晶球", style = PicoTheme.typography.labelMedium)
                        }
                    }
                    if (controller.detectedDoorCount + controller.detectedWallCount > 1) {
                        Button(modifier = Modifier.weight(1f), onClick = { controller.cycleNextDetectedDoor() }) {
                            Text(text = "切换下一扇门", style = PicoTheme.typography.labelMedium)
                        }
                    }
                }
            }

            ExperiencePhase.KNOCKING_ANTICIPATION,
            ExperiencePhase.WAITING_FOR_OPEN -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        modifier =
                            Modifier.weight(1.3f).semantics {
                                contentDescription = "转动门把手开门"
                            },
                        onClick = { controller.openDoorByHandle() },
                    ) {
                        Text(
                            text = "转动门把手开门",
                            style = PicoTheme.typography.labelLarge,
                        )
                    }
                    Button(
                        modifier =
                            Modifier.weight(0.7f).semantics {
                                contentDescription = "重新选门"
                            },
                        onClick = { controller.resetToDoorSelection() },
                    ) {
                        Text(
                            text = "重选门",
                            style = PicoTheme.typography.labelMedium,
                        )
                    }
                }
            }

            ExperiencePhase.DOOR_OPENING_AND_SANTA_WALKING -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        modifier =
                            Modifier.fillMaxWidth().semantics {
                                contentDescription = "重新选门"
                            },
                        onClick = { controller.resetToDoorSelection() },
                    ) {
                        Text(
                            text = "重新选定门框",
                            style = PicoTheme.typography.labelMedium,
                        )
                    }
                }
            }

            ExperiencePhase.SANTA_GREETING_OFFERING_GIFT -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        modifier =
                            Modifier.weight(1.3f).semantics {
                                contentDescription = "伸手接过圣诞礼盒"
                            },
                        onClick = { controller.receiveAndUnwrapGift() },
                    ) {
                        Text(
                            text = "收下并拆开礼盒",
                            style = PicoTheme.typography.labelLarge,
                        )
                    }
                    Button(
                        modifier =
                            Modifier.weight(0.7f).semantics {
                                contentDescription = "再看一次敲门登场"
                            },
                        onClick = { controller.replayFromKnock() },
                    ) {
                        Text(
                            text = "重播登场",
                            style = PicoTheme.typography.labelMedium,
                        )
                    }
                }
            }

            ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION -> {
                Button(modifier = Modifier.fillMaxWidth(), onClick = { controller.changeSnow() }) {
                    Text(text = controller.snowMode.action, style = PicoTheme.typography.labelLarge)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        modifier =
                            Modifier.weight(1f).semantics {
                                contentDescription = "再看一次敲门登场"
                            },
                        onClick = { controller.replayFromKnock() },
                    ) {
                        Text(
                            text = "再看一次登场",
                            style = PicoTheme.typography.labelLarge,
                        )
                    }
                    Button(
                        modifier =
                            Modifier.weight(1f).semantics {
                                contentDescription = "更换另一扇门"
                            },
                        onClick = { controller.resetToDoorSelection() },
                    ) {
                        Text(
                            text = "换一扇门体验",
                            style = PicoTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SantaGreetingBubble(
    phase: ExperiencePhase,
    characterType: SantaCharacterType,
) {
    val isGirl = characterType == SantaCharacterType.SANTA_GIRL
    val headline =
        if (phase == ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION) {
            "愿温暖与星光常伴你家！"
        } else if (isGirl) {
            "圣诞快乐！平安夜惊喜来啦！"
        } else {
            "Ho Ho Ho！圣诞快乐！"
        }
    val subline =
        if (phase == ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION) {
            "Merry Christmas & Happy New Year"
        } else if (isGirl) {
            "我带着雪花和圣诞水晶球，推开你家的门来送礼物啦！"
        } else {
            "我顶着风雪推开你家的门，给你送平安夜礼物来啦！"
        }

    Column(
        modifier =
            Modifier.size(440.dp, 170.dp)
                .clip(RoundedCornerShape(24.dp))
                .backgroundMaterial(true)
                .background(PicoTheme.colorScheme.fillPrimary)
                .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = headline,
            style = PicoTheme.typography.titleLarge,
            color = PicoTheme.colorScheme.labelPrimaryLight,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subline,
            style = PicoTheme.typography.bodyMedium,
            color = PicoTheme.colorScheme.labelPrimaryLight,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SkyMerryChristmasBanner() {
    Column(
        modifier =
            Modifier.size(860.dp, 220.dp)
                .background(Color.Transparent)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "✦  ❄  ✦",
            style =
                PicoTheme.typography.titleLarge.copy(
                    fontSize = 28.sp,
                    color = Color(0xFFFFD978),
                    shadow =
                        Shadow(
                            color = Color(0xCCFF9E2C),
                            offset = Offset(0f, 0f),
                            blurRadius = 18f,
                        ),
                ),
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Merry Christmas",
            style =
                PicoTheme.typography.displayLarge.copy(
                    fontSize = 82.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    letterSpacing = 3.sp,
                    color = Color(0xFFFFEAB0),
                    shadow =
                        Shadow(
                            color = Color(0xAAFF9A38),
                            offset = Offset(0f, 3f),
                            blurRadius = 22f,
                        ),
                ),
            textAlign = TextAlign.Center,
        )
    }
}

private fun phaseBadgeText(phase: ExperiencePhase): String =
    when (phase) {
        ExperiencePhase.SCANNING_DOORS -> "第 1 幕 · 寻门"
        ExperiencePhase.KNOCKING_ANTICIPATION -> "第 2 幕 · 敲门"
        ExperiencePhase.WAITING_FOR_OPEN -> "第 3 幕 · 迎客"
        ExperiencePhase.DOOR_OPENING_AND_SANTA_WALKING -> "第 4 幕 · 跨门"
        ExperiencePhase.SANTA_GREETING_OFFERING_GIFT -> "第 5 幕 · 献礼"
        ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION -> "第 6 幕 · 祝福"
    }
