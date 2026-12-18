package com.example.santadoormr.pa7c92e14.scene

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 360-degree immersive Christmas Eve celebration atmosphere that wraps the user's real room
 * when Santa's hollow gift box is opened:
 * - Smoothly dims the surrounding real room with an enclosing midnight-blue twilight veil so the
 *   warm golden light from the opened gift & snow-globe becomes the glowing focal point.
 * - Surrounds the user in 360° with gently swirling snowflakes, rising warm golden fairy-light
 *   bokeh orbs, and twinkling overhead holiday starlight.
 */
class ChristmasAtmosphereRig : AutoCloseable {

    private val snowCount = 64
    private val magic = SnowMagic(snowCount)
    private val ownedResources = mutableListOf<Resource>()

    val root = Entity().apply {
        setName("Christmas360AtmosphereRoot")
        components.set(TransformComponent())
        enabled = false
    }

    private data class SnowParticle(
        val entity: Entity,
        val doorSlotX: Float,
        val doorSlotY: Float,
        val lifeOffset: Float,
        val streamSpeed: Float,
        val maxReach: Float,
        val fanSlope: Float,
        val loftSlope: Float,
        val dropDepth: Float,
        val driftPhase: Float,
        val scale: Float,
    )

    private data class FairyOrb(
        val entity: Entity,
        val doorSlotX: Float,
        val doorSlotY: Float,
        val lifeOffset: Float,
        val streamSpeed: Float,
        val maxReach: Float,
        val fanSlope: Float,
        val riseHeight: Float,
        val phase: Float,
        val scale: Float,
    )

    private val twilightVeilMat: UnlitMaterial
    private val snowMat: UnlitMaterial
    private val snowAccentMat: UnlitMaterial
    private val snowSoftHaloMat: UnlitMaterial
    private val warmGoldOrbMat: UnlitMaterial
    private val amberOrbMat: UnlitMaterial

    private val snowParticles = mutableListOf<SnowParticle>()
    private val fairyOrbs = mutableListOf<FairyOrb>()

    private var currentIntensity = 0f

