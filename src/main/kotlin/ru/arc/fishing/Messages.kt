package ru.arc.fishing

import net.kyori.adventure.text.Component
import ru.arc.text.LocaleCatalog
import ru.arc.text.LocalizedMiniMessage

internal object Messages : LocaleCatalog {
    private val texts = mapOf(
        "bite" to "<yellow>Клюёт!</yellow> <white>Нажмите ПКМ</white>",
        "full" to "<#ffcd87>Освободите ячейку для улова и забросьте снова.</#ffcd87>",
        "stopped" to "<#b7d7de>Леска ослабла. Забросьте удочку снова.</#b7d7de>",
        "switch" to "<#ffcd87>Сначала смотайте удочку или смените слот.</#ffcd87>",
        "data" to "<#ffcd87>Записи пока недоступны. Откройте /fish ещё раз.</#ffcd87>",
        "failed" to "<#ffcd87>Не удалось выдать улов. Сообщите администрации.</#ffcd87>",
        "saved" to "<#9adadf>Улов у вас. Не удалось подтвердить запись в атласе.</#9adadf>",
        "main-hand" to "<#ffcd87>Возьмите удочку в основную руку.</#ffcd87>",
        "no" to "<#ffcd87>Рыбалка здесь недоступна.</#ffcd87>",
        "classic" to "<#a3d8e6>Включена обычная рыбалка.</#a3d8e6>",
        "atlas" to "<#9fe4c3>Включена ловля по атласу. Забросьте удочку в воду.</#9fe4c3>",
    )
    private val messages by lazy { LocalizedMiniMessage(mapOf("ru" to this), { "ru" }) }
    override fun scalar(path: String) = texts[path]
    override fun lines(path: String): List<String>? = null
    operator fun get(path: String): Component = messages.render(path)
}
