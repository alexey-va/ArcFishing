package ru.arc.fishing

import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor.WHITE
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor
import ru.arc.paper.menu.DialogDecoration
import ru.arc.paper.menu.DialogTextLayout
import kotlin.math.abs
import kotlin.random.Random

internal enum class ReelKind { STRIKE, TENSION, CHASE }

internal enum class ReelState { RUNNING, WON, LOST }

/** One server tick per step. Positions are in GUI pixels from the first marker's centre. */
internal class ReelGame(val kind: ReelKind, seed: Int, assisted: Boolean = false) {
    private val random = Random(seed)
    private val radius = if (assisted) 3 else 2
    private val halfWidth = radius * CELL + CELL / 2
    private val driftTicks = if (kind == ReelKind.CHASE && assisted) 7 else 6
    private val deadline = 20 * (when (kind) {
        ReelKind.STRIKE -> 8
        ReelKind.TENSION -> 12
        ReelKind.CHASE -> 14
    } + if (assisted) 2 else 0)
    private val goal = if (kind == ReelKind.TENSION) 64 else 80
    private var state = ReelState.RUNNING
    private var age = 0
    private var readyAt = 0
    private var progress = 0
    private var marker = if (kind == ReelKind.TENSION) 2 * CELL else 0
    private var target = CELL * if (kind == ReelKind.TENSION) 8 else random.nextInt(8, 12)
    private val zone get() = target - halfWidth until target + halfWidth
    private var pullUntil = -1
    private var pullSpeed = 0
    // At most 3 px per powered tick and 1 px while braking. Only the cue looks ahead.
    private val pullEnd get() = marker + (3 * (pullUntil - age) + 1).coerceAtLeast(0)

    private var surge = false
    private var suggestPull = true
    private var changeAt = random.nextInt(6, 9) * 6
    private var destination = random.nextInt(5, 7) * CELL

    fun tick(): ReelState {
        if (state != ReelState.RUNNING) return state
        age++
        if (age >= deadline) {
            state = ReelState.LOST
            return state
        }
        if (kind == ReelKind.STRIKE) {
            // Ease into and out of each turn at 1 px, then cross the track at 3 px/tick.
            val phase = (age - 12).coerceAtLeast(0) % (2 * PASS)
            marker = (3 * (PASS - abs(PASS - phase)) - 2).coerceIn(0, LAST)
            return state
        }

        // A single pull adds 2 + 5 × 4 + 2 pixels before drift. Repeated pulls sustain speed.
        pullSpeed = if (age <= pullUntil) minOf(4, pullSpeed + 2) else maxOf(0, pullSpeed - 2)
        val drift = step(driftTicks) * if (surge) 1 else -1
        marker = (marker + minOf(3, pullSpeed + drift)).coerceIn(0, LAST)
        if (kind == ReelKind.TENSION) {
            if (marker == LAST) state = ReelState.LOST
            if (age == changeAt) {
                surge = !surge
                changeAt += 6 * if (surge) random.nextInt(3, 5) else random.nextInt(6, 9)
            }
            // Leave time to read a new cue and finish the pull before the fish changes direction.
            val lead = if (suggestPull) PULL_TICKS else 2 * PULL_TICKS
            suggestPull = !surge && age >= readyAt && changeAt - age > lead && pullEnd <= zone.first + CELL / 2
        } else {
            val speed = step(if (progress < goal / 2) 7 else 5)
            target += (destination - target).coerceIn(-speed, speed)
            if (target == destination) {
                destination = CELL * if (target < 8 * CELL) random.nextInt(10, 13) else random.nextInt(5, 7)
            }
        }
        if (marker in zone) {
            progress++
            if (progress == goal) state = ReelState.WON
        }
        return state
    }

    fun click(): ReelState {
        if (state != ReelState.RUNNING) return state
        // A flurry cannot queue the next pull or automatically hit the next window.
        val ready = age >= readyAt
        readyAt = age + if (kind == ReelKind.STRIKE) 12 else 4
        if (!ready) return state
        if (kind == ReelKind.STRIKE) {
            if (marker in zone) state = ReelState.WON
        } else {
            pullUntil = age + PULL_TICKS
        }
        return state
    }

    /** Spread one scale division over the full interval without rounding away slow movement. */
    private fun step(ticks: Int) = age * CELL / ticks - (age - 1) * CELL / ticks

    fun hint(packed: Boolean = false): Component {
        if (!packed) return textHint()
        val instruction = if (kind == ReelKind.STRIKE) {
            Component.text("ЛКМ/ПКМ", GOLD).append(Component.text(", когда поплавок в зоне", LIGHT))
        } else textHint()
        return Component.empty().append(glyph(0xE230 + kind.ordinal)).appendSpace().append(instruction)
    }

    private fun textHint(): Component = when (kind) {
        ReelKind.STRIKE -> Component.text("ЛКМ/ПКМ", GOLD)
            .append(Component.text(", когда ", LIGHT)).append(Component.text("●", GOLD))
            .append(Component.text(" в зоне ", LIGHT)).append(Component.text("===", GREEN))
        ReelKind.TENSION -> Component.text("ЛКМ/ПКМ", GOLD)
            .append(Component.text(" · При рывке пауза", LIGHT))
        ReelKind.CHASE -> Component.text("ЛКМ/ПКМ →", GOLD)
            .append(Component.text("   Пауза ←", LIGHT))
    }

