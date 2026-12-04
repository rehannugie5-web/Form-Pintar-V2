
package id.formpintar

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Rect
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

class FormAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var latestPageData = ""

        @Volatile
        var isGoogleFormDetected = false

        @Volatile
        var latestPageText = ""

        @Volatile
        var latestControls = "[]"

        @Volatile
        var lastReadTime = 0L
    }

    private val supportedBrowsers = setOf(
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.microsoft.emmx",
        "com.brave.browser"
    )

    private val strongClues = listOf(
        "docs.google.com/forms",
        "forms.gle",
        "google forms"
    )

    private val secondaryClues = listOf(
        "pertanyaan wajib",
        "required question",
        "formulir"
    )

    private val navigationLabels = listOf(
        "berikutnya",
        "next",
        "kembali",
        "back",
        "kirim",
        "submit",
        "send"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val packageName = event.packageName?.toString() ?: return
        if (packageName !in supportedBrowsers) return

        val root = rootInActiveWindow ?: return

        try {
            val elements = JSONArray()
            val controls = JSONArray()
            val buttons = JSONArray()
            val questions = JSONArray()

            collectElements(
                root,
                elements,
                controls,
                buttons,
                0
            )

            collectQuestions(root, questions, 0)

            val content = buildString {
                for (i in 0 until elements.length()) {
                    val item = elements.optJSONObject(i) ?: continue

                    val text = item.optString("text")
                    val description = item.optString("description")
                    val hint = item.optString("hint")

                    if (text.isNotBlank()) {
                        append(text).append("\n")
                    }

                    if (
                        description.isNotBlank() &&
                        description != text
                    ) {
                        append(description).append("\n")
                    }

                    if (hint.isNotBlank()) {
                        append(hint).append("\n")
                    }
                }
            }.trim()

            val lower = content.lowercase()

            val strongMatch = strongClues.any {
                lower.contains(it)
            }

            val secondaryMatch = secondaryClues.any {
                lower.contains(it)
            }

            val detected = strongMatch ||
                (secondaryMatch && controls.length() >= 2)

            val timestamp = System.currentTimeMillis()

            val result = JSONObject()
                .put("detected", detected)
                .put("package", packageName)
                .put("content", content)
                .put("elements", elements)
                .put("controls", controls)
                .put("buttons", buttons)
                .put("questions", questions)
                .put("timestamp", timestamp)

            latestPageText = content
            latestControls = controls.toString()
            latestPageData = result.toString()
            isGoogleFormDetected = detected
            lastReadTime = timestamp

        } catch (_: Exception) {
            // Pertahankan data terakhir jika terjadi kesalahan.
        } finally {
            root.recycle()
        }
    }

    private fun collectElements(
        node: AccessibilityNodeInfo,
        elements: JSONArray,
        controls: JSONArray,
        buttons: JSONArray,
        depth: Int
    ) {
        if (depth > 40 || elements.length() >= 1500) return

        val text = node.text?.toString()?.trim().orEmpty()

        val description = node.contentDescription
            ?.toString()?.trim().orEmpty()

        val hint = if (Build.VERSION.SDK_INT >= 26) {
            node.hintText?.toString().orEmpty()
        } else {
            ""
        }

        val clickable = node.isClickable
        val checkable = node.isCheckable
        val editable = node.isEditable
        val enabled = node.isEnabled

        val bounds = Rect()
        node.getBoundsInScreen(bounds)

        val element = JSONObject()
            .put("text", text)
            .put("description", description)
            .put("hint", hint)
            .put("className", node.className?.toString().orEmpty())
            .put("clickable", clickable)
            .put("checkable", checkable)
            .put("checked", node.isChecked)
            .put("editable", editable)
            .put("enabled", enabled)
            .put("scrollable", node.isScrollable)
            .put("focused", node.isFocused)
            .put("viewId", node.viewIdResourceName ?: "")
            .put(
                "bounds",
                JSONObject()
                    .put("left", bounds.left)
                    .put("top", bounds.top)
                    .put("right", bounds.right)
                    .put("bottom", bounds.bottom)
            )

        val hasContent = text.isNotBlank() ||
            description.isNotBlank() ||
            hint.isNotBlank() ||
            clickable || checkable || editable

        if (hasContent) elements.put(element)

        if (clickable || checkable || editable) {
            controls.put(element)
        }

        val label = "$text $description $hint".lowercase()

        if (
            navigationLabels.any { label.contains(it) } &&
            (clickable || enabled)
        ) {
            buttons.put(element)
        }

        for (i in 0 until node.childCount) {
            if (elements.length() >= 1500) break

            val child = node.getChild(i) ?: continue

            try {
                collectElements(
                    child,
                    elements,
                    controls,
                    buttons,
                    depth + 1
                )
            } finally {
                child.recycle()
            }
        }
    }

    private fun collectQuestions(
        node: AccessibilityNodeInfo,
        questions: JSONArray,
        depth: Int
    ) {
        if (depth > 40 || questions.length() >= 100) return

        val className = node.className?.toString().orEmpty()
        val viewId = node.viewIdResourceName.orEmpty()

        val ownText = node.text?.toString()?.trim().orEmpty()
        val ownDescription =
            node.contentDescription?.toString()?.trim().orEmpty()

        val combinedLabel = "$ownText $ownDescription".trim()

        val hasQuestionLikeText =
            combinedLabel.isNotBlank() &&
            (
                combinedLabel.contains("?") ||
                combinedLabel.contains("*") ||
                combinedLabel.length >= 15
            )

        val optionNodes = mutableListOf<AccessibilityNodeInfo>()
        val textFields = mutableListOf<AccessibilityNodeInfo>()

        collectQuestionControls(
            node,
            optionNodes,
            textFields,
            0
        )

        val options = JSONArray()

        for (control in optionNodes) {
            val optionText = buildString {
                append(control.text?.toString().orEmpty())
                append(" ")
                append(control.contentDescription?.toString().orEmpty())
            }.trim()

            if (optionText.isNotBlank()) {
                options.put(
                    JSONObject()
                        .put("text", optionText)
                        .put("checked", control.isChecked)
                        .put("enabled", control.isEnabled)
                        .put("className", control.className?.toString().orEmpty())
                        .put("viewId", control.viewIdResourceName ?: "")
                    )
            }
        }

        val fields = JSONArray()

        for (field in textFields) {
            fields.put(
                JSONObject()
                    .put("text", field.text?.toString().orEmpty())
                    .put("hint", getHint(field))
                    .put("className", field.className?.toString().orEmpty())
                    .put("viewId", field.viewIdResourceName ?: "")
                    .put("enabled", field.isEnabled)
            )
        }

        val type = when {
            optionNodes.isNotEmpty() -> {
                val classes = optionNodes.joinToString(" ") {
                    it.className?.toString().orEmpty().lowercase()
                }

                if (
                    classes.contains("checkbox") ||
                    classes.contains("multi")
                ) {
                    "checkbox"
                } else {
                    "radio_or_choice"
                }
            }

            textFields.isNotEmpty() -> "text"

            else -> "unknown"
        }

        if (
            hasQuestionLikeText &&
            (options.length() > 0 || fields.length() > 0)
        ) {
            questions.put(
                JSONObject()
                    .put("question", combinedLabel)
                    .put("options", options)
                    .put("fields", fields)
                    .put("type", type)
                    .put("confidence", "estimated")
                    .put("viewId", viewId)
                    .put("className", className)
            )
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue

            try {
                collectQuestions(
                    child,
                    questions,
                    depth + 1
                )
            } finally {
                child.recycle()
            }
        }
    }

    private fun collectQuestionControls(
        node: AccessibilityNodeInfo,
        options: MutableList<AccessibilityNodeInfo>,
        fields: MutableList<AccessibilityNodeInfo>,
        depth: Int
    ) {
        if (depth > 8) return
        if (options.size + fields.size >= 100) return

        if (node.isCheckable) {
            options.add(node)
        }

        if (node.isEditable) {
            fields.add(node)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue

            try {
                collectQuestionControls(
                    child,
                    options,
                    fields,
                    depth + 1
                )
            } finally {
                child.recycle()
            }
        }
    }

    private fun getHint(node: AccessibilityNodeInfo): String {
        return if (Build.VERSION.SDK_INT >= 26) {
            node.hintText?.toString().orEmpty()
        } else {
            ""
        }
    }

    override fun onInterrupt() {
        // Data terakhir tetap dipertahankan.
    }

    override fun onDestroy() {
        latestPageData = ""
        latestPageText = ""
        latestControls = "[]"
        isGoogleFormDetected = false
        lastReadTime = 0L

        super.onDestroy()
    }
}
