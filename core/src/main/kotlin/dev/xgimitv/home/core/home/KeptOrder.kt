package dev.xgimitv.home.core.home

/** [fresh] in the saved [order]; what is new goes last, what is gone drops out (AC-11). No order = [fresh]. */
fun <T> keepOrder(fresh: List<T>, order: List<String>?, id: (T) -> String): List<T> {
    if (order == null) return fresh
    val place = HashMap<String, Int>(order.size * 2)
    order.forEachIndexed { index, key -> place[key] = index }
    return fresh.sortedBy { place[id(it)] ?: order.size }
}
