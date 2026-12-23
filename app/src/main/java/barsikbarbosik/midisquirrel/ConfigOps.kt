package barsikbarbosik.midisquirrel

import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/*
 * Page and config bookkeeping as plain Kotlin (no Android), so it can be unit tested.
 * Knob values are one flat list across pages (in page order): every page change moves them along.
 */

/** A config plus the flat knob values that go with its pages. */
data class PagedState(val config: MidiConfig, val values: List<Int>)

object PageOps {
    /** The flat [values] cut into one list per page (missing values are 0, extra ones are dropped). */
    private fun perPage(config: MidiConfig, values: List<Int>): List<List<Int>> {
        var start = 0
        return config.pages.map { page ->
            List(page.controls.size) { values.getOrElse(start + it) { 0 } }.also { start += page.controls.size }
        }
    }

    fun add(state: PagedState, page: ControlPage): PagedState =
        PagedState(
            state.config.copy(pages = state.config.pages + page),
            perPage(state.config, state.values).flatten() + List(page.controls.size) { 0 }
        )

    /** Moves page [from] to position [to]; null if either index is out of range. */
    fun move(state: PagedState, from: Int, to: Int): PagedState? {
        val pages = state.config.pages
        if (from !in pages.indices || to !in pages.indices) return null
        if (from == to) return state
        val newPages = pages.toMutableList().apply { add(to, removeAt(from)) }
        val newValues = perPage(state.config, state.values).toMutableList().apply { add(to, removeAt(from)) }
        return PagedState(state.config.copy(pages = newPages), newValues.flatten())
    }

    /** Removes page [index]; null if out of range or it is the only page (a config always has one). */
    fun delete(state: PagedState, index: Int): PagedState? {
        val pages = state.config.pages
        if (index !in pages.indices || pages.size <= 1) return null
        val newValues = perPage(state.config, state.values).filterIndexed { i, _ -> i != index }
        return PagedState(state.config.copy(pages = pages.filterIndexed { i, _ -> i != index }), newValues.flatten())
    }

    /** Renames page [index] (trimmed); null if out of range or the name is blank. */
    fun rename(config: MidiConfig, index: Int, name: String): MidiConfig? {
        val clean = name.trim()
        if (index !in config.pages.indices || clean.isEmpty()) return null
        return config.copy(pages = config.pages.mapIndexed { i, p -> if (i == index) p.copy(name = clean) else p })
    }
}

object ConfigFiles {
    private val forbidden = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    /** Lenient reader: a file from a newer app version may carry fields this one doesn't know. */
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun toJson(config: MidiConfig): String = json.encodeToString(config)

    /** Result of reading a config file someone hands us (import). */
    sealed class Parsed {
        data class Ok(val config: MidiConfig) : Parsed()
        data class Bad(val problem: String) : Parsed()
    }

    fun parse(text: String): Parsed {
        if (text.isBlank()) return Parsed.Bad("The file is empty")
        val config = try {
            // every MidiConfig field has a default, so any JSON object would decode: require the pages
            val root = json.parseToJsonElement(text)
            if (root !is JsonObject || root["pages"] !is JsonArray) return Parsed.Bad("Not a MIDI Squirrel config")
            json.decodeFromJsonElement(MidiConfig.serializer(), root)
        } catch (e: SerializationException) {
            return Parsed.Bad("Not a MIDI Squirrel config (${e.message?.lineSequence()?.firstOrNull()?.take(80)})")
        } catch (e: IllegalArgumentException) {
            return Parsed.Bad("Not a MIDI Squirrel config")
        }
        if (config.pages.isEmpty()) return Parsed.Bad("The config has no pages")
        if (config.pages.any { it.controls.isEmpty() }) return Parsed.Bad("A page in the config has no controls")
        return Parsed.Ok(config.copy(configName = config.configName.trim().ifEmpty { "Imported" }))
    }

    /** [name], or "name (2)", "name (3)" … : the first that doesn't clash with [existing] (by file name). */
    fun uniqueName(name: String, existing: Collection<String>): String {
        val taken = existing.map { fileNameFor(it).lowercase() }.toSet()
        if (fileNameFor(name).lowercase() !in taken) return name
        var n = 2
        while (fileNameFor("$name ($n)").lowercase() in taken) n++
        return "$name ($n)"
    }

    /** The file a config is saved in: its name without characters a file name can't have. */
    fun fileNameFor(configName: String): String {
        val clean = configName.replace(forbidden, "_").trim().trimStart('.')
        return (clean.ifEmpty { "Config" }) + ".json"
    }
}

/** Knob positions kept between runs (prefs), as "12,0,127,…" in the flat knob order. */
object ControlValues {
    fun encode(values: List<Int>): String = values.joinToString(",")

    /** [text] as exactly [count] values: missing or unreadable ones are 0, extra ones are dropped. */
    fun decode(text: String?, count: Int): List<Int> {
        val parts = text?.split(',').orEmpty()
        return List(count) { parts.getOrNull(it)?.trim()?.toIntOrNull() ?: 0 }
    }
}
