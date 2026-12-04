
package id.formpintar

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Rect
import org.json.JSONArray
import org.json.JSONObject

class FormAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var latestPageData: String = ""

        @Volatile
        var isGoogleFormDetected: Boolean = false

        @Volatile
        var latestPageText: String = ""

        @Volatile
        var latestControls: String = "[]"
    }

    private val supportedBrowsers = setOf(
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.microsoft.emmx",
        "com.brave.browser"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val packageName = event.packageName?.toString() ?: return

        if (packageName !in supportedBrowsers) {
            latestPageData = ""
            latestPageText = ""
            latestControls = "[]"
            isGoogleFormDetected = false
            return
        }

        val root = rootInActiveWindow ?: return

        try {
            val elements = JSONArray()
            val controls = JSONArray()
            val buttons = JSONArray()

            collectElements(
                root,
                elements,
                controls,
                buttons
            )

            val content = buildString {
                for (i in 0 until elements.length()) {
                    val item = elements.optJSONObject(i) ?: continue
                    val text = item.optString("text")
                    val description = item.optString("description")

                    if (text.isNotBlank()) {
                        append(text).append("\n")
                    }

                    if (description.isNotBlank() &&
                        description != text
                    ) {
                        append(description).append("\n")
                    }
                }
            }.trim()

            val lower = content.lowercase()

            val formClues = listOf(
                "google forms",
                "formulir",
                "pertanyaan wajib",
                "submit",
                "kirim",
                "berikutnya"
            )

            val hasFormControls = controls.length() > 0

            val detected =
                lower.contains("docs.google.com/forms") ||
                lower.contains("google forms") ||
                (
                    hasFormControls &&
                    formClues.any { lower.contains(it) }
                )

            isGoogleFormDetected = detected
            latestPageText = content
            latestControls = controls.toString()

            val result = JSONObject()
                .put("detected", detected)
                .put("package", packageName)
                .put("content", content)
                .put("elements", elements)
                .put("controls", controls)
                .put("buttons", buttons)
                .put("timestamp", System.currentTimeMillis())

            latestPageData = result.toString()

        } catch (_: Exception) {
            latestPageData = ""
            latestPageText = ""
            latestControls = "[]"
            isGoogleFormDetected = false
        } finally {
            root.recycle()
        }
    }

    private fun collectElements(
        node: AccessibilityNodeInfo,
        elements: JSONArray,
        controls: JSONArray,
        buttons: JSONArray
    ) {
        val text = node.text?.toString()?.trim() ?: ""

        val description =
            node.contentDescription?.toString()?.trim() ?: ""

        val className = node.className?.toString() ?: ""

        val clickable = node.isClickable
        val checkable = node.isCheckable
        val checked = node.isChecked
        val editable = node.isEditable
        val enabled = node.isEnabled

        val bounds = Rect()
        node.getBoundsInScreen(bounds)

        val element = JSONObject()
            .put("text", text)
            .put("description", description)
            .put("className", className)
            .put("clickable", clickable)
            .put("checkable", checkable)
            .put("checked", checked)
            .put("editable", editable)
            .put("enabled", enabled)
            .put("viewId", node.viewIdResourceName ?: "")
            .put(
                "bounds",
                JSONObject()
                    .put("left", bounds.left)
                    .put("top", bounds.top)
                    .put("right", bounds.right)
                    .put("bottom", bounds.bottom)
            )

        if (
            text.isNotBlank() ||
            description.isNotBlank() ||
            clickable ||
            checkable ||
            editable
        ) {
            elements.put(element)
        }

        if (clickable || checkable || editable) {
            controls.put(element)
        }

        val label = "$text $description".lowercase()

        val navigationLabels = listOf(
            "berikutnya",
            "next",
            "kembali",
            "back",
            "kirim",
            "submit"
        )

        if (
            navigationLabels.any { label.contains(it) } &&
            (clickable || enabled)
        ) {
            buttons.put(element)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue

            try {
                collectElements(
                    child,
                    elements,
                    controls,
                    buttons
                )
            } finally {
                child.recycle()
            }
        }
    }

    override fun onInterrupt() {
        latestPageData = ""
        latestPageText = ""
        latestControls = "[]"
        isGoogleFormDetected = false
    }

    override fun onDestroy() {
        latestPageData = ""
        latestPageText = ""
        latestControls = "[]"
        isGoogleFormDetected = false
        super.onDestroy()
    }
}
