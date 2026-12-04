
package id.formpintar

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo

object FormAutomation {

    private val nextLabels = listOf(
        "berikutnya",
        "next"
    )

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
            android.content.Context.MODE_PRIVATE
        ).getBoolean(key, false)
    }

    private fun clickNode(
        node: AccessibilityNodeInfo?
    ): Boolean {
        var current = node ?: return false

        while (true) {
            if (current.isEnabled && current.isClickable) {
                return current.performAction(
                    AccessibilityNodeInfo.ACTION_CLICK
                )
            }

            val parent = current.parent ?: return false

            if (current !== node) {
                current.recycle()
            }

            current = parent
        }
    }

    private fun findAndClick(
        service: AccessibilityService,
        labels: List<String>,
        rejectSubmit: Boolean = false
    ): Boolean {
        val root = service.rootInActiveWindow ?: return false

        try {
            for (label in labels) {
                val nodes = root.findAccessibilityNodeInfosByText(label)

                for (node in nodes) {
                    try {
                        val text = (
                            node.text?.toString() ?: ""
                        ).lowercase()

                        val description = (
                            node.contentDescription?.toString() ?: ""
                        ).lowercase()

                        val combined = "$text $description"

                        if (
                            rejectSubmit &&
                            submitLabels.any { combined.contains(it) }
                        ) {
                            continue
                        }

                        if (clickNode(node)) {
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

    // Memilih opsi jawaban berdasarkan teks yang cocok.
    fun selectOption(
        service: AccessibilityService,
        answer: String
    ): Boolean {
        if (!isEnabled(service, "service_answer")) {
            return false
        }

        if (answer.isBlank()) return false

        return findAndClick(
            service,
            listOf(answer.trim())
        )
    }

    // Melanjutkan ke halaman berikutnya.
    fun continueNextPage(
        service: AccessibilityService
    ): Boolean {
        if (!isEnabled(service, "service_next")) {
            return false
        }

        return findAndClick(
            service,
            nextLabels,
            rejectSubmit = true
        )
    }

    // Memeriksa apakah tombol berikutnya tersedia.
    fun hasNextButton(
        service: AccessibilityService
    ): Boolean {
        val root = service.rootInActiveWindow ?: return false

        try {
            for (label in nextLabels) {
                val nodes = root.findAccessibilityNodeInfosByText(label)

                for (node in nodes) {
                    try {
                        val text = (
                            node.text?.toString() ?: ""
                        ).lowercase()

                        val description = (
                            node.contentDescription?.toString() ?: ""
                        ).lowercase()

                        if (
                            (text.contains(label) ||
                                description.contains(label)) &&
                            node.isEnabled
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
