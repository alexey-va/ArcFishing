package ru.arc.fishing

import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.JoinConfiguration
import net.kyori.adventure.text.format.NamedTextColor.BLACK
import net.kyori.adventure.text.format.NamedTextColor.WHITE
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor
import ru.arc.paper.menu.DialogDecoration
import ru.arc.paper.menu.DialogHeading
import ru.arc.paper.menu.DialogTextLayout
import ru.arc.paper.menu.PaperDialogBody

/** Logical pixels in arc:fishing. Bitmap advances include Minecraft's one-pixel gap. */
internal object AtlasArt {
    const val ROW = 250
    const val HALF = 143
    const val EXIT = 92
    const val PIN = 0xE160
    const val MARKED = 0xE161
    const val PREVIOUS = 0xE1D3
    const val NEXT = 0xE1D4
    const val SHORT_GREEN = 0xE1D5
    const val SHORT_BLUE = 0xE1D6
    const val SHORT_WOOD = 0xE1D7
    const val GREEN = 0xE164
    const val BOOK = 0xE165
    const val GOLD = 0xE166
    const val WOOD = 0xE167
    const val RED = 0xE168
    const val CLOSE = 0xE169
    const val BACK = 0xE16A
    const val GAME = 0xE16B
    const val BLUE = 0xE16E
    const val FLAG = 0xE175
    const val BOOK_ICON = 0xE176
    const val FLOAT = 0xE177

    // Atlas rows 5–8 are reserved for the flag, book, float and fishing mode.
    private val Bait.iconRow: Int get() = when (this) {
        Bait.NONE -> 0
        Bait.WORM -> 1
        Bait.DOUGH -> 2
        Bait.SHRIMP -> 3
        Bait.GLOW -> 4
        Bait.BEER -> 9
    }

    fun baitIcon(bait: Bait) = 0xE170 + bait.iconRow

    private const val WIDTH = HALF * 2 + 2
    private val font = Key.key("arc:fishing")
    private val art = DialogDecoration.library()
    private val cream = TextColor.color(0xFFE6A5)
    private val mint = TextColor.color(0x99F1C9)

    private fun glyph(point: Int) = Component.text(point.toChar().toString(), WHITE)
        .font(font).shadowColor(ShadowColor.none())

    private fun DialogDecoration.Row.write(x: Int, label: Component) =
        at(x, label, requireNotNull(DialogTextLayout.naturalWidth(label)))

    private fun DialogDecoration.Row.center(x: Int, label: Component) {
        val width = requireNotNull(DialogTextLayout.naturalWidth(label))
        at(x - width / 2, label, width)
    }

    private fun frame(width: Int, draw: DialogDecoration.Row.() -> Unit) =
        art.buttonLabel(width, draw).color(WHITE)

    // The client measures height by wrapping again at the actual line width. Keep the
    // bitmap's final 1px advance even when a later negative spacer moves back over it.
    private fun bodyLine(canvas: Int = 248, draw: DialogDecoration.Row.() -> Unit) =
        frame(canvas + 1 + 4, draw)

    fun title(value: String) = frame(258) {
        at(0, glyph(0xE150), 255)
        center(127, DialogHeading.H3.apply(Component.text(value, cream)))
    }

    fun header(view: AtlasView, opened: Int, trophy: Boolean): PaperDialogBody {
        val target = view.target?.takeIf { view.enabled && view.supported }
        val top = bodyLine(WIDTH) {
            at(0, glyph(0xE1E0), 145)
            at(144, glyph(0xE1E1), 145)
            if (view.ready) {
                write(9, Component.text("Открыто", cream))
                write(56, Component.text("$opened / ${Species.entries.size}", mint))
                if (opened > 0) at(9, Component.text("\uE180".repeat(opened), WHITE)
                    .font(font).shadowColor(ShadowColor.none()), opened * 5)
            } else {
                at(8, glyph(0xE195), 87)
                write(9, Component.text("Статистика", cream))
            }
            if (!view.supported) at(254, glyph(0xE194), 32)
            if (target != null) {
                center(234, Component.text("Цель", cream))
            } else {
                val fishing = view.enabled && view.supported
                at(191, glyph(0xE181 + if (fishing) view.bait.iconRow else 7), 19)
                write(213, Component.text(if (fishing) "На крючке" else "Режим", cream))
            }
        }
        val status = when {
            !view.supported -> "Просмотр"
            !view.enabled -> "Обычная"
            target != null -> view.name(target)
            view.bait == Bait.NONE -> "Пусто"
            else -> view.bait.title
        }
        val bottom = bodyLine(WIDTH) {
            if (!view.ready) write(9, Component.text("недоступна", cream))
            if (target == null) write(213, Component.text(status, mint))
            else center(234, Component.text(status, mint))
        }
        val rows = buildList {
            if (trophy) addAll(trophyScene(Species.SKOREN.id in view.journal))
            add(top)
            add(bottom)
        }
        return PaperDialogBody(Component.join(JoinConfiguration.newlines(), rows), WIDTH + 12)
    }

