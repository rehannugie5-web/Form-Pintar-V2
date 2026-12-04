
package id.formpintar

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.content.Context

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
            Context.MODE_PRIVATE
        ).getBoolean(key, false)
    }

    private fun normalize(value: String): String {
        return value.trim()
            .lowercase()
            .replace(Regex("\\s+"), " ")
    }

    private fun getNodeText(
        node: AccessibilityNodeInfo
    ): String {
        val text = node.text?.toString().orEmpty()
        val description =
            node.contentDescription?.toString().orEmpty()

        return normalize("$text $description")
    }

    private fun containsSubmitLabel(
        node: AccessibilityNodeInfo
    ): Boolean {
        val text = getNodeText(node)

        return submitLabels.any { label ->
            text.contains(label)
        }
    }

    /*
     * Klik node atau parent yang bisa diklik.
     * Parent yang diperoleh selama penelusuran
     * dibersihkan setelah digunakan.
     */
    private fun clickNode(
        node: AccessibilityNodeInfo,
        rejectSubmit: Boolean = true
    ): Boolean {

        var current = node
        var ownsCurrent = false

        try {
            while (true) {

                if (
                    rejectSubmit &&
                    containsSubmitLabel(current)
                ) {
                    return false
                }

                if (
                    current.isEnabled &&
                    current.isClickable
                ) {
                    return current.performAction(
                        AccessibilityNodeInfo.ACTION_CLICK
                    )
                }

                val parent = current.parent ?: return false

                if (ownsCurrent) {
                    current.recycle()
                }

                current = parent
                ownsCurrent = true
            }
        } finally {
            if (ownsCurrent) {
                current.recycle()
            }
        }
    }

    /*
     * Mencari teks pada halaman dan menekan
     * node yang cocok.
     */
    private fun findAndClick(
        service: AccessibilityService,
        labels: List<String>,
        rejectSubmit: Boolean = true,
        exactMatch: Boolean = false
    ): Boolean {

        val root = service.rootInActiveWindow ?: return false

        try {
            for (label in labels) {

                val nodes =
                    root.findAccessibilityNodeInfosByText(label)

                for (node in nodes) {
                    try {
                        val nodeText = getNodeText(node)
                        val target = normalize(label)

                        val matched = if (exactMatch) {
                            nodeText == target ||
                                nodeText == normalize(
                                    node.text?.toString().orEmpty()
                                ) &&
                                normalize(
                                    node.text?.toString().orEmpty()
                                ) == target
                        } else {
                            nodeText.contains(target)
                        }

                        if (!matched) continue

                        if (
                            clickNode(
                                node,
                                rejectSubmit
                            )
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
     * Memilih opsi berdasarkan teks yang cocok.
     * Jawaban harus cocok dengan teks opsi.
     */
    fun selectOption(
        service: AccessibilityService,
        answer: String
    ): Boolean {

        if (!isEnabled(service, "service_answer")) {
            return false
        }

        if (answer.isBlank()) return false

        return findAndClick(
            service = service,
            labels = listOf(answer.trim()),
            rejectSubmit = true,
            exactMatch = true
        )
    }

    /*
     * Melanjutkan ke halaman berikutnya.
     * Tidak pernah dimaksudkan untuk menekan
     * tombol Kirim atau Submit.
     */
    fun continueNextPage(
        service: AccessibilityService
    ): Boolean {

        if (!isEnabled(service, "service_next")) {
            return false
        }

        return findAndClick(
            service = service,
            labels = nextLabels,
            rejectSubmit = true,
            exactMatch = false
        )
    }

    /*
     * Memeriksa apakah tombol Berikutnya tersedia.
     */
    fun hasNextButton(
        service: AccessibilityService
    ): Boolean {

        val root = service.rootInActiveWindow ?: return false

        try {
            for (label in nextLabels) {

                val nodes =
                    root.findAccessibilityNodeInfosByText(label)

                for (node in nodes) {
                    try {
                        val text = getNodeText(node)

                        val matched = text.contains(
                            normalize(label)
                        )

                        if (
                            matched &&
                            node.isEnabled &&
                            !containsSubmitLabel(node)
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
