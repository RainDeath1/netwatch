"use strict";
(() => {
    const page = document.getElementById("device-page");
    const api = page.dataset.api, csrfUrl = page.dataset.csrf;
    const canEdit = page.dataset.canEdit === "true", canDelete = page.dataset.canDelete === "true";
    const filters = document.getElementById("device-filters"), rows = document.getElementById("device-rows");
    const count = document.getElementById("device-count"), notice = document.getElementById("device-notice");
    const dialog = document.getElementById("device-dialog"), form = document.getElementById("device-form");
    let editingId = null, listGeneration = 0, saving = false;
    function show(el, message, error = false) {
        el.textContent = message; el.hidden = !message; el.classList.toggle("error", error);
    }
    async function request(url, method = "GET", body) {
        const headers = {Accept: "application/json"};
        if (method !== "GET") {
            const token = await request(csrfUrl);
            headers[token.headerName] = token.token;
            if (body !== undefined) headers["Content-Type"] = "application/json";
        }
        const response = await fetch(url, {method, headers, credentials: "same-origin", cache: "no-store",
            body: body === undefined ? undefined : JSON.stringify(body)});
        if (response.status === 401) { window.location.assign(page.dataset.login); throw new Error("Сессия завершена"); }
        if (response.status === 204) return null;
        const data = await response.json().catch(() => null);
        if (!response.ok) {
            const details = data?.errors && typeof data.errors === "object" ? Object.entries(data.errors).map(([k,v]) => `${k}: ${v}`).join("\n") : "";
            throw new Error([`HTTP ${response.status}`, data?.detail || data?.message || (response.status === 403 ? "Недостаточно прав или недействителен CSRF-токен" : "Запрос не выполнен"), details].filter(Boolean).join("\n"));
        }
        return data;
    }
    function cell(row, value) { const td = row.insertCell(); td.textContent = value ?? "—"; return td; }
    function action(parent, label, handler, extra = "") {
        const b = document.createElement("button"); b.type = "button"; b.className = "refresh " + extra;
        b.textContent = label; b.addEventListener("click", handler); parent.append(b); return b;
    }
    function render(devices) {
        rows.replaceChildren(); count.textContent = `Найдено: ${devices.length}`;
        if (!devices.length) { const c = cell(rows.insertRow(), "Нет устройств по выбранным фильтрам"); c.colSpan = canEdit ? 7 : 6; c.className = "empty"; return; }
        for (const device of devices) {
            const row = rows.insertRow(); cell(row, device.id);
            const name = cell(row, device.name); name.className = "device-name";
            if (device.description) { const desc = document.createElement("small"); desc.className = "device-desc"; desc.textContent = device.description; desc.title = device.description; name.append(desc); }
            cell(row, device.host); cell(row, device.deviceType); cell(row, device.location);
            const status = row.insertCell(), tag = document.createElement("span"); tag.className = "tag " + (device.enabled ? "good" : "neutral"); tag.textContent = device.enabled ? "Включён" : "Отключён"; status.append(tag);
            if (canEdit) { const actions = document.createElement("div"); actions.className = "actions"; row.insertCell().append(actions);
                action(actions, "Изменить", () => openForm(device));
                if (canDelete) action(actions, "Удалить", async event => {
                    if (!window.confirm(`Удалить устройство «${device.name}»? Действие необратимо.`)) return;
                    const button = event.currentTarget; button.disabled = true;
                    try { await request(`${api}/${device.id}`, "DELETE"); show(notice, "Устройство удалено"); await load(); }
                    catch (e) { show(notice, e.message, true); } finally { button.disabled = false; }
                }, "delete-button");
            }
        }
    }
    async function load() {
        const generation = ++listGeneration;
        count.textContent = "Загрузка…";
        const query = new URLSearchParams();
        for (const [key, value] of new FormData(filters)) if (String(value).trim()) query.set(key, String(value).trim());
        try { const devices = await request(api + (query.size ? `?${query}` : "")); if (generation === listGeneration) render(devices); }
        catch (e) { if (generation === listGeneration) { rows.replaceChildren(); count.textContent = "Не удалось загрузить"; show(notice, e.message, true); } }
    }
    filters.addEventListener("submit", event => { event.preventDefault(); show(notice, ""); load(); });
    filters.addEventListener("reset", () => { show(notice, ""); setTimeout(load, 0); });
    document.getElementById("reload-devices").addEventListener("click", () => { show(notice, ""); load(); });
    function openForm(device) {
        if (!canEdit || saving) return;
        editingId = device?.id ?? null; form.reset();
        for (const key of ["name", "host", "deviceType", "description", "location"]) if (device) form.elements.namedItem(key).value = device[key] ?? "";
        form.elements.namedItem("enabled").checked = device ? device.enabled : true;
        document.getElementById("device-dialog-title").textContent = device ? "Редактирование устройства" : "Новое устройство";
        show(document.getElementById("form-error"), ""); dialog.showModal();
    }
    if (canEdit) {
        document.getElementById("add-device").addEventListener("click", () => openForm(null));
        for (const id of ["close-device", "cancel-device"]) document.getElementById(id).addEventListener("click", () => { if (!saving) dialog.close(); });
        dialog.addEventListener("cancel", event => { if (saving) event.preventDefault(); });
        form.addEventListener("submit", async event => {
            event.preventDefault(); if (saving) return;
            const payload = {};
            for (const key of ["name", "host", "deviceType", "description", "location"]) payload[key] = form.elements.namedItem(key).value.trim();
            payload.description ||= null; payload.location ||= null; payload.enabled = form.elements.namedItem("enabled").checked;
            const button = document.getElementById("save-device"), error = document.getElementById("form-error");
            saving = true; button.disabled = true; show(error, "");
            try { await request(editingId === null ? api : `${api}/${editingId}`, editingId === null ? "POST" : "PUT", payload);
                show(notice, editingId === null ? "Устройство добавлено" : "Изменения сохранены"); dialog.close(); await load(); }
            catch (e) { show(error, e.message, true); }
            finally { saving = false; button.disabled = false; }
        });
    }
    load();
})();