    // The lake header starts just below the portrait and covers the card's original legend.
    private fun trophyScene(known: Boolean) = List(7) { index ->
        bodyLine(WIDTH) {
            when (index) {
                0 -> {
                    at(20, glyph(0xE196), 249)
                    at(108, glyph(if (known) 0xE1C0 else 0xE1C1), 73)
                }
                1 -> center(72, Component.text("Трофей", cream))
                2 -> center(72, Component.text("до ${Species.SKOREN.maxCm} см", mint))
                4 -> {
                    at(187, glyph(0xE181 + Species.SKOREN.bait.iconRow), 19)
                    center(230, Component.text("Только", WHITE))
                }
                5 -> center(230, Component.text("на ${Species.SKOREN.bait.title.lowercase()}", cream))
            }
        }
    }

    fun fish(fish: Species, known: Boolean, name: Component) = frame(HALF) {
        at(-1, glyph(if (known) 0xE1D0 else 0xE1D1), HALF - 1)
        val sprite = when {
            fish == Species.SKOREN -> if (known) 0xE140 else 0xE141
            known -> 0xE100 + fish.ordinal
            else -> 0xE110 + fish.ordinal
        }
        at(5, glyph(sprite), 25)
        write(37, name)
        write(129, Component.text("›", mint))
    }

    fun facts(place: Component, best: Component, mark: Int) = frame(HALF) {
        at(-1, glyph(0xE1D2), HALF - 1)
        center(23, place)
        center(76, best)
        at(106, glyph(mark), 35)
    }

    fun control(background: Int, label: Component, icon: Int? = null, width: Int = ROW) = frame(width) {
        at(-1, glyph(background), width - 1)
        if (icon != null) at(8, glyph(icon), 19)
        center(if (width == EXIT) 49 else (width - 4) / 2, label)
    }

    // The same 143 px village crop and hover masks as the other illustrated journals.
    val landscape = art.buttonLabel(HALF) {
        val bottom = Component.text(Character.toString(0xF2003), BLACK).font(Key.key("arc:pylon"))
        val matte = Component.text(Character.toString(0xF5015), BLACK).font(Key.key("arc:skills"))
        at(-2, bottom, 87)
        at(HALF - 88, bottom, 87)
        at(-2, matte, 142)
        at(0, matte, 142)
        at(-1, DialogDecoration.Glyph(0xF9091, 142))
    }.shadowColor(ShadowColor.none())

    fun turn(previous: Boolean, page: Int) = frame(HALF) {
        at(-1, glyph(if (previous) PREVIOUS else NEXT), HALF - 1)
        center(if (previous) 76 else 63, Component.text("Страница $page", cream))
    }

    /** Ten native text rows reserve a 248×98 canvas. Only the record and the bottom legend carry text. */
    fun card(fish: Species, known: Boolean, best: Component, place: Component, bait: Component): PaperDialogBody {
        val portrait = when {
            fish == Species.SKOREN -> if (known) 0xE1C0 else 0xE1C1
            known -> 0xE1A0 + fish.ordinal
            else -> 0xE1B0 + fish.ordinal
        }
        fun DialogDecoration.Row.legend(x: Int, icon: Int, value: Component) {
            val left = x - (22 + requireNotNull(DialogTextLayout.naturalWidth(value))) / 2
            at(left, glyph(icon), 19)
            write(left + 22, value)
        }
        val rows = List(10) { index ->
            bodyLine {
                when (index) {
                    0 -> {
                        at(0, glyph(0xE196), 249)
                        at(88, glyph(portrait), 73)
                    }
                    1 -> center(52, Component.text("Рекорд", cream))
                    2 -> center(52, best)
                    8 -> {
                        legend(63, FLOAT, place)
                        legend(184, baitIcon(fish.bait), bait)
                    }
                }
            }
        }
        return PaperDialogBody(Component.join(JoinConfiguration.newlines(), rows), 260)
    }

    /** The heading and its brass rule share a baseline even if a client wraps an earlier line. */
    fun guide(sections: List<GuideSection>): PaperDialogBody {
        val rows = buildList {
            sections.forEachIndexed { index, section ->
                if (index > 0) add(guideLine(0xE1D9, Component.empty()))
                add(guideLine(if (index == 0) 0xE1D8 else 0xE1DA, section.heading))
                for ((i, line) in section.lines.withIndex()) {
                    val last = index == sections.lastIndex && i == section.lines.lastIndex
                    add(guideLine(if (last) 0xE1DB else 0xE1D9, line))
                }
            }
        }
        return PaperDialogBody(Component.join(JoinConfiguration.newlines(), rows), 276)
    }

    private fun guideLine(background: Int, label: Component) = bodyLine {
        at(0, glyph(background), 249)
        center(124, label)
    }

    fun paper(lines: List<Component>): PaperDialogBody {
        val background = when (lines.size) {
            2 -> 0xE190
            4 -> 0xE191
            else -> error("No illustrated page for ${lines.size} lines")
        }
        val rows = lines.mapIndexed { index, label ->
            bodyLine {
                if (index == 0) at(0, glyph(background), 249)
                center(124, label)
            }
        }
        return PaperDialogBody(Component.join(JoinConfiguration.newlines(), rows), 260)
    }
}