    init {
        twilightVeilMat = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.02f, 0.04f, 0.12f, 0.0f))
            }
        )
        // 3 luminous jewel tiers for the 64 magic snow particles:
        // Use TRANSPARENT on pinpoint cores so saturated starlight stays vivid against bright sunlit MR walls,
        // paired with a soft low-alpha additive bokeh halo tier so zero particles look like flat paper coins.
        snowMat = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.96f, 0.98f, 1.0f, 0.0f))
            }
        )
        snowAccentMat = own(
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(1.0f, 0.92f, 0.72f, 0.0f))
            }
        )
        snowSoftHaloMat = own(
            UnlitMaterial.create(BlendingMode.ADD).apply {
                setBaseColor(Color4(0.92f, 0.95f, 1.0f, 0.0f))
            }
        )
        warmGoldOrbMat = own(
            UnlitMaterial.create(BlendingMode.ADD).apply {
                setBaseColor(Color4(1.0f, 0.86f, 0.44f, 0.0f))
            }
        )
        amberOrbMat = own(
            UnlitMaterial.create(BlendingMode.ADD).apply {
                setBaseColor(Color4(1.0f, 0.68f, 0.28f, 0.0f))
            }
        )

        buildTwilightDimmingEnclosure()
        buildDoorwaySnowStreamParticles()
        buildDoorwayWarmLanternOrbs()
    }

    private fun <T : Resource> own(res: T): T {
        ownedResources.add(res)
        return res
    }

    private fun part(
        mesh: MeshResource,
        material: Material,
        pos: Vector3 = Vector3.ZERO,
        euler: EulerAngles = EulerAngles(0f, 0f, 0f),
        scale: Vector3 = Vector3(1f, 1f, 1f),
    ): Entity =
        Entity().apply {
            components.set(
                TransformComponent().apply {
                    setPosition(pos)
                    setEulerAngles(euler)
                    setScaleVector(scale)
                }
            )
            components.set(ModelComponent(mesh, material))
        }

    /**
     * 6 inward-facing translucent midnight-blue planes forming a 6.4m cube around the room,
     * smoothly darkening the user's real passthrough environment into a cozy Christmas Eve twilight
     * while leaving Santa & the glowing gift box bright in the foreground!
     */
    private fun buildTwilightDimmingEnclosure() {
        // Exact non-overlapping 7.2m cube centered at y = 1.2m so there are ZERO double-blended
        // alpha seam stripes anywhere in the 360-degree room!
        val d = 3.6f
        val size = d * 2f
        val cy = 1.2f
        val wallMesh = own(MeshResource.createPlane(size, size))

        val panels = listOf(
            Pair(Vector3(0f, cy, -d), EulerAngles(0f, 0f, 0f)),
            Pair(Vector3(0f, cy, d), EulerAngles(0f, 180f, 0f)),
            Pair(Vector3(-d, cy, 0f), EulerAngles(0f, 90f, 0f)),
            Pair(Vector3(d, cy, 0f), EulerAngles(0f, -90f, 0f)),
            Pair(Vector3(0f, cy + d, 0f), EulerAngles(90f, 0f, 0f)),
            Pair(Vector3(0f, cy - d, 0f), EulerAngles(-90f, 0f, 0f)),
        )
        panels.forEach { (pos, rot) ->
            root.addChild(part(wallMesh, twilightVeilMat, pos = pos, euler = rot))
        }
    }

    /**
     * 64 snowflakes born strictly inside the open portal doorway aperture (0.92m x 2.08m) so they
     * visibly fly out from the virtual North Pole night sky into the user's real living room!
     */
    private fun buildDoorwaySnowStreamParticles() {
        val flakeMesh = own(MeshResource.createSphere(0.0073f))
        val count = snowCount
        for (i in 0 until count) {
            val s1 = ((i * 73 + 19) % 97) / 97f
            val s2 = ((i * 41 + 7) % 89) / 89f
            val s3 = ((i * 59 + 31) % 83) / 83f
            val s4 = ((i * 83 + 13) % 101) / 101f

            // Strictly within open doorway frame [-0.38m, +0.38m] x [0.48m, 1.96m] at birth
            val doorSlotX = (s1 - 0.5f) * 0.76f
            val doorSlotY = 0.48f + s2 * 1.48f
            val lifeOffset = (i * 0.61803395f) % 1f
            val streamSpeed = 0.165f + (i % 5) * 0.024f
            val maxReach = 2.15f + s3 * 1.30f
            // Outward wind cone dispersion once clear of the doorway threshold into the real room
            val fanSlope = (doorSlotX / 0.38f) * 0.44f + (s4 - 0.5f) * 0.38f
            val loftSlope = if (doorSlotY > 1.35f) (0.06f + 0.16f * s3) else (-0.04f + 0.08f * s3)
            val dropDepth = 0.48f + s4 * 0.72f

            val scale =
                when {
                    i % 8 == 0 -> 1.38f
                    i % 3 == 1 -> 1.02f
                    else -> 0.72f
                }
            val particleMat =
                when {
                    i % 8 == 0 -> snowSoftHaloMat
                    i % 3 == 1 -> snowAccentMat
                    else -> snowMat
                }
            val e = part(
                flakeMesh,
                particleMat,
                pos = Vector3(doorSlotX, doorSlotY, -1.5f),
                scale = Vector3(scale),
            )
            root.addChild(e)
            snowParticles.add(
                SnowParticle(
                    entity = e,
                    doorSlotX = doorSlotX,
                    doorSlotY = doorSlotY,
                    lifeOffset = lifeOffset,
                    streamSpeed = streamSpeed,
                    maxReach = maxReach,
                    fanSlope = fanSlope,
                    loftSlope = loftSlope,
                    dropDepth = dropDepth,
                    driftPhase = i * 0.71f,
                    scale = scale,
                )
            )
        }
    }

    /**
     * Subtle warm golden porch-lantern embers drifting out through the open doorway on the winter draft
     * (replaces static 360-degree wall/ceiling dots so ALL magic enters physically from the portal door!).
     */
    private fun buildDoorwayWarmLanternOrbs() {
        val orbMesh = own(MeshResource.createSphere(0.015f))
        val mats = listOf(warmGoldOrbMat, amberOrbMat)
        val count = 16
        for (i in 0 until count) {
            val s1 = ((i * 67 + 11) % 89) / 89f
            val s2 = ((i * 43 + 23) % 79) / 79f
            val s3 = ((i * 53 + 7) % 71) / 71f
            val doorSlotX = (s1 - 0.5f) * 0.72f
            val doorSlotY = 0.42f + s2 * 1.36f
            val lifeOffset = (i * 0.61803395f + 0.27f) % 1f
            val streamSpeed = 0.11f + (i % 4) * 0.022f
            val maxReach = 1.85f + s3 * 1.15f
            val fanSlope = (doorSlotX / 0.36f) * 0.48f + (s2 - 0.5f) * 0.28f
            val riseHeight = 0.22f + s3 * 0.38f
            val scale = 0.58f + (i % 3) * 0.26f
            val e = part(
                orbMesh,
                mats[i % mats.size],
                pos = Vector3(doorSlotX, doorSlotY, -1.5f),
                scale = Vector3(scale),
            )
            root.addChild(e)
            fairyOrbs.add(
                FairyOrb(
                    entity = e,
                    doorSlotX = doorSlotX,
                    doorSlotY = doorSlotY,
                    lifeOffset = lifeOffset,
                    streamSpeed = streamSpeed,
                    maxReach = maxReach,
                    fanSlope = fanSlope,
                    riseHeight = riseHeight,
                    phase = i * 0.93f,
                    scale = scale,
                )
            )
        }
    }

    /**
     * Updates the 360-degree Christmas atmosphere centered on the user's room position.
     * @param targetIntensity `0f` during normal scanning/greeting, smoothly ramping to `1f` when
     *                        the hollow gift box is opened!
     */
    fun update(
        mode: SnowMode,
        globeScenePos: Vector3,
        doorPosition: Vector3,
        doorYawDeg: Float,
        targetIntensity: Float,
        centerXZ: Vector3,
        floorY: Float,
        dtSeconds: Float,
        timeSeconds: Float,
    ) {
        magic.advance(mode, dtSeconds)
        val clampedTarget = targetIntensity.coerceIn(0f, 1f)
        val rate = if (clampedTarget > currentIntensity) 0.95f else 2.2f
        currentIntensity += (clampedTarget - currentIntensity) * (dtSeconds * rate).coerceIn(0.02f, 1f)
        if (currentIntensity < 0.005f && clampedTarget <= 0.001f) {
            currentIntensity = 0f
            root.enabled = false
            return
        }

        root.enabled = true
        root.components.get<TransformComponent>()?.setPosition(
            Vector3(centerXZ.x, floorY, centerXZ.z)
        )

        val ease = currentIntensity * currentIntensity * (3f - 2f * currentIntensity)

        // 1. Cozy midnight-blue twilight room dimming (0.55 alpha enhances starlight contrast against bright MR walls)
        twilightVeilMat.setBaseColor(Color4(0.02f, 0.04f, 0.13f, 0.55f * ease))
        val heart = magic.heart
        val rise = magic.rise
        val magicWeight = (heart + rise).coerceIn(0f, 1f)
        val drift = (1f - magicWeight).coerceAtLeast(0f)

        // High-contrast jewel palette per mode:
        // - FALL: crisp silver-white snow + subtle champagne glints
        // - HEART: rich luminous amber-gold + warm rose-gold shimmer
        // - RISE: vivid cerulean ice-cyan intertwined with warm champagne-gold globe sparks
        snowMat.setBaseColor(
            Color4(
                0.96f * drift + 1.00f * heart + 0.22f * rise,
                0.98f * drift + 0.85f * heart + 0.86f * rise,
                1.00f * drift + 0.28f * heart + 1.00f * rise,
                (0.86f * drift + 0.96f * heart + 0.95f * rise) * ease,
            )
        )
        snowAccentMat.setBaseColor(
            Color4(
                0.99f * drift + 1.00f * heart + 1.00f * rise,
                0.93f * drift + 0.70f * heart + 0.86f * rise,
                0.82f * drift + 0.24f * heart + 0.44f * rise,
                (0.78f * drift + 0.94f * heart + 0.92f * rise) * ease,
            )
        )
        snowSoftHaloMat.setBaseColor(
            Color4(
                0.92f * drift + 1.00f * heart + 0.42f * rise,
                0.95f * drift + 0.80f * heart + 0.88f * rise,
                1.00f * drift + 0.38f * heart + 1.00f * rise,
                (0.32f * drift + 0.42f * heart + 0.44f * rise) * ease,
            )
        )
        // Soften doorway warm lantern embers during HEART / RISE so the crystal globe magic holds clean focus
        val ambientDim = 1f - 0.58f * magicWeight
        warmGoldOrbMat.setBaseColor(Color4(1.0f, 0.86f, 0.44f, 0.42f * ease * ambientDim))
        amberOrbMat.setBaseColor(Color4(1.0f, 0.68f, 0.28f, 0.34f * ease * ambientDim))

        // 2. Doorway basis (for snow blowing physically out of the open portal door into the real room)
        //    and live 3D crystal snow-globe basis (for HEART & RISE formations).
        val doorRelX = doorPosition.x - centerXZ.x
        val doorRelZ = doorPosition.z - centerXZ.z
        val doorYawRad = Math.toRadians(doorYawDeg.toDouble())
        val doorInwardX = sin(doorYawRad).toFloat()
        val doorInwardZ = cos(doorYawRad).toFloat()
        val doorRightX = cos(doorYawRad).toFloat()
        val doorRightZ = -sin(doorYawRad).toFloat()

        val globeRelX = globeScenePos.x - centerXZ.x
        val globeRelY = (globeScenePos.y - floorY).coerceIn(0.45f, 1.85f)
        val globeRelZ = globeScenePos.z - centerXZ.z

        var awayX = globeRelX
        var awayZ = globeRelZ
        var awayLen = kotlin.math.sqrt(awayX * awayX + awayZ * awayZ)
        if (awayLen < 0.05f) {
            awayX = doorRelX
            awayZ = doorRelZ
            awayLen = kotlin.math.sqrt(awayX * awayX + awayZ * awayZ).coerceAtLeast(0.01f)
        }
        val fx = awayX / awayLen
        val fz = awayZ / awayLen
        val rxAxis = -fz
        val rzAxis = fx

        snowParticles.forEachIndexed { i, p ->
            // Portal-to-room wind plume: born inside the open doorway (-0.14m), streaming & fanning out into the real room!
            val u = ((p.lifeOffset + timeSeconds * p.streamSpeed) % 1f)
            val dForward = -0.14f + u * p.maxReach
            val roomClear = (dForward - 0.03f).coerceAtLeast(0f)
            val roomSpread = (roomClear * 0.55f).coerceAtMost(1f)
            val gustX = sin(timeSeconds * 1.15f + p.driftPhase + u * 4.4f) * (0.025f + 0.14f * roomSpread)
            val gustY = cos(timeSeconds * 0.95f + p.driftPhase * 1.3f + u * 3.6f) * (0.020f + 0.08f * roomSpread)
            val dLat = p.doorSlotX + p.fanSlope * roomClear + gustX
            val dHeight = (p.doorSlotY + p.loftSlope * roomClear - p.dropDepth * u * u + gustY).coerceAtLeast(0.06f)

            val birthIn = (u / 0.08f).coerceIn(0.08f, 1f)
            val roomMelt = ((1f - u) / 0.28f).coerceIn(0f, 1f)
            val floorMelt = ((dHeight - 0.07f) / 0.24f).coerceIn(0f, 1f)
            val fallEdgeFade = birthIn * roomMelt * floorMelt

            val fallX = doorRelX + doorRightX * dLat + doorInwardX * dForward
            val fallZ = doorRelZ + doorRightZ * dLat + doorInwardZ * dForward

            magic.sample(i)
            p.entity.components.get<TransformComponent>()?.apply {
                val x = drift * fallX + magicWeight * globeRelX + rxAxis * magic.x + fx * magic.depth
                val y = drift * dHeight + magicWeight * globeRelY + magic.y
                val z = drift * fallZ + magicWeight * globeRelZ + rzAxis * magic.x + fz * magic.depth
                // Prevent near-eye clipping when doorway snow blows right past the user's face
                val near = ((x * x + z * z - 0.12f) / 0.28f).coerceIn(0.001f, 1f)
                setPosition(Vector3(x, y, z))
                val targetScale = drift * p.scale * fallEdgeFade + magicWeight * magic.scaleFactor
                setScaleVector(Vector3((near * targetScale).coerceAtLeast(0.002f)))
            }
        }

        // 3. Animate warm golden lantern embers drifting gently out through the open doorway into the room
        fairyOrbs.forEach { o ->
            val u = ((o.lifeOffset + timeSeconds * o.streamSpeed) % 1f)
            val dForward = -0.08f + u * o.maxReach
            val roomClear = (dForward - 0.03f).coerceAtLeast(0f)
            val swayX = sin(timeSeconds * 0.85f + o.phase + u * 3.1f) * (0.03f + 0.10f * u)
            val dLat = o.doorSlotX + o.fanSlope * roomClear + swayX
            val dHeight = (o.doorSlotY + o.riseHeight * u + 0.04f * cos(timeSeconds * 1.1f + o.phase)).coerceIn(0.18f, 2.25f)
            val env = ((u / 0.12f).coerceIn(0.05f, 1f)) * (((1f - u) / 0.32f).coerceIn(0f, 1f))
            val pulse = o.scale * env * (0.82f + 0.24f * sin(timeSeconds * 2.1f + o.phase)) * ease * ambientDim

            val ox = doorRelX + doorRightX * dLat + doorInwardX * dForward
            val oz = doorRelZ + doorRightZ * dLat + doorInwardZ * dForward
            val near = ((ox * ox + oz * oz - 0.16f) / 0.32f).coerceIn(0.001f, 1f)
            o.entity.components.get<TransformComponent>()?.apply {
                setPosition(Vector3(ox, dHeight, oz))
                setScaleVector(Vector3((near * pulse).coerceAtLeast(0.003f)))
            }
        }
    }

    override fun close() {
        runCatching { root.destroy(true) }
        ownedResources.forEach { res -> runCatching { res.close() } }
        ownedResources.clear()
    }
}
