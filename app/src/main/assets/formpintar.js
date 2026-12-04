
(function () {
    const registry = new Map();

    const sleep = ms =>
        new Promise(resolve => setTimeout(resolve, ms));

    const norm = value =>
        String(value || "")
            .toLowerCase()
            .replace(/\s+/g, " ")
            .trim();

    const OTHER = "__other_option__";

    function cleanTitle(value) {
        return String(value || "")
            .replace(/\s+/g, " ")
            .replace(/\s*(Wajib diisi|Required)\s*$/i, "")
            .replace(/\s*\*\s*$/, "")
            .trim();
    }

    function getLabel(node) {
        if (!node) return "";

        const parent = node.closest(
            '[role="radio"], [role="checkbox"], [role="option"]'
        ) || node;

        const label =
            parent.getAttribute("aria-label") ||
            parent.getAttribute("data-value") ||
            parent.innerText ||
            parent.textContent ||
            "";

        return String(label).replace(/\s+/g, " ").trim();
    }

    function press(node) {
        if (!node) return;

        node.dispatchEvent(new MouseEvent("mousedown", {
            bubbles: true,
            cancelable: true,
            view: window
        }));

        node.dispatchEvent(new MouseEvent("mouseup", {
            bubbles: true,
            cancelable: true,
            view: window
        }));

        node.dispatchEvent(new MouseEvent("click", {
            bubbles: true,
            cancelable: true,
            view: window
        }));
    }

    function readDropdownOptions(listbox) {
        if (!listbox) return [];

        const wasOpen =
            listbox.getAttribute("aria-expanded") === "true";

        if (!wasOpen) {
            press(listbox);
        }

        const options = [
            ...document.querySelectorAll('[role="option"]')
        ].map(node => ({
            node,
            label: getLabel(node)
        })).filter(item =>
            item.label &&
            norm(item.label) !== norm(OTHER)
        );

        const unique = [];

        options.forEach(item => {
            if (!unique.some(
                existing =>
                    norm(existing.label) === norm(item.label)
            )) {
                unique.push(item);
            }
        });

        if (!wasOpen) {
            document.dispatchEvent(new KeyboardEvent("keydown", {
                key: "Escape",
                bubbles: true,
                cancelable: true
            }));
        }

        return unique.map(item => item.label);
    }

    function scan() {
        registry.clear();

        const out = [];

        document.querySelectorAll(
            'div[role="listitem"]'
        ).forEach(el => {
            const heading = el.querySelector('[role="heading"]');

            if (!heading) return;

            const question = cleanTitle(heading.innerText);

            if (!question) return;

            const id = out.length;

            const radios = [
                ...el.querySelectorAll('[role="radio"]')
            ];

            const checks = [
                ...el.querySelectorAll('[role="checkbox"]')
            ];

            const listbox = el.querySelector('[role="listbox"]');

            const textEl = el.querySelector(
                'input[type="text"], input[type="email"], ' +
                'input[type="number"], textarea'
            );

            const isGrid =
                el.querySelectorAll('[role="radiogroup"]').length > 1 ||
                el.querySelectorAll('[role="grid"]').length > 0;

            let q;

            if (isGrid) {
                q = {
                    type: "unsupported",
                    note: "Pertanyaan berbentuk grid belum didukung"
                };

                registry.set(id, { type: "unsupported" });

            } else if (radios.length) {
                const items = radios.map(node => ({
                    node,
                    label: getLabel(node)
                })).filter(item =>
                    item.label &&
                    norm(item.label) !== norm(OTHER)
                );

                if (items.length) {
                    q = {
                        type: "radio",
                        options: items.map(item => item.label)
                    };

                    registry.set(id, {
                        type: "radio",
                        items
                    });
                } else {
                    q = {
                        type: "unsupported",
                        note: "Pilihan radio tidak berhasil dibaca"
                    };

                    registry.set(id, { type: "unsupported" });
                }

            } else if (checks.length) {
                const items = checks.map(node => ({
                    node,
                    label: getLabel(node)
                })).filter(item =>
                    item.label &&
                    norm(item.label) !== norm(OTHER)
                );

                if (items.length) {
                    q = {
                        type: "checkbox",
                        options: items.map(item => item.label)
                    };

                    registry.set(id, {
                        type: "checkbox",
                        items
                    });
                } else {
                    q = {
                        type: "unsupported",
                        note: "Pilihan checkbox tidak berhasil dibaca"
                    };

                    registry.set(id, { type: "unsupported" });
                }

            } else if (listbox) {
                const options = readDropdownOptions(listbox);

                if (options.length > 0) {
                    q = {
                        type: "dropdown",
                        options
                    };

                    registry.set(id, {
                        type: "dropdown",
                        listbox
                    });
                } else {
                    q = {
                        type: "unsupported",
                        note: "Pilihan dropdown tidak berhasil dibaca"
                    };

                    registry.set(id, { type: "unsupported" });
                }

            } else if (textEl) {
                q = { type: "text" };

                registry.set(id, {
                    type: "text",
                    input: textEl
                });

            } else {
                q = {
                    type: "unsupported",
                    note: "Tipe pertanyaan belum didukung"
                };

                registry.set(id, { type: "unsupported" });
            }

            out.push({
                id,
                question,
                ...q
            });
        });

        return out;
    }

    function setText(input, value) {
        if (!input) {
            throw new Error("Kolom teks tidak ditemukan");
        }

        const proto = input.tagName === "TEXTAREA"
            ? HTMLTextAreaElement.prototype
            : HTMLInputElement.prototype;

        const descriptor = Object.getOwnPropertyDescriptor(
            proto,
            "value"
        );

        if (descriptor && descriptor.set) {
            descriptor.set.call(input, value);
        } else {
            input.value = value;
        }

        input.dispatchEvent(new Event("input", {
            bubbles: true
        }));

        input.dispatchEvent(new Event("change", {
            bubbles: true
        }));

        input.dispatchEvent(new Event("blur", {
            bubbles: true
        }));
    }

    function findMatch(items, target) {
        const wanted = norm(target);

        if (!wanted) return null;

        const exact = items.find(item =>
            norm(item.label) === wanted
        );

        if (exact) return exact;

        const partial = items.filter(item => {
            const label = norm(item.label);

            return label &&
                (label.includes(wanted) || wanted.includes(label));
        });

        return partial.length === 1 ? partial[0] : null;
    }

    async function fill(answers) {
        let done = 0;
        let failed = 0;

        if (!Array.isArray(answers)) {
            return { done: 0, failed: 1 };
        }

        for (const a of answers) {
            if (!a || a.id == null) {
                failed++;
                continue;
            }

            const q = registry.get(Number(a.id));

            if (!q) {
                failed++;
                continue;
            }

            if (q.type === "unsupported") {
                continue;
            }

            if (
                a.answer == null ||
                a.answer === "" ||
                (Array.isArray(a.answer) && a.answer.length === 0)
            ) {
                failed++;
                continue;
            }

            try {
                if (q.type === "text") {
                    setText(q.input, String(a.answer));

                } else if (q.type === "radio") {
                    const match = findMatch(
                        q.items,
                        String(a.answer)
                    );

                    if (!match) {
                        throw new Error("Pilihan radio tidak ditemukan");
                    }

                    if (
                        match.node.getAttribute("aria-checked") !== "true"
                    ) {
                        press(match.node);
                    }

                } else if (q.type === "checkbox") {
                    const wanted = (
                        Array.isArray(a.answer)
                            ? a.answer
                            : [a.answer]
                    ).map(String);

                    const selected = wanted.map(value =>
                        findMatch(q.items, value)
                    );

                    if (selected.some(item => !item)) {
                        throw new Error("Pilihan checkbox tidak cocok");
                    }

                    const picked = new Set(selected);

                    q.items.forEach(item => {
                        const checked =
                            item.node.getAttribute("aria-checked") === "true";

                        if (checked !== picked.has(item)) {
                            press(item.node);
                        }
                    });

                } else if (q.type === "dropdown") {
                    press(q.listbox);

                    await sleep(800);

                    const options = [
                        ...document.querySelectorAll('[role="option"]')
                    ].map(node => ({
                        node,
                        label: getLabel(node)
                    })).filter(item => item.label);

                    const match = findMatch(
                        options,
                        String(a.answer)
                    );

                    if (!match) {
                        throw new Error("Pilihan dropdown tidak ditemukan");
                    }

                    press(match.node);

                    await sleep(200);

                } else {
                    throw new Error("Tipe pertanyaan tidak dikenal");
                }

                done++;

            } catch (error) {
                failed++;
            }
        }

        return { done, failed };
    }

    function notify(result) {
        if (
            window.AndroidBridge &&
            typeof AndroidBridge.onFilled === "function"
        ) {
            AndroidBridge.onFilled(
                result.done,
                result.failed
            );
        }
    }

    window.FormPintar = {
        scan: function () {
            return JSON.stringify(scan());
        },

        fill: function (answers) {
            fill(answers)
                .then(notify)
                .catch(() => {
                    notify({
                        done: 0,
                        failed: 1
                    });
                });
        }
    };
})();
            
