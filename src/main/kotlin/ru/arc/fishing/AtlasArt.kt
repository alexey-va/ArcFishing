package ru.arc.fishing

import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.JoinConfiguration
import net.kyori.adventure.text.format.NamedTextColor.WHITE
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor
import ru.arc.paper.menu.DialogDecoration
import ru.arc.paper.menu.DialogTextLayout
import ru.arc.paper.menu.PaperDialogBody

/** Logical pixels in arc:fishing. Bitmap advances include Minecraft's one-pixel gap. */
internal object AtlasArt {
    const val ROW = 250
    const val TAB = 36
    const val EXIT = 92
    const val PIN = 0xE160
    const val MARKED = 0xE161
    const val PREVIOUS = 0xE162
    const val NEXT = 0xE163
    const val GREEN = 0xE164
    const val BOOK = 0xE165
    const val GOLD = 0xE166
    const val WOOD = 0xE167
    const val RED = 0xE168
    const val CLOSE = 0xE169
    const val BACK = 0xE16A
    const val GAME = 0xE16B
    const val BLUE = 0xE16E
    const val BAIT = 0xE170
    const val FLAG = 0xE175
    const val FLOAT = 0xE177

    private const val WIDTH = ROW + 2 + TAB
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

    fun title(value: String) = frame(258) {
        at(0, glyph(0xE150), 255)
        center(127, Component.text(value, cream))
    }

    fun header(view: AtlasView, opened: Int): PaperDialogBody {
        val top = frame(WIDTH + 4) {
            at(0, glyph(0xE151), 145)
            at(144, glyph(0xE152), 145)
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
            at(191, glyph(0xE181 + if (view.enabled && view.supported) view.bait.ordinal else 7), 19)
            write(213, Component.text(if (view.supported && view.enabled) "Наживка" else "Режим", cream))
        }
        val status = when {
            !view.supported -> "Просмотр"
            !view.enabled -> "Обычная"
            else -> view.bait.title
        }
        val bottom = frame(WIDTH + 4) {
            if (!view.ready) write(9, Component.text("недоступна", cream))
            write(213, Component.text(status, mint))
        }
        return PaperDialogBody(Component.join(JoinConfiguration.newlines(), top, bottom), WIDTH + 12)
    }

    fun fish(fish: Species, known: Boolean, name: Component, place: Component, best: Component) = frame(ROW) {
        at(-1, glyph(if (known) 0xE120 else 0xE121), 249)
        val sprite = when {
            fish == Species.SKOREN -> if (known) 0xE140 else 0xE141
            known -> 0xE100 + fish.ordinal
            else -> 0xE110 + fish.ordinal
        }
        at(5, glyph(sprite), 25)
        write(37, name)
        write(128, place)
        write(232 - requireNotNull(DialogTextLayout.naturalWidth(best)), best)
        write(238, Component.text("›", mint))
    }

    fun control(background: Int, label: Component, icon: Int? = null, width: Int = ROW) = frame(width) {
        at(-1, glyph(background), width - 1)
        if (icon != null) at(8, glyph(icon), 19)
        center(if (width == EXIT) 49 else (width - 4) / 2, label)
    }

    fun tab(background: Int, page: Int? = null) = frame(TAB) {
        at(-1, glyph(background), TAB - 1)
        if (page != null) write(if (background == PREVIOUS) 20 else 6, Component.text(page.toString(), cream))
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
            frame(252) {
                when (index) {
                    0 -> {
                        at(0, glyph(0xE196), 249)
                        at(88, glyph(portrait), 73)
                    }
                    1 -> center(52, Component.text("Рекорд", cream))
                    2 -> center(52, best)
                    8 -> {
                        legend(63, FLOAT, place)
                        legend(184, BAIT + fish.bait.ordinal, bait)
                    }
                }
            }
        }
        return PaperDialogBody(Component.join(JoinConfiguration.newlines(), rows), 260)
    }

    fun paper(lines: List<Component>): PaperDialogBody {
        val background = when (lines.size) {
            2 -> 0xE190
            4 -> 0xE191
            15 -> 0xE193
            else -> error("No illustrated page for ${lines.size} lines")
        }
        val rows = lines.mapIndexed { index, label ->
            frame(252) {
                if (index == 0) at(0, glyph(background), 249)
                center(124, label)
            }
        }
        return PaperDialogBody(Component.join(JoinConfiguration.newlines(), rows), 260)
    }
}
