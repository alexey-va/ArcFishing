package ru.arc.fishing

import kotlin.random.Random

internal enum class Spot(val title: String, val description: String) {
    POND("Пруд", "Мелкая вода вдали от реки и моря."),
    RIVER("Река", "Забросьте удочку в русло реки."),
    REEDS("Камыши", "Направьте поплавок к тростнику или кувшинкам."),
    SEA("Море", "Мелководье на пляже или в океане."),
    DEEP("Глубина", "Найдите место, где под поплавком шесть блоков воды."),
    CAVE("Пещера", "Водоём ниже Y 48, куда не проникает свет с неба."),
}

internal enum class Bait(val title: String, val description: String) {
    NONE("Без наживки", "На клёв влияют только место и погода."),
    WORM("Червь", "Любимая наживка щуки, окуня, сома и осетра."),
    DOUGH("Тесто", "Клюют карп, кефаль, золотая рыбка и древолаз."),
    SHRIMP("Креветка", "Привлекает тунца, луциана, сардину и осьминога."),
    GLOW("Светлячок", "Привлекает медуз, рыбу-луну и лосося Пустоты."),
    BEER("Пиво", "На пиво у тростника или кувшинки клюёт трофей."),
}

internal enum class Bite(val title: String) {
    NORMAL("Обычный клёв"), RAIN("Дождь"), MOON("Полнолуние"), DAWN("Утренняя зорька");

    companion object {
        fun now(time: Long, day: Long, raining: Boolean) = when {
            raining -> RAIN
            time in 13000..22999 && day.mod(8L) == 0L -> MOON
            time >= 23000 || time < 1500 -> DAWN
            else -> NORMAL
        }
    }
}

// Stable external item IDs and sprite order. Length ranges match the fish accepted by Mateo.
internal enum class Species(
    val id: String, val title: String, val minCm: Int, val maxCm: Int, val spot: Spot, val bait: Bait,
    val kind: ReelKind, val color: Int, val clue: String, val bite: Bite, val model: Int,
) {
    TUNA("tuna_fish", "Тунец", 40, 180, Spot.DEEP, Bait.SHRIMP, ReelKind.CHASE, 0x86d9ff,
        "На зорьке за стайкой мелочи по глубине проходит серебряная стрела.", Bite.DAWN, 50001),
    PIKE("pike_fish", "Щука", 25, 140, Spot.REEDS, Bait.WORM, ReelKind.STRIKE, 0x9be799,
        "Следите за всплесками между стеблями. В дождь хищница выходит из засады.", Bite.RAIN, 50004),
    GOLD("gold_fish", "Золотая рыбка", 3, 25, Spot.POND, Bait.DOUGH, ReelKind.STRIKE, 0xffd96a,
        "В тихой воде мерцает золотая чешуя. Особенно ярко в полнолуние.", Bite.MOON, 50007),
    PERCH("perch_fish", "Окунь", 10, 50, Spot.RIVER, Bait.WORM, ReelKind.STRIKE, 0xffca78,
        "Полосатая стайка на заре охотится на речной отмели.", Bite.DAWN, 50010),
    MULLET("mullet_fish", "Кефаль", 20, 70, Spot.SEA, Bait.DOUGH, ReelKind.STRIKE, 0x94e3d3,
        "С первым светом серебряные бока мелькают у песчаного пляжа.", Bite.DAWN, 50013),
    SARDINE("sardine_fish", "Сардина", 8, 25, Spot.SEA, Bait.SHRIMP, ReelKind.STRIKE, 0xc3ddff,
        "Дождевые капли маскируют мелкую рябь у берега моря.", Bite.RAIN, 50016),
    CARP("carp_fish", "Карп", 20, 100, Spot.POND, Bait.DOUGH, ReelKind.TENSION, 0xf8be7c,
        "После первых капель над илом в пруду поднимаются цепочки пузырьков.", Bite.RAIN, 50019),
    CATFISH("cat_fish", "Сом", 30, 250, Spot.DEEP, Bait.WORM, ReelKind.TENSION, 0x9ec8ff,
        "Усатый великан в дождь поднимается со дна глубокого омута.", Bite.RAIN, 50022),
    OCTOPUS("octopus", "Осьминог", 10, 150, Spot.CAVE, Bait.SHRIMP, ReelKind.TENSION, 0xd09bff,
        "Даже в тёмной пещере восемь щупалец чувствуют полную луну.", Bite.MOON, 50025),
    SUNFISH("sunfish", "Рыба-луна", 40, 240, Spot.DEEP, Bait.GLOW, ReelKind.TENSION, 0xffe587,
        "Когда луна круглая, в глубине видно сразу два её отражения.", Bite.MOON, 50028),
    SNAPPER("red_snapper_fish", "Красный луциан", 15, 95, Spot.SEA, Bait.SHRIMP, ReelKind.CHASE, 0xff9b87,
        "Алая спинка на рассвете сливается с морской гладью.", Bite.DAWN, 50031),
    VOID_SALMON("salmon_void_fish", "Лосось Пустоты", 25, 110, Spot.CAVE, Bait.GLOW, ReelKind.CHASE, 0xd598ff,
        "В полнолуние под землёй остаётся тонкий фиолетовый след.", Bite.MOON, 50034),
    WOODSKIP("woodskip_fish", "Древолаз", 10, 45, Spot.REEDS, Bait.DOUGH, ReelKind.CHASE, 0xaeda78,
        "На рассвете перепрыгивает с одной кувшинки на другую.", Bite.DAWN, 50037),
    STURGEON("sturgeon_fish", "Осётр", 50, 220, Spot.RIVER, Bait.WORM, ReelKind.TENSION, 0xa7dcea,
        "В дождь вдоль речного дна движется спина в костяной броне.", Bite.RAIN, 50040),
    BLUE("blue_jellyfish", "Синяя медуза", 2, 35, Spot.CAVE, Bait.GLOW, ReelKind.STRIKE, 0x84c4ff,
        "В подземной заводи под полной луной загорается голубой фонарик.", Bite.MOON, 50043),
    PINK("pink_jellyfish", "Розовая медуза", 3, 45, Spot.SEA, Bait.GLOW, ReelKind.STRIKE, 0xf8a6da,
        "В полнолуние у морского берега пульсирует розовый колокол.", Bite.MOON, 50046),
    SKOREN("skoren", "Скорен", 12, 75, Spot.REEDS, Bait.BEER, ReelKind.CHASE, 0xffa6bd,
        "За тростником слышно хрюканье. Попробуйте пиво.", Bite.NORMAL, 50170);

    fun weight(water: Spot, lure: Bait, weather: Bite): Int {
        require(this != SKOREN)
        return 1 + (if (spot == water) 3 else 0) + (if (bait == lure) 2 else 0) +
            (if (bite == weather) 1 else 0)
    }

    companion object {
        val regular = entries.filter { it != SKOREN }
        fun pick(spot: Spot, bait: Bait, bite: Bite, random: Random): Species {
            if (spot == SKOREN.spot && bait == SKOREN.bait && random.nextInt(8) == 0) return SKOREN
            var point = random.nextInt(regular.sumOf { it.weight(spot, bait, bite) })
            return regular.first { point -= it.weight(spot, bait, bite); point < 0 }
        }
    }
}

internal fun formatLength(mm: Int): String =
    if (mm % 10 == 0) "${mm / 10} см" else "${mm / 10},${mm % 10} см"
