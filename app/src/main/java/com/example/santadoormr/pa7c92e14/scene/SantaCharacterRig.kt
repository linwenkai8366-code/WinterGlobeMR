package com.example.santadoormr.pa7c92e14.scene

import android.content.Context
import android.util.Log
import com.pico.spatial.core.annotation.ExperimentalSpatialApi
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.PortalCrossableComponent
import com.pico.spatial.core.ecs.SkeletonPoseComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.ecs.animation.SpatialAnimation
import com.pico.spatial.core.ecs.event.AnimationEvents
import com.pico.spatial.core.ecs.resource.AnimationResource
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Transform
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class SantaCharacterType {
    CLASSIC_SANTA,
    SANTA_GIRL,
}

/**
 * Life-size Articulated PBR Santa Claus & Santa Girl + Interactive Christmas Gift Box Rig.
 *
 * - Parented inside [PortalDoorRig.portalWorld] and tagged with [PortalCrossableComponent] so the
 *   character starts outside the physical door (`z = -1.55m`) and physically steps across the portal
 *   plane (`z = 0m`) onto the user's real room floor (`y = 0m`).
 * - Supports instant switching between [SantaCharacterType.CLASSIC_SANTA] (`assets/Models/santa.glb`)
 *   and [SantaCharacterType.SANTA_GIRL] (`assets/Models/santa_girl.glb`, converted from VRM).
 */
@OptIn(ExperimentalSpatialApi::class)
class SantaCharacterRig(context: Context) : AutoCloseable {

    private val appContext = context.applicationContext
    private val ownedResources = mutableListOf<Resource>()

    val root = Entity().apply {
        setName("SantaClausRoot")
        components.set(TransformComponent())
        components.set(PortalCrossableComponent())
    }

    /** Spatial audio emitter parented to Santa's head so his voice comes from his mouth in 3D! */
    val headSoundEmitter = Entity().apply {
        setName("SantaVoiceEmitter")
        components.set(TransformComponent().apply { setPosition(Vector3(0f, -0.04f, 0.14f)) })
    }

    /** Interactive gift box target that the user can pinch/tap to receive & unwrap! */
    val giftInteractTarget = Entity().apply {
        setName("ChristmasGiftBox")
        components.set(TransformComponent())
        components.set(PortalCrossableComponent())
    }

    /** Spatial audio emitter at the gift box for magical unwrap chimes. */
    val giftSoundEmitter = Entity().apply {
        setName("GiftAudioEmitter")
        components.set(TransformComponent())
    }

    private val floorContactShadow = Entity().apply {
        setName("SantaFloorContactShadow")
        components.set(TransformComponent())
        components.set(PortalCrossableComponent())
    }

