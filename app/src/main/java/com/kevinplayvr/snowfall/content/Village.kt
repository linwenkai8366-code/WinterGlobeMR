package com.kevinplayvr.snowfall.content

import android.content.Context
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import kotlin.math.*

private fun Entity.pose() = requireNotNull(components[TransformComponent::class.java])
private fun Entity.move(x: Float, y: Float, z: Float) { pose().position = Vector3(x, y, z) }
private fun Entity.zoom(k: Float) { pose().scaleVector = Vector3(k, k, k) }

private fun linearColor(rgb: Int, a: Float = 1f): Color4 {
    fun lin(n: Int) = ((n and 255) / 255f).pow(2.2f)
    return Color4(lin(rgb shr 16), lin(rgb shr 8), lin(rgb), a)
}

private class ArticulatedSnowman(
    val root: Entity,
    val head: Entity,
    val waveArm: Entity
)

class Village(private val context: Context) {
    val root = Entity()
    private val stage = Entity().also { root.addChild(it) }
    private val targets = mutableMapOf<Entity, Hit>()

    private val sphereMesh = MeshResource.createSphere(.5f)
    private val materials = mutableMapOf<Int, Material>()

    private fun unlit(rgb: Int): Material = materials.getOrPut(rgb) {
        UnlitMaterial.create().apply { setBaseColor(linearColor(rgb)) }
    }

