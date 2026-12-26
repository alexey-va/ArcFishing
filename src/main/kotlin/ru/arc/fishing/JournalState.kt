package ru.arc.fishing

import com.google.gson.Gson
import com.google.gson.JsonElement
import ru.arc.redis.safety.BoundedJsonCodec
import ru.arc.redis.safety.JsonObjectContract
import ru.arc.redis.safety.JsonResourceBounds
import ru.arc.redis.safety.JsonRootContract
import java.util.UUID

private const val MAX_SPECIES = 128
private const val MAX_RECENT = 128
private const val MAX_SPOT_LENGTH = 96
internal const val NO_RETIRED_CATCHES = -1L
private val speciesId = Regex("[a-z0-9][a-z0-9_.:-]{0,63}")

internal data class JournalCatch(val species: String, val mm: Int, val spot: String, val at: Long) {
    fun validate() {
        require(speciesId.matches(species)) { "Invalid fishing journal species" }
        require(mm > 0) { "Invalid fishing catch size" }
        require(at >= 0L) { "Invalid fishing catch time" }
        validateSpot(spot)
    }
}

internal data class JournalState(
    val entries: Journal,
    val recent: Map<String, JournalCatch>,
    val retiredThrough: Long,
) {
    fun record(id: String, caught: JournalCatch): JournalState {
        val previous = entries[caught.species]
        require(previous != null || entries.size < MAX_SPECIES) { "Fishing journal species limit reached" }

        // A retired receipt cannot be replayed using its original capture time.
        val oldest = if (recent.size == MAX_RECENT) recent.entries.minBy { it.value.at } else null
        val cutoff = maxOf(retiredThrough, oldest?.value?.at ?: NO_RETIRED_CATCHES)
        require(caught.at > cutoff) { "Fishing catch is older than the journal replay limit" }
        val nextRecent = recent.toMutableMap()
        oldest?.let { nextRecent.remove(it.key) }
        nextRecent[id] = caught

        val nextEntry = if (previous == null) {
            JournalEntry(1, caught.mm, caught.at, caught.spot, caught.at)
        } else {
            val first = caught.at < previous.firstAt
            val best = caught.mm > previous.bestMm || (caught.mm == previous.bestMm && caught.at < previous.bestAt)
            JournalEntry(
                Math.incrementExact(previous.count),
                maxOf(previous.bestMm, caught.mm),
                minOf(previous.firstAt, caught.at),
                if (first) caught.spot else previous.firstSpot,
                if (best) caught.at else previous.bestAt,
            )
        }
        return JournalState(entries + (caught.species to nextEntry), nextRecent, cutoff)
    }

    fun validate() {
        require(entries.size in 1..MAX_SPECIES && recent.size in 1..MAX_RECENT) { "Invalid fishing journal size" }
        require(retiredThrough >= NO_RETIRED_CATCHES) { "Invalid fishing journal replay limit" }
        entries.forEach { (species, entry) ->
            require(speciesId.matches(species)) { "Invalid fishing journal species" }
            require(entry.count > 0 && entry.bestMm > 0) { "Invalid fishing journal progress" }
            require(entry.firstAt >= 0L && entry.bestAt >= entry.firstAt) { "Invalid fishing journal progress time" }
            validateSpot(entry.firstSpot)
        }
        recent.forEach { (id, receipt) ->
            val canonicalId = runCatching { UUID.fromString(id).toString() }.getOrNull()
            require(canonicalId == id) { "Invalid fishing catch ID" }
            receipt.validate()
            val entry = requireNotNull(entries[receipt.species]) { "Missing fishing journal entry for receipt" }
            require(receipt.at >= entry.firstAt && receipt.mm <= entry.bestMm) { "Inconsistent fishing journal receipt" }
        }
    }
}

private fun validateSpot(spot: String) {
    require(spot.length in 1..MAX_SPOT_LENGTH && spot.isNotBlank() && spot.none(Char::isISOControl)) {
        "Invalid fishing journal spot"
    }
}

private val stateShape = JsonObjectContract(setOf("entries", "recent", "retiredThrough"))
private val entryShape = JsonObjectContract(setOf("count", "bestMm", "firstAt", "firstSpot", "bestAt"))
private val receiptShape = JsonObjectContract(setOf("species", "mm", "spot", "at"))

internal val journalCodec = BoundedJsonCodec(
    Gson(),
    JournalState::class.java,
    object : JsonRootContract {
        override fun validate(value: JsonElement) {
            stateShape.validate(value)
            val root = value.asJsonObject
            root.get("retiredThrough").requireNumber().longValueExact()
            val entries = root.get("entries")
            val recent = root.get("recent")
            require(entries.isJsonObject && recent.isJsonObject) { "Invalid fishing journal maps" }
            entries.asJsonObject.entrySet().forEach { (_, encoded) ->
                entryShape.validate(encoded)
                val entry = encoded.asJsonObject
                entry.get("count").requireNumber().intValueExact()
                entry.get("bestMm").requireNumber().intValueExact()
                entry.get("firstAt").requireNumber().longValueExact()
                entry.get("bestAt").requireNumber().longValueExact()
                entry.get("firstSpot").requireString()
            }
            recent.asJsonObject.entrySet().forEach { (_, encoded) ->
                receiptShape.validate(encoded)
                val receipt = encoded.asJsonObject
                receipt.get("species").requireString()
                receipt.get("spot").requireString()
                receipt.get("mm").requireNumber().intValueExact()
                receipt.get("at").requireNumber().longValueExact()
            }
        }
    },
    JsonResourceBounds(
        maxCharacters = 192 * 1024,
        maxDepth = 4,
        maxContainerEntries = maxOf(MAX_RECENT, MAX_SPECIES),
        maxTotalNodes = 4 + 6 * MAX_SPECIES + 5 * MAX_RECENT,
        maxStringCharacters = MAX_SPOT_LENGTH,
    ),
    JournalState::validate,
)

// The Gson DTO mapping also accepts coercible strings and fractional numbers. Enforce wire types before it runs.
private fun JsonElement.requireNumber() = asJsonPrimitive.also {
    require(it.isNumber) { "Expected a fishing journal number" }
}.asBigDecimal

private fun JsonElement.requireString() {
    require(isJsonPrimitive && asJsonPrimitive.isString) { "Expected a fishing journal string" }
}
