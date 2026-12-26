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

/** One server tick per step. The visible cells are also the hit test. */
internal class ReelGame(val kind: ReelKind, seed: Int, assisted: Boolean = false) {
    private val random = Random(seed)
    private val radius = if (assisted) 3 else 2
    private val driftTicks = if (assisted) 7 else 6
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
    private var marker = if (kind == ReelKind.TENSION) 2 else 0
    private var target = if (kind == ReelKind.TENSION) 8 else random.nextInt(8, 12)
    private val zone get() = target - radius..target + radius

    private var surge = false
    private var changeAt = random.nextInt(6, 9) * 6
    private var destination = random.nextInt(5, 7)
    private var swimAt = 7

    fun tick(): ReelState {
        if (state != ReelState.RUNNING) return state
        age++
        if (age >= deadline) {
            state = ReelState.LOST
            return state
        }
        when (kind) {
            ReelKind.STRIKE -> {
                val step = (age - 12).coerceAtLeast(0) / 2
                marker = LAST - abs(LAST - step % (2 * LAST))
            }
            ReelKind.TENSION -> {
                if (age % 6 == 0) move(if (surge) 1 else -1)
                if (age == changeAt) {
                    surge = !surge
                    changeAt += 6 * if (surge) random.nextInt(3, 5) else random.nextInt(6, 9)
                }
            }
            ReelKind.CHASE -> {
                if (age % driftTicks == 0) move(-1)
                if (age == swimAt) {
                    target += destination.compareTo(target)
                    if (target == destination) {
                        destination = if (target < 8) random.nextInt(10, 13) else random.nextInt(5, 7)
                    }
                    swimAt += if (progress < goal / 2) 7 else 5
                }
            }
        }
        if (kind != ReelKind.STRIKE && marker in zone) {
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
            move(3)
        }
        return state
    }

    private fun move(delta: Int) {
        marker = (marker + delta).coerceIn(0, LAST)
        if (kind == ReelKind.TENSION && marker == LAST) state = ReelState.LOST
    }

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

    /** Each of the 17 hit cells owns exactly 8 pixels, starting after the clock at x=42. */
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
        at(42 + 8 * zone.first, glyph(band + radius - 2), 8 * (2 * radius + 1) + 1)
        at(42 + 8 * marker, glyph(pointer), 10)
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
            marker >= DANGER -> Component.text("Пауза", RED)
            age >= readyAt && marker <= zone.first -> Component.text("Тяните", GOLD)
            else -> Component.text("Пауза", LIGHT)
        }
        ReelKind.CHASE -> if (age >= readyAt && marker < target) {
            Component.text("Клик →", GOLD)
        } else {
            Component.text("← Пауза", LIGHT)
        }
    }

    private fun scale(): Component {
        val bar = Component.text()
        var offset = 0
        fun section(cells: String, color: TextColor) {
            val index = marker - offset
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
                section("-".repeat(zone.first), TRACK)
                section("=".repeat(2 * radius + 1), GREEN)
                section("-".repeat(LAST - zone.last), TRACK)
            }
            ReelKind.TENSION -> {
                section("□".repeat(zone.first), TRACK)
                section("■".repeat(2 * radius + 1), GREEN)
                section("□".repeat(DANGER - zone.last - 1), TRACK)
                section("×".repeat(LAST - DANGER + 1), RED)
            }
            ReelKind.CHASE -> {
                val wake = "≈".repeat(radius - 1)
                val fish = if (destination > target) "><>" else "<><"
                section("-".repeat(zone.first), TRACK)
                section(wake + fish + wake, GREEN)
                section("-".repeat(LAST - zone.last), TRACK)
            }
        }
        return bar.build()
    }

    private companion object {
        val art = DialogDecoration.library()
        val reelFont = Key.key("arc:fishing_reel")
        fun glyph(point: Int) = Component.text(point.toChar().toString(), WHITE)
            .font(reelFont).shadowColor(ShadowColor.none())

        const val LAST = 16
        const val DANGER = 14
        val LIGHT = TextColor.color(0xD5E8FB)
        val TRACK = TextColor.color(0x94ADBF)
        val GREEN = TextColor.color(0x60FAC1)
        val GOLD = TextColor.color(0xFFDB4F)
        val RED = TextColor.color(0xFF8686)
    }
}
