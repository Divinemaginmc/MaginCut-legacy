package com.example.engine

/**
 * Boot ordering for AbsoluteMagin: engines declare `dependsOn`, we start them in dependency order.
 * Pure Kotlin so it is unit-tested on the JVM (see AbsoluteMaginTest).
 */
object EngineGraph {

    data class Node(val id: String, val dependsOn: List<String> = emptyList(), val critical: Boolean = false)

    sealed class Result {
        /** Start order. Critical engines (and whatever they need) come first; ties keep install order. */
        data class Ok(val order: List<String>, val missing: Map<String, List<String>>) : Result()
        data class Cycle(val path: List<String>) : Result()
    }

    /**
     * Topological order. A dependency that isn't installed is reported in [Result.Ok.missing] and ignored,
     * so one absent plug-in never blocks boot. A cycle is an error: no engine of the cycle can start first.
     */
    fun order(nodes: List<Node>): Result {
        val byId = LinkedHashMap<String, Node>()
        nodes.forEach { byId.putIfAbsent(it.id, it) }
        val missing = LinkedHashMap<String, List<String>>()
        byId.values.forEach { n ->
            val gone = n.dependsOn.filter { it !in byId }
            if (gone.isNotEmpty()) missing[n.id] = gone
        }

        // Everything a critical engine needs must also boot early.
        val early = HashSet<String>()
        fun markEarly(id: String, seen: MutableSet<String> = HashSet()) {
            if (!seen.add(id)) return
            early += id
            byId[id]?.dependsOn?.filter { it in byId }?.forEach { markEarly(it, seen) }
        }
        byId.values.filter { it.critical }.forEach { markEarly(it.id) }

        val out = ArrayList<String>()
        val state = HashMap<String, Int>() // 1 = visiting, 2 = done
        val stack = ArrayList<String>()
        var cycle: List<String>? = null

        fun visit(id: String) {
            if (cycle != null) return
            when (state[id]) {
                2 -> return
                1 -> { cycle = stack.subList(stack.indexOf(id), stack.size).toList() + id; return }
            }
            state[id] = 1; stack += id
            byId[id]!!.dependsOn.filter { it in byId }.forEach { visit(it) }
            stack.removeAt(stack.size - 1); state[id] = 2
            out += id
        }

        byId.keys.filter { it in early }.forEach { visit(it) }
        byId.keys.filter { it !in early }.forEach { visit(it) }
        cycle?.let { return Result.Cycle(it) }
        return Result.Ok(out, missing)
    }
}
