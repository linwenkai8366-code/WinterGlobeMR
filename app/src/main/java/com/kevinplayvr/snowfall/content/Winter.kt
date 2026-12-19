package com.kevinplayvr.snowfall.content

import kotlin.math.abs

enum class Hit { GLOBE, TREE, RUBY, MINT, AZURE, SNOWMAN, TRAIN, CRYSTAL, RESET }
enum class Phase { VILLAGE, FLURRY, LIGHTS, WISH }
enum class LightMood(val label: String) {
    WARM_GOLD("暖金冬夜"),
    CANDY_BERRY("糖果圣诞"),
    AURORA_ICE("极光冰蓝")
}

enum class SoundCue { NONE, FLURRY, LIGHTS, GIFT, SNOWMAN, CHIME }

enum class Wish(val words: String) {
    FRIEND("球里门口的小雪人跳出水晶球，搬来你家烤火啦！戳戳它打个招呼吧。"),
    SLEIGH("球里的迷你驯鹿雪橇飞出玻璃罩，正在 360° 绕过你的身后与客厅盘旋！转头跟上它看看！"),
    AURORA("球顶极光冲上屋顶，360° 全包围北极光与天顶星冕正渐渐铺满整间屋子！转头和抬头看看四周吧！")
}

private val SNOWMAN_LINES = listOf(
    "嘿！在水晶球里看你好久啦，你家真暖和！",
    "南方不下雪？没事，我把整座雪岛都搬来陪你啦！",
    "哈哈别戳痒痒～送你一串冰晶小雪花！",
    "听，八音盒在响，圣诞小火车也开动咯！",
    "辛苦了一整年，今晚就坐下来陪我看场雪吧。"
)

class Winter {
    var phase = Phase.VILLAGE
        private set
    var present = Hit.RUBY
        private set
    var wish = Wish.FRIEND
        private set
    var changedAt = 0L
        private set

    // 3 stackable spatial wonders (all 3 gifts can be opened in one session!)
    var rubyOpenedAt = 0L
        private set
    var mintOpenedAt = 0L
        private set
    var azureOpenedAt = 0L
        private set

    val rubyOpened: Boolean get() = rubyOpenedAt != 0L
    val mintOpened: Boolean get() = mintOpenedAt != 0L
    val azureOpened: Boolean get() = azureOpenedAt != 0L
    val openedCount: Int get() = (if (rubyOpened) 1 else 0) + (if (mintOpened) 1 else 0) + (if (azureOpened) 1 else 0)

    // Interactive living world states
    var lightMood = LightMood.WARM_GOLD
        private set
    var skyDomeVisible = true
        private set
    var snowmanDanceAt = 0L
        private set
    var snowmanLineIndex = 0
        private set
    var trainBoostAt = 0L
        private set
    var gustAt = 0L
        private set
    var crystalBurstAt = 0L
        private set
    var lastCue = SoundCue.NONE
        private set
    var statusText = "捏住水晶球摇一摇，把掌心里的冬夜小镇放进客厅"
        private set

    // Free tabletop / room placement offset (metres)
    var offsetX = 0f
        private set
    var offsetY = 0f
        private set
    var offsetZ = 0f
        private set
    private var heightPreset = 0

    // Horizontal shake recognition
    private var lastTurn = 0L
    private var distance = 0f
    private var lastDirection = 0
    var displacement = 0f
        private set

