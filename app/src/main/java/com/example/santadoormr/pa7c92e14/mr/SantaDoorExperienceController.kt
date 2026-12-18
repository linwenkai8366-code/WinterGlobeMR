package com.example.santadoormr.pa7c92e14.mr

import android.content.Context
import com.example.santadoormr.pa7c92e14.scene.SnowMode
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.santadoormr.pa7c92e14.audio.SpatialSoundDirector
import com.example.santadoormr.pa7c92e14.scene.ChristmasAtmosphereRig
import com.example.santadoormr.pa7c92e14.scene.PortalDoorRig
import com.example.santadoormr.pa7c92e14.scene.SantaCharacterRig
import com.example.santadoormr.pa7c92e14.scene.SantaCharacterType
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.base.TrackingState
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.pico.spatial.sense.world.WorldTrackingManager
import com.pico.spatial.sense.world.WorldTrackingResult
import com.pico.spatial.tracking.hmd.HMDPose
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

enum class ExperiencePhase {
    /** Scanning room for SemanticLabelType.DOOR / WALL / FLOOR; user selects physical door. */
    SCANNING_DOORS,

    /** Door locked! Quiet 1.1s pause, then 3D spatial "Knock-Knock-Knock!" + wreath/handle vibration. */
    KNOCKING_ANTICIPATION,

    /** Handle glows warmly & jiggles; waits for user to gaze & pinch the brass door handle. */
    WAITING_FOR_OPEN,

    /** Latch clicks, door creaks open, warm porch light & snow spill onto real floor, Santa steps in! */
    DOOR_OPENING_AND_SANTA_WALKING,

    /** Santa stops at comfortable social distance, makes live eye contact, offers gift & says 圣诞快乐! */
    SANTA_GREETING_OFFERING_GIFT,

    /** User pinches/taps the gift box; lid opens, golden Christmas star rises & celebrates! */
    GIFT_UNWRAPPED_CELEBRATION,
}

data class DetectedDoorCandidate(
    val uuid: UUID,
    val semantic: SemanticLabelType,
    val stagePosition: Vector3,
    val stageRotation: Quat,
    val width: Float,
    val height: Float,
)

/**
 * Orchestrates real-world door & floor perception (PlaneTrackingManager), spatial anchor locking
 * (WorldTrackingManager), HMD gaze/eye-contact alignment, spatial audio, and the 6-act Christmas story.
 */
