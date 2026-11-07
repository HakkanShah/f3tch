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

            val candidate = node.text?.toString()?.takeIf { it.isNotBlank() }
                ?: node.contentDescription?.toString()?.takeIf { usableDescription(node, it) }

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

    /**
     * Whether a node's content description is content rather than chrome.
     *
     * `contentDescription` is how Android labels controls for screen readers,
     * so on a toolbar it reads "Navigate up", "More options", "Search and
     * explore". Indexing that produced a recents list full of button names —
     * "List view" from a file manager, "Navigate up" from Settings — which is
     * worse than useless: it buries the documents and messages the list is
     * for, and it tells the user f3tch has been reading their screen without
     * having anything to show for it.
     *
     * A description is only taken from a node that is not itself a control.
     * Where a node has real [AccessibilityNodeInfo.getText] that is preferred
     * outright, and this is never consulted.
     */
    private fun usableDescription(node: AccessibilityNodeInfo, description: String): Boolean {
        if (description.isBlank()) return false

        // A description on something the user can act on is that action's
        // name, not the screen's content.
        if (node.isClickable || node.isLongClickable || node.isCheckable || node.isEditable) {
            return false
        }

        val className = node.className?.toString().orEmpty()
        if (CONTROL_CLASSES.any { className.endsWith(it) }) return false

        // Backstop for the handful of labels that are chrome on every app,
        // whatever class the framework reports for them.
        if (description.trim().lowercase() in UBIQUITOUS_CHROME) return false

        return true
    }

    private companion object {
        /**
         * Widget classes whose description is a label for an action. Matched
         * on suffix, because apps subclass all of these.
         */
        val CONTROL_CLASSES = listOf(
            "Button",
            "ImageButton",
            "ImageView",
            "CheckBox",
            "RadioButton",
            "Switch",
            "CompoundButton",
            "Spinner",
            "SeekBar",
            "TabWidget",
            "Chip",
        )

        /** Lower-cased. Seen on nearly every app's toolbar and nav bar. */
        val UBIQUITOUS_CHROME = setOf(
            "navigate up",
            "more options",
            "back",
            "close",
            "open navigation drawer",
            "close navigation drawer",
            "menu",
            "search",
            "settings",
            "home",
            "refresh",
            "share",
            "delete",
            "edit",
            "add",
            "done",
            "cancel",
            "list view",
            "grid view",
            "sort",
            "filter",
            "select all",
            "overflow",
            "collapse",
            "expand",
            "play",
            "pause",
            "next",
            "previous",
            "scroll to top",
        )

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
