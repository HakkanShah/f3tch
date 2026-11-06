package com.f3tch.sources.accessibility

import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText

/**
 * Walks an accessibility node tree and pulls out readable text.
 *
 * ### Bounded on every axis
 *
 * A node tree can be enormous — a long chat or feed is thousands of nodes —
 * and this runs on the main thread of an accessibility service, where a slow
 * traversal stalls the entire system's accessibility pipeline, not just f3tch.
 * So the walk is capped on node count, depth and total characters, and it is
 * breadth-first so that the caps spend the budget on the nodes nearest the
 * top of the screen, which is what the user is actually looking at.
 *
 * ### Editable fields are skipped at the node level
 *
 * The subtree of any editable node is not entered at all. Combined with the
 * check in [ContentRedactor], that means text the user is typing is never
 * read, never reaches the redactor, and never reaches memory f3tch owns.
 */
internal class ScreenTextExtractor {

    data class Extraction(
        val lines: List<String>,
        val nodesVisited: Int,
        val fieldsRedacted: Int,
    )

    fun extract(root: AccessibilityNodeInfo?): Extraction {
        if (root == null) return Extraction(emptyList(), 0, 0)

        val lines = LinkedHashSet<String>()
        var visited = 0
        var redacted = 0
        var totalChars = 0

        // Breadth-first: an explicit queue, so depth is tracked without
        // recursion and the budget is spent top-down.
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(root to 0)

        while (queue.isNotEmpty()) {
            if (visited >= MAX_NODES || totalChars >= MAX_TOTAL_CHARS) break
            val (node, depth) = queue.removeFirst()
            visited++

            if (depth > MAX_DEPTH) continue

            val editable = node.isEditable || node.className?.let {
                it == EditText::class.java.name || it.contains("EditText")
            } == true

            if (node.isPassword || editable) {
                // Do not descend: whatever is inside an editable field is the
                // user's in-progress input.
                redacted++
                continue
            }

            // Invisible nodes are off-screen list recycling or collapsed UI.
            if (!node.isVisibleToUser) continue

            val candidate = node.text?.toString()
                ?: node.contentDescription?.toString()

            if (!candidate.isNullOrBlank()) {
                if (ContentRedactor.isIndexable(candidate, fromEditableField = false, isPasswordField = false)) {
                    val scrubbed = ContentRedactor.scrub(candidate)
                    if (scrubbed.isNotBlank() && lines.add(scrubbed)) {
                        totalChars += scrubbed.length
                    }
                } else {
                    redacted++
                }
            }

            for (i in 0 until node.childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                queue.addLast(child to depth + 1)
            }
        }

        return Extraction(lines.toList(), visited, redacted)
    }

    private companion object {
        /**
         * Caps chosen so a worst-case traversal stays well inside a frame on a
         * mid-range device. The accessibility pipeline is shared with the
         * user's screen reader; overrunning here degrades that, not just f3tch.
         */
        const val MAX_NODES = 600
        const val MAX_DEPTH = 24
        const val MAX_TOTAL_CHARS = 6_000
    }
}