class SantaDoorExperienceController(
    context: Context,
    private val coroutineScope: CoroutineScope,
) : AutoCloseable {

    val soundDirector = SpatialSoundDirector(context)
    val sceneRoot = Entity().apply {
        setName("SantaDoorSceneRoot")
        components.set(TransformComponent())
    }

    val doorRig = PortalDoorRig()
    val santaRig = SantaCharacterRig(context)
    private val atmosphereRig = ChristmasAtmosphereRig()
    private val prefs = context.getSharedPreferences("snow_globe", Context.MODE_PRIVATE)
    var globeUnlocked by mutableStateOf(prefs.getBoolean("unlocked", false))
        private set
    var snowMode by mutableStateOf(SnowMode.FALL)
        private set
    var hudAttachmentEntity: Entity? = null
    var greetingAttachmentEntity: Entity? = null
    var skyGreetingAttachmentEntity: Entity? = null

    private val keyLightComponent = DirectionalLightComponent(Color4(1.0f, 0.95f, 0.88f, 1f), 1950f, true)
    private val keyLightEntity = Entity().apply {
        setName("WarmFestiveKeyLight")
        components.set(TransformComponent().apply {
            setEulerAngles(EulerAngles(-48f, -26f, 0f))
        })
        components.set(keyLightComponent)
    }

    var phase by mutableStateOf(ExperiencePhase.SCANNING_DOORS)
        private set
    var statusTitle by mutableStateOf("正在扫描房间里的真实门与地板…")
        private set
    var statusSubtitle by mutableStateOf("请环顾四周找到一扇门，凝视门框捏合选定（或贴合眼前墙面建门）")
        private set
    var detectedDoorCount by mutableIntStateOf(0)
        private set
    var detectedWallCount by mutableIntStateOf(0)
        private set
    var floorAnchored by mutableStateOf(false)
        private set
    var doorSourceLabel by mutableStateOf("房间默认接地门框 (0.92m × 2.08m)")
        private set
    var spatialPermissionGranted by mutableStateOf(false)
        private set
    var bgmEnabled by mutableStateOf(true)
        private set
    var selectedCharacter by mutableStateOf(SantaCharacterType.SANTA_GIRL)
        private set

    fun toggleChristmasBgm() {
        bgmEnabled = !bgmEnabled
        soundDirector.setChristmasBgmEnabled(bgmEnabled)
    }

    fun onAppBackgrounded() {
        soundDirector.onAppBackgrounded()
    }

    fun onAppForegrounded() {
        soundDirector.onAppForegrounded()
    }

    fun toggleCharacterType() {
        selectedCharacter =
            if (selectedCharacter == SantaCharacterType.SANTA_GIRL) {
                SantaCharacterType.CLASSIC_SANTA
            } else {
                SantaCharacterType.SANTA_GIRL
            }
        val isGirl = selectedCharacter == SantaCharacterType.SANTA_GIRL
        soundDirector.setCharacterVoiceProfile(isGirl)
        santaRig.setCharacterType(selectedCharacter)
        val roleName = if (isGirl) "圣诞少女" else "圣诞老人"
        if (phase == ExperiencePhase.DOOR_OPENING_AND_SANTA_WALKING) {
            statusSubtitle = "${roleName}正捧着礼物迈过门槛朝你走来…"
        } else if (phase == ExperiencePhase.SANTA_GREETING_OFFERING_GIFT) {
            statusTitle = if (isGirl) "“圣诞快乐！平安夜惊喜来啦！”" else "“Ho Ho Ho！圣诞快乐！”"
            statusSubtitle = "${roleName}正看着你的眼睛递出礼物——快伸手捏合（或点击）礼盒收下吧！"
        }
    }

    private val planeAnchors = LinkedHashMap<UUID, PlaneAnchor>()
    private val doorCandidates = ArrayList<DetectedDoorCandidate>()
    private var selectedCandidateIndex = 0
    private var manualGazeOverride = false
    private var detectedFloorY = 0.0f
    private var planeSubscription: Cancellable? = null
    private var persistedWorldAnchorUuid: UUID? = null

    private var latestHmdPose = HMDPose(Vector3(0f, 1.62f, 0f), Quat.identity())
    private var elapsedTotalSeconds = 0f
    private var phaseElapsedSeconds = 0f
    private var knockTriggered = false
    private var doorOpenProgress = 0f
    private var latchPressProgress = 0f
    private var santaWalkProgress = 0f
    private var santaOfferProgress = 0f
    private var giftUnwrapProgress = 0f
    private var lastSnowSwitchSeconds = -99f
    private var closed = false

    fun initializeSceneGraph() {
        sceneRoot.addChild(keyLightEntity)
        sceneRoot.addChild(doorRig.root)
        sceneRoot.addChild(atmosphereRig.root)
        // Santa lives inside portalWorld and carries PortalCrossableComponent so he physically
        // crosses the portal doorway plane from outside (-Z) into the user's real room (+Z)!
        doorRig.portalWorld.addChild(santaRig.root)

        // Default grounded placement 2.25m in front of Stage origin on floor y = 0.0m
        placeDoorInScene(
            stageCenterPos = Vector3(0f, PortalDoorRig.DEFAULT_DOOR_HEIGHT * 0.5f, -2.25f),
            yawTowardRoomDeg = 0f,
            sourceDescription = "前置接地预览门框（支持自动吸附真实门 / 墙面）",
        )
        doorRig.setDoorLockedState(locked = false)
        santaRig.resetToPorchStart()

        coroutineScope.launch {
            soundDirector.loadResources()
            soundDirector.bindSpatialEmitters(
                doorCenterEmitter = doorRig.doorSoundEmitter,
                santaHeadEmitter = santaRig.headSoundEmitter,
                giftEmitter = santaRig.giftSoundEmitter,
            )
        }
    }

    fun onSpatialPermissionResult(granted: Boolean) {
        spatialPermissionGranted = granted
        if (granted) {
            startRealRoomPerception()
        } else {
            statusTitle = "未授予空间感知权限（已启用视线贴墙建门模式）"
            statusSubtitle = "你可以点击「对齐眼前墙面放置门框」，随后凝视门框捏合选定这扇门"
        }
    }

    fun startRealRoomPerception() {
        if (planeSubscription != null) return
        runCatching {
            planeSubscription = PlaneTrackingManager.subscribeAnchorUpdate { update ->
                when (update.event) {
                    AnchorUpdate.Event.ADDED,
                    AnchorUpdate.Event.UPDATED,
                    AnchorUpdate.Event.LOADED -> {
                        planeAnchors[update.anchor.anchorUUID] = update.anchor
                        recomputeRoomSemantics()
                    }
                    AnchorUpdate.Event.REMOVED -> {
                        planeAnchors.remove(update.anchor.anchorUUID)
                        recomputeRoomSemantics()
                    }
                    AnchorUpdate.Event.UNKNOWN -> Unit
                }
            }
            PlaneTrackingManager.start()
            coroutineScope.launch(Dispatchers.Main) {
                // Wait for Stage sceneRoot, HUD attachment, and PlaneTrackingManager RUNNING state
                // (especially important on cold boot of Pico Space Pro / PICO OS 6.2).
                for (attempt in 0 until 24) {
                    if (closed) return@launch
                    val sceneReady = sceneRoot.scene != null && hudAttachmentEntity != null
                    if (sceneReady && PlaneTrackingManager.state == TrackingState.RUNNING) {
                        val loaded: List<PlaneAnchor> =
                            runCatching { PlaneTrackingManager.loadAllAnchors().toList() }
                                .getOrDefault(emptyList())
                        loaded.forEach { anchor ->
                            planeAnchors[anchor.anchorUUID] = anchor
                        }
                        Log.i(
                            TAG,
                            "PlaneTrackingManager RUNNING (attempt=$attempt): loaded=${loaded.size} totalAnchors=${planeAnchors.size}"
                        )
                        recomputeRoomSemantics()
                        if (planeAnchors.isNotEmpty()) break
                    }
                    kotlinx.coroutines.delay(250L)
                }
            }
        }.onFailure {
            Log.w(TAG, "PlaneTrackingManager unavailable (e.g. simulator without room mesh): ${it.message}")
        }
    }

    private fun recomputeRoomSemantics() {
        var bestFloorY: Float? = null
        var doors = 0
        var walls = 0
        val candidates = ArrayList<DetectedDoorCandidate>()

        planeAnchors.values.forEach { anchor ->
            when (anchor.semantics) {
                SemanticLabelType.FLOOR -> {
                    val localPos = sceneRoot.convertPositionFrom(anchor.transform.position, null)
                    if (bestFloorY == null || localPos.y < bestFloorY!!) {
                        bestFloorY = localPos.y
                    }
                }
                SemanticLabelType.DOOR,
                SemanticLabelType.OPENING -> {
                    doors++
                    candidates.add(
                        DetectedDoorCandidate(
                            uuid = anchor.anchorUUID,
                            semantic = anchor.semantics,
                            stagePosition = anchor.transform.position,
                            stageRotation = anchor.transform.rotation.toQuat(),
                            width = anchor.boundingBoxSize.x.coerceIn(0.75f, 1.40f),
                            height = anchor.boundingBoxSize.y.coerceIn(1.80f, 2.40f),
                        )
                    )
                }
                SemanticLabelType.WALL -> {
                    if (anchor.planeOrientation == PlaneOrientation.VERTICAL) {
                        walls++
                        candidates.add(
                            DetectedDoorCandidate(
                                uuid = anchor.anchorUUID,
                                semantic = SemanticLabelType.WALL,
                                stagePosition = anchor.transform.position,
                                stageRotation = anchor.transform.rotation.toQuat(),
                                width = PortalDoorRig.DEFAULT_DOOR_WIDTH,
                                height = PortalDoorRig.DEFAULT_DOOR_HEIGHT,
                            )
                        )
                    }
                }
                else -> Unit
            }
        }

        bestFloorY?.let {
            detectedFloorY = it
            floorAnchored = true
        }
        detectedDoorCount = doors
        detectedWallCount = walls

        // Prioritize real SemanticLabelType.DOOR / OPENING planes first, then vertical WALL planes
        candidates.sortBy { if (it.semantic == SemanticLabelType.DOOR) 0 else if (it.semantic == SemanticLabelType.OPENING) 1 else 2 }
        doorCandidates.clear()
        doorCandidates.addAll(candidates)

        if (phase == ExperiencePhase.SCANNING_DOORS && !manualGazeOverride && doorCandidates.isNotEmpty()) {
            selectedCandidateIndex = selectedCandidateIndex.coerceIn(0, doorCandidates.lastIndex)
            snapToCandidate(doorCandidates[selectedCandidateIndex])
            val first = doorCandidates[selectedCandidateIndex]
            if (first.semantic == SemanticLabelType.DOOR || first.semantic == SemanticLabelType.OPENING) {
                statusTitle = "已识别到你房间里的真实门（共 $doors 扇）！"
                statusSubtitle = "门底已自动对齐真实地板，请直接凝视门框捏合（或点击「选定这扇门」）锁定"
            } else {
                statusTitle = "已识别到真实墙面（暂未扫描出独立门标签）"
                statusSubtitle = "已将真实比例门框贴合墙面与地板，可切换墙面或凝视捏合直接选定"
            }
        }
    }

    private fun snapToCandidate(candidate: DetectedDoorCandidate) {
        val localCenter = sceneRoot.convertPositionFrom(candidate.stagePosition, null)
        val hmdLocal = getUserHeadInSceneSpace()
        // Orient door normal (+Z) so it always faces INTO the room toward the user's HMD!
        val dx = hmdLocal.x - localCenter.x
        val dz = hmdLocal.z - localCenter.z
        val yawTowardUserDeg = Math.toDegrees(atan2(dx, dz).toDouble()).toFloat()

        val label = when (candidate.semantic) {
            SemanticLabelType.DOOR -> "真实房间门锚点 (${"%.2f".format(candidate.width)}m × ${"%.2f".format(candidate.height)}m)"
            SemanticLabelType.OPENING -> "真实门洞锚点 (${"%.2f".format(candidate.width)}m × ${"%.2f".format(candidate.height)}m)"
            else -> "真实墙面贴合门框 (${"%.2f".format(candidate.width)}m × ${"%.2f".format(candidate.height)}m)"
        }
        placeDoorInScene(localCenter, yawTowardUserDeg, label)
    }

    /** Cycles through detected physical doors/walls in the room if multiple exist. */
    fun cycleNextDetectedDoor() {
        if (phase != ExperiencePhase.SCANNING_DOORS) return
        manualGazeOverride = false
        if (doorCandidates.isNotEmpty()) {
            selectedCandidateIndex = (selectedCandidateIndex + 1) % doorCandidates.size
            snapToCandidate(doorCandidates[selectedCandidateIndex])
        } else {
            alignDoorToCurrentGaze()
        }
    }

    /**
     * Fallback / Simulator helper: places the life-size door 2.25m along the user's current
     * horizontal gaze direction, strictly grounded on `detectedFloorY` so it NEVER floats!
     */
    fun alignDoorToCurrentGaze() {
        if (phase != ExperiencePhase.SCANNING_DOORS) {
            resetToDoorSelection()
        }
        manualGazeOverride = true
        val hmdLocal = getUserHeadInSceneSpace()
        val hmdEuler = sceneRoot.convertRotationFrom(latestHmdPose.rotation, null).toEulerAngles()
        val yawRad = Math.toRadians(hmdEuler.yaw.toDouble())
        // In right-handed PICO Stage (+Z toward user, -Z forward at yaw 0):
        val forwardX = -sin(yawRad).toFloat()
        val forwardZ = -cos(yawRad).toFloat()

        if (!floorAnchored) detectedFloorY = hmdLocal.y - 1.55f
        val distance = 2.25f
        val doorX = hmdLocal.x + forwardX * distance
        val doorZ = hmdLocal.z + forwardZ * distance
        val yawFacingUser = Math.toDegrees(atan2(hmdLocal.x - doorX, hmdLocal.z - doorZ).toDouble()).toFloat()

        placeDoorInScene(
            stageCenterPos = Vector3(doorX, detectedFloorY + PortalDoorRig.DEFAULT_DOOR_HEIGHT * 0.5f, doorZ),
            yawTowardRoomDeg = yawFacingUser,
            sourceDescription = "视线正前方接地门框 (地板高度 Y=${"%.2f".format(detectedFloorY)}m)",
        )
        statusTitle = "门框已贴合你正前方地面"
        statusSubtitle = "请确认位置与现实门框对齐后，凝视门框捏合或点击「选定这扇门」"
    }

    private fun placeDoorInScene(
        stageCenterPos: Vector3,
        yawTowardRoomDeg: Float,
        sourceDescription: String,
    ) {
        doorSourceLabel = sourceDescription
        // CRITICAL MR REALISM RULE: Lock Y strictly to detectedFloorY (never float mid-air!)
        doorRig.root.components.get<TransformComponent>()?.apply {
            setPosition(Vector3(stageCenterPos.x, detectedFloorY, stageCenterPos.z))
            setEulerAngles(EulerAngles(0f, yawTowardRoomDeg, 0f))
        }
        repositionHudBesideDoorSightline(stageCenterPos)
    }

    /**
     * Positions the companion SpatialUI panel 26 deg to the lower-left of the sightline toward
     * the active physical door so turning toward ANY wall/door in the room keeps controls handy
     * without obstructing the doorway portal.
     */
    private fun repositionHudBesideDoorSightline(
        doorStagePos: Vector3,
        showcaseCompact: Boolean = false,
    ) {
        val hud = hudAttachmentEntity ?: return
        val hmd = getUserHeadInSceneSpace()
        val dx = doorStagePos.x - hmd.x
        val dz = doorStagePos.z - hmd.z
        val bearingToDoorRad = atan2(dx, dz).toDouble()
        // Move panel slightly wider & smaller during snow-globe showcase so it stays operable
        // without competing with the glowing crystal globe & starlight formations.
        val offsetDeg = if (showcaseCompact) 31.0 else 26.0
        val hudAngleRad = bearingToDoorRad + Math.toRadians(offsetDeg)
        val hudDist = if (showcaseCompact) 1.56f else 1.48f
        val hudX = hmd.x + sin(hudAngleRad).toFloat() * hudDist
        val hudZ = hmd.z + cos(hudAngleRad).toFloat() * hudDist
        val yawFacingUserDeg =
            Math.toDegrees(atan2((hmd.x - hudX).toDouble(), (hmd.z - hudZ).toDouble())).toFloat()
        val hudY = if (showcaseCompact) 1.06f else 1.18f
        val hudScale = if (showcaseCompact) 0.72f else 0.82f
        hud.components.get<TransformComponent>()?.apply {
            setPosition(Vector3(hudX, (detectedFloorY + hudY).coerceAtLeast(0.68f), hudZ))
            setEulerAngles(EulerAngles(0f, yawFacingUserDeg, 0f))
            setScaleVector(Vector3(hudScale))
        }
        hud.components.get<OpacityControllerComponent>()?.opacity =
            if (showcaseCompact) 0.78f else 1.0f
    }

    fun updateHmdPose(pose: HMDPose) {
        if (pose.position != Vector3.ZERO || pose.rotation != Quat.identity()) {
            latestHmdPose = pose
        }
    }

    private fun getUserHeadInSceneSpace(): Vector3 {
        val raw = latestHmdPose.position
        if (raw == Vector3.ZERO) {
            return Vector3(0f, 1.62f, 0f)
        }
        return runCatching { sceneRoot.convertPositionFrom(raw, null) }
            .getOrDefault(Vector3(0f, 1.62f, 0f))
    }

    private fun getUserHeadInDoorSpace(): Vector3 {
        val raw = latestHmdPose.position
        if (raw == Vector3.ZERO) {
            // Default user standing ~2.25m in front of the door at 1.62m eye height
            return Vector3(0f, 1.62f, 2.25f)
        }
        return runCatching { doorRig.root.convertPositionFrom(raw, null) }
            .getOrDefault(Vector3(0f, 1.62f, 2.25f))
    }

    /** Act 1 -> Act 2: User locks the chosen physical door! */
    fun confirmSelectedDoor() {
        if (phase != ExperiencePhase.SCANNING_DOORS) return
        phase = ExperiencePhase.KNOCKING_ANTICIPATION
        phaseElapsedSeconds = 0f
        knockTriggered = false
        doorOpenProgress = 0f
        latchPressProgress = 0f
        santaWalkProgress = 0f
        santaOfferProgress = 0f
        giftUnwrapProgress = 0f

        doorRig.setDoorLockedState(locked = true)
        santaRig.resetToPorchStart()
        if (spatialPermissionGranted) persistSpatialAnchorAtDoor()

        statusTitle = "已锁定现实门框！仔细听…"
        statusSubtitle = "门外似乎有风雪和脚步声正在靠近你家的门…"
    }

    private fun persistSpatialAnchorAtDoor() {
        val doorTransform = doorRig.root.components.get<TransformComponent>() ?: return
        val worldPos = runCatching { sceneRoot.convertPositionTo(doorTransform.position, null) }
            .getOrDefault(doorTransform.position)
        val euler = doorTransform.eulerAngles
        coroutineScope.launch(Dispatchers.Main) {
            runCatching {
                persistedWorldAnchorUuid?.let { WorldTrackingManager.removeAnchor(it) }
                when (val res = WorldTrackingManager.createAnchor(worldPos, euler, "santa_magic_door")) {
                    is WorldTrackingResult.Success -> {
                        persistedWorldAnchorUuid = res.data?.anchorUUID
                    }
                    is WorldTrackingResult.Error -> {
                        Log.i(TAG, "WorldAnchor persistence skipped on current runtime: ${res.errorMessage}")
                    }
                }
            }
        }
    }

    /** Act 2 -> Act 3: User twists/taps the glowing brass door handle to open the door! */
    fun openDoorByHandle() {
        if (
            phase != ExperiencePhase.WAITING_FOR_OPEN &&
                phase != ExperiencePhase.KNOCKING_ANTICIPATION
        ) {
            return
        }
        phase = ExperiencePhase.DOOR_OPENING_AND_SANTA_WALKING
        phaseElapsedSeconds = 0f
        doorRig.setHandleInviteGlow(enabled = false, timeSeconds = elapsedTotalSeconds)
        soundDirector.playDoorOpen()

        statusTitle = "门开了！北极风雪与暖光洒进你家客厅"
        val roleName =
            if (selectedCharacter == SantaCharacterType.SANTA_GIRL) "圣诞少女" else "圣诞老人"
        statusSubtitle = "${roleName}正捧着礼物迈过门槛朝你走来…"
    }

    /** Act 4 -> Act 5: User reaches out and pinches/taps the gift box in Santa's hands! */
    fun receiveAndUnwrapGift() {
        if (phase != ExperiencePhase.SANTA_GREETING_OFFERING_GIFT) return
        if (!globeUnlocked) {
            globeUnlocked = true
            prefs.edit().putBoolean("unlocked", true).apply()
        }
        beginGlobe(skipIntro = false)
    }

    fun revisitGlobe() {
        if (!globeUnlocked || phase != ExperiencePhase.SCANNING_DOORS) return
        alignDoorToCurrentGaze()
        doorRig.setDoorLockedState(locked = true)
        doorRig.setHandleInviteGlow(false, elapsedTotalSeconds)
        santaRig.resetToPorchStart()
        beginGlobe(skipIntro = true)
    }

    private fun beginGlobe(skipIntro: Boolean) {
        phase = ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION
        phaseElapsedSeconds = if (skipIntro) 1.35f else 0f
        snowMode = SnowMode.FALL
        lastSnowSwitchSeconds = -99f
        doorRig.root.components.get<TransformComponent>()?.position?.let {
            repositionHudBesideDoorSightline(it, showcaseCompact = true)
        }
        if (!skipIntro) {
            soundDirector.playGiftUnwrap(selectedCharacter == SantaCharacterType.SANTA_GIRL)
        } else {
            soundDirector.setCharacterVoiceProfile(selectedCharacter == SantaCharacterType.SANTA_GIRL)
            soundDirector.startChristmasBgmIfAllowed()
            soundDirector.setCelebrationBgmMood(celebrating = true)
        }
        describeSnow()
    }

    fun changeSnow() {
        if (phase != ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION) return
        snowMode = snowMode.next()
        lastSnowSwitchSeconds = elapsedTotalSeconds
        soundDirector.playSnowModeChime(snowMode)
        describeSnow()
    }

    private fun describeSnow() {
        statusTitle = "掌心雪夜 · " + snowMode.title
        statusSubtitle = when (snowMode) {
            SnowMode.FALL -> "北极风雪正从门内吹进你家客厅——轻点水晶球，把风雪收成一颗心。"
            SnowMode.HEART -> "送给你的心愿。再点一次，让星雪飞向夜空。"
            SnowMode.RISE -> "雪正在飞回天空。再点一次，让风雪继续从门内飘入。"
        }
    }

    /** Handles 3D entity taps/pinches routed from SpatialView pointerInput or Accessibility. */
    fun onEntityTapped(target: Entity?) {
        if (target == null) return
        when (phase) {
            ExperiencePhase.SCANNING_DOORS -> {
                if (isEntityOrDescendantOf(target, doorRig.doorSelectTarget) ||
                    isEntityOrDescendantOf(target, doorRig.root)
                ) {
                    confirmSelectedDoor()
                }
            }
            ExperiencePhase.KNOCKING_ANTICIPATION,
            ExperiencePhase.WAITING_FOR_OPEN -> {
                if (isEntityOrDescendantOf(target, doorRig.doorHandleTarget) ||
                    isEntityOrDescendantOf(target, doorRig.root)
                ) {
                    openDoorByHandle()
                }
            }
            ExperiencePhase.SANTA_GREETING_OFFERING_GIFT -> {
                if (isEntityOrDescendantOf(target, santaRig.giftInteractTarget) ||
                    isEntityOrDescendantOf(target, santaRig.root)
                ) {
                    receiveAndUnwrapGift()
                }
            }
            ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION -> {
                if (isEntityOrDescendantOf(target, santaRig.giftInteractTarget)) changeSnow()
            }
            else -> Unit
        }
    }

    private fun isEntityOrDescendantOf(candidate: Entity, ancestor: Entity): Boolean {
        var cur: Entity? = candidate
        while (cur != null) {
            if (cur.id == ancestor.id) return true
            cur = cur.getParent()
        }
        return false
    }

    /** Replays the knock -> open -> Santa visit sequence on the currently locked physical door! */
    fun replayFromKnock() {
        // Keep persistent Christmas BGM playing unless the user explicitly mutes it!
        soundDirector.stopOneShotSfx()
        phase = ExperiencePhase.SCANNING_DOORS
        confirmSelectedDoor()
    }

    /** Unlocks the current door and returns to real-world door scanning mode. */
    fun resetToDoorSelection() {
        // Keep persistent Christmas BGM playing unless the user explicitly mutes it!
        soundDirector.stopOneShotSfx()
        manualGazeOverride = false
        phase = ExperiencePhase.SCANNING_DOORS
        phaseElapsedSeconds = 0f
        knockTriggered = false
        doorOpenProgress = 0f
        latchPressProgress = 0f
        santaWalkProgress = 0f
        santaOfferProgress = 0f
        giftUnwrapProgress = 0f

        doorRig.setHandleInviteGlow(enabled = false, timeSeconds = elapsedTotalSeconds)
        doorRig.applyKnockVibration(0f, elapsedTotalSeconds)
        doorRig.updateDoorOpenAndEnvironment(0f, 0f, 0.016f, elapsedTotalSeconds)
        doorRig.setDoorLockedState(locked = false)
        santaRig.resetToPorchStart()
        doorRig.root.components.get<TransformComponent>()?.position?.let {
            repositionHudBesideDoorSightline(it, showcaseCompact = false)
        }

        statusTitle =
            if (detectedDoorCount > 0) "已识别到真实门（共 $detectedDoorCount 扇），请重新选定"
            else "请环顾寻找房间里的门，或对齐眼前墙面放置门框"
        statusSubtitle = "凝视门框捏合（或点击面板「选定这扇门」）即可锁定"
    }

    /** Per-frame animation director running at 90fps on the Stage main thread. */
    fun tick(dtSeconds: Float) {
        if (closed) return
        val dt = dtSeconds.coerceIn(0.001f, 1f / 12f)
        elapsedTotalSeconds += dt
        phaseElapsedSeconds += dt

        val userHeadInDoor = getUserHeadInDoorSpace()

        when (phase) {
            ExperiencePhase.SCANNING_DOORS -> {
                doorRig.updateScanningPulse(elapsedTotalSeconds)
            }

            ExperiencePhase.KNOCKING_ANTICIPATION -> {
                // Quiet suspense for 0.95s, then 3 resonant wooden knocks at the physical door!
                if (!knockTriggered && phaseElapsedSeconds >= 0.95f) {
                    knockTriggered = true
                    soundDirector.playDoorKnock()
                    statusTitle = "咚、咚、咚！门外有人在敲你家的门！"
                    statusSubtitle = "门把手正在发光震动——快走近凝视并捏合门把手开门迎客吧！"
                }
                val knockTime = phaseElapsedSeconds - 0.95f
                val knockPulse =
                    if (knockTime in 0.12f..1.42f) {
                        val sub = ((knockTime - 0.12f) % 0.44f)
                        if (sub < 0.18f) (1f - sub / 0.18f) else 0f
                    } else {
                        0f
                    }
                doorRig.applyKnockVibration(knockPulse, elapsedTotalSeconds)

                if (phaseElapsedSeconds >= 2.55f) {
                    doorRig.applyKnockVibration(0f, elapsedTotalSeconds)
                    phase = ExperiencePhase.WAITING_FOR_OPEN
                    phaseElapsedSeconds = 0f
                }
            }

            ExperiencePhase.WAITING_FOR_OPEN -> {
                doorRig.setHandleInviteGlow(enabled = true, timeSeconds = elapsedTotalSeconds)
            }

            ExperiencePhase.DOOR_OPENING_AND_SANTA_WALKING -> {
                // 0.0s..0.38s: Brass handle presses down
                latchPressProgress =
                    if (phaseElapsedSeconds < 0.40f) (phaseElapsedSeconds / 0.40f)
                    else (1f - ((phaseElapsedSeconds - 0.40f) / 0.50f).coerceIn(0f, 1f))

                // 0.24s..2.05s: Door swings smoothly open revealing snowy portal & floor light spill!
                doorOpenProgress = ((phaseElapsedSeconds - 0.24f) / 1.80f).coerceIn(0f, 1f)
                doorRig.updateDoorOpenAndEnvironment(
                    openProgress = doorOpenProgress,
                    latchPressProgress = latchPressProgress,
                    dtSeconds = dt,
                    timeSeconds = elapsedTotalSeconds,
                )

                // 1.05s..4.35s: Santa walks from snowy porch (-1.55m) ACROSS doorway into real room!
                santaWalkProgress = ((phaseElapsedSeconds - 1.05f) / 3.30f).coerceIn(0f, 1f)
                santaOfferProgress = ((phaseElapsedSeconds - 3.90f) / 0.95f).coerceIn(0f, 1f)

                santaRig.updatePerformance(
                    visible = phaseElapsedSeconds >= 0.25f,
                    walkProgress = santaWalkProgress,
                    offerProgress = santaOfferProgress,
                    unwrapProgress = 0f,
                    giftReadyGlow = false,
                    userHeadInDoorSpace = userHeadInDoor,
                    dtSeconds = dt,
                    timeSeconds = elapsedTotalSeconds,
                )

                if (phaseElapsedSeconds >= 4.75f) {
                    phase = ExperiencePhase.SANTA_GREETING_OFFERING_GIFT
                    phaseElapsedSeconds = 0f
                    val isGirl = selectedCharacter == SantaCharacterType.SANTA_GIRL
                    soundDirector.playSantaGreeting(isGirl)
                    statusTitle = if (isGirl) "“圣诞快乐！平安夜惊喜来啦！”" else "“Ho Ho Ho！圣诞快乐！”"
                    val roleName = if (isGirl) "圣诞少女" else "圣诞老人"
                    statusSubtitle = "${roleName}正看着你的眼睛递出礼物——快伸手捏合（或点击）礼盒收下吧！"
                }
            }

            ExperiencePhase.SANTA_GREETING_OFFERING_GIFT -> {
                doorRig.updateDoorOpenAndEnvironment(
                    openProgress = 1f,
                    latchPressProgress = 0f,
                    dtSeconds = dt,
                    timeSeconds = elapsedTotalSeconds,
                )
                santaRig.updatePerformance(
                    visible = true,
                    walkProgress = 1f,
                    offerProgress = 1f,
                    unwrapProgress = 0f,
                    giftReadyGlow = true,
                    userHeadInDoorSpace = userHeadInDoor,
                    dtSeconds = dt,
                    timeSeconds = elapsedTotalSeconds,
                )
            }

            ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION -> {
                giftUnwrapProgress = (phaseElapsedSeconds / 1.15f).coerceIn(0f, 1f)
                val celebFocus = (phaseElapsedSeconds / 1.35f).coerceIn(0f, 1f)
                doorRig.updateDoorOpenAndEnvironment(
                    openProgress = 1f,
                    latchPressProgress = 0f,
                    dtSeconds = dt,
                    timeSeconds = elapsedTotalSeconds,
                    celebrationFocus = celebFocus,
                )
                val switchAge =
                    if (lastSnowSwitchSeconds < 0f) 99f
                    else (elapsedTotalSeconds - lastSnowSwitchSeconds).coerceAtLeast(0f)
                santaRig.updatePerformance(
                    visible = true,
                    walkProgress = 1f,
                    offerProgress = 1f,
                    unwrapProgress = giftUnwrapProgress,
                    giftReadyGlow = false,
                    userHeadInDoorSpace = userHeadInDoor,
                    dtSeconds = dt,
                    timeSeconds = elapsedTotalSeconds,
                    snowMode = snowMode,
                    modeSwitchAgeSeconds = switchAge,
                )
            }
        }
        // Drive 360-degree Christmas Eve atmosphere dimming, falling snow, fairy orbs & warm lighting
        val celebrateIntensity =
            if (phase == ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION) {
                (phaseElapsedSeconds / 1.35f).coerceIn(0f, 1f)
            } else {
                0f
            }
        val doorTransform = doorRig.root.components.get<TransformComponent>()
        val doorPos = doorTransform?.position ?: Vector3.ZERO
        val doorYawDeg = doorTransform?.eulerAngles?.yaw ?: 0f
        val doorYawRad = Math.toRadians(doorYawDeg.toDouble())
        val cosD = cos(doorYawRad).toFloat()
        val sinD = sin(doorYawRad).toFloat()
        val gDoor = santaRig.globePositionInDoorSpace
        val globeScenePos =
            Vector3(
                doorPos.x + gDoor.x * cosD + gDoor.z * sinD,
                doorPos.y + gDoor.y,
                doorPos.z - gDoor.x * sinD + gDoor.z * cosD,
            )

        atmosphereRig.update(
            mode = if (phase == ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION) snowMode else SnowMode.FALL,
            globeScenePos = globeScenePos,
            doorPosition = doorPos,
            doorYawDeg = doorYawDeg,
            targetIntensity = celebrateIntensity,
            centerXZ = getUserHeadInSceneSpace(),
            floorY = detectedFloorY,
            dtSeconds = dt,
            timeSeconds = elapsedTotalSeconds,
        )
        keyLightComponent.intensity = 1950f - 1090f * celebrateIntensity
        keyLightComponent.color = Color4(
            1.0f,
            0.95f - 0.09f * celebrateIntensity,
            0.88f - 0.18f * celebrateIntensity,
            1f,
        )

        // Floating warm-golden "Merry Christmas" sky lettering appears gently above the doorway
        skyGreetingAttachmentEntity?.let { skyEntity ->
            val showSky = phase == ExperiencePhase.GIFT_UNWRAPPED_CELEBRATION && celebrateIntensity > 0.04f && snowMode == SnowMode.FALL
            skyEntity.enabled = showSky
            if (showSky) {
                val ease = 1f - (1f - celebrateIntensity) * (1f - celebrateIntensity)
                val floatY = 2.30f + 0.08f * ease + 0.022f * sin(elapsedTotalSeconds * 1.4f)
                val scale = 0.42f + 0.48f * ease
                skyEntity.components.get<TransformComponent>()?.apply {
                    setPosition(Vector3(0f, floatY, 0.16f))
                    setEulerAngles(EulerAngles(-8f, 0f, 1.1f * sin(elapsedTotalSeconds * 0.95f)))
                    setScaleVector(Vector3(scale))
                }
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { planeSubscription?.cancel() }
        planeSubscription = null
        runCatching { PlaneTrackingManager.stop() }
        soundDirector.close()
        atmosphereRig.close()
        santaRig.close()
        doorRig.close()
        runCatching { sceneRoot.destroy(true) }
    }

    companion object {
        private const val TAG = "SantaDoorController"
    }
}