    fun hud(packed: Boolean = false): Component {
        if (state == ReelState.WON) return Component.text("Рыба поймана", GREEN)
        if (state == ReelState.LOST) {
            return Component.text(if (age >= deadline) "Время вышло" else "Леска порвалась", RED)
        }
        val seconds = (deadline - age + 19) / 20
        if (packed) return illustratedBar(seconds)
        val line = Component.text()
            .append(Component.text("${seconds} с  ", if (seconds <= 3) RED else LIGHT))
            .append(scale())
        if (kind != ReelKind.STRIKE) line.append(Component.text("  ${100 * progress / goal}%", LIGHT))
        return line.append(Component.text("  ")).append(cue()).build()
    }

    /** The pointer's central pixel and both edges of the painted band define the hit test. */
    private fun illustratedBar(seconds: Int): Component = art.buttonLabel(254 + 4) {
        fun center(x: Int, text: Component) {
            val width = requireNotNull(DialogTextLayout.naturalWidth(text))
            at(x - width / 2, text, width)
        }
        val board = when (kind) {
            ReelKind.STRIKE -> 0xE200
            ReelKind.TENSION -> if (surge) 0xE202 else 0xE201
            ReelKind.CHASE -> 0xE203
        }
        val band = when (kind) {
            ReelKind.STRIKE -> 0xE210
            ReelKind.TENSION -> 0xE212
            ReelKind.CHASE -> if (destination > target) 0xE216 else 0xE214
        }
        val pointer = when (kind) {
            ReelKind.STRIKE -> when {
                age < readyAt -> 0xE222
                marker in zone -> 0xE221
                else -> 0xE220
            }
            ReelKind.TENSION -> 0xE223
            ReelKind.CHASE -> 0xE224
        }
        at(0, glyph(board), 255)
        at(46 + zone.first, glyph(band + radius - 2), 2 * halfWidth + 1)
        at(42 + marker, glyph(pointer), 10)
        center(26, Component.text("${seconds} с", if (seconds <= 3) RED else LIGHT))
        if (kind != ReelKind.STRIKE) center(194, Component.text("${100 * progress / goal}%", LIGHT))
        center(229, cue())
    }

    private fun cue(): Component = when (kind) {
        ReelKind.STRIKE -> when {
            age < readyAt -> Component.text("Мимо", RED)
            marker in zone -> Component.text("Клик!", GOLD)
            else -> Component.text("Ждите", LIGHT)
        }
        ReelKind.TENSION -> when {
            surge -> Component.text("Рывок", RED)
            marker >= DANGER * CELL - CELL / 2 -> Component.text("Пауза", RED)
            age >= readyAt && suggestPull -> Component.text("Тяните", GOLD)
            else -> Component.text("Пауза", LIGHT)
        }
        // Lead a departing fish by up to half a pull. Allow half a division for reaction time.
        ReelKind.CHASE -> if (age >= readyAt && pullEnd < target + (destination - target).coerceIn(4, 12)) {
            Component.text("Клик →", GOLD)
        } else {
            Component.text("← Пауза", LIGHT)
        }
    }

    private fun scale(): Component {
        val bar = Component.text()
        val first = (target + CELL / 2) / CELL - radius
        val last = first + 2 * radius
        // Rounding two moving points independently can show a miss as a hit on the text scale.
        val nearest = (marker + CELL / 2) / CELL
        val cell = when {
            marker < zone.first -> minOf(nearest, first - 1)
            marker > zone.last -> maxOf(nearest, last + 1)
            else -> nearest.coerceIn(first, last)
        }
        var offset = 0
        fun section(cells: String, color: TextColor) {
            val index = cell - offset
            if (index in cells.indices) {
                if (index > 0) bar.append(Component.text(cells.take(index), color))
                bar.append(Component.text("●", GOLD))
                if (index < cells.lastIndex) bar.append(Component.text(cells.drop(index + 1), color))
            } else {
                bar.append(Component.text(cells, color))
            }
            offset += cells.length
        }
        when (kind) {
            ReelKind.STRIKE -> {
                section("-".repeat(first), TRACK)
                section("=".repeat(2 * radius + 1), GREEN)
                section("-".repeat(16 - last), TRACK)
            }
            ReelKind.TENSION -> {
                section("□".repeat(first), TRACK)
                section("■".repeat(2 * radius + 1), GREEN)
                section("□".repeat(DANGER - last - 1), TRACK)
                section("×".repeat(17 - DANGER), RED)
            }
            ReelKind.CHASE -> {
                val wake = "≈".repeat(radius - 1)
                val fish = if (destination > target) "><>" else "<><"
                section("-".repeat(first), TRACK)
                section(wake + fish + wake, GREEN)
                section("-".repeat(16 - last), TRACK)
            }
        }
        return bar.build()
    }

    private companion object {
        val art = DialogDecoration.library()
        val reelFont = Key.key("arc:fishing_reel")
        fun glyph(point: Int) = Component.text(point.toChar().toString(), WHITE)
            .font(reelFont).shadowColor(ShadowColor.none())

        const val CELL = 8
        const val PULL_TICKS = 6
        const val LAST = 16 * CELL
        const val PASS = (LAST + 4) / 3
        const val DANGER = 14
        val LIGHT = TextColor.color(0xD5E8FB)
        val TRACK = TextColor.color(0x94ADBF)
        val GREEN = TextColor.color(0x60FAC1)
        val GOLD = TextColor.color(0xFFDB4F)
        val RED = TextColor.color(0xFF8686)
    }
}