    fun tap(hit: Hit, now: Long): Boolean {
        val safeNow = if (now == 0L) 1L else now
        if (hit == Hit.RESET) {
            resetToGlobe(safeNow)
            return true
        }
        if (changedAt != 0L && safeNow - changedAt < 260L &&
            hit != Hit.SNOWMAN && hit != Hit.TRAIN && hit != Hit.CRYSTAL
        ) return false

        when {
            phase == Phase.VILLAGE && hit == Hit.GLOBE -> {
                phase = Phase.FLURRY
                changedAt = safeNow
                gustAt = safeNow
                lastCue = SoundCue.FLURRY
                statusText = "看！水晶球右边那棵金星松树飞进客厅长大了！轻触点亮它吧"
                clearShake()
                return true
            }

            phase == Phase.FLURRY && hit == Hit.TREE -> {
                phase = Phase.LIGHTS
                changedAt = safeNow
                lastCue = SoundCue.LIGHTS
                statusText = "叮当——冬夜邮车到站，把球里的 3 份奇境礼盒送到你面前啦！"
                return true
            }

            (phase == Phase.LIGHTS || phase == Phase.WISH) && hit == Hit.TREE -> {
                val next = (lightMood.ordinal + 1) % LightMood.entries.size
                lightMood = LightMood.entries[next]
                lastCue = SoundCue.CHIME
                statusText = "已切换圣诞树灯效：${lightMood.label}"
                return true
            }

            (phase == Phase.LIGHTS || phase == Phase.WISH) && hit == Hit.RUBY && !rubyOpened -> {
                rubyOpenedAt = safeNow
                snowmanDanceAt = safeNow
                present = Hit.RUBY
                wish = Wish.FRIEND
                phase = Phase.WISH
                changedAt = safeNow
                lastCue = SoundCue.SNOWMAN
                statusText = wish.words
                return true
            }

            (phase == Phase.LIGHTS || phase == Phase.WISH) && hit == Hit.MINT && !mintOpened -> {
                mintOpenedAt = safeNow
                present = Hit.MINT
                wish = Wish.SLEIGH
                phase = Phase.WISH
                changedAt = safeNow
                lastCue = SoundCue.GIFT
                statusText = wish.words
                return true
            }

            (phase == Phase.LIGHTS || phase == Phase.WISH) && hit == Hit.AZURE && !azureOpened -> {
                azureOpenedAt = safeNow
                skyDomeVisible = true
                present = Hit.AZURE
                wish = Wish.AURORA
                phase = Phase.WISH
                changedAt = safeNow
                lastCue = SoundCue.GIFT
                statusText = wish.words
                return true
            }

            rubyOpened && hit == Hit.SNOWMAN -> {
                snowmanDanceAt = safeNow
                snowmanLineIndex = (snowmanLineIndex + 1) % SNOWMAN_LINES.size
                lastCue = SoundCue.SNOWMAN
                statusText = "小雪人：${SNOWMAN_LINES[snowmanLineIndex]}"
                return true
            }

            phase >= Phase.LIGHTS && hit == Hit.TRAIN -> {
                trainBoostAt = safeNow
                lastCue = SoundCue.CHIME
                statusText = "呜呜——圣诞蒸汽小火车加速喷烟啦！"
                return true
            }

            phase != Phase.VILLAGE && hit == Hit.CRYSTAL -> {
                crystalBurstAt = safeNow
                lastCue = SoundCue.CHIME
                statusText = "指尖碰碎了一片冰晶雪花，化作漫天星芒！"
                return true
            }

            phase != Phase.VILLAGE && hit == Hit.GLOBE -> {
                gustAt = safeNow
                lastCue = SoundCue.FLURRY
                statusText = if (openedCount == 3) {
                    "三场圣诞奇境已全部绽放！又摇起了一阵漫天飞雪～"
                } else {
                    "水晶球涌出一阵新风雪！（还有 ${3 - openedCount} 份礼盒等你拆开）"
                }
                return true
            }

            else -> return false
        }
    }

    private fun resetToGlobe(now: Long) {
        phase = Phase.VILLAGE
        changedAt = now
        rubyOpenedAt = 0L
        mintOpenedAt = 0L
        azureOpenedAt = 0L
        snowmanDanceAt = 0L
        trainBoostAt = 0L
        gustAt = 0L
        crystalBurstAt = 0L
        lightMood = LightMood.WARM_GOLD
        skyDomeVisible = true
        lastCue = SoundCue.CHIME
        statusText = "松树、雪人、雪橇与极光已全部收回水晶球。摇一摇再次开启奇境"
        clearShake()
    }

    private fun clearShake() {
        displacement = 0f
        distance = 0f
        lastDirection = 0
    }

    // In VILLAGE: detect horizontal shake. Once open: allow free spatial tabletop positioning!
    fun drag(dx: Float, now: Long, dy: Float = 0f): Boolean {
        if (phase == Phase.VILLAGE) {
            if (abs(dx) < 0.3f) return false
            if (now - lastTurn > 720L) {
                distance = 0f
                lastDirection = 0
                lastTurn = now
            }
            displacement = (displacement + dx * 0.00055f).coerceIn(-0.095f, 0.095f)
            distance += dx
            if (abs(distance) < 48f) return false
            val dir = if (distance > 0) 1 else -1
            distance = 0f
            if (lastDirection == -dir) return tap(Hit.GLOBE, now)
            lastDirection = dir
            lastTurn = now
            return false
        } else {
            offsetX = (offsetX + dx * 0.00065f).coerceIn(-0.55f, 0.55f)
            offsetY = (offsetY - dy * 0.00065f).coerceIn(-0.48f, 0.32f)
            return false
        }
    }

    fun cycleTableHeight(): String {
        heightPreset = (heightPreset + 1) % 3
        offsetY = when (heightPreset) {
            0 -> 0f       // 标准平视悬浮
            1 -> -0.24f   // 书桌/高台贴合高度
            else -> -0.42f // 客厅茶几贴合高度
        }
        val label = when (heightPreset) {
            0 -> "平视高度"
            1 -> "书桌高度"
            else -> "茶几高度"
        }
        statusText = "已切换空间摆放高度：$label（也可直接捏住水晶球拖拽位置）"
        return label
    }

    fun toggleSkyDome(): Boolean {
        skyDomeVisible = !skyDomeVisible
        statusText = if (skyDomeVisible) "正在渐变展开 360° 冬夜极光天幕" else "正在渐隐收起冬夜天幕，恢复全屋明亮透视"
        return skyDomeVisible
    }

    fun prompt(): String = statusText
}
