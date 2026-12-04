(function () {
    const registry = new Map();

    const sleep = ms =>
        new Promise(resolve => setTimeout(resolve, ms));

    const norm = s =>
        (s || "").toLowerCase().replace(/\s+/g, " ").trim();

    const OTHER = "__other_option__";

    function cleanTitle(t) {
        return (t || "")
            .replace(/\s+/g, " ")
            .replace(/\s*(Wajib diisi|Required)\s*$/i, "")
            .replace(/\s*\*\s*$/, "")
            .trim();
    }

    function scan() {
        registry.clear();

        const out = [];

        document.querySelectorAll(
            'div[role="listitem"]'
        ).forEach(el => {

            const heading = el.querySelector(
                '[role="heading"]'
            );

            if (!heading) return;

            const question = cleanTitle(
                heading.innerText
            );

            const id = out.length;

            const radios = [
                ...el.querySelectorAll('[role="radio"]')
            ];

            const checks = [
                ...el.querySelectorAll('[role="checkbox"]')
            ];

            const listbox = el.querySelector(
                '[role="listbox"]'
            );

            const textEl = el.querySelector(
                'input[type="text"], textarea'
            );

            const isGrid =
                el.querySelectorAll('[role="radiogroup"]')
                    .length > 1;

            let q;

            if (isGrid) {
                q = {
                    type: "unsupported",
                    note: "Grid"
                };

            } else if (radios.length) {

                const items = radios.map(r => ({
                    node: r,
                    label:
                        r.getAttribute("data-value") ||
                        r.getAttribute("aria-label") ||
                        ""
                })).filter(x =>
                    x.label && x.label !== OTHER
                );

                q = {
                    type: "radio",
                    options: items.map(x => x.label)
                };

                registry.set(id, {
                    type: "radio",
                    items
                });

            } else if (checks.length) {

                const items = checks.map(c => ({
                    node: c,
                    label:
                        c.getAttribute("aria-label") ||
                        c.getAttribute("data-answer-value") ||
                        ""
                })).filter(x =>
                    x.label && x.label !== OTHER
                );

                q = {
                    type: "checkbox",
                    options: items.map(x => x.label)
                };

                registry.set(id, {
                    type: "checkbox",
                    items
                });

            } else if (listbox) {

                const opts = [
                    ...el.querySelectorAll('[role="option"]')
                ].map(o =>
                    o.getAttribute("data-value") || ""
                ).filter(Boolean);

                q = {
                    type: "dropdown",
                    options: opts
                };

                registry.set(id, {
                    type: "dropdown",
                    el,
                    listbox,
                    options: opts
                });

            } else if (textEl) {

                q = { type: "text" };

                registry.set(id, {
                    type: "text",
                    input: textEl
                });

            } else {

                q = {
                    type: "unsupported",
                    note: "Tipe belum didukung"
                };
            }

            out.push(
                Object.assign({
                    id,
                    question
                }, q)
            );
        });

        return out;
    }

    function press(node) {
        ["mousedown", "mouseup", "click"].forEach(t => {
            node.dispatchEvent(
                new MouseEvent(t, {
                    bubbles: true,
                    cancelable: true,
                    view: window
                })
            );
        });
    }

    function setText(input, value) {

        const proto =
            input.tagName === "TEXTAREA"
                ? HTMLTextAreaElement.prototype
                : HTMLInputElement.prototype;

        Object.getOwnPropertyDescriptor(
            proto,
            "value"
        ).set.call(input, value);

        ["input", "change", "blur"].forEach(t => {
            input.dispatchEvent(
                new Event(t, { bubbles: true })
            );
        });
    }

    function findMatch(list, target) {

        const t = norm(target);

        return list.find(x =>
            norm(x.label) === t
        ) || list.find(x =>
            norm(x.label).includes(t) ||
            t.includes(norm(x.label))
        );
    }

    async function fill(answers) {

        let done = 0;
        let failed = 0;

        for (const a of answers) {

            const q = registry.get(a.id);

            if (!q || a.answer == null ||
                a.answer === "") continue;

            try {

                if (q.type === "text") {

                    setText(q.input, String(a.answer));

                } else if (q.type === "radio") {

                    const m = findMatch(
                        q.items,
                        String(a.answer)
                    );

                    if (!m) throw new Error("Pilihan tidak ditemukan");

                    if (m.node.getAttribute("aria-checked") !== "true") {
                        press(m.node);
                    }

                } else if (q.type === "checkbox") {

                    const wanted = (
                        Array.isArray(a.answer)
                            ? a.answer
                            : [a.answer]
                    ).map(String);

                    const picked = new Set(
                        wanted.map(w =>
                            findMatch(q.items, w)
                        ).filter(Boolean)
                    );

                    if (!picked.size) {
                        throw new Error("Pilihan tidak ditemukan");
                    }

                    q.items.forEach(it => {

                        const checked =
                            it.node.getAttribute("aria-checked") === "true";

                        if (checked !== picked.has(it)) {
                            press(it.node);
                        }
                    });

                } else if (q.type === "dropdown") {

                    const target = findMatch(
                        q.options.map(o => ({ label: o })),
                        String(a.answer)
                    );

                    if (!target) {
                        throw new Error("Pilihan tidak ditemukan");
                    }

                    press(q.listbox);

                    await sleep(300);

                    const opt = [
                        ...q.el.querySelectorAll('[role="option"]')
                    ].find(o =>
                        o.getAttribute("data-value") === target.label
                    );

                    if (!opt) {
                        throw new Error("Dropdown tidak ditemukan");
                    }

                    press(opt);

                    await sleep(200);
                }

                done++;

            } catch (e) {
                failed++;
            }
        }

        return { done, failed };
    }

    window.FormPintar = {

        scan: () => JSON.stringify(scan()),

        fill: answers => {
            fill(answers).then(result => {
                AndroidBridge.onFilled(
                    result.done,
                    result.failed
                );
            });
        }
    };

})();
      
