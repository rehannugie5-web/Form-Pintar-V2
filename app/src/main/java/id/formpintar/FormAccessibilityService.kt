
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
        var latestPageData: String = ""

        @Volatile
        var isGoogleFormDetected: Boolean = false

        @Volatile
        var latestPageText: String = ""

        @Volatile
        var latestControls: String = "[]"

        @Volatile
        var lastReadTime: Long = 0L
    }

    private val supportedBrowsers = setOf(
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.microsoft.emmx",
        "com.brave.browser"
    )

    private val formClues = listOf(
        "google forms",
        "forms.gle",
        "docs.google.com/forms",
        "formulir",
        "pertanyaan wajib",
        "required question",
        "kirim",
        "submit"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val packageName = event.packageName
            ?.toString()
            ?: return

        // Jangan hapus data hanya karena aplikasi lain
        // seperti Floating UI sedang menerima event.
        if (packageName !in supportedBrowsers) return

        val root = rootInActiveWindow ?: return

        try {
            val elements = JSONArray()
            val controls = JSONArray()
            val buttons = JSONArray()

            collectElements(
                node = root,
                elements = elements,
                controls = controls,
                buttons = buttons,
                depth = 0
            )

            val content = buildString {
                for (i in 0 until elements.length()) {
                    val item = elements.optJSONObject(i) ?: continue

                    val text = item.optString("text")
                    val description = item.optString("description")

                    if (text.isNotBlank()) {
                        append(text).append("\n")
                    }

                    if (
                        description.isNotBlank() &&
                        description != text
                    ) {
                        append(description).append("\n")
                    }
                }
            }.trim()

            val lower = content.lowercase()

            val detected = formClues.any {
                lower.contains(it)
            }

            val result = JSONObject()
                .put("detected", detected)
                .put("package", packageName)
                .put("content", content)
                .put("elements", elements)
                .put("controls", controls)
                .put("buttons", buttons)
                .put("timestamp", System.currentTimeMillis())

            latestPageText = content
            latestControls = controls.toString()
            latestPageData = result.toString()
            isGoogleFormDetected = detected
            lastReadTime = System.currentTimeMillis()

        } catch (e: Exception) {
            // Pertahankan data pembacaan terakhir jika
            // terjadi kesalahan pada event berikutnya.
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
        // Batasi kedalaman untuk menghindari traversal berlebihan.
        if (depth > 40 || elements.length() > 1500) return

        val text = node.text?.toString()?.trim().orEmpty()

        val description = node.contentDescription
            ?.toString()
            ?.trim()
            .orEmpty()

        val className = node.className?.toString().orEmpty()

        val clickable = node.isClickable
        val checkable = node.isCheckable
        val checked = node.isChecked
        val editable = node.isEditable
        val enabled = node.isEnabled
        val scrollable = node.isScrollable
        val focused = node.isFocused

        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString().orEmpty()
        } else {
            ""
        }

        val bounds = Rect()
        node.getBoundsInScreen(bounds)

        val element = JSONObject()
            .put("text", text)
            .put("description", description)
            .put("hint", hint)
            .put("className", className)
            .put("clickable", clickable)
            .put("checkable", checkable)
            .put("checked", checked)
            .put("editable", editable)
            .put("enabled", enabled)
            .put("scrollable", scrollable)
            .put("focused", focused)
            .put("viewId", node.viewIdResourceName ?: "")
            .put(
                "bounds",
                JSONObject()
                    .put("left", bounds.left)
                    .put("top", bounds.top)
                    .put("right", bounds.right)
                    .put("bottom", bounds.bottom)
            )

        val hasContent =
            text.isNotBlank() ||
            description.isNotBlank() ||
            hint.isNotBlank() ||
            clickable ||
            checkable ||
            editable

        if (hasContent) {
            elements.put(element)
        }

        if (clickable || checkable || editable) {
            controls.put(element)
        }

        val label = "$text $description $hint".lowercase()

        val navigationLabels = listOf(
            "berikutnya",
            "next",
            "kembali",
            "back",
            "kirim",
            "submit",
            "send"
        )

        if (
            navigationLabels.any { label.contains(it) } &&
            (clickable || enabled)
        ) {
            buttons.put(element)
        }

        for (i in 0 until node.childCount) {
            if (elements.length() > 1500) break

            val child = node.getChild(i) ?: continue

            try {
                collectElements(
                    node = child,
                    elements = elements,
                    controls = controls,
                    buttons = buttons,
                    depth = depth + 1
                )
            } finally {
                child.recycle()
            }
        }
    }

    override fun onInterrupt() {
        // Jangan hapus data halaman hanya karena layanan
        // sementara mendapat interrupt.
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
