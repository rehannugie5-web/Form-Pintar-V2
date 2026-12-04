
package id.formpintar

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.content.Context

object FormAutomation {

    private val nextLabels = listOf("berikutnya", "next")

    private val submitLabels = listOf(
        "kirim",
        "submit",
        "send"
    )

    private fun isEnabled(
        service: AccessibilityService,
        key: String
    ): Boolean {
        return service.getSharedPreferences(
            "formpintar",
            Context.MODE_PRIVATE
        ).getBoolean(key, false)
    }

    private fun normalize(value: String): String {
        return value.trim()
            .lowercase()
            .replace(Regex("\\s+"), " ")
    }

    private fun nodeText(node: AccessibilityNodeInfo): String {
        return normalize(
            "${node.text ?: ""} ${node.contentDescription ?: ""}"
        )
    }

    private fun isSubmit(node: AccessibilityNodeInfo): Boolean {
        val text = nodeText(node)
        return submitLabels.any { text.contains(it) }
    }

    private fun clickSafe(
        node: AccessibilityNodeInfo,
        expectedLabels: List<String>
    ): Boolean {

        var current = node
        var ownsCurrent = false
        var depth = 0

        try {
            while (depth < 6) {
                if (isSubmit(current)) return false

                val text = nodeText(current)

                if (
                    expectedLabels.any { text.contains(normalize(it)) } &&
                    current.isEnabled &&
                    current.isClickable
                ) {
                    return current.performAction(
                        AccessibilityNodeInfo.ACTION_CLICK
                    )
                }

                val parent = current.parent ?: return false

                if (ownsCurrent) current.recycle()

                current = parent
                ownsCurrent = true
                depth++
            }

            return false

        } finally {
            if (ownsCurrent) current.recycle()
        }
    }

    private fun findAndClickNext(
        service: AccessibilityService
    ): Boolean {

        val root = service.rootInActiveWindow ?: return false

        try {
            for (label in nextLabels) {
                val nodes = root.findAccessibilityNodeInfosByText(label)

                for (node in nodes) {
                    try {
                        if (
                            nodeText(node).contains(normalize(label)) &&
                            clickSafe(node, listOf(label))
                        ) {
                            return true
                        }
                    } finally {
                        node.recycle()
                    }
                }
            }

            return false

        } finally {
            root.recycle()
        }
    }

    /*
     * Pemilihan jawaban dinonaktifkan sementara.
     * Hubungan pertanyaan dan kontrol belum tersedia
     * pada data Accessibility Service.
     */
    fun selectOption(
        service: AccessibilityService,
        question: String,
        answer: String,
        confirmed: Boolean
    ): Boolean {

        if (!isEnabled(service, "service_answer")) return false
        if (!confirmed) return false
        if (question.isBlank() || answer.isBlank()) return false

        return false
    }

    fun continueNextPage(
        service: AccessibilityService
    ): Boolean {

        if (!isEnabled(service, "service_next")) return false

        return findAndClickNext(service)
    }

    fun hasNextButton(
        service: AccessibilityService
    ): Boolean {

        val root = service.rootInActiveWindow ?: return false

        try {
            for (label in nextLabels) {
                val nodes = root.findAccessibilityNodeInfosByText(label)

                for (node in nodes) {
                    try {
                        if (
                            nodeText(node).contains(normalize(label)) &&
                            node.isEnabled &&
                            !isSubmit(node)
                        ) {
                            return true
                        }
                    } finally {
                        node.recycle()
                    }
                }
            }

            return false

        } finally {
            root.recycle()
        }
    }
}
