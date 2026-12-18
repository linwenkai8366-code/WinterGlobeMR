package com.example.santadoormr.pa7c92e14.scene

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class SnowMode(val title: String, val action: String) {
    FALL("初雪", "收拢成心"),
    HEART("心愿", "放飞星雪"),
    RISE("逆雪", "回到初雪");

    fun next() = entries[(ordinal + 1) % entries.size]
}

/**
 * Computes particle offsets `(x, y, depth)` in the local frame of the crystal snow globe dome center:
 * - `x`: horizontal right/left offset facing the viewer (`|x| < 1m`)
 * - `y`: vertical offset above the crystal dome center (`0..1.25m`, `|y| < 3m`)
 * - `depth`: depth offset along the globe-to-door axis (`|depth| < 2m`)
 *
 * Retargets smoothly from the live blend weights on rapid interrupted taps.
 */
class SnowMagic(count: Int) {
    private val contourXs: FloatArray
    private val contourYs: FloatArray
    private val arcLengths: FloatArray
    private val totalArcLength: Float

    private val seeds = FloatArray(count) { ((it * 0.61803395f) % 1f) }
    private val angles = FloatArray(count) { (it + 0.5f) * 2f * PI.toFloat() / count }
    private val heartTier = IntArray(count)
    private val baseArcSlot = FloatArray(count)
    private val braidRadial = FloatArray(count)
    private val depthOffset = FloatArray(count)
    private val sizeProfile = FloatArray(count)
    private val speedProfile = FloatArray(count)
    private val spiralRadiusJitter = FloatArray(count)

    init {
        // Pre-sample parametric heart contour starting from bottom cusp (u = 0 -> t = PI)
        // around the full loop (u = 1 -> t = 3*PI) by arc length so flowing stardust glides
        // smoothly out of the crystal dome tip along both wings without cuspal bunching.
        val steps = 256
        contourXs = FloatArray(steps + 1)
        contourYs = FloatArray(steps + 1)
        arcLengths = FloatArray(steps + 1)
        for (i in 0..steps) {
            val t = PI.toFloat() + i * 2f * PI.toFloat() / steps
            val s = sin(t)
            contourXs[i] = 0.47f * s * s * s
            // Classic heart y in [-17, +11.91] mapped without aspect distortion to [0.00m, +0.63m]
            // above the crystal dome so the bottom tip kisses the globe and top lobes stay below lintel/ceiling!
            val rawY = 13f * cos(t) - 5f * cos(2f * t) - 2f * cos(3f * t) - cos(4f * t)
            contourYs[i] = (rawY + 17f) * 0.0218f
            if (i > 0) {
                arcLengths[i] =
                    arcLengths[i - 1] +
                        hypot(contourXs[i] - contourXs[i - 1], contourYs[i] - contourYs[i - 1])
            }
        }
        totalArcLength = arcLengths[steps].coerceAtLeast(1e-4f)

        // Partition 64 particles:
        // - Tier 0 (52 particles): luminous double-braid flowing heart contour framing shoulders & antlers
        // - Tier 1 (12 particles): delicate rising stardust fountain emerging from the crystal dome into the heart cradle
        val contourIndices = (0 until count).filter { it % 16 != 3 && it % 16 != 11 && it % 16 != 15 }
        val contourTotal = contourIndices.size.coerceAtLeast(1)
        var cRank = 0

        for (i in 0 until count) {
            val s1 = ((i * 73 + 19) % 97) / 97f
            val s2 = ((i * 41 + 7) % 89) / 89f
            val s3 = ((i * 59 + 31) % 83) / 83f

            val isFountain = (i % 16 == 3 || i % 16 == 11 || i % 16 == 15)
            heartTier[i] = if (isFountain) 1 else 0

            if (!isFountain) {
                // Organic non-mechanical spacing along the contour while preserving complete coverage
                val jittered = (cRank + (s1 - 0.5f) * 0.42f + contourTotal) % contourTotal
                baseArcSlot[i] = jittered / contourTotal
                // Subtle ±2.5% twin-ribbon radial weave breaks any rigid wire look while keeping silhouette crisp
                val ribbonSide = if (cRank % 2 == 0) 1f else -1f
                braidRadial[i] = 1.0f + ribbonSide * (0.014f + 0.014f * s2)
                depthOffset[i] = ribbonSide * (0.022f + 0.026f * s3)
                cRank++
            } else {
                baseArcSlot[i] = s1
                braidRadial[i] = 1.0f
                depthOffset[i] = (s3 - 0.5f) * 0.06f
            }

            spiralRadiusJitter[i] = 0.86f + s2 * 0.28f

            // Optical starlight size hierarchy (paired with 5.2mm base mesh -> 5.5mm..14mm crisp jewels)
            sizeProfile[i] =
                when {
                    i % 8 == 0 -> 1.42f + s2 * 0.24f // soft luminous hero star
                    i % 3 == 0 -> 1.04f + s1 * 0.20f // clear contour starlight
                    i % 2 == 1 -> 0.80f + s2 * 0.16f // delicate medium sparkle
                    else -> 0.58f + s3 * 0.14f // fine fairy stardust
                }
            speedProfile[i] = 0.14f + s2 * 0.07f
        }
    }

    var heart = 0f
        private set
    var rise = 0f
        private set
    private var startHeart = 0f
    private var startRise = 0f
    private var mode = SnowMode.FALL
    private var progress = 1f
    private var clock = 0f
    private var pulse = 1f

    var x = 0f
        private set
    var y = 0f
        private set
    var depth = 0f
        private set
    var scaleFactor = 1f
        private set

    private var sampledContourX = 0f
    private var sampledContourY = 0f

