package id.tapumi.pos.order

/** A Tambahan group as the register shows it. */
data class ModifierGroup(
    val id: String,
    val name: String,
    val minSelect: Int,
    val maxSelect: Int,
    val options: List<ModifierOption>
)

data class ModifierOption(
    val id: String,
    val name: String,
    val price: Long,
    val available: Boolean
)

/** Rules for choosing Tambahan (docs/ORDERS.md → Baris pesanan). */
object Modifiers {
    sealed interface Problem {
        /** Fewer than min chosen, e.g. "Level gula" wajib 1. */
        data class TooFew(
            val groupId: String,
            val min: Int
        ) : Problem

        data class TooMany(
            val groupId: String,
            val max: Int
        ) : Problem

        data class Unavailable(
            val modifierId: String
        ) : Problem

        data class Unknown(
            val modifierId: String
        ) : Problem
    }

    /** Checks a selection (modifier ids per group id) against every group's min/max. */
    fun validate(
        groups: List<ModifierGroup>,
        chosen: Map<String, Set<String>>
    ): List<Problem> {
        val out = mutableListOf<Problem>()
        val known = groups.associateBy { it.id }
        for ((groupId, ids) in chosen) {
            val g = known[groupId]
            if (g == null) {
                ids.forEach { out += Problem.Unknown(it) }
                continue
            }
            for (id in ids) {
                val opt = g.options.firstOrNull { it.id == id }
                when {
                    opt == null -> out += Problem.Unknown(id)
                    !opt.available -> out += Problem.Unavailable(id)
                }
            }
        }
        for (g in groups) {
            val n = chosen[g.id]?.size ?: 0
            if (n < g.minSelect) out += Problem.TooFew(g.id, g.minSelect)
            if (g.maxSelect > 0 && n > g.maxSelect) out += Problem.TooMany(g.id, g.maxSelect)
        }
        return out
    }

    /** Toggling an option in a single-choice group replaces the previous choice. */
    fun toggle(
        group: ModifierGroup,
        current: Set<String>,
        optionId: String
    ): Set<String> =
        when {
            optionId in current -> current - optionId
            group.maxSelect == 1 -> setOf(optionId)
            group.maxSelect > 0 && current.size >= group.maxSelect -> current
            else -> current + optionId
        }

    /** Unit price of a line = Varian price + chosen Tambahan prices. */
    fun unitPrice(
        variantPrice: Long,
        groups: List<ModifierGroup>,
        chosen: Map<String, Set<String>>
    ): Long =
        variantPrice +
            groups.sumOf { g -> g.options.filter { it.id in chosen[g.id].orEmpty() }.sumOf { it.price } }
}
