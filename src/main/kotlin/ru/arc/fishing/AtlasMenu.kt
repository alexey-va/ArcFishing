package ru.arc.fishing

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.JoinConfiguration
import net.kyori.adventure.text.format.NamedTextColor.WHITE
import net.kyori.adventure.text.format.TextColor
import org.bukkit.entity.Player
import ru.arc.paper.menu.DialogTextLayout
import ru.arc.paper.menu.PaperDialogActionId
import ru.arc.paper.menu.PaperDialogBody
import ru.arc.paper.menu.PaperDialogButton
import ru.arc.paper.menu.PaperDialogRuntime
import ru.arc.paper.menu.PaperDialogScreen

internal data class AtlasView(
    val journal: Journal,
    val target: Species?,
    val bait: Bait,
    val enabled: Boolean,
    val supported: Boolean,
    val spot: Spot?,
    val packed: Boolean,
    val ready: Boolean,
    val canToggle: Boolean,
    val busy: Boolean = false,
) {
    fun name(fish: Species): String =
        if (fish.id in journal) fish.title else "Вид ${(fish.ordinal + 1).toString().padStart(2, '0')}"
}

internal class AtlasMenu(
    private val runtime: PaperDialogRuntime,
    private val snapshot: (Player) -> AtlasView,
    private val select: (Player, Species?) -> Unit,
    private val changeBait: (Player, Bait) -> Unit,
    private val toggle: (Player) -> Unit,
) {
    fun open(player: Player, page: Int = 0) {
        runtime.beginFlow(player)
        show(player) { catalogue(it, page) }
    }

    private fun show(player: Player, build: (AtlasView) -> PaperDialogScreen) {
        val view = snapshot(player)
        val screen = build(view)
        val close = player.getMetadata("arc-menu-escape").any { it.asString() == "close" }
        val back = screen.id != "fishing.atlas" && !close
        val exit = text(if (back) "Назад" else "Закрыть", WHITE)
        val framed = if (!view.packed) screen else screen.copy(exitButton = button(
            "exit", AtlasArt.control(if (back) AtlasArt.BACK else AtlasArt.CLOSE, exit, width = AtlasArt.EXIT),
            exit, AtlasArt.EXIT,
        ) {})
        runtime.openInFlow(player, framed, reopen = { show(player, build) }, closeOnEscape = close)
    }

    internal fun catalogue(view: AtlasView, requestedPage: Int): PaperDialogScreen {
        val last = Species.entries.lastIndex / PAGE_SIZE
        val page = requestedPage.coerceIn(0, last)
        val opened = Species.entries.count { it.id in view.journal }
        val title = "Атлас рыбака   ${page + 1} / ${last + 1}"
        val intro = if (view.packed) AtlasArt.header(view, opened) else body(buildList {
            val count = if (view.ready) text("Открыто ").append(text("$opened из ${Species.entries.size}", GOLD))
                else text("Записи пока недоступны", GOLD)
            add(when {
                !view.supported -> count.append(text("  ·  Только просмотр"))
                !view.enabled -> count.append(text("  ·  Обычная ловля"))
                else -> count.append(text(if (view.bait == Bait.NONE) "  ·  " else "  ·  Наживка — "))
                    .append(text(view.bait.title, MINT))
            })
            view.target?.let { add(text("Цель — ").append(text(view.name(it), GREEN)).append(text("  ·  ${it.spot.title}"))) }
        })
        fun turn(previous: Boolean): PaperDialogButton {
            val to = (page + if (previous) -1 else 1).mod(last + 1)
            val action = if (previous) "previous" else "next"
            val hint = text(if (previous) "Предыдущая страница" else "Следующая страница")
            val label = if (view.packed) AtlasArt.tab(if (previous) AtlasArt.PREVIOUS else AtlasArt.NEXT, to + 1)
                else text(if (previous) "‹ ${to + 1}" else "${to + 1} ›", CYAN)
            return button(action, label, hint, AtlasArt.TAB) { player -> show(player) { catalogue(it, to) } }
        }
        val buttons = buildList {
            for (fish in Species.entries.drop(page * PAGE_SIZE).take(PAGE_SIZE)) {
                val entry = view.journal[fish.id]
                val name = text(view.name(fish), if (entry == null) BODY else TextColor.color(fish.color))
                val place = text(fish.spot.title)
                val best = text(entry?.let { formatLength(it.bestMm) } ?: if (view.ready) "—" else "…",
                    if (entry == null) BODY else GOLD)
                val label = if (view.packed) AtlasArt.fish(fish, entry != null, name, place, best)
                    else name.append(text("  ·  ")).append(place).append(text("  ·  ")).append(best).append(text(" ›", WHITE))
                val hint = when {
                    entry == null -> text(fish.clue)
                    fish == Species.SKOREN -> text("Рыба-свинья  ·  Поймано ${entry.count}")
                    else -> text("Поймано ${entry.count}  ·  Рекорд ").append(best)
                }
                add(button("fish_${fish.ordinal}", label, hint) { player -> show(player) { detail(it, fish) } })
                if (view.supported) {
                    val selected = view.target == fish
                    val pin = if (view.packed) AtlasArt.tab(if (selected) AtlasArt.MARKED else AtlasArt.PIN)
                        else text(if (selected) "Снять" else "Цель", if (selected) GOLD else CYAN)
                    val tip = text(if (selected) "Снять цель" else "Выбрать целью — ${view.name(fish)}", WHITE)
                        .append(Component.newline()).append(text("Цель не меняет шанс поимки."))
                    add(button("pin_${fish.ordinal}", pin, tip, AtlasArt.TAB) { player ->
                        changeTarget(player, view, fish)
                        show(player) { catalogue(it, page) }
                    })
                } else {
                    val game = if (view.packed) AtlasArt.tab(AtlasArt.GAME + fish.kind.ordinal) else text("Игра", CYAN)
                    add(button("game_${fish.ordinal}", game, text(fish.kind.label(), GOLD)
                        .append(Component.newline()).append(text(fish.kind.firstStep(view.packed))), AtlasArt.TAB) { show(it, ::guide) })
                }
            }
            if (!view.ready) {
                val refresh = text("Обновить записи", WHITE)
                add(button("refresh", if (view.packed) AtlasArt.control(AtlasArt.WOOD, refresh, AtlasArt.FLOAT) else refresh) { player ->
                    show(player) { catalogue(it, page) }
                })
            } else if (view.supported) add(gearButton(view))
            else {
                val where = text("Где ловить", WHITE)
                add(button("mode_info", if (view.packed) AtlasArt.control(AtlasArt.WOOD, where, AtlasArt.FLOAT) else where) {
                    show(it, ::gear)
                })
            }
            add(turn(true))
            add(learnButton(view))
            add(turn(false))
        }
        return PaperDialogScreen(
            title = if (view.packed) AtlasArt.title(title) else text(title, CYAN),
            externalTitle = text(title, CYAN), body = listOf(intro), buttons = buttons,
            id = "fishing.atlas", columns = 2,
        )
    }

    private fun changeTarget(player: Player, before: AtlasView, fish: Species) {
        val now = snapshot(player)
        if (now.supported && now.target == before.target) select(player, if (before.target == fish) null else fish)
    }

    private fun learnButton(view: AtlasView): PaperDialogButton {
        val label = if (view.packed) AtlasArt.control(AtlasArt.BOOK, text("Как ловить", WHITE)) else text("Как ловить ›", WHITE)
        return button("learn", label) { show(it, ::guide) }
    }

    internal fun detail(view: AtlasView, fish: Species): PaperDialogScreen {
        val entry = view.journal[fish.id]
        val selected = view.target == fish
        val lines = buildList {
            if (entry == null) {
                addAll(wrap(fish.clue, 176, GOLD))
                while (size < 3) add(Component.empty())
                add(text(if (view.ready) "Имя появится после поимки." else "Статистика недоступна."))
            } else {
                val length = "Длина от ${fish.minCm} до ${fish.maxCm} см"
                add(text(if (fish == Species.SKOREN) "Рыба-свинья" else length, TextColor.color(fish.color)))
                add(text("Поймано ").append(text(entry.count.toString(), GOLD)))
                add(text("Рекорд ").append(text(formatLength(entry.bestMm), GOLD)))
                add(when {
                    fish == Species.SKOREN -> text(length)
                    view.spot != null -> text("Сейчас здесь — ").append(text(view.spot.title, CYAN))
                    else -> Component.empty()
                })
            }
            val spot = text(fish.spot.title, CYAN).append(text("  ·  ")).append(text(fish.bait.title, MINT))
            if (fish == Species.SKOREN) {
                add(text("Только здесь  ·  ").append(spot))
                add(text("Трофей. Матео его не принимает.", GOLD))
            } else {
                add(text("Чаще клюёт  ·  ").append(spot))
                add(text("Хороший клёв  ·  ").append(text(fish.bite.title, GOLD)))
            }
            add(text(when (fish.spot) {
                Spot.REEDS -> "У тростника или кувшинки."
                Spot.DEEP -> "Глубина под поплавком — от 6 блоков."
                Spot.CAVE -> "Водоём ниже Y 48 без света с неба."
                else -> fish.spot.description
            }))
            add(text(fish.kind.label(), GOLD))
            add(text(fish.kind.firstStep(view.packed)))
            add(text(fish.kind.secondStep()))
        }
        val buttons = buildList {
            if (view.supported) {
                val caption = text(if (selected) "Снять цель" else "Выбрать целью", WHITE)
                val label = if (view.packed) AtlasArt.control(if (selected) AtlasArt.GOLD else AtlasArt.WOOD, caption, AtlasArt.FLAG)
                    else caption
                add(button("target", label, text("Цель подскажет место и наживку. Шанс поимки не меняется.")) { player ->
                    changeTarget(player, view, fish)
                    show(player) { detail(it, fish) }
                })
                add(gearButton(view))
            }
            add(learnButton(view))
        }
        return page(view, "fishing.species", view.name(fish), lines, buttons, fish)
    }

    private fun gearButton(view: AtlasView): PaperDialogButton {
        val name = when {
            view.busy -> "Текущая наживка"
            !view.canToggle -> "Выбрать наживку"
            !view.enabled -> "Включить ловлю по атласу"
            else -> "Наживка и способ ловли"
        }
        val label = if (view.packed) AtlasArt.control(AtlasArt.GREEN, text(name, WHITE), AtlasArt.BAIT + view.bait.ordinal)
            else text("$name ›", WHITE)
        return button("gear", label) { show(it, ::gear) }
    }

    internal fun gear(view: AtlasView): PaperDialogScreen {
        val lines = when {
            !view.supported -> listOf(
                text("Здесь можно только читать атлас.", GOLD), text("На спавне игры включены."),
                text("На Выживании включите их в атласе."), text("До этого действует обычная ловля."),
            )
            view.busy -> listOf(
                text("Идёт ловля", CYAN), text(view.bait.title, MINT), Component.empty(),
                text("Закончите заброс для смены наживки."),
            )
            !view.enabled -> listOf(
                text("Сейчас действует обычная ловля.", GOLD), text("Включите атлас для игр и новых видов."),
                text("Наживка бесплатна."), text("Её можно сменить до заброса."),
            )
            else -> listOf(
                text("Наживка бесплатна. Выберите до заброса.", CYAN),
                view.target?.let { text("Для цели — ").append(text(it.bait.title, MINT)) }
                    ?: text("Подходящие виды будут клевать чаще."),
            )
        }
        val buttons = buildList {
            if (view.supported && !view.busy && view.canToggle) {
                val label = if (view.enabled) text("Вернуться к обычной ловле", WHITE) else text("Включить ловлю по атласу", GREEN)
                val control = if (view.packed) AtlasArt.control(AtlasArt.WOOD, label, AtlasArt.FLOAT) else label
                add(button("mode", control) { player ->
                    val now = snapshot(player)
                    if (now.supported && !now.busy && now.canToggle && now.enabled == view.enabled) toggle(player)
                    show(player, ::gear)
                })
            }
            if (view.supported && !view.busy && view.enabled) for (bait in Bait.entries) {
                val selected = bait == view.bait
                val label = if (selected) text("✔ ${bait.title}", GREEN) else text("○ ${bait.title}", WHITE)
                val control = if (view.packed) AtlasArt.control(if (selected) AtlasArt.GREEN else AtlasArt.BLUE,
                    if (selected) label else text(bait.title, WHITE), AtlasArt.BAIT + bait.ordinal) else label
                add(button("bait_${bait.ordinal}", control, text(bait.description)) { player ->
                    val now = snapshot(player)
                    if (now.supported && !now.busy && now.enabled && now.bait != bait) changeBait(player, bait)
                    show(player, ::gear)
                })
            }
        }
        val title = when {
            !view.supported -> "Где ловить"
            view.canToggle -> "Наживка и способ ловли"
            else -> "Наживка"
        }
        return page(view, "fishing.gear", title, lines, buttons)
    }

    internal fun guide(view: AtlasView): PaperDialogScreen {
        fun key(right: Boolean): Component {
            val icon = if (!view.packed) Component.empty() else text(if (right) "🂡 " else "🂠 ", WHITE)
            return icon.append(text(if (right) "ПКМ" else "ЛКМ", GOLD))
        }
        val lines = buildList {
            add(text("Забросьте обычную удочку в воду."))
            add(text("При сигнале ").append(text("«Клюёт!»", GOLD)).append(text(" нажмите ")).append(key(true)))
            add(text("В игре нажимайте ").append(key(false)).append(text(" или ")).append(key(true)))
            add(text("Для отмены смените слот."))
            for (kind in ReelKind.entries) {
                add(text(kind.label(), CYAN))
                add(text(kind.firstStep(view.packed)))
                add(text(kind.secondStep()))
            }
            add(text("Когда клюёт", CYAN))
            add(text("Дождь, полнолуние или утренняя зорька."))
        }
        return page(view, "fishing.guide", "Как ловить", lines,
            if (view.supported) listOf(gearButton(view)) else emptyList())
    }

    private fun page(
        view: AtlasView, id: String, title: String, lines: List<Component>, buttons: List<PaperDialogButton>,
        species: Species? = null,
    ) = PaperDialogScreen(
        title = if (view.packed) AtlasArt.title(title) else text(title, CYAN), externalTitle = text(title, CYAN),
        body = listOf(if (view.packed) AtlasArt.paper(lines, species, species?.id in view.journal) else body(lines)),
        buttons = buttons, id = id,
    )

    private fun wrap(value: String, width: Int, color: TextColor): List<Component> = buildList {
        var line = ""
        for (word in value.split(' ')) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (requireNotNull(DialogTextLayout.naturalWidth(text(next))) <= width) line = next
            else {
                add(text(line, color))
                line = word
            }
        }
        add(text(line, color))
    }

    private fun ReelKind.label() = when (this) {
        ReelKind.STRIKE -> "Подсечка"
        ReelKind.TENSION -> "Натяжение"
        ReelKind.CHASE -> "Погоня"
    }

    private fun ReelKind.firstStep(packed: Boolean) = when (this) {
        ReelKind.STRIKE -> "Нажмите, пока ${if (packed) "поплавок" else "●"} в зелёной зоне."
        ReelKind.TENSION -> "Держите ${if (packed) "бегунок" else "●"} в зелёной зоне до 100%."
        ReelKind.CHASE -> "Ведите ${if (packed) "стрелку" else "●"} за рыбкой до 100%."
    }

    private fun ReelKind.secondStep() = when (this) {
        ReelKind.STRIKE -> "Промах? Дождитесь следующего прохода."
        ReelKind.TENSION -> "Клик тянет леску. На рывке — пауза."
        ReelKind.CHASE -> "Клик ведёт вправо, пауза — влево."
    }

    private companion object {
        const val PAGE_SIZE = 4
        const val WIDTH = AtlasArt.ROW
        val BODY = TextColor.color(0xE8DFD2)
        val CYAN = TextColor.color(0x86DCF1)
        val GREEN = TextColor.color(0x9BD48D)
        val GOLD = TextColor.color(0xF4D87A)
        val MINT = TextColor.color(0x85DFC4)

        fun text(value: String, color: TextColor = BODY) = Component.text(value, color)

        fun body(lines: List<Component>, width: Int = 294) =
            PaperDialogBody(Component.join(JoinConfiguration.newlines(), lines), width)

        fun button(id: String, label: Component, tooltip: Component = Component.empty(), width: Int = WIDTH, click: (Player) -> Unit) =
            PaperDialogButton(PaperDialogActionId.of(id), label, tooltip, width) { click(it.player) }
    }
}
