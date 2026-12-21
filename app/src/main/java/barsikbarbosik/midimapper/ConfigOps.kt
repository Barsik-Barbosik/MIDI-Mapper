package barsikbarbosik.midimapper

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
            List(page.knobSettings.size) { values.getOrElse(start + it) { 0 } }.also { start += page.knobSettings.size }
        }
    }

    fun add(state: PagedState, page: KnobPage): PagedState =
        PagedState(
            state.config.copy(pages = state.config.pages + page),
            perPage(state.config, state.values).flatten() + List(page.knobSettings.size) { 0 }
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

    /** The file a config is saved in: its name without characters a file name can't have. */
    fun fileNameFor(configName: String): String {
        val clean = configName.replace(forbidden, "_").trim().trimStart('.')
        return (clean.ifEmpty { "Config" }) + ".json"
    }
}
