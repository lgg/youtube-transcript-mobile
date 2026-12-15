package io.github.lgg.youtubetranscript

internal val defaultNavigationOrder = listOf("guide", "main", "history", "settings")

/** The bar is disabled separately so hiding it never destroys the user's layout. */
internal data class NavigationPreferences(
    val order: List<String> = defaultNavigationOrder,
    val visible: Set<String> = defaultNavigationOrder.toSet(),
    val showLabels: Boolean = true,
    val showBar: Boolean = true
) {
    val tabs: List<String> get() = if (showBar) order.filter { it in visible } else emptyList()
    fun headerRoutes(screen:String):List<String> = when {
        screen=="main" -> listOf("history","settings").filterNot {it in tabs}
        screen in defaultNavigationOrder && "main" !in tabs -> listOf("main")
        else -> emptyList()
    }
    fun toggle(route: String, enabled: Boolean): NavigationPreferences {
        if (route !in defaultNavigationOrder) return this
        val next = if (enabled) visible + route else visible - route
        return if (next.size >= 2) copy(visible = next) else this
    }
    fun move(route: String, destination: Int): NavigationPreferences {
        val from = order.indexOf(route)
        if (from < 0 || destination !in order.indices || from == destination) return this
        return copy(order = order.toMutableList().apply { add(destination, removeAt(from)) })
    }
    fun encode(): String = listOf(order.joinToString(","), visible.joinToString(","), showLabels.toString(), showBar.toString()).joinToString("|")
    companion object {
        fun decode(raw: String?): NavigationPreferences {
            val parts = raw?.split('|') ?: return NavigationPreferences()
            if (parts.size != 4) return NavigationPreferences()
            val order = parts[0].split(',').filter { it in defaultNavigationOrder }.distinct() +
                defaultNavigationOrder.filter { it !in parts[0].split(',') }
            val visible = parts[1].split(',').filter { it in defaultNavigationOrder }.toSet()
            return NavigationPreferences(order, visible.takeIf { it.size >= 2 } ?: defaultNavigationOrder.toSet(),
                parts[2].toBooleanStrictOrNull() ?: true, parts[3].toBooleanStrictOrNull() ?: true)
        }
    }
}