    private val pelviPivot = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.78f, 0f)) })
        components.set(PortalCrossableComponent())
    }
    private val leftLegPivot = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(-0.135f, 0f, 0f)) })
        components.set(PortalCrossableComponent())
    }
    private val rightLegPivot = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(0.135f, 0f, 0f)) })
        components.set(PortalCrossableComponent())
    }
    private val torsoPivot = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.04f, 0f)) })
        components.set(PortalCrossableComponent())
    }
    private val headPivot = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.56f, 0.02f)) })
        components.set(PortalCrossableComponent())
    }
    private val hatTipPivot = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(0.04f, 0.24f, -0.03f)) })
        components.set(PortalCrossableComponent())
    }
    private val leftArmPivot = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(-0.285f, 0.43f, 0.02f)) })
        components.set(PortalCrossableComponent())
    }
    private val rightArmPivot = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(0.285f, 0.43f, 0.02f)) })
        components.set(PortalCrossableComponent())
    }

    private val giftHolderPivot = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.14f, 0.34f)) })
        components.set(PortalCrossableComponent())
    }
    private val giftLidPivot = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.084f, -0.105f)) })
        components.set(PortalCrossableComponent())
    }
    private val blessingStarGroup = Entity().apply {
        components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.02f, 0f)) })
        components.set(PortalCrossableComponent())
        enabled = false
    }
    private val giftInteriorLightEntity = Entity().apply {
        setName("GiftInteriorWarmLight")
        components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.05f, 0f)) })
        components.set(PortalCrossableComponent())
    }
    private var giftInteriorLight: PointLightComponent? = null
    private var giftInteriorGlowMat: UnlitMaterial? = null
    private val globeSnowflakes = mutableListOf<Entity>()
    private val stardustOrbs = mutableListOf<Entity>()
    private val inviteSparkleMotes = mutableListOf<Entity>()
    private val inviteSparkleMaterials = mutableListOf<UnlitMaterial>()
    private var leftBootShadowGroup: Entity? = null
    private var rightBootShadowGroup: Entity? = null

    // Custom rigged 3D models (`santa.glb` & `santa_girl.glb`) skeletal animation & pose override state
    private var activeCharacter: SantaCharacterType = SantaCharacterType.SANTA_GIRL
    private var pivotsAttached = false
    private var usingCustomSanta = false
    private var customModelEntity: Entity? = null
    private var customModelScale = 1.0f
    private var customSkeletonInitialized = false
    private var customSkeletonRoot: Entity? = null
    private var customSkinnedMesh: Entity? = null
    private var customPoseComponent: SkeletonPoseComponent? = null
    private var customWalkRepeatedAnim: AnimationResource? = null
    private var customWalkPlayback: AnimationPlaybackController? = null
    private var customPostUpdateSub: Cancellable? = null
    private val bindJointTransforms = linkedMapOf<String, Transform>()
    private val resolvedJointNames = linkedMapOf<String, String>()

    // Santa Girl (`santa_girl.glb`, VRM-origin humanoid with Face + Body + Hair skinned meshes)
    private var hasGirlModel = false
    private var girlModelEntity: Entity? = null
    private var girlSkeletonInitialized = false
    private val girlSkinnedMeshes = mutableListOf<Entity>()
    private val girlPoseComponents = mutableListOf<SkeletonPoseComponent>()
    private val girlResolvedJoints = mutableListOf<Map<String, String>>()
    private val girlBindHipsPositions = mutableListOf<Vector3>()

    // Per-frame pose parameters consumed in AnimationEvents.PostSystemUpdate
    private var latestClampedWalk = 0f
    private var latestEasedOffer = 0f
    private var latestTorsoBowDeg = 0f
    private var latestJollyNodDeg = 0f
    private var latestHeadRollDeg = 0f
    private var latestStridePhase = 0f
    private var latestStrideWeight = 0f
    private var latestGirlWalkPhase = 0f
    private var latestGirlWalkWeight = 0f
    private var latestBreathingY = 0f

    private var currentPos = Vector3(0f, 0f, START_OUTSIDE_Z)
    private var currentBodyYawDeg = 0f
    private var currentHeadYawDeg = 0f
    private var currentHeadPitchDeg = 0f
    var globePositionInDoorSpace: Vector3 = Vector3(0f, 1.16f, 1.18f)
        private set
    private var lightColorR = 1.0f
    private var lightColorG = 0.84f
    private var lightColorB = 0.46f

    init {
        // Lazy-load the inactive character model on first switch so startup stays fast & light!
        hasGirlModel = tryLoadSantaGirlAsset(appContext)
        if (!hasGirlModel) {
            activeCharacter = SantaCharacterType.CLASSIC_SANTA
            usingCustomSanta = tryLoadCustomSantaAsset(appContext)
        }
        buildFloorContactShadow()
        if (!usingCustomSanta && !hasGirlModel) {
            buildProceduralSantaBody()
        }
        buildInteractiveGiftBox()
        applyActiveCharacterVisibility()
        resetToPorchStart()
    }

    fun setCharacterType(type: SantaCharacterType) {
        if (type == SantaCharacterType.CLASSIC_SANTA && !usingCustomSanta) {
            usingCustomSanta = tryLoadCustomSantaAsset(appContext)
        } else if (type == SantaCharacterType.SANTA_GIRL && !hasGirlModel) {
            hasGirlModel = tryLoadSantaGirlAsset(appContext)
        }
        val resolved =
            if (type == SantaCharacterType.SANTA_GIRL && !hasGirlModel) {
                SantaCharacterType.CLASSIC_SANTA
            } else {
                type
            }
        if (activeCharacter == resolved) return
        activeCharacter = resolved
        applyActiveCharacterVisibility()
        if (activeCharacter == SantaCharacterType.SANTA_GIRL) {
            updateCustomWalkPlayback(isWalking = false, walkSpeedMultiplier = 1f)
            ensureGirlSkeletonReady()
            applyGirlSkeletonPose()
        } else {
            ensureCustomSkeletonReady()
            applyCustomSkeletonPostUpdate()
        }
    }

    private fun applyActiveCharacterVisibility() {
        val showGirl = activeCharacter == SantaCharacterType.SANTA_GIRL && hasGirlModel
        customModelEntity?.enabled = !showGirl
        girlModelEntity?.enabled = showGirl
        if (showGirl) {
            headPivot.components.get<TransformComponent>()?.setPosition(Vector3(0f, 1.44f, 0.05f))
        } else if (usingCustomSanta) {
            headPivot.components.get<TransformComponent>()?.setPosition(
                Vector3(0f, 1.54f * BODY_PROPORTION_SCALE, 0.08f * BODY_PROPORTION_SCALE)
            )
        }
    }

    private fun tryLoadSantaGirlAsset(context: Context): Boolean {
        val modelFiles = runCatching { context.assets.list("Models")?.toSet() ?: emptySet() }
            .getOrDefault(emptySet())
        if (!modelFiles.contains("santa_girl.glb")) return false

        return runCatching {
            val loaded = Entity.load("asset://Models/santa_girl.glb")
            tagHierarchyCrossable(loaded)
            // VRM 0.x authored facing -Z with Y in [0.022m, 1.590m] (height 1.568m).
            // Rotate 180 deg around Y to face +Z toward the user and scale cleanly to 1.66m.
            val girlScale = TARGET_GIRL_HEIGHT / 1.568f
            val groundOffsetY = -0.022f * girlScale
            loaded.components.get<TransformComponent>()?.apply {
                setScaleVector(Vector3(girlScale))
                setPosition(Vector3(0f, groundOffsetY, 0f))
                setEulerAngles(EulerAngles(0f, 180f, 0f))
            }
            girlModelEntity = loaded
            root.addChild(loaded)
            if (!pivotsAttached) {
                pivotsAttached = true
                root.addChild(headPivot)
                headPivot.addChild(headSoundEmitter)
                root.addChild(giftHolderPivot)
            }
            Log.i(TAG, "Loaded Santa Girl asset: Models/santa_girl.glb (scale=$girlScale yOffset=$groundOffsetY)")
            true
        }.onFailure {
            Log.w(TAG, "Santa Girl asset load failed: ${it.message}")
        }.getOrDefault(false)
    }

    private fun ensureGirlSkeletonReady() {
        if (!hasGirlModel || girlSkeletonInitialized) return
        val loaded = girlModelEntity ?: return
        if (root.scene == null) return
        girlSkeletonInitialized = true

        runCatching {
            girlSkinnedMeshes.clear()
            girlPoseComponents.clear()
            girlResolvedJoints.clear()
            girlBindHipsPositions.clear()

            val skinnedEntities = loaded.findSkinnedMeshEntity()
            skinnedEntities.forEach { skinned ->
                val pose = SkeletonPoseComponent()
                skinned.components.set(pose)
                val runtimeNames = pose.getJointNames()
                if (pose.getJointCount() > 0 && runtimeNames.isNotEmpty()) {
                    val map = linkedMapOf<String, String>()
                    GIRL_CANONICAL_JOINTS.forEach { canonical ->
                        val match =
                            runtimeNames.firstOrNull { it == canonical }
                                ?: runtimeNames.firstOrNull {
                                    it.endsWith("/$canonical", ignoreCase = true) ||
                                        it.equals(canonical, ignoreCase = true)
                                }
                        if (match != null) map[canonical] = match
                    }
                    val hipsPos =
                        map["J_Bip_C_Hips"]?.let { pose.getJointTransform(it)?.position }
                            ?: Vector3(0.0004f, 0.8829f, -0.0112f)
                    girlSkinnedMeshes.add(skinned)
                    girlPoseComponents.add(pose)
                    girlResolvedJoints.add(map)
                    girlBindHipsPositions.add(hipsPos)
                }
            }
            Log.i(
                TAG,
                "Attached Santa Girl SkeletonPoseComponents: meshes=${girlPoseComponents.size} joints=${girlResolvedJoints.firstOrNull()?.size ?: 0}"
            )
        }.onFailure { err ->
            Log.w(TAG, "Failed initializing Santa Girl skeletal rig: ${err.message}")
        }
    }

    // Round the reversal near heel strike while keeping mid-stance speed near root speed.
    private var girlStep = 0.43f
    private fun girlFootTravel(phase: Float) =
        girlStep * kotlin.math.asin(0.984f * sin(phase)) / 3.03f

    private fun girlHipHeight(phase: Float, weight: Float, breath: Float): Float {
        val reach = girlFootTravel(phase) / (TARGET_GIRL_HEIGHT / 1.568f)
        return (-0.006f - reach * reach / 1.38f) * weight + breath * 0.55f * (1f - weight)
    }

    // Sagittal two-link IK using the VRM thigh and shin lengths and bind inclinations.
    private fun girlLeg(travel: Float, swing: Float, bounce: Float, advance: Float): Vector3 {
        val a = 0.33423f
        val b = 0.38211f
        val lift = swing.coerceAtLeast(0f)
        val down = 0.71578f + bounce - 0.048f * lift * lift * (1f - 0.30f * advance)
        val forward = travel / (TARGET_GIRL_HEIGHT / 1.568f)
        val bend = kotlin.math.acos(((down * down + forward * forward - a*a - b*b) / (2f*a*b)).coerceIn(-1f, 1f))
        val hip = (atan2(forward, down) + atan2(b * sin(bend), a + b * cos(bend))) * 57.29578f + 0.98f
        val knee = 1.99f - bend * 57.29578f
        return Vector3(hip, knee, -hip - knee - 5f * lift)
    }

    /**
     * Drives all skinned meshes (Face, Body, Hair/Santa Hat) of [santa_girl.glb] in lock-step:
     * - Distance-driven walk cycle during portal crossing (proper backward
     *   knee flexion, heel-strike, pelvic sway, lateral weight shift, and spine counter-twist)
     * - Soft contrapposto standing settle on real room floor
     * - Inward-cupping two-handed gift box cradle with softly curled fingers
     * - Live HMD eye-contact (LookAt) on Neck + Head
     */
    private fun applyGirlSkeletonPose() {
        if (girlPoseComponents.isEmpty()) return

        val walkWeight = latestGirlWalkWeight
        val standWeight = (1f - walkWeight).coerceIn(0f, 1f)
        val phase = latestGirlWalkPhase
        val sinPhase = sin(phase)
        val cosPhase = cos(phase)

        // Positive cosine means the left leg is advancing. Only that foot clears the floor.
        val travel = girlFootTravel(phase)
        val hipBounceY = girlHipHeight(phase, walkWeight, latestBreathingY)
        val hipShiftX = 0.016f * cosPhase * walkWeight + 0.014f * standWeight
        val hipSwayRoll = -1.5f * cosPhase * walkWeight + 2f * standWeight
        val hipYaw = 2f * sinPhase * walkWeight - 4.5f * standWeight
        val left = girlLeg(travel, cosPhase, hipBounceY, sinPhase)
        val right = girlLeg(-travel, -cosPhase, hipBounceY, -sinPhase)
        val leftHipPitch = left.x * walkWeight - 3f * standWeight
        val rightHipPitch = right.x * walkWeight + 6.5f * standWeight
        val leftKneeBend = left.y * walkWeight - 4f * standWeight
        val rightKneeBend = right.y * walkWeight - 9.5f * standWeight
        val leftAnklePitch = left.z * walkWeight + 3f * standWeight
        val rightAnklePitch = right.z * walkWeight + 2.5f * standWeight

        // Upper body counter-rotation + polite forward bow when offering the gift (-X leans toward -Z forward)
        val politeLeanX = -(latestTorsoBowDeg * 0.38f + 2.4f * latestEasedOffer + 3.0f * walkWeight)
        val spineCounterYaw = (-2f * sinPhase) * walkWeight + (2.8f * standWeight)

        // Head LookAt (VRM -Z forward: +Y turns toward viewer's right, -X looks down, +X looks up)
        val headPitchVrm = -(currentHeadPitchDeg + latestJollyNodDeg)
        val headYawVrm = currentHeadYawDeg
        val headRollVrm = -latestHeadRollDeg

        // Soft shoulder forward/downward relaxation + inward-cupping arms & naturally adducted thumbs
        val offerDropPitch = -2.4f * latestEasedOffer
        val carryRock = EulerAngles(0.6f * sinPhase * walkWeight + offerDropPitch, 0f, 0f).toQuat()
        val leftShoulderRot = EulerAngles(0f, 10f - 1.5f * latestEasedOffer, 5f).toQuat()
        val rightShoulderRot = EulerAngles(0f, -10f + 1.5f * latestEasedOffer, -5f).toQuat()
        val leftUA = Quat.slerp(GIRL_CARRY_L_UA, GIRL_OFFER_L_UA, latestEasedOffer) * carryRock
        val leftLA = Quat.slerp(GIRL_CARRY_L_LA, GIRL_OFFER_L_LA, latestEasedOffer)
        val leftHand = Quat.slerp(GIRL_CARRY_L_HAND, GIRL_OFFER_L_HAND, latestEasedOffer)
        val rightUA = Quat.slerp(GIRL_CARRY_R_UA, GIRL_OFFER_R_UA, latestEasedOffer) * carryRock
        val rightLA = Quat.slerp(GIRL_CARRY_R_LA, GIRL_OFFER_R_LA, latestEasedOffer)
        val rightHand = Quat.slerp(GIRL_CARRY_R_HAND, GIRL_OFFER_R_HAND, latestEasedOffer)

        // Gentle natural finger & thumb curl hugging the left & right lower sides of the gift box
        val leftFinger1 = EulerAngles(0f, 0f, 11f).toQuat()
        val leftFinger2 = EulerAngles(0f, 0f, 14f).toQuat()
        val rightFinger1 = EulerAngles(0f, 0f, -11f).toQuat()
        val rightFinger2 = EulerAngles(0f, 0f, -14f).toQuat()
        val leftThumb1 = EulerAngles(-12f, 24f, 18f).toQuat()
        val leftThumb2 = EulerAngles(-6f, 14f, 14f).toQuat()
        val rightThumb1 = EulerAngles(-12f, -24f, -18f).toQuat()
        val rightThumb2 = EulerAngles(-6f, -14f, -14f).toQuat()

        for (i in girlPoseComponents.indices) {
            val pose = girlPoseComponents[i]
            val joints = girlResolvedJoints[i]
            val bindHips = girlBindHipsPositions[i]

            joints["J_Bip_C_Hips"]?.let { j ->
                pose.setJointPosition(
                    j,
                    Vector3(bindHips.x + hipShiftX, bindHips.y + hipBounceY, bindHips.z),
                )
                pose.setJointRotation(j, EulerAngles(0f, hipYaw, hipSwayRoll).toQuat())
            }
            joints["J_Bip_C_Spine"]?.let { j ->
                pose.setJointRotation(j, EulerAngles(politeLeanX * 0.45f, spineCounterYaw * 0.5f, -hipSwayRoll * 0.45f).toQuat())
            }
            joints["J_Bip_C_Chest"]?.let { j ->
                pose.setJointRotation(j, EulerAngles(politeLeanX * 0.35f, spineCounterYaw * 0.3f, -hipSwayRoll * 0.30f).toQuat())
            }
            joints["J_Bip_C_UpperChest"]?.let { j ->
                pose.setJointRotation(j, EulerAngles(politeLeanX * 0.20f, spineCounterYaw * 0.2f, 0f).toQuat())
            }

            joints["J_Bip_L_UpperLeg"]?.let { j ->
                pose.setJointRotation(j, EulerAngles(leftHipPitch, 0f, -1.8f * standWeight).toQuat())
            }
            joints["J_Bip_L_LowerLeg"]?.let { j ->
                pose.setJointRotation(j, EulerAngles(leftKneeBend, 0f, 0f).toQuat())
            }
            joints["J_Bip_L_Foot"]?.let { j ->
                pose.setJointRotation(j, EulerAngles(leftAnklePitch, 0f, 0f).toQuat())
            }
            joints["J_Bip_R_UpperLeg"]?.let { j ->
                pose.setJointRotation(j, EulerAngles(rightHipPitch, 0f, 2.2f * standWeight).toQuat())
            }
            joints["J_Bip_R_LowerLeg"]?.let { j ->
                pose.setJointRotation(j, EulerAngles(rightKneeBend, 0f, 0f).toQuat())
            }
            joints["J_Bip_R_Foot"]?.let { j ->
                pose.setJointRotation(j, EulerAngles(rightAnklePitch, 0f, 0f).toQuat())
            }

            joints["J_Bip_L_Shoulder"]?.let { j -> pose.setJointRotation(j, leftShoulderRot) }
            joints["J_Bip_L_UpperArm"]?.let { j -> pose.setJointRotation(j, leftUA) }
            joints["J_Bip_L_LowerArm"]?.let { j -> pose.setJointRotation(j, leftLA) }
            joints["J_Bip_L_Hand"]?.let { j -> pose.setJointRotation(j, leftHand) }
            joints["J_Bip_R_Shoulder"]?.let { j -> pose.setJointRotation(j, rightShoulderRot) }
            joints["J_Bip_R_UpperArm"]?.let { j -> pose.setJointRotation(j, rightUA) }
            joints["J_Bip_R_LowerArm"]?.let { j -> pose.setJointRotation(j, rightLA) }
            joints["J_Bip_R_Hand"]?.let { j -> pose.setJointRotation(j, rightHand) }

            // Softly curl fingers inward around the gift box sides
            GIRL_LEFT_FINGER_1.forEach { name -> joints[name]?.let { pose.setJointRotation(it, leftFinger1) } }
            GIRL_LEFT_FINGER_2.forEach { name -> joints[name]?.let { pose.setJointRotation(it, leftFinger2) } }
            GIRL_RIGHT_FINGER_1.forEach { name -> joints[name]?.let { pose.setJointRotation(it, rightFinger1) } }
            GIRL_RIGHT_FINGER_2.forEach { name -> joints[name]?.let { pose.setJointRotation(it, rightFinger2) } }
            joints["J_Bip_L_Thumb1"]?.let { pose.setJointRotation(it, leftThumb1) }
            joints["J_Bip_L_Thumb2"]?.let { pose.setJointRotation(it, leftThumb2) }
            joints["J_Bip_R_Thumb1"]?.let { pose.setJointRotation(it, rightThumb1) }
            joints["J_Bip_R_Thumb2"]?.let { pose.setJointRotation(it, rightThumb2) }

            joints["J_Bip_C_Neck"]?.let { j ->
                pose.setJointRotation(
                    j,
                    EulerAngles(headPitchVrm * 0.40f, headYawVrm * 0.40f, headRollVrm * 0.35f).toQuat()
                )
            }
            joints["J_Bip_C_Head"]?.let { j ->
                pose.setJointRotation(
                    j,
                    EulerAngles(headPitchVrm * 0.60f, headYawVrm * 0.60f, headRollVrm * 0.65f + 4f * latestEasedOffer).toQuat()
                )
            }
        }
    }

    private fun <T : Resource> own(res: T): T {
        ownedResources.add(res)
        return res
    }

    private fun crossablePart(
        mesh: MeshResource,
        material: Material,
        pos: Vector3 = Vector3.ZERO,
        euler: EulerAngles = EulerAngles(0f, 0f, 0f),
        scale: Vector3 = Vector3(1f, 1f, 1f),
    ): Entity {
        return Entity().apply {
            components.set(
                TransformComponent().apply {
                    setPosition(pos)
                    setEulerAngles(euler)
                    setScaleVector(scale)
                }
            )
            components.set(ModelComponent(mesh, material))
            components.set(PortalCrossableComponent())
        }
    }

    /**
     * Checks `assets/Models/santa.usdz` or `assets/Models/santa.glb` so studio 3D models (such as
     * CC0 Classic Santa Claus `santa.glb` with embedded `walk` skeletal animation) are driven
     * natively with skeletal walk + two-handed gift holding & live HMD eye-contact.
     */
    private fun tryLoadCustomSantaAsset(context: Context): Boolean {
        val modelFiles = runCatching { context.assets.list("Models")?.toSet() ?: emptySet() }
            .getOrDefault(emptySet())
        val candidate =
            listOf("santa.usdz", "santa.glb", "santa.gltf").firstOrNull { modelFiles.contains(it) }
                ?: return false

        return runCatching {
            val loaded = Entity.load("asset://Models/$candidate")
            tagHierarchyCrossable(loaded)
            normalizeCustomModelBounds(loaded)
            customModelEntity = loaded
            root.addChild(loaded)
            if (!pivotsAttached) {
                pivotsAttached = true
                root.addChild(headPivot)
                headPivot.addChild(headSoundEmitter)
                root.addChild(giftHolderPivot)
            }
            headPivot.components.get<TransformComponent>()?.setPosition(
                Vector3(0f, 1.54f * BODY_PROPORTION_SCALE, 0.08f * BODY_PROPORTION_SCALE)
            )
            giftHolderPivot.components.get<TransformComponent>()?.setPosition(
                Vector3(0f, 0.982f * BODY_PROPORTION_SCALE, 0.425f * BODY_PROPORTION_SCALE)
            )
            Log.i(TAG, "Loaded custom 3D Santa asset: Models/$candidate (initialScale=$customModelScale)")
            true
        }.onFailure {
            Log.w(TAG, "Custom Santa asset load failed, falling back to procedural PBR rig: ${it.message}")
        }.getOrDefault(false)
    }

    private fun normalizeCustomModelBounds(loaded: Entity) {
        val bounds = runCatching { loaded.getVisualBounds(relativeTo = loaded) }.getOrNull()
        val rawH = bounds?.size?.y
        if (bounds != null && rawH != null && rawH.isFinite() && rawH > 0.05f) {
            // Guard against cm-reported bounds vs meter-reported bounds
            customModelScale = (TARGET_SANTA_HEIGHT / rawH).coerceIn(0.005f, 5.0f)
            val groundOffsetY = -bounds.min.y * customModelScale
            loaded.components.get<TransformComponent>()?.apply {
                setScaleVector(Vector3(customModelScale))
                setPosition(Vector3(0f, groundOffsetY, 0f))
            }
            Log.i(
                TAG,
                "Santa visualBounds min=${bounds.min} max=${bounds.max} size=${bounds.size} -> scale=$customModelScale yOffset=$groundOffsetY"
            )
        } else {
            // Verified santa.glb authored height is 1.80m with soles at y = 0.0m
            customModelScale = TARGET_SANTA_HEIGHT / 1.80f
            loaded.components.get<TransformComponent>()?.apply {
                setScaleVector(Vector3(customModelScale))
                setPosition(Vector3.ZERO)
            }
        }
    }

    /**
     * Lazily attaches [SkeletonPoseComponent], snapshots bind joint poses, prepares the embedded
     * `walk` [AnimationResource], and subscribes to [AnimationEvents.PostSystemUpdate] once [root]
     * belongs to a live [Stage] scene.
     */
    private fun ensureCustomSkeletonReady() {
        if (!usingCustomSanta || customSkeletonInitialized) return
        val loaded = customModelEntity ?: return
        val scene = root.scene ?: return
        customSkeletonInitialized = true

        runCatching {
            normalizeCustomModelBounds(loaded)

            val skelRoot =
                loaded.findSkeletonRootEntity().firstOrNull()
                    ?: loaded.findSkinnedMeshEntity().firstOrNull()
            val skinned = loaded.findSkinnedMeshEntity().firstOrNull()
            customSkeletonRoot = skelRoot
            customSkinnedMesh = skinned

            if (skinned != null) {
                val pose = SkeletonPoseComponent()
                skinned.components.set(pose)
                val jointCount = pose.getJointCount()
                val runtimeNames = pose.getJointNames()
                if (jointCount > 0 && runtimeNames.isNotEmpty()) {
                    customPoseComponent = pose
                    bindJointTransforms.clear()
                    resolvedJointNames.clear()
                    runtimeNames.forEach { jName ->
                        pose.getJointTransform(jName)?.let { bindJointTransforms[jName] = it }
                    }
                    CANONICAL_JOINTS.forEach { canonical ->
                        val match =
                            runtimeNames.firstOrNull { it == canonical }
                                ?: runtimeNames.firstOrNull {
                                    it.endsWith(":$canonical", ignoreCase = true) ||
                                        it.endsWith("/$canonical", ignoreCase = true) ||
                                        it.equals(canonical, ignoreCase = true)
                                }
                        if (match != null) {
                            resolvedJointNames[canonical] = match
                            // Override snapshot with authored glTF rest bind pose so auto-playing
                            // clip[0] (`run`) can never pollute the grounded standing posture!
                            val restRot = AUTHORED_REST_ROTATIONS[canonical]
                            if (restRot != null) {
                                val restPos =
                                    if (canonical == "Hips") AUTHORED_REST_HIPS_POS
                                    else bindJointTransforms[match]?.position ?: Vector3.ZERO
                                val restScale = bindJointTransforms[match]?.scale ?: Vector3.ONE
                                bindJointTransforms[match] = Transform(restPos, restRot, restScale)
                            }
                        }
                    }
                    Log.i(
                        TAG,
                        "Attached SkeletonPoseComponent: joints=$jointCount matched=${resolvedJointNames.keys}"
                    )
                } else {
                    Log.w(TAG, "SkeletonPoseComponent attached but jointCount=$jointCount")
                }
            }

            if (skelRoot != null) {
                val resources = skelRoot.getAnimationResources()
                try {
                    val animNames = resources.map { runCatching { it.getName() }.getOrDefault("?") }
                    val walkClip =
                        resources.firstOrNull {
                            runCatching { it.getName() }.getOrDefault("")
                                .contains("walk", ignoreCase = true)
                        }
                            ?: resources.getOrNull(1)
                            ?: resources.firstOrNull()
                    if (walkClip != null) {
                        val repeated = walkClip.repeat(SpatialAnimation.INFINITE)
                        customWalkRepeatedAnim = repeated
                        // Immediately replace glTF default clip[0] (`run`) with `walk`
                        customWalkPlayback = runCatching {
                            skelRoot.playAnimation(repeated).also { it.pause() }
                        }.getOrNull()
                        Log.i(
                            TAG,
                            "Prepared custom Santa walk animation from clips=$animNames"
                        )
                    }
                } finally {
                    resources.forEach { res -> runCatching { res.close() } }
                }
            }

            if (customPoseComponent != null) {
                customPostUpdateSub =
                    scene.subscribe(AnimationEvents.PostSystemUpdate::class.java) {
                        if (root.enabled && root.scene != null) {
                            applyCustomSkeletonPostUpdate()
                        }
                    }
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed initializing custom Santa skeletal rig: ${err.message}")
        }
    }

    private fun updateCustomWalkPlayback(isWalking: Boolean, walkSpeedMultiplier: Float) {
        if (!usingCustomSanta) return
        val skelRoot = customSkeletonRoot ?: return
        val walkAnim = customWalkRepeatedAnim ?: return

        val controller = customWalkPlayback
        if (isWalking) {
            if (controller == null || !controller.valid || controller.isComplete() || controller.isStopped()) {
                customWalkPlayback?.let { runCatching { it.close() } }
                customWalkPlayback = runCatching {
                    skelRoot.playAnimation(walkAnim).also { it.setSpeed(walkSpeedMultiplier) }
                }.getOrNull()
            } else {
                if (controller.isPaused()) {
                    runCatching { controller.resume() }
                }
                runCatching { controller.setSpeed(walkSpeedMultiplier) }
            }
        } else if (controller != null && controller.valid && controller.isPlaying()) {
            runCatching { controller.pause() }
        }
    }

    /**
     * Runs every frame right after native skeletal animation evaluation:
     * 1. Smoothly blends legs & hips from the active `walk` stride back to a grounded standing
     *    posture as Santa arrives (`walkProgress` 0.84 -> 1.0) so he never freezes mid-stride.
     * 2. Poses `LeftArm`, `LeftForeArm`, `RightArm`, `RightForeArm` to cradle the Christmas Gift
     *    Box cleanly in front of his coat and extend both hands forward during gift presentation.
     * 3. Rotates `neck` and `Head` for continuous live HMD eye-contact (`LookAt`) and warm nods.
     */
    private fun applyCustomSkeletonPostUpdate() {
        val pose = customPoseComponent ?: return
        if (pose.getJointCount() <= 0) return

        // 1. Standing settle blend on lower body + subtle breathing/bow on spine when arriving
        val standWeight =
            when {
                latestClampedWalk <= 0.01f -> 1f
                latestClampedWalk < 0.84f -> 0f
                latestClampedWalk >= 0.995f -> 1f
                else -> {
                    val t = ((latestClampedWalk - 0.84f) / 0.155f).coerceIn(0f, 1f)
                    t * t * (3f - 2f * t)
                }
            }

        if (standWeight > 0.001f) {
            LOWER_BODY_JOINTS.forEach { canonical ->
                val runtimeName = resolvedJointNames[canonical] ?: return@forEach
                val bind = bindJointTransforms[runtimeName] ?: return@forEach
                val targetRot =
                    if (standWeight >= 0.999f) {
                        bind.quaternion
                    } else {
                        val cur = pose.getJointTransform(runtimeName)?.quaternion ?: bind.quaternion
                        Quat.slerp(cur, bind.quaternion, standWeight)
                    }
                pose.setJointRotation(runtimeName, targetRot)
                if (canonical == "Hips") {
                    val curPos = pose.getJointTransform(runtimeName)?.position ?: bind.position
                    // Use subtle 0.6cm breathing motion if joint coords are cm (~94), or 0.006m if m (~0.94)
                    val unitScale = if (abs(bind.position.y) > 10f) 75f else 0.75f
                    val standPos = Vector3(
                        bind.position.x,
                        bind.position.y + latestBreathingY * unitScale,
                        bind.position.z,
                    )
                    val blendedPos = Vector3(
                        curPos.x + (standPos.x - curPos.x) * standWeight,
                        curPos.y + (standPos.y - curPos.y) * standWeight,
                        curPos.z + (standPos.z - curPos.z) * standWeight,
                    )
                    pose.setJointPosition(runtimeName, blendedPos)
                }
            }

            SPINE_JOINTS.forEach { canonical ->
                val runtimeName = resolvedJointNames[canonical] ?: return@forEach
                val bind = bindJointTransforms[runtimeName] ?: return@forEach
                // Polite 4° forward presentation lean + subtle -0.6° counter-roll balancing contrapposto pelvis
                val politeLean = (latestTorsoBowDeg * 0.35f) + (1.35f * latestEasedOffer)
                val spineBow = EulerAngles(politeLean, -0.5f * latestEasedOffer, -0.55f).toQuat()
                val upright = bind.quaternion * spineBow
                val cur = pose.getJointTransform(runtimeName)?.quaternion ?: bind.quaternion
                pose.setJointRotation(runtimeName, Quat.slerp(cur, upright, standWeight))
            }
        }

        // 2. Natural two-handed upturned-palm gift cradling ("端着礼物"):
        //    Elbows relaxed outward (x ≈ ±0.29m, wider than ±0.23m shoulders — zero inward twist!),
        //    forearms reaching smoothly forward, and hands supinated upward beneath the gift box.
        val carryWalkRock =
            EulerAngles(1.8f * sin(latestStridePhase) * latestStrideWeight, 0f, 0f).toQuat()

        resolvedJointNames["LeftArm"]?.let { j ->
            pose.setJointRotation(
                j,
                Quat.slerp(CARRY_LEFT_ARM, OFFER_LEFT_ARM, latestEasedOffer) * carryWalkRock
            )
        }
        resolvedJointNames["LeftForeArm"]?.let { j ->
            pose.setJointRotation(
                j,
                Quat.slerp(CARRY_LEFT_FOREARM, OFFER_LEFT_FOREARM, latestEasedOffer)
            )
        }
        resolvedJointNames["LeftHand"]?.let { j ->
            pose.setJointRotation(
                j,
                Quat.slerp(CARRY_LEFT_HAND, OFFER_LEFT_HAND, latestEasedOffer)
            )
        }
        resolvedJointNames["RightArm"]?.let { j ->
            pose.setJointRotation(
                j,
                Quat.slerp(CARRY_RIGHT_ARM, OFFER_RIGHT_ARM, latestEasedOffer) * carryWalkRock
            )
        }
        resolvedJointNames["RightForeArm"]?.let { j ->
            pose.setJointRotation(
                j,
                Quat.slerp(CARRY_RIGHT_FOREARM, OFFER_RIGHT_FOREARM, latestEasedOffer)
            )
        }
        resolvedJointNames["RightHand"]?.let { j ->
            pose.setJointRotation(
                j,
                Quat.slerp(CARRY_RIGHT_HAND, OFFER_RIGHT_HAND, latestEasedOffer)
            )
        }

        // 3. Natural split neck (40%) + Head (60%) live HMD eye-contact & jolly greeting nod
        val totalPitch = currentHeadPitchDeg + latestJollyNodDeg
        resolvedJointNames["neck"]?.let { j ->
            val bindRot = bindJointTransforms[j]?.quaternion ?: Quat.identity()
            val delta =
                EulerAngles(
                    totalPitch * 0.40f,
                    currentHeadYawDeg * 0.40f,
                    latestHeadRollDeg * 0.35f,
                ).toQuat()
            pose.setJointRotation(j, bindRot * delta)
        }
        resolvedJointNames["Head"]?.let { j ->
            val bindRot = bindJointTransforms[j]?.quaternion ?: Quat.identity()
            val delta =
                EulerAngles(
                    totalPitch * 0.60f,
                    currentHeadYawDeg * 0.60f,
                    latestHeadRollDeg * 0.65f,
                ).toQuat()
            pose.setJointRotation(j, bindRot * delta)
        }
    }

    private fun tagHierarchyCrossable(entity: Entity) {
        entity.components.set(PortalCrossableComponent())
        entity.getChildren().forEach { tagHierarchyCrossable(it) }
    }

    private fun buildFloorContactShadow() {
        // Per-boot tight sole contact AO (1-2cm beyond each boot sole) + subtle wide ambient penumbra
        val tightSoleCoreMat = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.015f, 0.015f, 0.02f, 0.54f))
            }
        )
        val tightSoleFeatherMat = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.02f, 0.02f, 0.03f, 0.24f))
            }
        )
        val ambientPenumbraMat = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.02f, 0.02f, 0.03f, 0.085f))
            }
        )

        val soleCoreMesh = own(MeshResource.createCylinder(0.003f, 0.145f))
        val soleFeatherMesh = own(MeshResource.createCylinder(0.0025f, 0.178f))

        fun createBootSoleShadow(name: String, initialPos: Vector3): Entity {
            return Entity().apply {
                setName(name)
                components.set(TransformComponent().apply { setPosition(initialPos) })
                components.set(PortalCrossableComponent())
                addChild(
                    crossablePart(
                        mesh = soleFeatherMesh,
                        material = tightSoleFeatherMat,
                        pos = Vector3(0f, 0.0025f, 0f),
                        scale = Vector3(0.56f, 1f, 0.94f),
                    )
                )
                addChild(
                    crossablePart(
                        mesh = soleCoreMesh,
                        material = tightSoleCoreMat,
                        pos = Vector3(0f, 0.0035f, 0f),
                        scale = Vector3(0.50f, 1f, 0.88f),
                    )
                )
            }
        }

        val ambientDisc = crossablePart(
            mesh = own(MeshResource.createCylinder(0.0018f, 0.36f)),
            material = ambientPenumbraMat,
            pos = Vector3(0f, 0.0018f, 0.04f),
        )
        val leftSole = createBootSoleShadow("LeftBootContactShadow", Vector3(0.115f, 0f, 0.035f))
        val rightSole = createBootSoleShadow("RightBootContactShadow", Vector3(-0.118f, 0f, 0.035f))
        leftBootShadowGroup = leftSole
        rightBootShadowGroup = rightSole

        floorContactShadow.addChild(ambientDisc)
        floorContactShadow.addChild(leftSole)
        floorContactShadow.addChild(rightSole)
        root.addChild(floorContactShadow)
    }

    private fun buildProceduralSantaBody() {
        val velvetRed = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.76f, 0.08f, 0.11f, 1f))
                setRoughness(0.64f)
                setMetallic(0.03f)
            }
        )
        val shearlingWhite = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.96f, 0.95f, 0.92f, 1f))
                setRoughness(0.82f)
                setMetallic(0.01f)
            }
        )
        val bootLeather = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.10f, 0.09f, 0.09f, 1f))
                setRoughness(0.36f)
                setMetallic(0.12f)
            }
        )
        val beltGold = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.92f, 0.74f, 0.26f, 1f))
                setRoughness(0.22f)
                setMetallic(0.88f)
            }
        )
        val warmSkin = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.96f, 0.76f, 0.64f, 1f))
                setRoughness(0.55f)
            }
        )
        val rosyCheek = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.92f, 0.46f, 0.44f, 1f))
                setRoughness(0.48f)
            }
        )
        val mittenGreen = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.10f, 0.38f, 0.19f, 1f))
                setRoughness(0.68f)
            }
        )
        val eyeDark = own(
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.08f, 0.08f, 0.10f, 1f))
            }
        )
        val eyeSparkle = own(
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(1f, 1f, 1f, 1f))
            }
        )

        root.addChild(pelviPivot)
        pelviPivot.addChild(leftLegPivot)
        pelviPivot.addChild(rightLegPivot)
        pelviPivot.addChild(torsoPivot)

        // Articulated Legs & Grounded Boots (hip at y = 0.78m down to sole at y = 0.0m)
        listOf(leftLegPivot, rightLegPivot).forEach { leg ->
            val thigh = crossablePart(
                own(MeshResource.createCapsule(0.46f, 0.095f)),
                velvetRed,
                pos = Vector3(0f, -0.24f, 0f),
            )
            val bootFurCuff = crossablePart(
                own(MeshResource.createCylinder(0.075f, 0.102f)),
                shearlingWhite,
                pos = Vector3(0f, -0.49f, 0f),
            )
            val bootShaft = crossablePart(
                own(MeshResource.createCylinder(0.22f, 0.088f)),
                bootLeather,
                pos = Vector3(0f, -0.62f, 0f),
            )
            val bootFoot = crossablePart(
                own(MeshResource.createBox(Vector3(0.165f, 0.11f, 0.25f), 0.04f)),
                bootLeather,
                pos = Vector3(0f, -0.725f, 0.042f),
            )
            val bootBuckle = crossablePart(
                own(MeshResource.createBox(Vector3(0.06f, 0.045f, 0.015f), 0.005f)),
                beltGold,
                pos = Vector3(0f, -0.66f, 0.092f),
            )
            leg.addChild(thigh)
            leg.addChild(bootFurCuff)
            leg.addChild(bootShaft)
            leg.addChild(bootFoot)
            leg.addChild(bootBuckle)
        }

        // Jolly Velvet Coat Torso, Belly, Shearling Trim & Gold-Buckled Belt
        val coatBody = crossablePart(
            own(MeshResource.createCapsule(0.62f, 0.245f)),
            velvetRed,
            pos = Vector3(0f, 0.24f, 0f),
        )
        val jollyBelly = crossablePart(
            own(MeshResource.createSphere(0.255f)),
            velvetRed,
            pos = Vector3(0f, 0.19f, 0.055f),
        )
        val coatBottomFur = crossablePart(
            own(MeshResource.createCylinder(0.085f, 0.272f)),
            shearlingWhite,
            pos = Vector3(0f, -0.03f, 0.01f),
        )
        val centerFurPlacket = crossablePart(
            own(MeshResource.createBox(Vector3(0.085f, 0.56f, 0.05f), 0.02f)),
            shearlingWhite,
            pos = Vector3(0f, 0.25f, 0.235f),
        )
        val collarFur = crossablePart(
            own(MeshResource.createCylinder(0.065f, 0.165f)),
            shearlingWhite,
            pos = Vector3(0f, 0.50f, 0.02f),
        )
        val leatherBelt = crossablePart(
            own(MeshResource.createCylinder(0.072f, 0.268f)),
            bootLeather,
            pos = Vector3(0f, 0.16f, 0.035f),
        )
        val goldBuckle = crossablePart(
            own(MeshResource.createBox(Vector3(0.11f, 0.095f, 0.032f), 0.012f)),
            beltGold,
            pos = Vector3(0f, 0.16f, 0.295f),
        )
        torsoPivot.addChild(coatBody)
        torsoPivot.addChild(jollyBelly)
        torsoPivot.addChild(coatBottomFur)
        torsoPivot.addChild(centerFurPlacket)
        torsoPivot.addChild(collarFur)
        torsoPivot.addChild(leatherBelt)
        torsoPivot.addChild(goldBuckle)

        // Expressive Head, Lush Beard, Rosy Nose, Gold Spectacles & Tilted Santa Hat
        torsoPivot.addChild(headPivot)
        headPivot.addChild(headSoundEmitter)

        val headSkull = crossablePart(
            own(MeshResource.createSphere(0.145f)),
            warmSkin,
            pos = Vector3(0f, 0.11f, 0f),
        )
        val nose = crossablePart(
            own(MeshResource.createSphere(0.032f)),
            rosyCheek,
            pos = Vector3(0f, 0.105f, 0.148f),
        )
        listOf(-1f, 1f).forEach { side ->
            // Rosy cheeks
            headPivot.addChild(
                crossablePart(
                    own(MeshResource.createSphere(0.034f)),
                    rosyCheek,
                    pos = Vector3(side * 0.078f, 0.088f, 0.122f),
                )
            )
            // Twinkling eyes + specular catchlights (makes eye contact feel alive!)
            headPivot.addChild(
                crossablePart(
                    own(MeshResource.createSphere(0.018f)),
                    eyeDark,
                    pos = Vector3(side * 0.052f, 0.135f, 0.134f),
                )
            )
            headPivot.addChild(
                crossablePart(
                    own(MeshResource.createSphere(0.006f)),
                    eyeSparkle,
                    pos = Vector3(side * 0.047f, 0.141f, 0.149f),
                )
            )
            // Fluffy white eyebrows
            headPivot.addChild(
                crossablePart(
                    own(MeshResource.createCapsule(0.052f, 0.012f)),
                    shearlingWhite,
                    pos = Vector3(side * 0.054f, 0.166f, 0.134f),
                    euler = EulerAngles(0f, 0f, 90f - side * 12f),
                )
            )
            // Gold spectacle rims
            headPivot.addChild(
                crossablePart(
                    own(MeshResource.createCylinder(0.006f, 0.030f)),
                    beltGold,
                    pos = Vector3(side * 0.052f, 0.132f, 0.146f),
                    euler = EulerAngles(90f, 0f, 0f),
                )
            )
        }

        // Layered sculptural white beard & mustache
        val beardMain = crossablePart(
            own(MeshResource.createSphere(0.138f)),
            shearlingWhite,
            pos = Vector3(0f, 0.015f, 0.075f),
            scale = Vector3(1.04f, 1.18f, 0.82f),
        )
        val beardTip = crossablePart(
            own(MeshResource.createCone(0.18f, 0.105f)),
            shearlingWhite,
            pos = Vector3(0f, -0.095f, 0.105f),
            euler = EulerAngles(168f, 0f, 0f),
        )
        listOf(-1f, 1f).forEach { side ->
            headPivot.addChild(
                crossablePart(
                    own(MeshResource.createCapsule(0.085f, 0.022f)),
                    shearlingWhite,
                    pos = Vector3(side * 0.042f, 0.072f, 0.145f),
                    euler = EulerAngles(0f, 0f, 90f + side * 18f),
                )
            )
        }

        // Santa Hat with shearling brim & swaying white pom-pom
        val hatBrim = crossablePart(
            own(MeshResource.createCylinder(0.058f, 0.158f)),
            shearlingWhite,
            pos = Vector3(0f, 0.205f, -0.005f),
            euler = EulerAngles(-8f, 0f, 0f),
        )
        val hatCone = crossablePart(
            own(MeshResource.createCone(0.26f, 0.142f)),
            velvetRed,
            pos = Vector3(0.02f, 0.31f, -0.025f),
            euler = EulerAngles(-16f, 0f, -18f),
        )
        headPivot.addChild(headSkull)
        headPivot.addChild(nose)
        headPivot.addChild(beardMain)
        headPivot.addChild(beardTip)
        headPivot.addChild(hatBrim)
        headPivot.addChild(hatCone)
        headPivot.addChild(hatTipPivot)

        val pomPom = crossablePart(
            own(MeshResource.createSphere(0.044f)),
            shearlingWhite,
            pos = Vector3(0.095f, 0.155f, -0.045f),
        )
        hatTipPivot.addChild(pomPom)

        // Articulated Left & Right Arms holding out the Christmas Gift Box
        torsoPivot.addChild(leftArmPivot)
        torsoPivot.addChild(rightArmPivot)
        listOf(-1f to leftArmPivot, 1f to rightArmPivot).forEach { (side, armPivot) ->
            val upperArm = crossablePart(
                own(MeshResource.createCapsule(0.32f, 0.072f)),
                velvetRed,
                pos = Vector3(0f, -0.11f, 0.08f),
                euler = EulerAngles(42f, -side * 14f, 0f),
            )
            val forearm = crossablePart(
                own(MeshResource.createCapsule(0.26f, 0.064f)),
                velvetRed,
                pos = Vector3(-side * 0.06f, -0.20f, 0.24f),
                euler = EulerAngles(78f, -side * 22f, 0f),
            )
            val wristFur = crossablePart(
                own(MeshResource.createCylinder(0.05f, 0.072f)),
                shearlingWhite,
                pos = Vector3(-side * 0.11f, -0.22f, 0.34f),
                euler = EulerAngles(82f, -side * 20f, 0f),
            )
            val mitten = crossablePart(
                own(MeshResource.createSphere(0.062f)),
                mittenGreen,
                pos = Vector3(-side * 0.13f, -0.22f, 0.40f),
            )
            armPivot.addChild(upperArm)
            armPivot.addChild(forearm)
            armPivot.addChild(wristFur)
            armPivot.addChild(mitten)
        }

        torsoPivot.addChild(giftHolderPivot)
    }

    private fun buildInteractiveGiftBox() {
        val emeraldBoxMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.08f, 0.44f, 0.22f, 1f))
                setRoughness(0.32f)
                setMetallic(0.18f)
            }
        )
        val crimsonLidMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.84f, 0.10f, 0.14f, 1f))
                setRoughness(0.28f)
                setMetallic(0.15f)
            }
        )
        val satinGoldMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.96f, 0.78f, 0.26f, 1f))
                setRoughness(0.20f)
                setMetallic(0.85f)
            }
        )
        val starGlowMat = own(
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(1.0f, 0.92f, 0.50f, 1f))
            }
        )
        val interiorVelvetMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.32f, 0.03f, 0.06f, 1f))
                setRoughness(0.88f)
                setMetallic(0.02f)
            }
        )
        val tissuePaperMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.98f, 0.95f, 0.88f, 1f))
                setRoughness(0.84f)
            }
        )
        val interiorGlowMat = own(
            UnlitMaterial.create(BlendingMode.ADD).apply {
                setBaseColor(Color4(1.0f, 0.82f, 0.36f, 0.0f))
            }
        )
        giftInteriorGlowMat = interiorGlowMat

        giftHolderPivot.addChild(giftInteractTarget)
        giftInteractTarget.addChild(giftSoundEmitter)

        // =========================================================================
        // 1. TRUE HOLLOW 5-WALL LUXURY GIFT BOX (21cm x 16.5cm x 21cm outer,
        //    19cm x 15.4cm x 19cm genuine hollow velvet-lined interior cavity!)
        // =========================================================================
        val boxW = 0.21f
        val boxH = 0.165f
        val wallT = 0.010f
        val innerW = boxW - wallT * 2f
        val halfW = boxW * 0.5f
        val halfH = boxH * 0.5f

        // Bottom slab (emerald exterior bottom + plush crimson velvet interior floor)
        giftInteractTarget.addChild(
            crossablePart(
                own(MeshResource.createBox(Vector3(boxW, wallT, boxW), 0.004f)),
                emeraldBoxMat,
                pos = Vector3(0f, -halfH + wallT * 0.5f, 0f),
            )
        )
        giftInteractTarget.addChild(
            crossablePart(
                own(MeshResource.createBox(Vector3(innerW, 0.004f, innerW), 0.001f)),
                interiorVelvetMat,
                pos = Vector3(0f, -halfH + wallT + 0.002f, 0f),
            )
        )

        // 4 Outer Emerald Walls (Front, Back, Left, Right) — completely open hollow top!
        val fbWallMesh = own(MeshResource.createBox(Vector3(boxW, boxH, wallT), 0.004f))
        val lrWallMesh = own(MeshResource.createBox(Vector3(wallT, boxH, innerW), 0.004f))
        giftInteractTarget.addChild(crossablePart(fbWallMesh, emeraldBoxMat, pos = Vector3(0f, 0f, halfW - wallT * 0.5f)))
        giftInteractTarget.addChild(crossablePart(fbWallMesh, emeraldBoxMat, pos = Vector3(0f, 0f, -halfW + wallT * 0.5f)))
        giftInteractTarget.addChild(crossablePart(lrWallMesh, emeraldBoxMat, pos = Vector3(-halfW + wallT * 0.5f, 0f, 0f)))
        giftInteractTarget.addChild(crossablePart(lrWallMesh, emeraldBoxMat, pos = Vector3(halfW - wallT * 0.5f, 0f, 0f)))

        // 4 Inner Crimson Velvet Wall Liners so looking inside reveals deep luxurious velvet!
        val fbLinerMesh = own(MeshResource.createBox(Vector3(innerW - 0.002f, boxH - wallT - 0.006f, 0.003f), 0.001f))
        val lrLinerMesh = own(MeshResource.createBox(Vector3(0.003f, boxH - wallT - 0.006f, innerW - 0.002f), 0.001f))
        val linerY = 0.002f
        val linerOff = halfW - wallT - 0.0015f
        giftInteractTarget.addChild(crossablePart(fbLinerMesh, interiorVelvetMat, pos = Vector3(0f, linerY, linerOff)))
        giftInteractTarget.addChild(crossablePart(fbLinerMesh, interiorVelvetMat, pos = Vector3(0f, linerY, -linerOff)))
        giftInteractTarget.addChild(crossablePart(lrLinerMesh, interiorVelvetMat, pos = Vector3(-linerOff, linerY, 0f)))
        giftInteractTarget.addChild(crossablePart(lrLinerMesh, interiorVelvetMat, pos = Vector3(linerOff, linerY, 0f)))

        // 4 Brushed-Gold Foil Rim Strips along the top edge of the hollow box opening
        val fbRimMesh = own(MeshResource.createBox(Vector3(boxW + 0.002f, 0.005f, wallT + 0.002f), 0.002f))
        val lrRimMesh = own(MeshResource.createBox(Vector3(wallT + 0.002f, 0.005f, innerW + 0.002f), 0.002f))
        giftInteractTarget.addChild(crossablePart(fbRimMesh, satinGoldMat, pos = Vector3(0f, halfH, halfW - wallT * 0.5f)))
        giftInteractTarget.addChild(crossablePart(fbRimMesh, satinGoldMat, pos = Vector3(0f, halfH, -halfW + wallT * 0.5f)))
        giftInteractTarget.addChild(crossablePart(lrRimMesh, satinGoldMat, pos = Vector3(-halfW + wallT * 0.5f, halfH, 0f)))
        giftInteractTarget.addChild(crossablePart(lrRimMesh, satinGoldMat, pos = Vector3(halfW - wallT * 0.5f, halfH, 0f)))

        // 4 Exterior Vertical Satin-Gold Ribbons flush on the outer walls (never blocking hollow top!)
        val fbRibbonMesh = own(MeshResource.createBox(Vector3(0.036f, boxH + 0.002f, 0.004f), 0.001f))
        val lrRibbonMesh = own(MeshResource.createBox(Vector3(0.004f, boxH + 0.002f, 0.036f), 0.001f))
        giftInteractTarget.addChild(crossablePart(fbRibbonMesh, satinGoldMat, pos = Vector3(0f, 0f, halfW + 0.0015f)))
        giftInteractTarget.addChild(crossablePart(fbRibbonMesh, satinGoldMat, pos = Vector3(0f, 0f, -halfW - 0.0015f)))
        giftInteractTarget.addChild(crossablePart(lrRibbonMesh, satinGoldMat, pos = Vector3(-halfW - 0.0015f, 0f, 0f)))
        giftInteractTarget.addChild(crossablePart(lrRibbonMesh, satinGoldMat, pos = Vector3(halfW + 0.0015f, 0f, 0f)))

        // Delicate cream tissue-paper corner petals tucked inside the hollow box
        val tissueMesh = own(MeshResource.createBox(Vector3(0.068f, 0.048f, 0.003f), 0.001f))
        listOf(
            Triple(Vector3(-0.064f, 0.056f, 0.064f), EulerAngles(-16f, 45f, 0f), 1f),
            Triple(Vector3(0.064f, 0.056f, 0.064f), EulerAngles(-16f, -45f, 0f), 1f),
            Triple(Vector3(-0.064f, 0.056f, -0.064f), EulerAngles(16f, -45f, 0f), 1f),
            Triple(Vector3(0.064f, 0.056f, -0.064f), EulerAngles(16f, 45f, 0f), 1f),
        ).forEach { (pos, rot, _) ->
            giftInteractTarget.addChild(crossablePart(tissueMesh, tissuePaperMat, pos = pos, euler = rot))
        }

        // Warm golden radiance glowing up from inside the hollow velvet cavity when opened!
        giftInteractTarget.addChild(
            crossablePart(
                own(MeshResource.createCylinder(0.004f, 0.082f)),
                interiorGlowMat,
                pos = Vector3(0f, -halfH + wallT + 0.008f, 0f),
            )
        )
        val innerLight = PointLightComponent(
            color = Color4(1.0f, 0.83f, 0.44f, 1f),
            intensity = 0f,
            attenuationRadius = 1.45f,
        )
        giftInteriorLight = innerLight
        giftInteriorLightEntity.components.set(innerLight)
        giftInteractTarget.addChild(giftInteriorLightEntity)

        // =========================================================================
        // 2. HOLLOW FLOATING CRIMSON LID WITH SCULPTED SATIN GOLD BOW
        // =========================================================================
        giftInteractTarget.addChild(giftLidPivot)
        val lidW = 0.226f
        val lidSkirtH = 0.036f
        val lidTopY = 0.022f
        val lidCenterZ = 0.105f
        // Lid top plate + 4 thin side skirts (hollow underneath!)
        giftLidPivot.addChild(
            crossablePart(
                own(MeshResource.createBox(Vector3(lidW, 0.008f, lidW), 0.003f)),
                crimsonLidMat,
                pos = Vector3(0f, lidTopY, lidCenterZ),
            )
        )
        val lidFbSkirt = own(MeshResource.createBox(Vector3(lidW, lidSkirtH, 0.007f), 0.002f))
        val lidLrSkirt = own(MeshResource.createBox(Vector3(0.007f, lidSkirtH, lidW - 0.014f), 0.002f))
        val skirtY = lidTopY - lidSkirtH * 0.5f
        giftLidPivot.addChild(crossablePart(lidFbSkirt, crimsonLidMat, pos = Vector3(0f, skirtY, lidCenterZ + lidW * 0.5f - 0.0035f)))
        giftLidPivot.addChild(crossablePart(lidFbSkirt, crimsonLidMat, pos = Vector3(0f, skirtY, lidCenterZ - lidW * 0.5f + 0.0035f)))
        giftLidPivot.addChild(crossablePart(lidLrSkirt, crimsonLidMat, pos = Vector3(-lidW * 0.5f + 0.0035f, skirtY, lidCenterZ)))
        giftLidPivot.addChild(crossablePart(lidLrSkirt, crimsonLidMat, pos = Vector3(lidW * 0.5f - 0.0035f, skirtY, lidCenterZ)))

        // Lid satin gold cross ribbons + 4-loop sculpted gift bow & center knot
        giftLidPivot.addChild(
            crossablePart(
                own(MeshResource.createBox(Vector3(lidW + 0.005f, 0.011f, 0.038f), 0.002f)),
                satinGoldMat,
                pos = Vector3(0f, lidTopY + 0.002f, lidCenterZ),
            )
        )
        giftLidPivot.addChild(
            crossablePart(
                own(MeshResource.createBox(Vector3(0.038f, 0.011f, lidW + 0.005f), 0.002f)),
                satinGoldMat,
                pos = Vector3(0f, lidTopY + 0.002f, lidCenterZ),
            )
        )
        val bowKnot = crossablePart(
            own(MeshResource.createSphere(0.020f)),
            satinGoldMat,
            pos = Vector3(0f, lidTopY + 0.020f, lidCenterZ),
        )
        val bowLoopMesh = own(MeshResource.createSphere(0.036f))
        listOf(
            Pair(Vector3(-0.036f, lidTopY + 0.026f, lidCenterZ), EulerAngles(0f, 0f, 18f)),
            Pair(Vector3(0.036f, lidTopY + 0.026f, lidCenterZ), EulerAngles(0f, 0f, -18f)),
            Pair(Vector3(0f, lidTopY + 0.026f, lidCenterZ + 0.034f), EulerAngles(-18f, 90f, 0f)),
            Pair(Vector3(0f, lidTopY + 0.026f, lidCenterZ - 0.034f), EulerAngles(18f, 90f, 0f)),
        ).forEach { (pos, rot) ->
            giftLidPivot.addChild(
                crossablePart(bowLoopMesh, satinGoldMat, pos = pos, euler = rot, scale = Vector3(1.25f, 0.62f, 0.55f))
            )
        }
        giftLidPivot.addChild(bowKnot)

        // Sparse, delicate 3mm golden stardust motes floating 5-9cm around the ribbon bow
        val moteMesh = own(MeshResource.createSphere(0.0035f))
        inviteSparkleMotes.clear()
        inviteSparkleMaterials.clear()
        for (i in 0 until 8) {
            val moteMat = own(
                UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                    setBaseColor(Color4(1.0f, 0.92f, 0.52f, 0.0f))
                }
            )
            val mote = crossablePart(moteMesh, moteMat)
            giftInteractTarget.addChild(mote)
            inviteSparkleMotes.add(mote)
            inviteSparkleMaterials.add(moteMat)
        }

        // =========================================================================
        // 3. ENCHANTED ILLUMINATED CHRISTMAS CRYSTAL SNOW-GLOBE MUSIC-BOX GIFT
        //    (Rises gracefully out of the hollow velvet cavity when unwrapped!)
        // =========================================================================
        val mahoganyBaseMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.24f, 0.11f, 0.06f, 1f))
                setRoughness(0.30f)
                setMetallic(0.14f)
            }
        )
        val crystalGlassMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.88f, 0.96f, 1.0f, 0.16f))
                setRoughness(0.03f)
                setMetallic(0.22f)
            }
        )
        val glassSpecMat = own(
            UnlitMaterial.create(BlendingMode.ADD).apply {
                setBaseColor(Color4(0.95f, 0.98f, 1.0f, 0.28f))
            }
        )
        val pineTreeMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.06f, 0.34f, 0.15f, 1f))
                setRoughness(0.68f)
            }
        )
        val snowFloorMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.96f, 0.97f, 1.0f, 1f))
                setRoughness(0.75f)
            }
        )
        val cottageWoodMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.42f, 0.22f, 0.12f, 1f))
                setRoughness(0.62f)
            }
        )
        val warmWindowMat = own(
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(1.0f, 0.85f, 0.38f, 1f))
            }
        )
        val rubyOrnamentMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.92f, 0.10f, 0.16f, 1f))
                setRoughness(0.16f)
                setMetallic(0.72f)
            }
        )
        val sapphireOrnamentMat = own(
            PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.14f, 0.45f, 0.95f, 1f))
                setRoughness(0.16f)
                setMetallic(0.72f)
            }
        )
        val miniSnowMat = own(
            UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(1f, 1f, 1f, 1f))
            }
        )

        giftInteractTarget.addChild(blessingStarGroup)

        // Ornate mahogany & brushed-gold music-box pedestal base
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createCylinder(0.026f, 0.056f)), mahoganyBaseMat, pos = Vector3(0f, -0.036f, 0f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createCylinder(0.007f, 0.060f)), satinGoldMat, pos = Vector3(0f, -0.049f, 0f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createCylinder(0.008f, 0.058f)), satinGoldMat, pos = Vector3(0f, -0.022f, 0f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createCylinder(0.010f, 0.057f)), crimsonLidMat, pos = Vector3(0f, -0.036f, 0f))
        )

        // Snowy North Pole hillock inside the snow-globe
        blessingStarGroup.addChild(
            crossablePart(
                own(MeshResource.createSphere(0.054f)),
                snowFloorMat,
                pos = Vector3(0f, -0.012f, 0f),
                scale = Vector3(1.0f, 0.34f, 1.0f),
            )
        )

        // Sculpted 3-tier Christmas Tree with wooden trunk, jewel ornaments & Bethlehem Star
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createCylinder(0.020f, 0.007f)), mahoganyBaseMat, pos = Vector3(0.008f, 0.008f, -0.004f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createCone(0.042f, 0.032f)), pineTreeMat, pos = Vector3(0.008f, 0.028f, -0.004f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createCone(0.036f, 0.025f)), pineTreeMat, pos = Vector3(0.008f, 0.050f, -0.004f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createCone(0.028f, 0.018f)), pineTreeMat, pos = Vector3(0.008f, 0.069f, -0.004f))
        )
        // Crown Golden Star on top of the miniature Christmas tree
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createSphere(0.009f)), starGlowMat, pos = Vector3(0.008f, 0.086f, -0.004f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createBox(Vector3(0.022f, 0.005f, 0.005f), 0.001f)), starGlowMat, pos = Vector3(0.008f, 0.086f, -0.004f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createBox(Vector3(0.005f, 0.022f, 0.005f), 0.001f)), starGlowMat, pos = Vector3(0.008f, 0.086f, -0.004f))
        )

        // 9 jewel ornaments around the 3 tree tiers
        val ornMesh = own(MeshResource.createSphere(0.0048f))
        val ornMats = listOf(rubyOrnamentMat, satinGoldMat, sapphireOrnamentMat)
        for (i in 0 until 9) {
            val tier = i / 3
            val angle = (i * 120.0 + tier * 45.0) * Math.PI / 180.0
            val r = 0.024f - tier * 0.006f
            val oy = 0.022f + tier * 0.021f
            blessingStarGroup.addChild(
                crossablePart(
                    ornMesh,
                    ornMats[i % ornMats.size],
                    pos = Vector3(0.008f + cos(angle).toFloat() * r, oy, -0.004f + sin(angle).toFloat() * r),
                )
            )
        }

        // Tiny cozy illuminated North Pole cottage beside the tree
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createBox(Vector3(0.026f, 0.022f, 0.024f), 0.002f)), cottageWoodMat, pos = Vector3(-0.028f, 0.012f, 0.014f), euler = EulerAngles(0f, 22f, 0f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createCone(0.018f, 0.022f)), snowFloorMat, pos = Vector3(-0.028f, 0.030f, 0.014f), euler = EulerAngles(0f, 22f, 0f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createBox(Vector3(0.009f, 0.009f, 0.003f), 0.001f)), warmWindowMat, pos = Vector3(-0.023f, 0.013f, 0.026f), euler = EulerAngles(0f, 22f, 0f))
        )

        // Swirling miniature snowflakes INSIDE the crystal dome
        val miniFlakeMesh = own(MeshResource.createSphere(0.0026f))
        globeSnowflakes.clear()
        for (i in 0 until 14) {
            val flake = crossablePart(miniFlakeMesh, miniSnowMat)
            blessingStarGroup.addChild(flake)
            globeSnowflakes.add(flake)
        }

        // Outer translucent crystal glass globe + dual specular Fresnel glints & warm pedestal rim glow
        val warmRimGlowMat = own(
            UnlitMaterial.create(BlendingMode.ADD).apply {
                setBaseColor(Color4(1.0f, 0.86f, 0.46f, 0.24f))
            }
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createCylinder(0.003f, 0.062f)), warmRimGlowMat, pos = Vector3(0f, -0.015f, 0f))
        )
        blessingStarGroup.addChild(
            crossablePart(own(MeshResource.createSphere(0.070f)), crystalGlassMat, pos = Vector3(0f, 0.044f, 0f))
        )
        blessingStarGroup.addChild(
            crossablePart(
                own(MeshResource.createSphere(0.015f)),
                glassSpecMat,
                pos = Vector3(-0.036f, 0.083f, 0.045f),
                scale = Vector3(1.35f, 0.62f, 0.32f),
            )
        )
        blessingStarGroup.addChild(
            crossablePart(
                own(MeshResource.createSphere(0.009f)),
                glassSpecMat,
                pos = Vector3(0.040f, 0.022f, 0.048f),
                scale = Vector3(0.85f, 1.15f, 0.28f),
            )
        )

        // Exterior spiraling golden fairy-light stardust around the snow-globe (varied scale hierarchy)
        val orbMesh = own(MeshResource.createSphere(0.0055f))
        stardustOrbs.clear()
        for (i in 0 until 12) {
            val orbScale =
                when (i % 3) {
                    0 -> 1.32f
                    1 -> 0.86f
                    else -> 0.54f
                }
            val orb = crossablePart(orbMesh, starGlowMat, scale = Vector3(orbScale))
            blessingStarGroup.addChild(orb)
            stardustOrbs.add(orb)
        }

        // Hit-testing collision volume on the Gift Box
        giftInteractTarget.components.set(
            CollisionComponent(
                collisionShape = listOf(own(ShapeResource.createBox(Vector3(0.30f, 0.46f, 0.30f)))),
                physicsMaterial = own(PhysicsMaterialResource()),
            )
        )
    }

    fun resetToPorchStart() {
        currentPos = Vector3(0f, 0f, START_OUTSIDE_Z)
        currentBodyYawDeg = 0f
        currentHeadYawDeg = 0f
        currentHeadPitchDeg = 0f
        latestClampedWalk = 0f
        latestEasedOffer = 0f
        updateCustomWalkPlayback(isWalking = false, walkSpeedMultiplier = 1f)
        root.enabled = false
        blessingStarGroup.enabled = false
        giftLidPivot.enabled = true
        giftLidPivot.components.get<TransformComponent>()?.apply {
            setPosition(Vector3(0f, 0.084f, -0.105f))
            setScaleVector(Vector3(1f))
            setEulerAngles(EulerAngles(0f, 0f, 0f))
        }
        giftHolderPivot.components.get<TransformComponent>()?.setEulerAngles(EulerAngles(0f, 0f, 0f))
        giftInteriorLightEntity.components.get<TransformComponent>()?.setPosition(Vector3(0f, 0.05f, 0f))
        giftInteriorLight?.intensity = 0f
        lightColorR = 1.0f
        lightColorG = 0.84f
        lightColorB = 0.46f
        giftInteriorGlowMat?.setBaseColor(Color4(1.0f, 0.82f, 0.36f, 0.0f))
        inviteSparkleMaterials.forEach { it.setBaseColor(Color4(1.0f, 0.92f, 0.52f, 0.0f)) }
        globePositionInDoorSpace = Vector3(0f, 1.16f, 1.19f)
        applyRootTransform()
    }

    /**
     * Drives Santa's portal-crossing walk onto the real floor, dynamic social-distance stopping,
     * live HMD eye-contact tracking, gift presentation, and unwrap celebration.
     *
     * @param walkProgress `0f` = standing on snowy porch outside door (`z = -1.55m`),
     *                     `1f` = arrived inside user's real living room at social distance.
     * @param offerProgress `0f..1f` arm extension offering the gift box toward the user.
     * @param unwrapProgress `0f..1f` gift lid opening & magical star rising animation.
     * @param userHeadInDoorSpace Live user HMD position in [PortalDoorRig.root] local coordinates.
     */
    fun updatePerformance(
        visible: Boolean,
        walkProgress: Float,
        offerProgress: Float,
        unwrapProgress: Float,
        giftReadyGlow: Boolean,
        userHeadInDoorSpace: Vector3,
        dtSeconds: Float,
        timeSeconds: Float,
        snowMode: SnowMode = SnowMode.FALL,
        modeSwitchAgeSeconds: Float = 99f,
    ) {
        root.enabled = visible
        if (!visible) {
            updateCustomWalkPlayback(isWalking = false, walkSpeedMultiplier = 1f)
            return
        }

        val showGirl = activeCharacter == SantaCharacterType.SANTA_GIRL && hasGirlModel
        if (showGirl) {
            ensureGirlSkeletonReady()
        } else {
            ensureCustomSkeletonReady()
        }

        val clampedWalk = walkProgress.coerceIn(0f, 1f)
        // Short ease-in and ease-out with constant speed through the doorway.
        val edge = 0.16f
        val u = minOf(clampedWalk, 1f - clampedWalk)
        val part = if (u < edge) u * u / (2f * edge) else u - edge * 0.5f
        val smoothWalk = when {
            !showGirl -> clampedWalk * clampedWalk * (3f - 2f * clampedWalk)
            clampedWalk <= 0.5f -> part / (1f - edge)
            else -> 1f - part / (1f - edge)
        }

        // Compute comfortable social stopping point inside the user's real room (+Z):
        // Stops 1.45m away from user's HMD, clamped between 0.85m and 2.65m inside the doorway
        // so even down a real apartment hallway Santa walks right up to greet you!
        val userZ = userHeadInDoorSpace.z.coerceAtLeast(1.55f)
        val targetRoomZ = (userZ - 1.45f).coerceIn(0.85f, 2.65f)
        val targetRoomX = (userHeadInDoorSpace.x * 0.35f).coerceIn(-0.35f, 0.35f)

        val dz = targetRoomZ - START_OUTSIDE_Z
        val distance = sqrt(dz * dz + targetRoomX * targetRoomX)
        val steps = (distance / 0.43f + 0.5f).toInt().coerceIn(5, 9)
        girlStep = distance / steps
        latestGirlWalkPhase = smoothWalk * steps * Math.PI.toFloat()
        val ramp = (minOf(smoothWalk, 1f - smoothWalk) * distance / 0.24f).coerceIn(0f, 1f)
        latestGirlWalkWeight = ramp * ramp * (3f - 2f * ramp)
        val stepZ = girlFootTravel(latestGirlWalkPhase) * latestGirlWalkWeight

        val posX = targetRoomX * smoothWalk
        val posZ = START_OUTSIDE_Z + (targetRoomZ - START_OUTSIDE_Z) * smoothWalk
        currentPos = Vector3(posX, 0f, posZ)

        // Bipedal gait cycle while walking; settles cleanly to 0 when Santa stops!
        val isWalking = clampedWalk > 0.01f && clampedWalk < 0.992f
        val strideWeight = if (isWalking) sin(clampedWalk * Math.PI.toFloat()) else 0f
        val stridePhase = timeSeconds * 7.2f
        val legSwingDeg = 28f * sin(stridePhase) * strideWeight
        val bodyBobY = abs(sin(stridePhase)) * 0.026f * strideWeight
        val breathingY = sin(timeSeconds * 2.1f) * 0.008f

        // Drive embedded glTF skeletal `walk` clip speed matched to smoothstep gait envelope (Classic Santa only)
        val walkSpeedMultiplier = (0.78f + 0.38f * strideWeight).coerceIn(0.75f, 1.20f)
        updateCustomWalkPlayback(isWalking = isWalking && !showGirl, walkSpeedMultiplier = walkSpeedMultiplier)

        pelviPivot.components.get<TransformComponent>()
            ?.setPosition(Vector3(0f, 0.78f + bodyBobY + breathingY, 0f))
        leftLegPivot.components.get<TransformComponent>()
            ?.setEulerAngles(EulerAngles(legSwingDeg, 0f, 0f))
        rightLegPivot.components.get<TransformComponent>()
            ?.setEulerAngles(EulerAngles(-legSwingDeg, 0f, 0f))

        // Grounded per-boot contact shadows track Santa's contrapposto foot placement on real floor!
        val settleStand =
            when {
                clampedWalk <= 0.01f -> 1f
                clampedWalk < 0.84f -> 0f
                clampedWalk >= 0.995f -> 1f
                else -> ((clampedWalk - 0.84f) / 0.155f).coerceIn(0f, 1f)
            }
        floorContactShadow.components.get<TransformComponent>()?.apply {
            setPosition(Vector3(0f, 0f, 0f))
            val shadowScale = 1.0f - bodyBobY * 1.1f
            setScaleVector(Vector3(shadowScale, 1f, shadowScale))
        }
        if (showGirl) {
            leftBootShadowGroup?.components?.get<TransformComponent>()?.apply {
                setPosition(Vector3(0.062f, 0f, 0.015f + stepZ))
                setScaleVector(Vector3(0.76f, 1f, 0.78f))
            }
            rightBootShadowGroup?.components?.get<TransformComponent>()?.apply {
                setPosition(
                    Vector3(
                        -0.068f - 0.006f * settleStand,
                        0f,
                        0.015f + 0.062f * (1f - latestGirlWalkWeight) - stepZ,
                    )
                )
                setScaleVector(Vector3(0.76f, 1f, 0.78f))
            }
        } else {
            leftBootShadowGroup?.components?.get<TransformComponent>()?.apply {
                setPosition(Vector3(0.098f, 0f, 0.032f - 0.045f * sin(stridePhase) * strideWeight))
                setScaleVector(Vector3(1f, 1f, 1f))
            }
            rightBootShadowGroup?.components?.get<TransformComponent>()?.apply {
                setPosition(
                    Vector3(
                        -0.128f - 0.012f * settleStand,
                        0f,
                        0.032f + 0.088f * settleStand + 0.045f * sin(stridePhase) * strideWeight,
                    )
                )
                setScaleVector(Vector3(1f, 1f, 1f))
            }
        }

        // Smoothly orient Santa's body & head toward the user's live HMD eye position!
        val dxToUser = userHeadInDoorSpace.x - currentPos.x
        val dzToUser = (userHeadInDoorSpace.z - currentPos.z).coerceAtLeast(0.35f)
        val desiredYawRad = atan2(dxToUser, dzToUser)
        val desiredYawDeg = Math.toDegrees(desiredYawRad.toDouble()).toFloat()

        val bodyTargetYaw = (desiredYawDeg * 0.65f).coerceIn(-38f, 38f) * smoothWalk
        val lerpFactor = (dtSeconds * 5.5f).coerceIn(0.05f, 1f)
        currentBodyYawDeg += (bodyTargetYaw - currentBodyYawDeg) * lerpFactor

        // Remaining yaw + vertical eye-contact pitch handled by Santa's neck/head (LookAt HMD!)
        val horizontalDist = sqrt(dxToUser * dxToUser + dzToUser * dzToUser).coerceAtLeast(0.5f)
        val santaEyeHeight = if (showGirl) 1.44f else 1.56f
        val dyToUserEyes = userHeadInDoorSpace.y - santaEyeHeight
        val rawPitchDeg = -Math.toDegrees(atan2(dyToUserEyes, horizontalDist).toDouble()).toFloat()
        val desiredPitchDeg = rawPitchDeg.coerceIn(-18f, 20f)
        val desiredHeadLocalYaw = (desiredYawDeg - currentBodyYawDeg).coerceIn(-26f, 26f)

        currentHeadYawDeg += (desiredHeadLocalYaw - currentHeadYawDeg) * lerpFactor
        currentHeadPitchDeg += (desiredPitchDeg - currentHeadPitchDeg) * lerpFactor

        // Two-stage expressive gaze choreography:
        // Stage 1: tender downward glance at the crystal snow-globe when unwrapped or switched
        // Stage 2: smooth return to warm eye contact (or brief upward follow in RISE) with organic dual-sine idle breath
        val idleHeadBreath = 0.72f * sin(timeSeconds * 1.12f) + 0.38f * sin(timeSeconds * 0.61f + 0.8f)
        val gazeReactionPitch =
            when {
                offerProgress > 0.1f && unwrapProgress < 0.02f -> {
                    3.4f * sin(offerProgress.coerceIn(0f, 1f) * Math.PI.toFloat()) +
                        idleHeadBreath * offerProgress
                }
                unwrapProgress in 0.02f..0.995f -> {
                    10.5f * sin(unwrapProgress * Math.PI.toFloat())
                }
                unwrapProgress >= 0.995f -> {
                    val switchGesture =
                        if (modeSwitchAgeSeconds in 0f..1.65f) {
                            val uSwitch = (modeSwitchAgeSeconds / 1.65f).coerceIn(0f, 1f)
                            when (snowMode) {
                                SnowMode.HEART -> {
                                    // 0..0.45: look down at crystal dome gathering stardust; 0.45..1.0: lift eyes warmly to user
                                    if (uSwitch < 0.45f) {
                                        7.8f * sin((uSwitch / 0.45f) * Math.PI.toFloat())
                                    } else {
                                        val nodT = ((uSwitch - 0.45f) / 0.55f).coerceIn(0f, 1f)
                                        2.2f * sin(nodT * Math.PI.toFloat())
                                    }
                                }
                                SnowMode.RISE -> {
                                    // 0..0.28: glance at globe vortex; 0.28..1.0: follow rising snow slightly upward then meet user
                                    if (uSwitch < 0.28f) {
                                        5.6f * sin((uSwitch / 0.28f) * Math.PI.toFloat())
                                    } else {
                                        val upT = ((uSwitch - 0.28f) / 0.72f).coerceIn(0f, 1f)
                                        -5.8f * sin(upT * Math.PI.toFloat())
                                    }
                                }
                                SnowMode.FALL -> {
                                    // Gentle glance down as snow settles back around the room
                                    5.2f * sin(uSwitch * Math.PI.toFloat()) * (1f - 0.3f * uSwitch)
                                }
                            }
                        } else {
                            0f
                        }
                    switchGesture + idleHeadBreath
                }
                else -> 0f
            }

        val warmTiltBias =
            when {
                unwrapProgress >= 0.95f && snowMode == SnowMode.HEART -> 2.8f
                unwrapProgress >= 0.95f && snowMode == SnowMode.RISE -> -1.4f
                else -> 0f
            }
        val headRollDeg = warmTiltBias + 1.15f * sin(timeSeconds * 0.88f) + 0.55f * cos(timeSeconds * 0.51f)
        headPivot.components.get<TransformComponent>()?.setEulerAngles(
            EulerAngles(currentHeadPitchDeg + gazeReactionPitch, currentHeadYawDeg, headRollDeg)
        )
        hatTipPivot.components.get<TransformComponent>()?.setEulerAngles(
            EulerAngles(0f, 0f, -6f * sin(stridePhase) * strideWeight - currentHeadYawDeg * 0.25f)
        )

        // Torso gentle bow & arm extension presenting the gift box toward the user
        val clampedOffer = offerProgress.coerceIn(0f, 1f)
        val easedOffer = clampedOffer * clampedOffer * (3f - 2f * clampedOffer)
        val torsoBowDeg = 5.5f * sin(easedOffer * Math.PI.toFloat())
        torsoPivot.components.get<TransformComponent>()?.setEulerAngles(
            EulerAngles(torsoBowDeg, sin(stridePhase) * 3.5f * strideWeight, 0f)
        )

        val armLiftDeg = -18f * easedOffer
        leftArmPivot.components.get<TransformComponent>()
            ?.setEulerAngles(EulerAngles(armLiftDeg, 0f, 0f))
        rightArmPivot.components.get<TransformComponent>()
            ?.setEulerAngles(EulerAngles(armLiftDeg, 0f, 0f))

        // Record latest skeletal override targets for AnimationEvents.PostSystemUpdate
        latestClampedWalk = clampedWalk
        latestEasedOffer = easedOffer
        latestTorsoBowDeg = torsoBowDeg
        latestJollyNodDeg = gazeReactionPitch
        latestHeadRollDeg = headRollDeg
        latestStridePhase = stridePhase
        latestStrideWeight = strideWeight
        latestBreathingY = breathingY

        var activeBoxX = 0f
        var activeBoxY = 0.998f
        var activeBoxZ = 0.346f

        if (showGirl) {
            // Lowered ~2.4cm & extended 1.6cm forward so the risen crystal dome leaves comfortable
            // breathing room below her chin & receives warm upward candlelight on collar and face.
            val handCarryBobY = girlHipHeight(latestGirlWalkPhase, latestGirlWalkWeight, breathingY) * (TARGET_GIRL_HEIGHT / 1.568f)
            val boxX = -0.020f * (1f - latestGirlWalkWeight) - 0.016f * cos(latestGirlWalkPhase) * latestGirlWalkWeight
            val boxY = (0.978f + 0.020f * easedOffer) + handCarryBobY
            val boxZ = (0.274f + 0.072f * easedOffer)
            val eyeAboveBox = (userHeadInDoorSpace.y - boxY).coerceIn(0.05f, 0.75f)
            val presentationTiltDeg = (7.5f + 2.5f * (eyeAboveBox / 0.75f)) * easedOffer
            val organicRollDeg = -1.1f * easedOffer
            activeBoxX = boxX
            activeBoxY = boxY
            activeBoxZ = boxZ

            giftHolderPivot.components.get<TransformComponent>()?.apply {
                setPosition(Vector3(boxX, boxY, boxZ))
                setEulerAngles(EulerAngles(presentationTiltDeg, 0f, organicRollDeg))
            }
            applyGirlSkeletonPose()
        } else if (usingCustomSanta) {
            // ChatGPT v2 refinements:
            // - Lowered 4.2cm & extended forward 6.2cm to open a clean 8cm red-velvet gap below white beard
            // - Cradled at left/right lower corners with slight 1.5cm organic L/R hand asymmetry
            // - Dynamic 8.5°..10.5° presentation tilt aiming lid & golden bow toward user's eye height!
            val handCarryBobY = bodyBobY * 0.45f + breathingY * 0.5f
            val boxX = -0.005f * easedOffer
            val boxY = (0.982f + 0.040f * easedOffer) * BODY_PROPORTION_SCALE + handCarryBobY
            val boxZ = (0.425f + 0.065f * easedOffer) * BODY_PROPORTION_SCALE
            val eyeAboveBox = (userHeadInDoorSpace.y - boxY).coerceIn(0.05f, 0.75f)
            val presentationTiltDeg = (8.0f + 2.8f * (eyeAboveBox / 0.75f)) * easedOffer
            val organicRollDeg = -1.3f * easedOffer
            activeBoxX = boxX
            activeBoxY = boxY
            activeBoxZ = boxZ

            giftHolderPivot.components.get<TransformComponent>()?.apply {
                setPosition(Vector3(boxX, boxY, boxZ))
                setEulerAngles(EulerAngles(presentationTiltDeg, 0f, organicRollDeg))
            }
            // When walk playback is paused (standing greeting), also apply pose directly so live
            // HMD eye-contact and gift offering stay 90fps responsive even without active clips.
            if (!isWalking) {
                applyCustomSkeletonPostUpdate()
            }
        } else {
            activeBoxY = 0.92f + 0.03f * easedOffer
            activeBoxZ = 0.34f + 0.13f * easedOffer
            giftHolderPivot.components.get<TransformComponent>()?.setPosition(
                Vector3(0f, 0.14f + 0.03f * easedOffer, 0.34f + 0.13f * easedOffer)
            )
        }

        // Sparse twinkling bow stardust motes (0.9..1.3s fade cycle, 5-9cm above bow, zero box occlusion!)
        val showBowSparkles = giftReadyGlow && unwrapProgress <= 0.01f
        inviteSparkleMotes.forEachIndexed { idx, mote ->
            val mat = inviteSparkleMaterials[idx]
            if (showBowSparkles) {
                val period = 0.95f + (idx % 4) * 0.14f
                val phase = (timeSeconds / period + idx * 0.37f) * (Math.PI * 2.0).toFloat()
                val alpha = (0.15f + 0.75f * (0.5f + 0.5f * sin(phase))).coerceIn(0f, 0.9f)
                val angle = idx * (Math.PI * 2.0 / inviteSparkleMotes.size) + timeSeconds * 0.55f
                val radius = 0.052f + (idx % 3) * 0.016f
                val mx = cos(angle).toFloat() * radius
                val mz = sin(angle).toFloat() * radius
                val my = 0.145f + (idx % 3) * 0.018f + 0.008f * sin(phase * 0.5f)
                mote.components.get<TransformComponent>()?.setPosition(Vector3(mx, my, mz))
                mat.setBaseColor(Color4(1.0f, 0.93f, 0.56f, alpha))
            } else {
                mat.setBaseColor(Color4(1.0f, 0.93f, 0.56f, 0.0f))
            }
        }

        // Gift unwrap animation: hollow lid flips open, warm magic light spills from hollow velvet
        // cavity, and the enchanted Christmas Crystal Snow-Globe rises and gently rotates!
        val clampedUnwrap = unwrapProgress.coerceIn(0f, 1f)
        val easedUnwrap = 1f - (1f - clampedUnwrap) * (1f - clampedUnwrap)
        // Lift the loose lid, sweep it sideways and shrink it before the globe rises.
        val lift = (clampedUnwrap / 0.66f).coerceIn(0f, 1f)
        val slide = lift * lift * (3f - 2f * lift)
        val shrink = ((lift - 0.32f) / 0.68f).coerceIn(0f, 1f)
        val size = 1f - shrink * shrink * (3f - 2f * shrink)
        giftLidPivot.enabled = lift < 1f
        giftLidPivot.components.get<TransformComponent>()?.apply {
            setPosition(Vector3(0.26f * slide, 0.084f + 0.085f * sin(2.25f * lift), -0.105f * size))
            setScaleVector(Vector3(size.coerceAtLeast(0.001f)))
            setEulerAngles(EulerAngles(-8f * slide, 12f * slide, -23f * slide))
        }
        var globeCenterOffsetY = 0.12f
        if (clampedUnwrap > 0.01f) {
            val rise = ((clampedUnwrap - 0.35f) / 0.65f).coerceIn(0f, 1f)
            val globeProgress = rise * rise * (3f - 2f * rise)

            // Smoothly shift the single snow-globe PointLight upward out of the box rim and adapt its
            // color temperature while protecting warm healthy skin tones on hands, collar, and face!
            val (targetR, targetG, targetB) =
                when (snowMode) {
                    SnowMode.FALL -> Triple(1.0f, 0.84f, 0.46f)
                    SnowMode.HEART -> Triple(1.0f, 0.79f, 0.52f)
                    SnowMode.RISE -> Triple(0.90f, 0.93f, 1.0f)
                }
            val colorRate = (dtSeconds * 3.2f).coerceIn(0.03f, 1f)
            lightColorR += (targetR - lightColorR) * colorRate
            lightColorG += (targetG - lightColorG) * colorRate
            lightColorB += (targetB - lightColorB) * colorRate

            val modeBoost =
                when (snowMode) {
                    SnowMode.HEART -> 1.15f
                    SnowMode.RISE -> 1.05f
                    SnowMode.FALL -> 1.0f
                }
            giftInteriorLightEntity.components.get<TransformComponent>()?.setPosition(
                Vector3(0f, 0.055f + 0.112f * globeProgress, -0.024f * globeProgress)
            )
            giftInteriorLight?.apply {
                color = Color4(lightColorR, lightColorG, lightColorB, 1f)
                intensity = 1720f * modeBoost * easedUnwrap * (0.94f + 0.06f * sin(timeSeconds * 2.6f))
            }
            giftInteriorGlowMat?.setBaseColor(
                Color4(lightColorR, lightColorG, lightColorB, 0.52f * easedUnwrap)
            )

            blessingStarGroup.enabled = true
            val globeRiseY = -0.02f + 0.142f * globeProgress + 0.004f * sin(timeSeconds * 2.1f)
            globeCenterOffsetY = globeRiseY + 0.048f
            blessingStarGroup.components.get<TransformComponent>()?.apply {
                setPosition(Vector3(0f, globeRiseY, 0.01f))
                setEulerAngles(EulerAngles(0f, timeSeconds * 24f, 0f))
                setScaleVector(Vector3(0.32f + 0.68f * globeProgress))
            }
            // Swirling miniature snow inside the crystal dome
            globeSnowflakes.forEachIndexed { idx, flake ->
                val a = timeSeconds * (1.25f + (idx % 3) * 0.32f) + idx * 0.92f
                val r = 0.018f + (idx % 4) * 0.0105f
                val fy =
                    if (snowMode == SnowMode.RISE) {
                        0.014f + ((idx * 0.019f + timeSeconds * 0.024f) % 0.072f)
                    } else {
                        0.084f - ((idx * 0.019f + timeSeconds * 0.020f) % 0.070f)
                    }
                flake.components.get<TransformComponent>()?.setPosition(
                    Vector3(cos(a).toFloat() * r, fy, sin(a).toFloat() * r)
                )
            }
            // Exterior spiraling golden fairy-light stardust with gentle vertical drift & breathing scale
            stardustOrbs.forEachIndexed { idx, orb ->
                val life = ((timeSeconds * 0.22f + idx / 12f) % 1f)
                val angle = timeSeconds * 1.35f + idx * (Math.PI * 2.0 / stardustOrbs.size)
                val radius = (0.078f + 0.048f * life + (idx % 3) * 0.014f) * easedUnwrap
                val ox = cos(angle).toFloat() * radius
                val oz = sin(angle).toFloat() * radius
                val oy = -0.008f + 0.125f * life + sin(timeSeconds * 2.1f + idx) * 0.010f
                val fade = sin(life * Math.PI.toFloat()).coerceIn(0.12f, 1f)
                val baseOrbScale =
                    when (idx % 3) {
                        0 -> 1.28f
                        1 -> 0.85f
                        else -> 0.52f
                    }
                orb.components.get<TransformComponent>()?.apply {
                    setPosition(Vector3(ox, oy, oz))
                    setScaleVector(Vector3((baseOrbScale * fade).coerceAtLeast(0.05f)))
                }
            }
        } else {
            giftInteriorLight?.intensity = 0f
            giftInteriorGlowMat?.setBaseColor(Color4(1.0f, 0.82f, 0.36f, 0.0f))
            blessingStarGroup.enabled = false
        }

        // Compute exact 3D crystal snow-globe dome position in PortalDoorRig local space
        val bodyYawRad = Math.toRadians(currentBodyYawDeg.toDouble())
        val cosB = cos(bodyYawRad).toFloat()
        val sinB = sin(bodyYawRad).toFloat()
        val localGz = activeBoxZ + 0.01f
        globePositionInDoorSpace =
            Vector3(
                currentPos.x + activeBoxX * cosB + localGz * sinB,
                currentPos.y + activeBoxY + globeCenterOffsetY,
                currentPos.z - activeBoxX * sinB + localGz * cosB,
            )

        applyRootTransform()
    }

    private fun applyRootTransform() {
        root.components.get<TransformComponent>()?.apply {
            setPosition(currentPos)
            setEulerAngles(EulerAngles(0f, currentBodyYawDeg, 0f))
        }
    }

    override fun close() {
        runCatching { customPostUpdateSub?.cancel() }
        customPostUpdateSub = null
        customWalkPlayback?.let {
            runCatching {
                if (it.valid) it.stop()
                it.close()
            }
        }
        customWalkPlayback = null
        runCatching { customWalkRepeatedAnim?.close() }
        customWalkRepeatedAnim = null
        runCatching { customSkinnedMesh?.components?.remove(SkeletonPoseComponent::class.java) }
        customPoseComponent = null
        girlSkinnedMeshes.forEach { skinned ->
            runCatching { skinned.components.remove(SkeletonPoseComponent::class.java) }
        }
        girlSkinnedMeshes.clear()
        girlPoseComponents.clear()
        girlResolvedJoints.clear()
        girlBindHipsPositions.clear()
        runCatching { root.destroy(true) }
        ownedResources.forEach { res -> runCatching { res.close() } }
        ownedResources.clear()
    }

    companion object {
        private const val TAG = "SantaCharacterRig"
        const val START_OUTSIDE_Z = -1.55f
        private const val TARGET_SANTA_HEIGHT = 1.78f
        private const val TARGET_GIRL_HEIGHT = 1.66f
        private const val BODY_PROPORTION_SCALE = TARGET_SANTA_HEIGHT / 1.80f

        private val GIRL_LEFT_FINGER_1 = listOf("J_Bip_L_Index1", "J_Bip_L_Middle1", "J_Bip_L_Ring1", "J_Bip_L_Little1")
        private val GIRL_LEFT_FINGER_2 = listOf("J_Bip_L_Index2", "J_Bip_L_Middle2", "J_Bip_L_Ring2", "J_Bip_L_Little2")
        private val GIRL_RIGHT_FINGER_1 = listOf("J_Bip_R_Index1", "J_Bip_R_Middle1", "J_Bip_R_Ring1", "J_Bip_R_Little1")
        private val GIRL_RIGHT_FINGER_2 = listOf("J_Bip_R_Index2", "J_Bip_R_Middle2", "J_Bip_R_Ring2", "J_Bip_R_Little2")

        private val GIRL_CANONICAL_JOINTS = listOf(
            "J_Bip_C_Hips",
            "J_Bip_C_Spine",
            "J_Bip_C_Chest",
            "J_Bip_C_UpperChest",
            "J_Bip_C_Neck",
            "J_Bip_C_Head",
            "J_Bip_L_UpperLeg",
            "J_Bip_L_LowerLeg",
            "J_Bip_L_Foot",
            "J_Bip_R_UpperLeg",
            "J_Bip_R_LowerLeg",
            "J_Bip_R_Foot",
            "J_Bip_L_Shoulder",
            "J_Bip_L_UpperArm",
            "J_Bip_L_LowerArm",
            "J_Bip_L_Hand",
            "J_Bip_L_Thumb1",
            "J_Bip_L_Thumb2",
            "J_Bip_R_Shoulder",
            "J_Bip_R_UpperArm",
            "J_Bip_R_LowerArm",
            "J_Bip_R_Hand",
            "J_Bip_R_Thumb1",
            "J_Bip_R_Thumb2",
        ) + GIRL_LEFT_FINGER_1 + GIRL_LEFT_FINGER_2 + GIRL_RIGHT_FINGER_1 + GIRL_RIGHT_FINGER_2

        // Verified 2-bone IK inward-cupping arm/hand poses for Santa Girl (`santa_girl.glb`):
        // Palms face inward & upward hugging the left/right lower box edges (fingertips curve inward).
        private val GIRL_CARRY_L_UA = Quat(0.19647f, -0.14283f, 0.60418f, 0.75892f).normalize()
        private val GIRL_CARRY_L_LA = Quat(0.23463f, -0.11367f, 0.27163f, 0.92641f).normalize()
        private val GIRL_CARRY_L_HAND = Quat(-0.10348f, -0.34432f, 0.18128f, 0.91535f).normalize()
        private val GIRL_CARRY_R_UA = Quat(0.19844f, 0.15522f, -0.61610f, 0.74629f).normalize()
        private val GIRL_CARRY_R_LA = Quat(0.23659f, 0.09407f, -0.22764f, 0.93987f).normalize()
        private val GIRL_CARRY_R_HAND = Quat(-0.09474f, 0.35580f, -0.20540f, 0.90677f).normalize()

        private val GIRL_OFFER_L_UA = Quat(0.24263f, -0.26414f, 0.60979f, 0.70676f).normalize()
        private val GIRL_OFFER_L_LA = Quat(0.30016f, -0.04933f, 0.13430f, 0.94310f).normalize()
        private val GIRL_OFFER_L_HAND = Quat(-0.08511f, -0.30142f, 0.22522f, 0.92259f).normalize()
        private val GIRL_OFFER_R_UA = Quat(0.24025f, 0.25924f, -0.61161f, 0.70782f).normalize()
        private val GIRL_OFFER_R_LA = Quat(0.29651f, 0.04748f, -0.13317f, 0.94451f).normalize()
        private val GIRL_OFFER_R_HAND = Quat(-0.08415f, 0.30758f, -0.22889f, 0.91974f).normalize()

        private val LOWER_BODY_JOINTS = listOf(
            "Hips",
            "LeftUpLeg",
            "LeftLeg",
            "LeftFoot",
            "LeftToeBase",
            "RightUpLeg",
            "RightLeg",
            "RightFoot",
            "RightToeBase",
        )
        private val SPINE_JOINTS = listOf("Spine02", "Spine01", "Spine")
        private val CANONICAL_JOINTS =
            LOWER_BODY_JOINTS + SPINE_JOINTS + listOf(
                "LeftShoulder",
                "LeftArm",
                "LeftForeArm",
                "LeftHand",
                "RightShoulder",
                "RightArm",
                "RightForeArm",
                "RightHand",
                "neck",
                "Head",
            )

        // Natural contrapposto grounded standing pose (Right foot +7.5cm forward, Hips shifted 2cm
        // toward right support leg, both boot soles within 0.6mm of real floor y = 0.0m):
        private val AUTHORED_REST_HIPS_POS = Vector3(-2.05f, 93.92f, -1.7324f)
        private val AUTHORED_REST_ROTATIONS = mapOf(
            "Hips" to Quat(-0.016477f, -0.005360f, 0.007513f, 0.999822f).normalize(),
            "LeftUpLeg" to Quat(0.994440f, 0.078325f, 0.067086f, 0.021299f).normalize(),
            "LeftLeg" to Quat(0.113704f, -0.062458f, 0.071534f, 0.988966f).normalize(),
            "LeftFoot" to Quat(-0.310198f, 0.202592f, -0.224053f, 0.901407f).normalize(),
            "LeftToeBase" to Quat(0.193840f, 0.798660f, -0.392261f, 0.413159f).normalize(),
            "RightUpLeg" to Quat(0.990860f, -0.055549f, -0.076344f, 0.096342f).normalize(),
            "RightLeg" to Quat(0.121625f, 0.045095f, -0.055790f, 0.989981f).normalize(),
            "RightFoot" to Quat(-0.276413f, -0.155809f, 0.208214f, 0.925185f).normalize(),
            "RightToeBase" to Quat(0.178668f, -0.817641f, 0.399011f, 0.374609f).normalize(),
            "Spine02" to Quat(0f, 0f, 0f, 1f),
            "Spine01" to Quat(0f, 0f, 0f, 1f),
            "Spine" to Quat(-0.000154f, -0.007308f, -0.007550f, 0.999945f).normalize(),
            "neck" to Quat(0f, 0f, 0f, 1f),
            "Head" to Quat(0.036951f, -0.020164f, -0.021821f, 0.998875f).normalize(),
        )

        // ChatGPT v2 wide-elbow lower-corner cradle ("掌根托底＋手指包住左右下角"):
        // Elbows released +4.3cm outward (x ≈ ±0.335m) outside red coat silhouette, forearm carries
        // 68% of supination (<11° gentle wrist angle), exposing >50% of both white gloves framing
        // the left & right lower corners of the gift box with 1.6cm organic R/L height asymmetry:
        private val CARRY_LEFT_ARM = Quat(-0.41123f, 0.31491f, -0.34966f, 0.78068f).normalize()
        private val CARRY_LEFT_FOREARM = Quat(0.04995f, -0.04791f, -0.56081f, 0.82505f).normalize()
        private val CARRY_LEFT_HAND = Quat(0.08793f, -0.37048f, -0.04444f, 0.92360f).normalize()
        private val CARRY_RIGHT_ARM = Quat(-0.39943f, -0.32686f, 0.36734f, 0.77375f).normalize()
        private val CARRY_RIGHT_FOREARM = Quat(0.05188f, 0.11106f, 0.56484f, 0.81605f).normalize()
        private val CARRY_RIGHT_HAND = Quat(0.08267f, 0.35290f, 0.04847f, 0.93074f).normalize()

        private val OFFER_LEFT_ARM = Quat(-0.36675f, 0.27243f, -0.40979f, 0.78953f).normalize()
        private val OFFER_LEFT_FOREARM = Quat(0.07438f, -0.09878f, -0.54336f, 0.83034f).normalize()
        private val OFFER_LEFT_HAND = Quat(0.09189f, -0.38329f, -0.03530f, 0.91837f).normalize()
        private val OFFER_RIGHT_ARM = Quat(-0.34668f, -0.28305f, 0.43048f, 0.78383f).normalize()
        private val OFFER_RIGHT_FOREARM = Quat(0.07962f, 0.16513f, 0.54489f, 0.81822f).normalize()
        private val OFFER_RIGHT_HAND = Quat(0.08396f, 0.36797f, 0.03460f, 0.92539f).normalize()
    }
}
