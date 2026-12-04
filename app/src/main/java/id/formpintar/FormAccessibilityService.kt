
package id.formpintar

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

class FormAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var latestPageData: String = ""

        @Volatile
        var isGoogleFormDetected: Boolean = false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val packageName = event.packageName?.toString() ?: return

        // Batasi pembacaan ke browser yang didukung.
        val supportedBrowser = packageName in listOf(
            "com.android.chrome",
            "org.mozilla.firefox",
            "com.microsoft.emmx",
            "com.brave.browser"
        )

        if (!supportedBrowser) {
            return
        }

        val root = rootInActiveWindow ?: return

        try {
            val pageText = JSONArray()
            collectText(root, pageText)

            val combinedText = buildString {
                for (i in 0 until pageText.length()) {
                    val item = pageText.optString(i)
                    if (item.isNotBlank()) {
                        append(item).append("\n")
                    }
                }
            }

            val lowerText = combinedText.lowercase()

            val detected =
                lowerText.contains("docs.google.com/forms") ||
                lowerText.contains("google forms") ||
                lowerText.contains("formulir")

            isGoogleFormDetected = detected

            if (detected) {
                val result = JSONObject()
                    .put("detected", true)
                    .put("package", packageName)
                    .put("content", combinedText)

                latestPageData = result.toString()
            } else {
                latestPageData = ""
            }

        } catch (_: Exception) {
            latestPageData = ""
        } finally {
            root.recycle()
        }
    }

    private fun collectText(
        node: AccessibilityNodeInfo,
        output: JSONArray
    ) {
        val text = node.text?.toString()?.trim()

        if (!text.isNullOrBlank()) {
            output.put(text)
        }

        val description =
            node.contentDescription?.toString()?.trim()

        if (!description.isNullOrBlank()) {
            output.put(description)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue

            try {
                collectText(child, output)
            } finally {
                child.recycle()
            }
        }
    }

    override fun onInterrupt() {
        latestPageData = ""
        isGoogleFormDetected = false
    }
}
