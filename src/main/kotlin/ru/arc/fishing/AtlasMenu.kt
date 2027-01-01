package ru.arc.fishing

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.JoinConfiguration
import net.kyori.adventure.text.format.NamedTextColor.WHITE
import net.kyori.adventure.text.format.Style
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.entity.Player
import ru.arc.paper.menu.PaperDialogActionId
import ru.arc.paper.menu.PaperDialogBody
import ru.arc.paper.menu.PaperDialogButton
import ru.arc.paper.menu.PaperDialogRuntime
import ru.arc.paper.menu.PaperDialogScreen

internal const val ATLAS_PAGE_SIZE = 8
internal val atlasPageCount = Species.entries.lastIndex / ATLAS_PAGE_SIZE + 1
internal fun atlasPage(index: Int) = Species.entries.drop(index * ATLAS_PAGE_SIZE).take(ATLAS_PAGE_SIZE)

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

internal data class GuideSection(val heading: Component, val lines: List<Component>)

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
        val back = runtime.willReturnAfterShow(player, screen, close)
        val exit = text(if (back) "Назад" else "Закрыть", WHITE)
        val framed = if (!view.packed) screen else screen.copy(exitButton = button(
            "exit", AtlasArt.control(if (back) AtlasArt.BACK else AtlasArt.CLOSE, exit, width = AtlasArt.EXIT),
            exit, AtlasArt.EXIT,
        ) {})
        runtime.openInFlow(player, framed, reopen = { show(player, build) }, closeOnEscape = close)
    }

    internal fun catalogue(view: AtlasView, requestedPage: Int): PaperDialogScreen {
        val last = atlasPageCount - 1
        val page = requestedPage.coerceIn(0, last)
        val opened = Species.entries.count { it.id in view.journal }
        val title = "Атлас рыбака  ${page + 1} / ${last + 1}"
        val species = atlasPage(page)
        val trophy = species.singleOrNull() == Species.SKOREN
        val intro = if (view.packed) AtlasArt.header(view, opened, trophy) else body(buildList {
            val count = if (view.ready) text("Открыто ").append(text("$opened из ${Species.entries.size}", GOLD))
                else text("Записи пока недоступны", GOLD)
            add(when {
                !view.supported -> count.append(text("  ·  Только просмотр"))
                !view.enabled -> count.append(text("  ·  Обычная ловля"))
                else -> count.append(text(if (view.bait == Bait.NONE) "  ·  " else "  ·  Наживка — "))
                    .append(text(view.bait.title, MINT))
            })
            view.target?.let { add(text("Цель — ").append(text(view.name(it), GREEN)).append(text("  ·  ${it.spot.title}"))) }
            if (trophy) {
                val fish = Species.SKOREN
                add(Component.empty())
                add(text("Трофей до ${fish.maxCm} см", GOLD))
                add(TROPHY_CLUE)
                add(Component.empty())
                add(text(fish.kind.label(), CYAN))
                add(text(fish.kind.firstStep(view.packed)))
                add(text(fish.kind.secondStep()))
            }
        })
        fun turn(previous: Boolean): PaperDialogButton {
            val to = page + if (previous) -1 else 1
            val action = if (previous) "previous" else "next"
            if (to !in 0..last) return PaperDialogButton.decoration(
                PaperDialogActionId.of("fill_$action"), if (view.packed) AtlasArt.landscape else Component.empty(), HALF,
            )
            val hint = text(if (previous) "Предыдущая страница" else "Следующая страница")
            val label = if (view.packed) AtlasArt.turn(previous, to + 1)
                else text(if (previous) "‹ Страница ${to + 1}" else "Страница ${to + 1} ›", BLUE)
            return button(action, label, hint, HALF) { player -> show(player) { catalogue(it, to) } }
        }
        val buttons = buildList {
            for (fish in species) {
                val entry = view.journal[fish.id]
                val name = text(view.name(fish), if (entry == null) BODY else TextColor.color(fish.color))
                val place = text(fish.spot.title)
                val best = text(entry?.let { formatLength(it.bestMm) } ?: if (view.ready) "—" else "…",
                    if (entry == null) BODY else GOLD)
                val label = if (view.packed) AtlasArt.fish(fish, entry != null, name) else name.append(text(" ›", WHITE))
                fun facts(icon: Int, action: Component) = if (view.packed) AtlasArt.facts(place, best, icon)
                    else place.append(text(" · ")).append(best).append(text(" · ")).append(action)
                val hint = when {
                    entry == null -> text(fish.clue)
                    fish == Species.SKOREN -> text("Рыба-свинья  ·  Поймано ${entry.count}")
                    else -> text("Поймано ${entry.count}  ·  Рекорд ").append(best)
                }
                add(button("fish_${fish.ordinal}", label, hint, HALF) { player -> show(player) { detail(it, fish) } })
                if (view.supported) {
                    val selected = view.target == fish
                    val pin = if (selected) facts(AtlasArt.MARKED, text("Снять", GOLD))
                        else facts(AtlasArt.PIN, text("Цель", CYAN))
                    val tip = text(if (selected) "Снять цель" else "Выбрать целью — ${view.name(fish)}", WHITE)
                        .append(Component.newline()).append(text("Цель не меняет шанс поимки."))
                    add(button("pin_${fish.ordinal}", pin, tip, HALF) { player ->
                        changeTarget(player, view, fish)
                        show(player) { catalogue(it, page) }
                    })
                } else {
                    val game = facts(AtlasArt.GAME + fish.kind.ordinal, text("Игра ›", CYAN))
                    add(button("game_${fish.ordinal}", game, text(fish.kind.label(), GOLD)
                        .append(Component.newline()).append(text(fish.kind.firstStep(view.packed))), HALF) { show(it, ::games) })
                }
            }
            when {
                !view.ready -> add(shortButton(view, "refresh", "Обновить", AtlasArt.SHORT_WOOD, AtlasArt.FLOAT,
                    text("Обновить записи")) { player -> show(player) { catalogue(it, page) } })
                view.supported -> add(gearButton(view, compact = true))
                else -> add(shortButton(view, "mode_info", "Где ловить", AtlasArt.SHORT_WOOD, AtlasArt.FLOAT) {
                    show(it, ::gear)
                })
            }
            add(shortButton(view, "learn", "Как ловить", AtlasArt.SHORT_BLUE, AtlasArt.BOOK_ICON) { show(it, ::guide) })
            if (last > 0) {
                add(turn(true))
                add(turn(false))
            }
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

    private fun learnButton(
        view: AtlasView, name: String = "Как ловить", hint: Component = Component.empty(),
        open: (AtlasView) -> PaperDialogScreen = ::guide,
    ): PaperDialogButton {
        val label = if (view.packed) AtlasArt.control(AtlasArt.BOOK, text(name, WHITE)) else text("$name ›", WHITE)
        return button("learn", label, hint) { show(it, open) }
    }

    private fun conditions(fish: Species): List<Component> {
        if (fish == Species.SKOREN) return listOf(
            TROPHY_CLUE,
            text("Трофей. Матео его не принимает.", GOLD),
        )
        val where = when (fish.spot) {
            Spot.REEDS -> "У тростника или кувшинки."
            Spot.DEEP -> "Под поплавком от 6 блоков воды."
            Spot.CAVE -> "Водоём ниже Y 48 без света с неба."
            else -> fish.spot.description
        }
        return listOf(text(where), text("Хороший клёв  ·  ").append(text(fish.bite.title, GOLD)))
    }

    internal fun tips(view: AtlasView, fish: Species): PaperDialogScreen {
        val lines = conditions(fish) + listOf(text(fish.kind.firstStep(view.packed), CYAN), text(fish.kind.secondStep()))
        return page(view, "fishing.tips", fish.kind.label(), lines, listOf(learnButton(view, "Все правила")))
    }

    internal fun detail(view: AtlasView, fish: Species): PaperDialogScreen {
        val entry = view.journal[fish.id]
        val selected = view.target == fish
        val title = if (entry != null && fish == Species.SKOREN) "${fish.title} · рыба-свинья" else view.name(fish)
        val best = text(entry?.let { formatLength(it.bestMm) } ?: if (view.ready) "—" else "…", GOLD)
        val place = text(fish.spot.title, CYAN)
        val bait = text(fish.bait.title, MINT)
        val card = if (view.packed) AtlasArt.card(fish, entry != null, best, place, bait)
            else body(listOf(text("Рекорд  ").append(best), place.append(text("  ·  ")).append(bait)))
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
            val hint = buildList {
                add(Component.empty())
                add(text(fish.kind.label(), CYAN))
                addAll(conditions(fish))
                add(Component.empty())
                if (entry != null) {
                    add(text("Поймано ${entry.count}  ·  ${fish.minCm}–${fish.maxCm} см"))
                } else {
                    add(text(if (view.ready) "Имя откроется после поимки." else "Статистика недоступна."))
                }
                add(Component.empty())
            }
            add(learnButton(view, hint = Component.join(JoinConfiguration.newlines(), hint)) { tips(it, fish) })
        }
        return PaperDialogScreen(
            title = if (view.packed) AtlasArt.title(title) else text(title, CYAN), externalTitle = text(title, CYAN),
            body = listOf(card), buttons = buttons, id = "fishing.species",
        )
    }

    private fun shortButton(
        view: AtlasView, id: String, name: String, background: Int, icon: Int,
        hint: Component = Component.empty(), click: (Player) -> Unit,
    ): PaperDialogButton {
        val label = if (view.packed) AtlasArt.control(background, text(name, WHITE), icon, HALF) else text("$name ›", WHITE)
        return button(id, label, hint, HALF, click)
    }

    private fun gearButton(view: AtlasView, compact: Boolean = false): PaperDialogButton {
        val name = when {
            view.busy -> "Текущая наживка"
            !view.canToggle -> "Выбрать наживку"
            !view.enabled -> "Включить ловлю по атласу"
            else -> "Наживка и способ ловли"
        }
        if (compact) {
            val caption = if (view.enabled || view.busy) "Наживка" else "Включить игры"
            val hint = if (view.enabled) text(name).append(Component.newline()).append(text(view.bait.title, MINT)) else text(name)
            return shortButton(view, "gear", caption, AtlasArt.SHORT_GREEN, AtlasArt.baitIcon(view.bait), hint) { show(it, ::gear) }
        }
        val label = if (view.packed) AtlasArt.control(AtlasArt.GREEN, text(name, WHITE), AtlasArt.baitIcon(view.bait))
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
            if (view.supported && !view.busy && view.enabled) for (bait in Bait.entries) {
                val selected = bait == view.bait
                val label = if (selected) text("✔ ${bait.title}", GREEN) else text("○ ${bait.title}", WHITE)
                val control = if (view.packed) AtlasArt.control(if (selected) AtlasArt.SHORT_GREEN else AtlasArt.SHORT_BLUE,
                    if (selected) label else text(bait.title, WHITE), AtlasArt.baitIcon(bait), HALF) else label
                add(button("bait_${bait.ordinal}", control, text(bait.description), HALF) { player ->
                    val now = snapshot(player)
                    if (now.supported && !now.busy && now.enabled && now.bait != bait) changeBait(player, bait)
                    show(player, ::gear)
                })
            }
            if (view.supported && !view.busy && view.canToggle) {
                val label = if (view.enabled) text("Вернуться к обычной ловле", WHITE) else text("Включить ловлю по атласу", GREEN)
                val control = if (view.packed) AtlasArt.control(AtlasArt.WOOD, label, AtlasArt.FLOAT) else label
                add(button("mode", control) { player ->
                    val now = snapshot(player)
                    if (now.supported && !now.busy && now.canToggle && now.enabled == view.enabled) toggle(player)
                    show(player, ::gear)
                })
            }
        }
        val title = when {
            !view.supported -> "Где ловить"
            view.canToggle -> "Наживка и режим"
            else -> "Наживка"
        }
        return page(view, "fishing.gear", title, lines, buttons, columns = if (buttons.size > 1) 2 else 1)
    }

    internal fun guide(view: AtlasView) = guidePage(
        view, "fishing.guide", "Как ловить",
        listOf(
            section("Удочка",
                text("Возьмите обычную удочку в основную руку."),
                text("Оставьте ячейку для улова.")),
            section("Заброс",
                mouse(view, right = true).append(text(" Забросьте удочку в воду.")),
                text("При сигнале ").append(text("«Клюёт!»", GOLD)).append(text(" нажмите ещё раз."))),
            section("Вываживание",
                text("На экране появится одна из трёх игр."),
                text("Следите за подсказками на шкале."),
                text("Чтобы отменить ловлю, смените слот.", MINT)),
        ),
        listOf(
            shortButton(view, "places", "Где ловить", AtlasArt.SHORT_GREEN, AtlasArt.FLOAT,
                text("Места и наживка")) { show(it, ::places) },
            shortButton(view, "games", "Три игры", AtlasArt.SHORT_BLUE, AtlasArt.BOOK_ICON) { show(it, ::games) },
        ),
    )

    internal fun places(view: AtlasView) = guidePage(
        view, "fishing.places", "Места и наживка",
        listOf(
            section("Где ловить",
                text("На спавне игры уже включены."),
                text("На Выживании введите ").append(text("/fish on", GOLD)).append(text("."))),
            section("Наживка",
                text("Это бесплатная приманка для рыбы."),
                text("Выберите её до заброса."),
                text("На любимую наживку рыба клюёт чаще.")),
            section("Как выбрать место",
                text("Ищите место из карточки рыбы."),
                text("Для глубины нужно от 6 блоков воды."),
                text("В пруду попробуйте ").append(text("тесто", GOLD)).append(text(".")),
                text("У тростника насадите ").append(text("червя", GOLD)).append(text(".")),
                text("Выберите цель для подсказок у воды.", MINT)),
        ),
        if (view.supported) listOf(gearButton(view)) else emptyList(),
    )

    internal fun games(view: AtlasView): PaperDialogScreen {
        val controls = text("Нажимайте ").append(mouse(view, right = false)).append(text(" или ")).append(mouse(view, right = true))
        val sections = listOf(section("Управление", controls)) + ReelKind.entries.map { kind ->
            section(kind.label(), text(kind.firstStep(view.packed)), text(kind.secondStep(), MINT))
        }
        return guidePage(view, "fishing.games", "Три игры", sections, emptyList())
    }

    private fun mouse(view: AtlasView, right: Boolean): Component {
        if (!view.packed) return text(if (right) "ПКМ" else "ЛКМ", GOLD)
        return Component.text(if (right) '\uE53C' else '\uE53B', WHITE)
            .font(Style.DEFAULT_FONT).decoration(TextDecoration.BOLD, false).decoration(TextDecoration.ITALIC, false)
    }

    private fun section(name: String, vararg lines: Component) = GuideSection(text(name, CYAN), lines.toList())

    private fun guidePage(
        view: AtlasView, id: String, title: String, sections: List<GuideSection>, buttons: List<PaperDialogButton>,
    ): PaperDialogScreen {
        val content = if (view.packed) AtlasArt.guide(sections) else body(buildList {
            sections.forEachIndexed { index, section ->
                if (index > 0) add(Component.empty())
                add(section.heading)
                addAll(section.lines)
            }
        })
        return PaperDialogScreen(
            title = if (view.packed) AtlasArt.title(title) else text(title, CYAN), externalTitle = text(title, CYAN),
            body = listOf(content), buttons = buttons, id = id, columns = if (buttons.size == 2) 2 else 1,
        )
    }

    private fun page(
        view: AtlasView, id: String, title: String, lines: List<Component>, buttons: List<PaperDialogButton>,
        columns: Int = 1,
    ) = PaperDialogScreen(
        title = if (view.packed) AtlasArt.title(title) else text(title, CYAN), externalTitle = text(title, CYAN),
        body = listOf(if (view.packed) AtlasArt.paper(lines) else body(lines)),
        buttons = buttons, id = id, columns = columns,
    )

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
        const val WIDTH = AtlasArt.ROW
        const val HALF = AtlasArt.HALF
        val BLUE = TextColor.color(0x92BED8)
        val BODY = TextColor.color(0xE8DFD2)
        val CYAN = TextColor.color(0x86DCF1)
        val GREEN = TextColor.color(0x9BD48D)
        val GOLD = TextColor.color(0xF4D87A)
        val MINT = TextColor.color(0x85DFC4)
        val TROPHY_CLUE = text("Только ${Species.SKOREN.bait.title.lowercase()} у тростника или кувшинки.", MINT)

        fun text(value: String, color: TextColor = BODY) = Component.text(value, color)

        fun body(lines: List<Component>, width: Int = 294) =
            PaperDialogBody(Component.join(JoinConfiguration.newlines(), lines), width)

        fun button(id: String, label: Component, tooltip: Component = Component.empty(), width: Int = WIDTH, click: (Player) -> Unit) =
            PaperDialogButton(PaperDialogActionId.of(id), label, tooltip, width) { click(it.player) }
    }
}
