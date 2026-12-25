package cv.toolkit.screens

import kotlin.math.max

internal enum class DiffKind { SAME, REMOVED, ADDED }

/** A line of the comparison with its line numbers, counted from 1, in the texts that contain it. */
internal class DiffRow(val kind: DiffKind, val text: String, val oldLine: Int?, val newLine: Int?)

/**
 * The shortest list of removed and added lines that turns [old] into [new].
 * Uses Myers' algorithm in the variant that splits the problem in the middle: it needs little memory
 * and is quick when the texts are alike. [onStep] is called often and may throw to stop the work.
 */
internal fun diffLines(
    old: List<String>,
    new: List<String>,
    ignoreCase: Boolean = false,
    ignoreSpaces: Boolean = false,
    onStep: () -> Unit = {},
): List<DiffRow> {
    fun key(line: String): String {
        var text = line
        if (ignoreSpaces) text = text.filterNot { it.isWhitespace() }
        if (ignoreCase) text = text.lowercase()
        return text
    }

    // Numbers compare much faster than long lines.
    val ids = HashMap<String, Int>()
    val a = IntArray(old.size) { index -> ids.getOrPut(key(old[index])) { ids.size } }
    val b = IntArray(new.size) { index -> ids.getOrPut(key(new[index])) { ids.size } }

    // A line that only one text has can't be shared, so the search doesn't need to see it.
    val inOld = BooleanArray(ids.size).also { seen -> a.forEach { seen[it] = true } }
    val inNew = BooleanArray(ids.size).also { seen -> b.forEach { seen[it] = true } }
    val candidatesA = a.indices.filter { inNew[a[it]] }.toIntArray()
    val candidatesB = b.indices.filter { inOld[b[it]] }.toIntArray()
    val matcher = LineMatcher(IntArray(candidatesA.size) { a[candidatesA[it]] }, IntArray(candidatesB.size) { b[candidatesB[it]] }, onStep)
    matcher.match()
    val keptOld = BooleanArray(a.size)
    val keptNew = BooleanArray(b.size)
    candidatesA.forEachIndexed { index, line -> keptOld[line] = matcher.sharedA[index] }
    candidatesB.forEachIndexed { index, line -> keptNew[line] = matcher.sharedB[index] }

    val rows = ArrayList<DiffRow>(max(a.size, b.size))
    var i = 0
    var j = 0
    while (i < old.size || j < new.size) {
        when {
            i < old.size && !keptOld[i] -> rows += DiffRow(DiffKind.REMOVED, old[i], ++i, null)
            j < new.size && !keptNew[j] -> rows += DiffRow(DiffKind.ADDED, new[j], null, ++j)
            else -> rows += DiffRow(DiffKind.SAME, new[j], ++i, ++j)
        }
    }
    return rows
}

private class LineMatcher(private val a: IntArray, private val b: IntArray, private val onStep: () -> Unit) {
    val sharedA = BooleanArray(a.size)
    val sharedB = BooleanArray(b.size)

    fun match() {
        match(0, a.size, 0, b.size)
    }

    private fun match(fromA: Int, toA: Int, fromB: Int, toB: Int) {
        var startA = fromA
        var startB = fromB
        var endA = toA
        var endB = toB
        while (startA < endA && startB < endB && a[startA] == b[startB]) share(startA++, startB++)
        while (startA < endA && startB < endB && a[endA - 1] == b[endB - 1]) share(--endA, --endB)
        if (startA == endA || startB == endB) return
        val run = middleRun(startA, endA, startB, endB)
        for (offset in 0 until run.length) share(startA + run.x + offset, startB + run.y + offset)
        match(startA, startA + run.x, startB, startB + run.y)
        match(startA + run.x + run.length, endA, startB + run.y + run.length, endB)
    }

    private fun share(indexA: Int, indexB: Int) {
        sharedA[indexA] = true
        sharedB[indexB] = true
    }

    /** A run of shared lines, possibly empty, that a shortest edit path passes through halfway. */
    private class Run(val x: Int, val y: Int, val length: Int)

    /** Searches from both ends at once until the two paths meet. Diagonals are numbered x - y. */
    private fun middleRun(startA: Int, endA: Int, startB: Int, endB: Int): Run {
        val n = endA - startA
        val m = endB - startB
        val delta = n - m
        val odd = delta % 2 != 0
        val limit = (n + m + 1) / 2
        val zero = limit + 1
        val forward = IntArray(2 * limit + 3)
        val backward = IntArray(2 * limit + 3)
        for (d in 0..limit) {
            onStep()
            // Diagonals outside the grid are skipped.
            val low = -(d - 2 * max(0, d - m))
            val high = d - 2 * max(0, d - n)
            for (k in low..high step 2) {
                var x = furthest(forward, zero + k, k, d)
                var y = x - k
                val startX = x
                while (x < n && y < m && a[startA + x] == b[startB + y]) {
                    x++
                    y++
                }
                forward[zero + k] = x
                val other = delta - k
                if (odd && other > -d && other < d && x + backward[zero + other] >= n) return Run(startX, startX - k, x - startX)
            }
            for (k in low..high step 2) {
                var x = furthest(backward, zero + k, k, d)
                var y = x - k
                val startX = x
                while (x < n && y < m && a[endA - 1 - x] == b[endB - 1 - y]) {
                    x++
                    y++
                }
                backward[zero + k] = x
                val other = delta - k
                if (!odd && other >= -d && other <= d && x + forward[zero + other] >= n) return Run(n - x, m - y, x - startX)
            }
        }
        error("The two searches always meet")
    }

    private fun furthest(reach: IntArray, at: Int, k: Int, d: Int): Int =
        if (k == -d || (k != d && reach[at - 1] < reach[at + 1])) reach[at + 1] else reach[at - 1] + 1
}