    private fun glassMaterial(): Material = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.88f, 0.96f, 1.0f, 1f))
        setOpacity(0.068f)
        setRoughness(0.022f)
        setMetallic(0.08f)
    }

    private fun smokeMaterial(): Material = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.96f, 0.98f, 1.0f, 1f))
        setOpacity(0.32f)
        setRoughness(0.90f)
    }

    private fun loadGlb(assetName: String): Entity =
        context.assets.open("models/$assetName").use { stream ->
            Entity.load(stream, ModelFormat.GLTF)
        }

    private fun Entity.dup(assetFallback: String): Entity = clone() ?: loadGlb(assetFallback)

    private fun Entity.group(x: Float = 0f, y: Float = 0f, z: Float = 0f) = Entity().also {
        it.move(x, y, z)
        addChild(it)
    }

    private fun Entity.orb(mat: Material, x: Float, y: Float, z: Float, size: Float): Entity {
        val obj = ModelEntity(sphereMesh, mat)
        obj.move(x, y, z)
        obj.zoom(size)
        addChild(obj)
        return obj
    }

    private fun Entity.target(hit: Hit, x: Float, y: Float, z: Float, r: Float): Entity {
        val sensor = group(x, y, z)
        sensor.components.set(InteractableComponent())
        sensor.components.set(
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createSphere(r)),
                physicsMaterial = PhysicsMaterialResource()
            )
        )
        targets[sensor] = hit
        return sensor
    }

    fun hit(node: Entity?) = targets[node]

    private fun buildSnowmanRig(parent: Entity, x: Float, y: Float, z: Float, scale: Float): ArticulatedSnowman {
        val rig = parent.group(x, y, z)
        rig.zoom(scale)
        rig.addChild(loadGlb("snowman_lower.glb"))
        val head = rig.group(0f, 0.118f, 0f)
        head.addChild(loadGlb("snowman_head.glb"))
        val arm = rig.group(0.032f, 0.096f, 0f)
        arm.addChild(loadGlb("snowman_wave_arm.glb"))
        return ArticulatedSnowman(rig, head, arm)
    }

    // Core hierarchy
    private val globe = stage.group(0f, 1.28f, -0.86f)
    private val island = stage.group(0.11f, 1.08f, -1.04f)
    private val treeGroup = island.group(0f, 0.020f, 0f)
    private val lightsGroup = treeGroup.group()
    private val trainPivot = island.group(0f, 0.0f, 0f)

    // 4 Foreshadowed Miniatures INSIDE the Snowglobe (each vanishes as it migrates into the living room!)
    private val globeHeroTree: Entity
    private val globeSnowman: ArticulatedSnowman
    private val globeMiniSleigh: Entity
    private val globeMiniAurora = mutableListOf<Entity>()
    private val treeFlightSpark: Entity

    // 3 Collectible Hollow Gift Boxes (gracefully close & vanish once their wonder has migrated out!)
    private val parcels = stage.group(0f, 0.945f, -0.76f)
    private val giftNodes = mutableListOf<Entity>()
    private val giftLids = mutableListOf<Entity>()

    // 3 Stackable Living Spatial Wonders in the Room
    private val livingSnowmanGroup = island.group(-0.145f, 0.022f, 0.125f)
    private val livingSnowman: ArticulatedSnowman
    private val campfireGroup = island.group(-0.052f, 0.018f, 0.155f)

    private val sleighGroup = stage.group(0.05f, 1.48f, -0.82f)
    private val sleighTrail = mutableListOf<Entity>()
    private val sleighTrailHistory = Array(28) { Vector3(0.04f, 1.04f, -0.73f) }
    private var trailCursor = 0
    private var trailInitialized = false

    // Full 360° Surround Velvet Arctic Night Vault + Dual Counter-Flowing 360° Aurora Rings + Smooth Opacity Fade!
    private val skyDomeGroup = stage.group(0f, 1.10f, 0.14f)
    private val skyVaultNode = skyDomeGroup.group()
    private val auroraOuterNode = skyDomeGroup.group()
    private val auroraInnerNode = skyDomeGroup.group()
    private val skyVaultOpacity = OpacityControllerComponent(0f)
    private val auroraOuterOpacity = OpacityControllerComponent(0f)
    private val auroraInnerOpacity = OpacityControllerComponent(0f)
    private val vaultMaterials = mutableListOf<Material>()
    private val outerAuroraMaterials = mutableListOf<Material>()
    private val innerAuroraMaterials = mutableListOf<Material>()
    private var skyFadeAlpha = 0f
    private var lastFrameNow = 0L
    private val surroundStarMotes = mutableListOf<Entity>()
    private val auroraSeed: Entity
    private val auroraSeedTrail = mutableListOf<Entity>()
    private val heroMeteorTrail = mutableListOf<Entity>()
    private val sideMeteorTrail = mutableListOf<Entity>()
    private val polarLightComp = PointLightComponent(Color4(0.32f, 0.96f, 0.78f, 1f), 0f, 2.8f)
    private val polarLightNode = stage.group(0f, 2.05f, -0.82f)

    // Particles & bulbs
    private val insideFlakes = mutableListOf<Entity>()
    private val cabinSmoke = mutableListOf<Entity>()
    private val trainSmoke = mutableListOf<Entity>()
    private val snowmanHearts = mutableListOf<Entity>()
    private val crystalFlakes = mutableListOf<Entity>()
    private val dustFlakes = mutableListOf<Entity>()
    private val fairyBulbs = mutableListOf<ModelEntity>()

    // Dynamic lights
    private val accentLightComp = PointLightComponent(Color4(1.0f, 0.84f, 0.48f, 1f), 1.8f, 1.85f)
    private val accentLightNode = stage.group(0f, 1.30f, -0.80f)

    private val pureWhite = unlit(0xFFFFFF)
    private val warmGold = unlit(0xFFE188)
    private val softIce = unlit(0xCCF0FF)
    private val candyPink = unlit(0xFF6B8B)
    private val auroraEmerald = unlit(0x4CFFB8)

    private val moodMatA = UnlitMaterial.create().apply { setBaseColor(linearColor(0xFFE188)) }
    private val moodMatB = UnlitMaterial.create().apply { setBaseColor(linearColor(0xFFF3C8)) }
    private val moodMatC = UnlitMaterial.create().apply { setBaseColor(linearColor(0xCCF0FF)) }

    private var appliedMood: LightMood? = null

    init {
        // 1. Studio MR Lighting Rig
        root.group(0f, 2.3f, 0.3f).apply {
            pose().eulerAngles = EulerAngles(-34f, 25f, 0f)
            components.set(DirectionalLightComponent(Color4(1.0f, 0.95f, 0.88f, 1f), 2.25f, false))
        }
        root.group(0f, 2.1f, -2.1f).apply {
            pose().eulerAngles = EulerAngles(-24f, -148f, 0f)
            components.set(DirectionalLightComponent(Color4(0.70f, 0.86f, 1.0f, 1f), 1.15f, false))
        }
        accentLightNode.components.set(accentLightComp)
        polarLightNode.components.set(polarLightComp)

        // 2. Heirloom Snowglobe with ALL 4 Foreshadowed Treasures Inside!
        globe.target(Hit.GLOBE, 0f, -0.01f, 0f, 0.175f)
        globe.addChild(loadGlb("snowglobe_base.glb"))
        globe.addChild(loadGlb("snowglobe_cabin.glb").apply { move(-0.014f, -0.076f, -0.018f) })

        // Left plain sapling stays with cabin permanently
        globe.addChild(loadGlb("plush_mini_tree.glb").apply {
            move(-0.076f, -0.078f, 0.014f)
            zoom(0.24f)
        })

        // Foreshadow #1: Right Star-Topped Hero Pine inside the Snowglobe (migrates out when shaken!)
        globeHeroTree = globe.group(0.068f, -0.078f, -0.022f).apply {
            zoom(0.32f)
            addChild(loadGlb("plush_mini_tree.glb"))
            // Recognizable golden star tip & red ornaments matching the big room tree!
            orb(warmGold, 0f, 0.415f, 0f, 0.048f)
            orb(candyPink, 0.065f, 0.18f, 0.055f, 0.026f)
            orb(warmGold, -0.055f, 0.25f, 0.050f, 0.024f)
        }
        treeFlightSpark = stage.orb(warmGold, 0f, 1.3f, -0.86f, 0.0001f)

        // Foreshadow #2: Doorway Waving Snowman (migrates out when Ruby box opens!)
        globeSnowman = buildSnowmanRig(globe, 0.044f, -0.076f, 0.050f, 0.48f)
        globeSnowman.root.pose().eulerAngles = EulerAngles(0f, -16f, 0f)

        // Foreshadow #3: Miniature Golden Reindeer Sleigh parked by the cabin (migrates out when Mint box opens!)
        globeMiniSleigh = globe.group(-0.062f, -0.074f, 0.056f).apply {
            zoom(0.16f)
            pose().eulerAngles = EulerAngles(0f, 128f, 0f)
            addChild(loadGlb("reindeer_sleigh.glb"))
        }

        // Foreshadow #4: Shimmering Miniature Aurora Arc high inside the snowglobe glass (migrates out when Azure box opens!)
        repeat(9) { i ->
            val ang = -1.1f + i * 0.275f
            val r = 0.092f
            globeMiniAurora += globe.orb(
                if (i % 2 == 0) auroraEmerald else softIce,
                r * sin(ang),
                0.088f + 0.012f * cos(ang * 1.5f),
                -0.02f - 0.03f * cos(ang),
                0.0055f
            )
        }

        val glass = ModelEntity(sphereMesh, glassMaterial())
        glass.zoom(0.306f)
        globe.addChild(glass)

        val smokeMat = smokeMaterial()
        repeat(20) { i ->
            insideFlakes += globe.orb(if (i % 5 == 0) warmGold else pureWhite, 0f, 0f, 0f, 0.0028f + (i % 3) * 0.0008f)
        }
        repeat(6) {
            cabinSmoke += globe.orb(smokeMat, -0.044f, 0.060f, -0.004f, 0.0075f)
        }

        // 3. Winter Wonderland Island Diorama + Plush Scalloped Tree + Winter Mail Express Train!
        island.addChild(loadGlb("winter_island.glb"))
        island.addChild(loadGlb("plush_mini_tree.glb").apply {
            move(-0.175f, 0.024f, -0.155f)
            zoom(0.46f)
        })
        island.addChild(loadGlb("plush_mini_tree.glb").apply {
            move(0.195f, 0.024f, -0.135f)
            zoom(0.50f)
        })

        treeGroup.addChild(loadGlb("plush_tree.glb"))
        treeGroup.target(Hit.TREE, 0f, 0.27f, 0f, 0.24f)

        lightsGroup.addChild(loadGlb("plush_tree_lights.glb"))
        repeat(26) { i ->
            val f = i / 25f
            val y = 0.095f + f * 0.360f
            val ang = f * 3.3f * 2f * PI.toFloat() + 0.55f
            val r = (0.198f * (1f - 0.70f * f)) + 0.015f
            val mat = listOf(moodMatA, moodMatB, moodMatC)[i % 3]
            val bulb = ModelEntity(sphereMesh, mat)
            bulb.move(r * cos(ang), y, r * sin(ang))
            bulb.zoom(0.0105f)
            lightsGroup.addChild(bulb)
            fairyBulbs += bulb
        }

        trainPivot.addChild(loadGlb("holiday_train.glb"))
        trainPivot.target(Hit.TRAIN, 0.215f, 0.045f, 0.0f, 0.065f)
        repeat(7) {
            trainSmoke += trainPivot.orb(smokeMat, 0.215f, 0.068f, -0.047f, 0.008f)
        }

        // 4. Three Collectible Hollow Gift Boxes
        val giftSpecs = listOf(
            Triple("ruby", Hit.RUBY, -0.19f),
            Triple("mint", Hit.MINT, 0.04f),
            Triple("azure", Hit.AZURE, 0.27f)
        )
        for ((prefix, hitType, gx) in giftSpecs) {
            val zOff = if (hitType == Hit.MINT) 0.03f else 0f
            val gift = parcels.group(gx, 0f, zOff)
            giftNodes += gift
            gift.target(hitType, 0f, 0.052f, 0f, 0.082f)
            gift.addChild(loadGlb("gift_${prefix}_body.glb"))
            val lid = gift.group(0f, 0.092f, 0f)
            lid.addChild(loadGlb("gift_${prefix}_lid.glb"))
            giftLids += lid
        }

        // 5A. Wonder #1 (Ruby Box): Living Snowman Resident + Cozy Campfire
        livingSnowman = buildSnowmanRig(livingSnowmanGroup, 0f, 0f, 0f, 1.08f)
        livingSnowmanGroup.target(Hit.SNOWMAN, 0f, 0.095f, 0f, 0.11f)
        repeat(12) { i ->
            snowmanHearts += livingSnowmanGroup.orb(if (i % 2 == 0) candyPink else warmGold, 0f, 0.12f, 0f, 0.0001f)
        }
        campfireGroup.addChild(loadGlb("cozy_campfire.glb"))

        // 5B. Wonder #2 (Mint Box): 360° Around-the-User Flying Golden Reindeer Santa Sleigh
        sleighGroup.addChild(loadGlb("reindeer_sleigh.glb"))
        repeat(28) { i ->
            sleighTrail += stage.orb(if (i % 3 == 0) pureWhite else warmGold, 0f, 0f, 0f, 0.0001f)
        }

        // 5C. Wonder #3 (Azure Box): Full 360° Surround Arctic Sky Vault + Dual Counter-Flowing 360° Aurora + Smooth Gradient Fade!
        val skyVaultGlb = loadGlb("aurora_canopy.glb")
        val auroraOuterGlb = loadGlb("aurora_ring_outer.glb")
        val auroraInnerGlb = loadGlb("aurora_ring_inner.glb")
        skyVaultNode.addChild(skyVaultGlb)
        auroraOuterNode.addChild(auroraOuterGlb)
        auroraInnerNode.addChild(auroraInnerGlb)
        skyVaultNode.components.set(skyVaultOpacity)
        auroraOuterNode.components.set(auroraOuterOpacity)
        auroraInnerNode.components.set(auroraInnerOpacity)

        fun collectTreeMaterials(node: Entity, bucket: MutableList<Material>) {
            node.components[ModelComponent::class.java]?.materials?.forEach { mat ->
                if (!bucket.contains(mat)) bucket += mat
            }
            node.getChildren().forEach { collectTreeMaterials(it, bucket) }
        }
        collectTreeMaterials(skyVaultGlb, vaultMaterials)
        collectTreeMaterials(auroraOuterGlb, outerAuroraMaterials)
        collectTreeMaterials(auroraInnerGlb, innerAuroraMaterials)
        repeat(28) { i ->
            val mat = when (i % 4) {
                0 -> auroraEmerald
                1 -> softIce
                2 -> warmGold
                else -> pureWhite
            }
            surroundStarMotes += skyDomeGroup.orb(mat, 0f, 0.8f, 0f, 0.0001f)
        }
        auroraSeed = stage.orb(auroraEmerald, 0.27f, 1.0f, -0.76f, 0.0001f)
        repeat(8) {
            auroraSeedTrail += stage.orb(if (it % 2 == 0) auroraEmerald else warmGold, 0f, 1f, -0.8f, 0.0001f)
        }
        repeat(7) {
            heroMeteorTrail += stage.orb(if (it == 0) pureWhite else warmGold, 0f, 1.9f, -1.2f, 0.0001f)
            sideMeteorTrail += stage.orb(if (it == 0) pureWhite else softIce, 0f, 2.0f, 0.8f, 0.0001f)
        }

        // 6. Room Snowfall
        val crystalTemplate = loadGlb("snowflake_crystal.glb")
        crystalFlakes += crystalTemplate
        stage.addChild(crystalTemplate)
        repeat(9) { idx ->
            val c = crystalTemplate.dup("snowflake_crystal.glb")
            if (idx < 4) c.target(Hit.CRYSTAL, 0f, 0f, 0f, 0.045f)
            stage.addChild(c)
            crystalFlakes += c
        }
        repeat(48) { i ->
            val mat = if (i % 4 == 0) softIce else pureWhite
            dustFlakes += stage.orb(mat, 0f, 0f, 0f, 0.0028f + (i % 4) * 0.0011f)
        }

        island.enabled = false
        parcels.enabled = false
        livingSnowmanGroup.enabled = false
        campfireGroup.enabled = false
        sleighGroup.enabled = false
        skyDomeGroup.enabled = false
    }

    private fun smooth(x: Float): Float {
        val u = x.coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    private fun easeOutBack(x: Float): Float {
        val u = x.coerceIn(0f, 1f)
        val c1 = 1.48f
        val c3 = c1 + 1f
        val p = u - 1f
        return 1f + c3 * p * p * p + c1 * p * p
    }

    private fun applyLightMood(mood: LightMood) {
        if (appliedMood == mood) return
        appliedMood = mood
        when (mood) {
            LightMood.WARM_GOLD -> {
                moodMatA.setBaseColor(linearColor(0xFFE188))
                moodMatB.setBaseColor(linearColor(0xFFF3C8))
                moodMatC.setBaseColor(linearColor(0xCCF0FF))
                accentLightComp.color = Color4(1.0f, 0.84f, 0.48f, 1f)
            }
            LightMood.CANDY_BERRY -> {
                moodMatA.setBaseColor(linearColor(0xFF5D80))
                moodMatB.setBaseColor(linearColor(0xFFE188))
                moodMatC.setBaseColor(linearColor(0x5FF5C8))
                accentLightComp.color = Color4(1.0f, 0.74f, 0.78f, 1f)
            }
            LightMood.AURORA_ICE -> {
                moodMatA.setBaseColor(linearColor(0x64FFE0))
                moodMatB.setBaseColor(linearColor(0xC68BFF))
                moodMatC.setBaseColor(linearColor(0xCCF0FF))
                accentLightComp.color = Color4(0.62f, 0.94f, 1.0f, 1f)
            }
        }
    }

    fun frame(state: Winter, now: Long) {
        val dt = if (lastFrameNow == 0L) 0.016f else ((now - lastFrameNow) * 0.001f).coerceIn(0.001f, 0.08f)
        lastFrameNow = now
        val phase = state.phase
        val t = (now % 600000L) * .001f
        val elapsed = (now - state.changedAt) * .001f
        val active = phase != Phase.VILLAGE
        val lit = phase >= Phase.LIGHTS
        val start = if (phase == Phase.FLURRY) smooth(elapsed / 1.15f) else if (active) 1f else 0f

        stage.move(state.offsetX, state.offsetY, state.offsetZ)

        // Smooth gradual opacity transition (fade-in over ~2.8s after seed rises; fade-out smoothly over ~1.4s on toggle/reset!)
        val azureAge = if (state.azureOpened) (now - state.azureOpenedAt) * 0.001f else 0f
        val targetSkyFade = if (active && state.azureOpened && state.skyDomeVisible) {
            smooth((azureAge - 0.55f) / 2.65f)
        } else {
            0f
        }
        skyFadeAlpha = when {
            !active && phase == Phase.VILLAGE && elapsed > 1.6f -> 0f
            targetSkyFade >= skyFadeAlpha -> {
                // During initial opening, follow the sculpted 2.65s smooth curve; when re-toggling Sky:On, glide in over ~1.8s!
                if (azureAge < 3.4f) targetSkyFade else (skyFadeAlpha + dt / 1.8f).coerceAtMost(1f)
            }
            else -> (skyFadeAlpha - dt / 1.35f).coerceAtLeast(0f)
        }

        val showSky = skyFadeAlpha > 0.004f
        island.enabled = active
        lightsGroup.enabled = lit
        trainPivot.enabled = lit
        parcels.enabled = lit
        livingSnowmanGroup.enabled = state.rubyOpened
        campfireGroup.enabled = state.rubyOpened
        sleighGroup.enabled = state.mintOpened
        sleighTrail.forEach { it.enabled = state.mintOpened }
        if (!state.mintOpened) trailInitialized = false
        skyDomeGroup.enabled = showSky
        heroMeteorTrail.forEach { it.enabled = showSky }
        sideMeteorTrail.forEach { it.enabled = showSky }
        if (!showSky) polarLightComp.intensity = 0f
        crystalFlakes.forEach { it.enabled = active }
        dustFlakes.forEach { it.enabled = active }

        if (showSky) {
            // Staggered 3-layer celestial fade: Deep starry vault dims ceiling first -> Outer emerald curtain -> Inner rose-cyan curtain!
            val vaultAlpha = smooth(skyFadeAlpha / 0.72f)
            val outerAlpha = smooth((skyFadeAlpha - 0.16f) / 0.72f)
            val innerAlpha = smooth((skyFadeAlpha - 0.30f) / 0.70f)
            skyVaultOpacity.opacity = vaultAlpha
            auroraOuterOpacity.opacity = outerAlpha
            auroraInnerOpacity.opacity = innerAlpha

            fun fadeLayer(mats: List<Material>, alpha: Float, baseStrength: Float) {
                mats.forEach { mat ->
                    when (mat) {
                        is PhysicallyBasedMaterial -> {
                            mat.setOpacity(alpha)
                            val em = baseStrength * alpha
                            mat.setEmissiveColor(Color4(em, em, em, alpha))
                        }
                        is UnlitMaterial -> mat.setOpacity(alpha)
                    }
                }
            }
            fadeLayer(vaultMaterials, vaultAlpha, 1.18f)
            fadeLayer(outerAuroraMaterials, outerAlpha, 3.25f)
            fadeLayer(innerAuroraMaterials, innerAlpha, 2.85f)
        }

        // 1. Snowglobe & 4-Item Globe-to-Room Correspondence!
        val gx = -0.34f * start + state.displacement
        val gy = 1.28f - 0.04f * start + 0.007f * sin(1.75f * t)
        val gz = -0.86f - 0.06f * start
        globe.move(gx, gy, gz)
        globe.pose().eulerAngles = EulerAngles(1.2f * sin(1.1f * t), 8f * sin(0.72f * t), -state.displacement * 180f)
        globe.zoom(1f - 0.24f * start)

        // Correspondence #1: Star-topped Hero Pine inside globe lifts up & flies out when shaken!
        if (active) {
            val treeLeave = if (phase == Phase.FLURRY) smooth(elapsed / 0.55f) else 1f
            globeHeroTree.move(0.068f * (1f - treeLeave * 0.5f), -0.078f + 0.16f * treeLeave, -0.022f)
            globeHeroTree.zoom((0.32f * (1f - treeLeave)).coerceAtLeast(0.0001f))
            globeHeroTree.enabled = treeLeave < 0.98f

            // Visible golden flight spark arcing from snowglobe top to the blooming living-room tree!
            if (phase == Phase.FLURRY && elapsed < 0.95f) {
                val u = (elapsed / 0.95f).coerceIn(0f, 1f)
                val sx = gx + (0.11f - gx) * u
                val sy = (gy + 0.10f) + (1.36f - (gy + 0.10f)) * u + 0.22f * sin(u * PI.toFloat())
                val sz = gz + (-1.04f - gz) * u
                treeFlightSpark.enabled = true
                treeFlightSpark.move(sx, sy, sz)
                treeFlightSpark.zoom(0.032f * sin(u * PI.toFloat()))
            } else {
                treeFlightSpark.enabled = false
            }
        } else {
            globeHeroTree.enabled = true
            globeHeroTree.move(0.068f, -0.078f, -0.022f)
            globeHeroTree.zoom(0.32f)
            treeFlightSpark.enabled = false
        }

        // Correspondence #2: Doorway Snowman inside globe vanishes when Ruby gift opens!
        if (state.rubyOpened) {
            val vanish = 1f - smooth(((now - state.rubyOpenedAt) * 0.001f) / 0.38f)
            globeSnowman.root.zoom((0.48f * vanish).coerceAtLeast(0.0001f))
            globeSnowman.root.enabled = vanish > 0.02f
        } else {
            globeSnowman.root.enabled = true
            globeSnowman.root.zoom(0.48f)
            globeSnowman.waveArm.pose().eulerAngles = EulerAngles(0f, 0f, 18f * sin(3.2f * t))
            globeSnowman.head.pose().eulerAngles = EulerAngles(4f * sin(2.1f * t), 8f * sin(1.4f * t), 0f)
        }

        // Correspondence #3: Mini Reindeer Sleigh inside globe vanishes when Mint gift opens!
        if (state.mintOpened) {
            val vanish = 1f - smooth(((now - state.mintOpenedAt) * 0.001f) / 0.40f)
            globeMiniSleigh.zoom((0.16f * vanish).coerceAtLeast(0.0001f))
            globeMiniSleigh.enabled = vanish > 0.02f
        } else {
            globeMiniSleigh.enabled = true
            globeMiniSleigh.zoom(0.16f)
        }

        // Correspondence #4: Mini Aurora Crown inside globe gathers & vanishes when Azure gift opens!
        globeMiniAurora.forEachIndexed { i, p ->
            if (state.azureOpened) {
                val vanish = 1f - smooth(((now - state.azureOpenedAt) * 0.001f) / 0.45f)
                p.zoom((0.0055f * vanish).coerceAtLeast(0.0001f))
                p.enabled = vanish > 0.02f
            } else {
                p.enabled = true
                val pulse = 0.78f + 0.35f * sin(2.6f * t + i * 0.8f)
                p.zoom(0.0055f * pulse)
            }
        }

        insideFlakes.forEachIndexed { i, p ->
            val a = i * 2.399f + t * (0.45f + (i % 3) * 0.14f)
            val rad = 0.042f + (i % 5) * 0.014f
            val y = 0.095f - (t * (0.038f + (i % 4) * 0.007f) + i * 0.041f) % 0.165f
            p.move(rad * cos(a), y, rad * sin(a))
        }
        cabinSmoke.forEachIndexed { i, puff ->
            val u = (t * 0.25f + i / cabinSmoke.size.toFloat()) % 1f
            val sway = 0.006f * sin(u * 6.28f + i)
            puff.move(-0.044f + sway + u * 0.007f, 0.056f + u * 0.054f, -0.004f + sway * 0.5f)
            puff.zoom((0.0045f + 0.010f * sin(u * PI.toFloat())).coerceAtLeast(0.0005f))
        }

        if (!active) {
            auroraSeed.enabled = false
            auroraSeedTrail.forEach { it.enabled = false }
            accentLightNode.move(state.displacement, 1.28f, -0.80f)
            accentLightComp.intensity = 1.75f + 0.18f * sin(5.2f * t)
            if (showSky) animateSkyAndAurora(t, azureAge, skyFadeAlpha)
            return
        }

        // 2. Winter Wonderland Island & Plush Tree Bloom (arrives smoothly as hero spark lands!)
        val islandBloom = if (phase == Phase.FLURRY) easeOutBack(((elapsed - 0.18f) / 1.05f).coerceIn(0f, 1f)) else 1f
        island.zoom(0.002f + 0.998f * islandBloom)
        treeGroup.pose().eulerAngles = EulerAngles(0f, 1.8f * sin(0.6f * t), 0.6f * sin(1.1f * t))

        if (lit) {
            applyLightMood(state.lightMood)
            accentLightNode.move(0.08f, 1.42f, -0.78f)
            accentLightComp.intensity = 2.85f + 0.22f * sin(3.6f * t)

            fairyBulbs.forEachIndexed { i, bulb ->
                val pulse = 0.78f + 0.34f * (0.5f + 0.5f * sin(3.2f * t + i * 1.17f))
                bulb.zoom(0.0105f * pulse)
            }

            // Winter Mail Express Train Choreography:
            // First 2.2s after lighting tree: drives around from back (90 deg) and parks right at front station (270 deg) for 3.2s to deliver the 3 gifts!
            // Thereafter: calm gentle cruise with periodic front-station stops (or turbo boost when tapped!).
            val litElapsed = if (phase == Phase.LIGHTS) elapsed else 10f + elapsed
            val boostAge = if (state.trainBoostAt == 0L) 99f else (now - state.trainBoostAt) * 0.001f
            val trainDeg = when {
                boostAge < 2.2f -> (270f + boostAge * 130f) % 360f
                litElapsed < 2.2f -> 90f + 180f * smooth(litElapsed / 2.2f)  // Arrives smoothly at front station (270°)!
                litElapsed < 5.4f -> 270f                                     // Parked at front station delivering gifts!
                else -> {
                    // Calm 16-second cycle: 11s gentle scenic loop + 5s cozy front-station rest!
                    val cyc = (litElapsed - 5.4f) % 16f
                    if (cyc < 11f) (270f + 360f * smooth(cyc / 11f)) % 360f else 270f
                }
            }
            trainPivot.pose().eulerAngles = EulerAngles(0f, trainDeg, 0f)

            trainSmoke.forEachIndexed { i, puff ->
                val rate = if (boostAge < 2.2f) 0.85f else 0.38f
                val u = (t * rate + i / trainSmoke.size.toFloat()) % 1f
                puff.move(0.215f + 0.006f * sin(u * 6f + i), 0.068f + u * 0.068f, -0.047f + u * 0.032f)
                puff.zoom((0.004f + 0.010f * sin(u * PI.toFloat())).coerceAtLeast(0.0004f))
            }

            // 3 Collectible Hollow Gift Boxes: open to release wonder, then gracefully close & fade away after 1.6s so foreground stays clean!
            val openedFlags = listOf(state.rubyOpenedAt, state.mintOpenedAt, state.azureOpenedAt)
            giftNodes.forEachIndexed { i, gift ->
                val pop = if (phase == Phase.LIGHTS) easeOutBack(((elapsed - 0.35f - i * 0.14f) / 0.52f).coerceIn(0f, 1f)) else 1f
                val openedAt = openedFlags[i]
                if (openedAt == 0L) {
                    gift.enabled = true
                    gift.zoom((0.002f + 0.998f * pop) * 0.84f)
                    val w = sin(2.6f * t + i * 2.1f)
                    gift.pose().eulerAngles = EulerAngles(0f, 3.2f * w, 1.5f * sin(5.2f * t + i))
                    giftLids[i].move(0f, 0.092f, 0f)
                    giftLids[i].pose().eulerAngles = EulerAngles(0f, 0f, 0f)
                } else {
                    val openAge = (now - openedAt) * 0.001f
                    // After 1.65s, empty box closes lid and shrinks away cleanly so 0 empty boxes clutter the foreground!
                    val retire = smooth((openAge - 1.65f) / 0.65f)
                    if (retire >= 0.99f) {
                        gift.enabled = false
                    } else {
                        gift.enabled = true
                        gift.zoom((0.84f * (1f - retire)).coerceAtLeast(0.001f))
                        gift.pose().eulerAngles = EulerAngles(0f, 25f * retire, 0f)
                        val k = smooth((openAge - 0.10f) / 0.42f) * (1f - retire)
                        val side = if (i == 0) -1f else 1f
                        giftLids[i].move(side * 0.072f * k, 0.092f - 0.050f * k, 0.015f * k)
                        giftLids[i].pose().eulerAngles = EulerAngles(12f * k, side * 14f * k, -side * 72f * k)
                    }
                }
            }
        } else {
            accentLightNode.move(-0.22f * start, 1.28f, -0.82f)
            accentLightComp.intensity = 1.75f
        }

        // 3. WONDER #1: Living Companion Snowman + Cozy Flickering Campfire!
        if (state.rubyOpened) {
            val age = (now - state.rubyOpenedAt) * 0.001f
            val hopIn = smooth(age / 0.78f)
            val arcY = 0.18f * sin(hopIn * PI.toFloat())

            val danceAge = if (state.snowmanDanceAt == 0L) 99f else (now - state.snowmanDanceAt) * 0.001f
            val dancing = danceAge < 1.35f
            val danceU = (danceAge / 1.35f).coerceIn(0f, 1f)
            val danceHop = if (dancing) 0.065f * abs(sin(danceU * PI.toFloat() * 2f)) else 0.005f * abs(sin(2.4f * t))
            val danceSpin = if (dancing) 360f * smooth(danceU) else 10f * sin(1.1f * t)

            // Arc directly from Snowglobe -> Ruby Box -> Winter Island!
            val startX = -0.36f; val endX = -0.145f
            val startZ = 0.22f;  val endZ = 0.125f
            livingSnowmanGroup.move(
                startX + (endX - startX) * hopIn,
                0.022f + arcY + danceHop,
                startZ + (endZ - startZ) * hopIn
            )
            livingSnowman.root.zoom(0.05f + 1.03f * easeOutBack(hopIn))
            livingSnowman.root.pose().eulerAngles = EulerAngles(0f, 18f + danceSpin, 3.5f * sin(2.4f * t))

            val waveSpeed = if (dancing) 14f else 5.2f
            val waveAmp = if (dancing) 38f else 24f
            livingSnowman.waveArm.pose().eulerAngles = EulerAngles(0f, 12f * sin(2.5f * t), 18f + waveAmp * sin(waveSpeed * t))
            livingSnowman.head.pose().eulerAngles = EulerAngles(
                if (dancing) -12f * sin(danceU * PI.toFloat() * 4f) else 5f * sin(1.9f * t),
                14f * sin(1.3f * t),
                6f * cos(1.7f * t)
            )

            snowmanHearts.forEachIndexed { i, h ->
                if (dancing) {
                    val a = i * (2f * PI.toFloat() / snowmanHearts.size) + danceU * 2.2f
                    val r = 0.045f + 0.105f * danceU
                    val hy = 0.11f + 0.13f * sin(danceU * PI.toFloat() * 0.85f) + (i % 3) * 0.018f
                    h.move(r * cos(a), hy, r * sin(a))
                    h.zoom((0.011f * sin(danceU * PI.toFloat())).coerceAtLeast(0.0001f))
                } else {
                    h.zoom(0.0001f)
                }
            }

            val firePop = easeOutBack(((age - 0.22f) / 0.50f).coerceIn(0f, 1f))
            val flicker = 0.94f + 0.09f * sin(13.5f * t) + 0.05f * cos(21.0f * t)
            campfireGroup.pose().scaleVector = Vector3(firePop, (firePop * flicker).coerceAtLeast(0.001f), firePop)
        }

        // 4. WONDER #2: True 360° Around-the-User Flying Golden Reindeer Santa Sleigh!
        // Orbits BOTH around the Christmas Tree in front (z ~ -1.30m) AND sweeps right behind the user's head/back (world z ~ +0.86m)!
        if (state.mintOpened) {
            val age = (now - state.mintOpenedAt) * 0.001f
            val launch = smooth(age / 1.55f)
            // Start at -PI/2 (front of user near Mint Box / Tree), sweep right -> behind user's back (+PI/2) -> left -> front!
            // Period ~10.8s (omega = 0.58 rad/s) so user can comfortably turn head & track the sleigh all 360° around the room!
            val omega = 0.58f
            val orbitAng = -PI.toFloat() * 0.5f + age * omega

            // Smoothly transitions from Mint Gift Box (0.04, 1.02, -0.73) onto the grand 360° room-encompassing orbit:
            // Center (0.04, z = -0.14), rx = 0.92m, rz = 1.02m -> Front z = -1.16m (safely IN FRONT of tree at -1.04m with 0 collision!), Back z = +0.88m (stage, ~+0.66m behind viewer!)
            val cx = 0.04f
            val cz = -0.73f + (-0.14f - (-0.73f)) * launch
            val rx = 0.05f + 0.87f * launch
            val rz = 0.05f + 0.97f * launch
            val targetX = cx + rx * cos(orbitAng)
            val targetZ = cz + rz * sin(orbitAng)

            val gallop = 0.018f * sin(age * 6.2f)
            // Sweeps cleanly ABOVE the tree star topper in front (y ~ 1.66m) AND comfortably overhead behind user!
            val behindLift = 0.08f * (0.5f + 0.5f * sin(orbitAng)) * launch
            val targetY = (1.02f + 0.62f * launch) + behindLift + 0.055f * sin(orbitAng * 2f) + gallop

            // Exact tangent velocity (including launch expansion) so twin reindeer ALWAYS face their true flight direction!
            val vx = -rx * omega * sin(orbitAng)
            val vz = rz * omega * cos(orbitAng)
            val vy = behindLift * 0.35f * cos(orbitAng) + 0.13f * omega * cos(orbitAng * 2f)
            val horizSpeed = sqrt(vx * vx + vz * vz).coerceAtLeast(0.001f)
            val headingYaw = atan2(-vx, -vz) * (180f / PI.toFloat())
            val climbPitch = (atan2(vy, horizSpeed) * (180f / PI.toFloat())).coerceIn(-18f, 18f)
            val pitchBob = climbPitch + 7.5f * cos(age * 6.2f)

            sleighGroup.move(targetX, targetY, targetZ)
            sleighGroup.zoom(0.05f + 0.67f * easeOutBack((age / 0.80f).coerceIn(0f, 1f)))
            sleighGroup.pose().eulerAngles = EulerAngles(pitchBob, headingYaw, -15f * launch)

            val trailPos = Vector3(targetX, targetY + 0.025f, targetZ)
            if (!trailInitialized) {
                for (k in sleighTrailHistory.indices) sleighTrailHistory[k] = trailPos
                trailInitialized = true
            }
            sleighTrailHistory[trailCursor] = trailPos
            trailCursor = (trailCursor + 1) % sleighTrailHistory.size
            sleighTrail.forEachIndexed { idx, orb ->
                val hIdx = (trailCursor - 1 - idx + sleighTrailHistory.size * 2) % sleighTrailHistory.size
                val pos = sleighTrailHistory[hIdx]
                val fade = 1f - idx / sleighTrail.size.toFloat()
                orb.pose().position = pos
                orb.zoom((0.0125f * fade * launch).coerceAtLeast(0.0001f))
            }
        }

        // 5. WONDER #3: Gradual Guided Sky & 360° Aurora Climax!
        // 0.0-1.2s: Bright Aurora Seed rises from Azure Box past the Tree Star Topper up into upper sky (guiding user's gaze!)
        // 0.55-3.2s: Deep Velvet Winter Sky Dome & Dual 360° Aurora Curtains smoothly fade in (opacity + emissive gradient transition!)
        if (state.azureOpened) {
            val age = (now - state.azureOpenedAt) * 0.001f
            if (age < 1.25f) {
                val u = (age / 1.15f).coerceIn(0f, 1f)
                val om = 1f - u
                val sx = om * om * 0.27f + 2f * om * u * 0.11f + u * u * 0.0f
                val sy = om * om * 1.02f + 2f * om * u * 1.66f + u * u * 2.02f
                val sz = om * om * (-0.76f) + 2f * om * u * (-1.02f) + u * u * (-1.18f)
                auroraSeed.enabled = true
                auroraSeed.move(sx, sy, sz)
                auroraSeed.zoom((0.042f * sin(u * PI.toFloat()).coerceAtLeast(0f).pow(0.6f)).coerceAtLeast(0.0001f))
                auroraSeedTrail.forEachIndexed { k, tr ->
                    val tu = (u - (k + 1) * 0.045f).coerceIn(0f, 1f)
                    val tom = 1f - tu
                    tr.enabled = tu > 0.01f
                    tr.move(
                        tom * tom * 0.27f + 2f * tom * tu * 0.11f + tu * tu * 0.0f,
                        tom * tom * 1.02f + 2f * tom * tu * 1.66f + tu * tu * 2.02f,
                        tom * tom * (-0.76f) + 2f * tom * tu * (-1.02f) + tu * tu * (-1.18f)
                    )
                    tr.zoom((0.022f * (1f - k / 9f) * sin(u * PI.toFloat()).coerceAtLeast(0f)).coerceAtLeast(0.0001f))
                }
            } else {
                auroraSeed.enabled = false
                auroraSeedTrail.forEach { it.enabled = false }
            }
        } else {
            auroraSeed.enabled = false
            auroraSeedTrail.forEach { it.enabled = false }
        }

        if (showSky) {
            animateSkyAndAurora(t, azureAge, skyFadeAlpha)
        }

        // 6. Room Snowfall (calmer & sparser once Night-Sky Climax is active so sky stays crystal clear!)
        val gustAge = if (state.gustAt == 0L) 99f else (now - state.gustAt) * 0.001f
        val gustSwirl = if (gustAge < 1.8f) (1f - gustAge / 1.8f) * 0.35f else 0f
        val crystalAge = if (state.crystalBurstAt == 0L) 99f else (now - state.crystalBurstAt) * 0.001f

        crystalFlakes.forEachIndexed { i, flake ->
            val a = i * 2.39996f + t * (0.32f + (i % 3) * 0.05f) + gustSwirl * 3.5f
            val k = if (phase == Phase.FLURRY) smooth((elapsed - i * 0.025f) / 1.45f) else 1f
            val r = 0.40f + 0.085f * (i % 8)
            val y = 1.98f - (t * (0.075f + 0.012f * (i % 4)) + i * 0.41f) % 1.38f
            val swayX = 0.05f * sin(t * 1.2f + i * 1.1f)
            flake.move(
                -0.34f * (1f - k) * start + (r * cos(a) + swayX) * k,
                1.28f + (y - 1.28f) * k + 0.24f * sin(k * PI.toFloat()),
                -0.86f + (0.38f * sin(a) - 0.24f) * k
            )
            flake.pose().eulerAngles = EulerAngles(
                22f * sin(t * 1.2f + i * 1.7f),
                24f * sin(t * 0.9f + i * 2.3f),
                t * (26f + (i % 3) * 10f) + i * 37f
            )
            val popMul = if (crystalAge < 0.45f && i < 4) 1f + 0.55f * sin((crystalAge / 0.45f) * PI.toFloat()) else 1f
            flake.zoom((0.18f + 0.82f * k) * (0.50f + (i % 3) * 0.14f) * popMul)
        }

        dustFlakes.forEachIndexed { i, p ->
            val a = i * 2.39996f + t * 0.40f + gustSwirl * 2.5f
            val k = if (phase == Phase.FLURRY) smooth((elapsed - i * 0.008f) / 1.55f) else 1f
            val r = 0.34f + 0.075f * (i % 12)
            val y = 2.04f - (t * (0.095f + 0.012f * (i % 5)) + i * 0.38197f) % 1.45f
            p.move(
                -0.34f * (1f - k) * start + r * k * cos(a),
                1.28f + (y - 1.28f) * k + 0.28f * sin(k * PI.toFloat()),
                -0.86f + (0.38f * sin(a) - 0.30f) * k
            )
        }
    }

    private fun animateSkyAndAurora(t: Float, age: Float, fade: Float) {
        // Full-size surround dome right from the start (no awkward mini-dome scaling; pure smooth opacity + radiance fade!)
        skyDomeGroup.move(0f, 1.10f, 0.14f)
        val domeScale = 0.94f + 0.06f * fade
        skyDomeGroup.pose().scaleVector = Vector3(domeScale, domeScale, domeScale)

        // 1) Starry Vault + Overhead Corona slowly wheel across the zenith
        skyVaultNode.pose().eulerAngles = EulerAngles(0f, (t * 0.9f) % 360f, 0f)
        // 2) Outer Emerald-Violet Curtain flows clockwise around 360° with vertical wave breathing
        val outerBreath = 0.85f + 0.15f * fade + 0.09f * sin(1.15f * t)
        auroraOuterNode.pose().scaleVector = Vector3(1f, outerBreath, 1f)
        auroraOuterNode.pose().eulerAngles = EulerAngles(
            2.0f * sin(0.45f * t),
            (t * 7.2f) % 360f,
            1.8f * cos(0.52f * t)
        )
        // 3) Inner Cyan-Magenta-Gold Curtain counter-flows counter-clockwise around 360° for rich shimmering parallax!
        val innerBreath = 0.82f + 0.18f * fade + 0.12f * cos(1.48f * t)
        auroraInnerNode.pose().scaleVector = Vector3(1f, innerBreath, 1f)
        auroraInnerNode.pose().eulerAngles = EulerAngles(
            -2.4f * cos(0.58f * t),
            360f - ((t * 5.4f) % 360f),
            -2.0f * sin(0.64f * t)
        )

        // 4) 28 3D Floating Polar Starlight Motes surrounding the user in full 360° parallax!
        surroundStarMotes.forEachIndexed { i, mote ->
            val ang = i * (2f * PI.toFloat() / surroundStarMotes.size) + t * (0.07f + (i % 3) * 0.025f)
            val rad = 1.02f + (i % 5) * 0.13f
            val my = 0.48f + (i % 7) * 0.14f + 0.06f * sin(1.6f * t + i * 0.9f)
            mote.move(rad * cos(ang), my, rad * sin(ang))
            val twinkle = 0.55f + 0.45f * sin(3.4f * t + i * 1.37f)
            mote.zoom((0.0085f * twinkle * fade).coerceAtLeast(0.0001f))
        }

        // 5) Polar Aurora Ambient Bounce Light gently tinting the snow island & glass globe!
        val hueWave = 0.5f + 0.5f * sin(0.85f * t)
        polarLightComp.color = Color4(0.18f + 0.36f * hueWave, 0.95f - 0.20f * hueWave, 0.78f + 0.20f * hueWave, 1f)
        polarLightComp.intensity = (1.35f + 0.25f * sin(2.1f * t)) * fade

        // 6) Dual 360° Shooting Stars (Front sky + Side/Back sky) streaking across the dark arctic vault!
        val mAge = age - 2.25f
        if (mAge > 0f && fade > 0.35f) {
            val cycA = (mAge * 0.30f) % 1.5f
            if (cycA < 0.72f) {
                val u = cycA / 0.72f
                heroMeteorTrail.forEachIndexed { k, orb ->
                    val tu = (u - k * 0.032f).coerceIn(0f, 1f)
                    val mx = -1.05f + tu * 2.05f
                    val my = 2.26f - tu * 0.38f + 0.09f * sin(tu * PI.toFloat())
                    val mz = -1.65f + tu * 0.26f
                    orb.move(mx, my, mz)
                    val tailFade = (1f - k / heroMeteorTrail.size.toFloat()) * sin(u * PI.toFloat()).coerceAtLeast(0f)
                    orb.zoom((0.024f * tailFade * fade).coerceAtLeast(0.0001f))
                }
            } else {
                heroMeteorTrail.forEach { it.zoom(0.0001f) }
            }

            val cycB = ((mAge + 0.75f) * 0.28f) % 1.6f
            if (cycB < 0.74f) {
                val u = cycB / 0.74f
                sideMeteorTrail.forEachIndexed { k, orb ->
                    val tu = (u - k * 0.032f).coerceIn(0f, 1f)
                    val ang = 0.35f + tu * 1.45f
                    val mr = 1.55f
                    val my = 2.30f - tu * 0.34f + 0.08f * sin(tu * PI.toFloat())
                    orb.move(mr * cos(ang), my, -0.22f + mr * sin(ang))
                    val tailFade = (1f - k / sideMeteorTrail.size.toFloat()) * sin(u * PI.toFloat()).coerceAtLeast(0f)
                    orb.zoom((0.023f * tailFade * fade).coerceAtLeast(0.0001f))
                }
            } else {
                sideMeteorTrail.forEach { it.zoom(0.0001f) }
            }
        } else {
            heroMeteorTrail.forEach { it.zoom(0.0001f) }
            sideMeteorTrail.forEach { it.zoom(0.0001f) }
        }
    }
}