    private fun sampleHeartArc(normArc: Float) {
        val u = ((normArc % 1f) + 1f) % 1f
        val target = totalArcLength * u
        var lo = 0
        var hi = contourXs.lastIndex
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (arcLengths[mid] <= target) lo = mid else hi = mid
        }
        val seg = (arcLengths[hi] - arcLengths[lo]).coerceAtLeast(1e-5f)
        val w = ((target - arcLengths[lo]) / seg).coerceIn(0f, 1f)
        sampledContourX = contourXs[lo] + w * (contourXs[hi] - contourXs[lo])
        sampledContourY = contourYs[lo] + w * (contourYs[hi] - contourYs[lo])
    }

    fun advance(target: SnowMode, dt: Float) {
        if (target != mode) {
            startHeart = heart
            startRise = rise
            progress = 0f
            mode = target
        }
        progress = (progress + dt / 1.25f).coerceAtMost(1f)
        val t = progress * progress * (3f - 2f * progress)
        heart = startHeart * (1f - t) + if (mode == SnowMode.HEART) t else 0f
        rise = startRise * (1f - t) + if (mode == SnowMode.RISE) t else 0f
        clock += dt
        pulse = 1f + 0.024f * sin(clock * 2.4f)
    }

    fun sample(i: Int) {
        val seed = seeds[i]
        val twinkle = 0.80f + 0.24f * sin(clock * (2.2f + seed * 2.3f) + angles[i] * 3f)

        // 1. HEART: blooms out of the crystal dome center (0, 0, 0), bottom cusp kissing the dome rim,
        //    with stardust gently circulating along both wings around the character's shoulders & antlers.
        var hx = 0f
        var hy = 0f
        var hd = 0f
        var hEnv = 1f
        if (heart > 0f) {
            val bloom = 0.18f + 0.82f * heart
            if (heartTier[i] == 1) {
                // Rising feeder stardust emerging from inside the crystal dome into the lower heart cradle
                // (capped at +0.24m so particles never cross the character's chin/face or drop onto her skirt)
                val life = (seed + clock * 0.26f) % 1f
                val flare = life * life
                hx = sin(clock * 2.0f + seed * 6.283f) * (0.018f + 0.085f * flare) * bloom
                hy = (0.01f + 0.23f * life) * bloom
                hd = cos(clock * 1.8f + seed * 6.283f) * (0.016f + 0.035f * flare) * bloom
                hEnv = sin(life * PI.toFloat()).coerceIn(0.15f, 0.95f)
            } else {
                // Bidirectional wing flow from bottom cusp (0/1) toward upper cleft (0.5)
                val halfSlot = baseArcSlot[i]
                val flowSlot =
                    if (halfSlot < 0.5f) {
                        ((halfSlot + clock * 0.028f) % 0.5f)
                    } else {
                        1f - (((1f - halfSlot) + clock * 0.028f) % 0.5f)
                    }
                sampleHeartArc(flowSlot)
                val rScale = braidRadial[i] * pulse
                val microWave = 0.007f * sin(clock * 1.6f + flowSlot * 12.56f + seed * 3.14f)
                val rawHx = sampledContourX * rScale + microWave
                val rawHy = (sampledContourY * rScale).coerceAtLeast(-0.01f)
                val rawHd = depthOffset[i] + 0.020f * sin(flowSlot * 6.283f + clock * 1.1f)
                hx = rawHx * bloom
                hy = rawHy * bloom
                hd = rawHd * bloom
                // Soft emergence right at the bottom cusp
                val distFromCusp = minOf(flowSlot, 1f - flowSlot)
                hEnv = 0.65f + 0.35f * (distFromCusp / 0.04f).coerceIn(0f, 1f)
            }
        }

        // 2. RISE: dense vortex born directly inside the 7cm crystal dome (y = 0, r = 0.036m),
        //    spiraling outward around her shoulders with natural upward density falloff & soft fade-out.
        var rx = 0f
        var ry = 0f
        var rd = 0f
        var rEnv = 1f
        if (rise > 0f) {
            val h = (seed + clock * speedProfile[i]) % 1f
            // Nonlinear height curve: slower/denser near the crystal globe mouth, sparser higher up
            val curvedH = h * (0.58f + 0.42f * h)
            val strandOffset = if (i % 2 == 0) 0f else PI.toFloat()
            val chaliceFlare = sin(h * 0.5f * PI.toFloat())
            val radius = (0.036f + 0.43f * chaliceFlare) * spiralRadiusJitter[i]
            val spin = h * 8.2f - clock * 1.55f + strandOffset + (seed - 0.5f) * 0.48f
            val breeze = 0.018f * sin(clock * 1.2f + h * 4.5f + seed * 5f)

            val bloomR = 0.25f + 0.75f * rise
            rx = (cos(spin) * radius + breeze) * bloomR
            ry = (0.01f + curvedH * 0.94f) * bloomR
            rd = (sin(spin) * radius * 0.68f) * bloomR

            // Crisp birth out of the crystal dome (0..0.08) and smooth dissolve near lintel height (0.64..1.0)
            val fadeIn = (h / 0.08f).coerceIn(0f, 1f)
            val fadeOut = ((1f - h) / 0.36f).coerceIn(0f, 1f)
            val softFadeOut = fadeOut * fadeOut * (3f - 2f * fadeOut)
            rEnv = (0.48f + 0.52f * fadeIn) * softFadeOut
        }

        x = heart * hx + rise * rx
        y = heart * hy + rise * ry
        depth = heart * hd + rise * rd

        val magicWeight = (heart + rise).coerceIn(0f, 1f)
        val env = (1f - magicWeight) + heart * hEnv + rise * rEnv
        scaleFactor = (sizeProfile[i] * twinkle * env).coerceIn(0.015f, 1.85f)
    }
}
