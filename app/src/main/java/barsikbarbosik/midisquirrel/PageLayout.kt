package barsikbarbosik.midisquirrel

/*
 * Where the controls sit on a page's grid, as plain Kotlin (no Android) so it can be unit tested.
 * Every page of a config has the same grid; a control takes one cell and empty cells stay empty.
 * Moving a control only changes its cell, never its place in the page's list (which the flat values follow).
 */
object PageLayout {
    /** Grid sizes Setup offers. A config with more controls than that may get more rows (see [normalize]). */
    val COLUMNS = 2..10
    val ROWS = 1..6

    data class Cell(val column: Int, val row: Int)

    fun cellOf(control: ControlSettings) = Cell(control.column, control.row)

    /** The index of the control in [column], [row], or null if the cell is empty. */
    fun indexAt(page: ControlPage, column: Int, row: Int): Int? =
        page.controls.indexOfFirst { it.column == column && it.row == row }.takeIf { it >= 0 }

    /** The first empty cell after [after] (reading order, wrapping around), or null if the grid is full. */
    fun freeCell(page: ControlPage, columns: Int, rows: Int, after: Cell? = null): Cell? {
        val taken = page.controls.mapTo(HashSet()) { cellOf(it) }
        val size = columns * rows
        val start = if (after == null) 0 else after.row * columns + after.column + 1
        for (n in 0 until size) {
            val i = (start + n) % size
            val cell = Cell(i % columns, i / columns)
            if (cell !in taken) return cell
        }
        return null
    }

    /**
     * Controls keep their cell; those without one (or outside the grid, or on a taken one) go to the first empty
     * cell, in list order. The grid must be big enough for all of them.
     */
    fun normalize(page: ControlPage, columns: Int, rows: Int): ControlPage {
        val taken = HashSet<Cell>()
        val keeps = page.controls.map { c ->
            c.column in 0 until columns && c.row in 0 until rows && taken.add(cellOf(c))
        }
        if (keeps.all { it }) return page
        var next = 0
        return page.copy(controls = page.controls.mapIndexed { i, c ->
            if (keeps[i]) c else {
                while (Cell(next % columns, next / columns) in taken) next++
                val cell = Cell(next % columns, next / columns)
                taken.add(cell)
                c.copy(column = cell.column, row = cell.row)
            }
        })
    }

    /** A loaded or imported config made consistent: a legal grid, big enough for every page, one control per cell. */
    fun normalize(config: MidiConfig): MidiConfig {
        val columns = config.columns.coerceIn(COLUMNS)
        val needed = (fullest(config) + columns - 1) / columns
        val rows = maxOf(needed, config.rows.coerceIn(ROWS))
        return config.copy(columns = columns, rows = rows, pages = config.pages.map { normalize(it, columns, rows) })
    }

    /** The most controls any page has: the grid can't be smaller. */
    fun fullest(config: MidiConfig): Int = config.pages.maxOfOrNull { it.controls.size } ?: 0

    /** A new grid size for every page; null if a page has more controls than it holds. */
    fun resize(config: MidiConfig, columns: Int, rows: Int): MidiConfig? {
        if (columns < 1 || rows < 1 || fullest(config) > columns * rows) return null
        return config.copy(columns = columns, rows = rows, pages = config.pages.map { normalize(it, columns, rows) })
    }

    /** Puts control [index] in [column], [row]; a control already there takes its old cell. */
    fun move(page: ControlPage, index: Int, column: Int, row: Int): ControlPage {
        val moving = page.controls.getOrNull(index) ?: return page
        val other = indexAt(page, column, row)
        return page.copy(controls = page.controls.mapIndexed { i, c ->
            when (i) {
                index -> c.copy(column = column, row = row)
                other -> c.copy(column = moving.column, row = moving.row)
                else -> c
            }
        })
    }

    /** Indices of the page's controls in reading order (row by row). */
    fun ordered(page: ControlPage): List<Int> =
        page.controls.indices.sortedWith(compareBy({ page.controls[it].row }, { page.controls[it].column }))

    /** "Knob 3": the type's name with the lowest number no control on the page has. */
    fun nextName(page: ControlPage, type: ControlType): String {
        val used = page.controls.mapTo(HashSet()) { it.name }
        var n = 1
        while ("${type.short} $n" in used) n++
        return "${type.short} $n"
    }

    /** True for a name the app gave ("Knob 3"), which may be renumbered or follow the type. */
    fun isDefaultName(name: String, type: ControlType) = Regex("${type.short} \\d+").matches(name)

    /**
     * The name of a control changing from [type] to [newType]: a default name follows the type, keeping its
     * number if no other control has it; a name the user gave stays.
     */
    fun nameForType(page: ControlPage, index: Int, name: String, type: ControlType, newType: ControlType): String {
        if (!isDefaultName(name, type)) return name
        val others = page.copy(controls = page.controls.filterIndexed { i, _ -> i != index })
        val same = newType.short + name.removePrefix(type.short)
        return if (others.controls.none { it.name == same }) same else nextName(others, newType)
    }
}
