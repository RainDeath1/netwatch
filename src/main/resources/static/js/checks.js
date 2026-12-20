"use strict";
(() => {
    const page = document.getElementById("check-page");
    const api = page.dataset.api, csrfUrl = page.dataset.csrf;
    const canEdit = page.dataset.canEdit === "true", canDelete = page.dataset.canDelete === "true";
    const byId = id => document.getElementById(id);
    const filters = byId("check-filters"), rows = byId("check-rows"), count = byId("check-count"), notice = byId("check-notice");
    const dialog = byId("check-dialog"), form = byId("check-form"), severityDialog = byId("severity-dialog"), severityForm = byId("severity-form");
    let initialDevice = new URLSearchParams(location.search).get("deviceId");
    let editingId = null, severityId = null, generation = 0, saving = false, severitySaving = false, devices = [], checks = [];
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
    function tag(row, text, cls) { const el = document.createElement("span"); el.className = "tag " + cls; el.textContent = text; row.insertCell().append(el); }
    function populate(select, values, first) {
        const previous = select.value; select.replaceChildren(new Option(first, ""));
        for (const d of values) select.add(new Option(`${d.name} (${d.host})${d.enabled ? "" : " — отключено"}`, String(d.id)));
        if (Array.from(select.options).some(o => o.value === previous)) select.value = previous;
    }
    function render() {
        const q = Object.fromEntries(new FormData(filters));
        const visible = checks.filter(c => (!q.name.trim() || c.name.toLowerCase().includes(q.name.trim().toLowerCase())) && (!q.deviceId || String(c.deviceId) === q.deviceId) && (!q.checkType || c.checkType === q.checkType) && (!q.status || c.status === q.status) && (!q.enabled || String(c.enabled) === q.enabled));
        rows.replaceChildren(); count.textContent = `Найдено: ${visible.length} из ${checks.length}`;
        if (!visible.length) { const c = cell(rows.insertRow(), "Нет проверок по выбранным фильтрам"); c.colSpan = canEdit ? 10 : 9; c.className = "empty"; return; }
        for (const check of visible) {
            const row = rows.insertRow(); cell(row, check.id);
            const name = cell(row, check.name); name.className = "device-name";
            const desc = document.createElement("small"); desc.className = "device-desc"; desc.textContent = check.deviceName ?? devices.find(d => String(d.id) === String(check.deviceId))?.name ?? `ID ${check.deviceId}`; name.append(desc);
            cell(row, check.checkType); cell(row, [check.port, check.endpoint].filter(v => v != null && v !== "").join(" / ") || "—").className = "endpoint";
            cell(row, `${check.intervalSeconds} с / ${check.timeoutMs} мс`); cell(row, check.failureThreshold);
            tag(row, check.status ?? "—", check.status === "UP" ? "good" : check.status === "DOWN" ? "down" : "neutral");
            tag(row, check.enabled ? "Включён" : "Отключён", check.enabled ? "good" : "neutral");
            const sevCell = row.insertCell();
            action(sevCell, "Показать", async event => {
                const button = event.currentTarget; button.disabled = true;
                try { const data = await request(`${api}/${check.id}/severity`); const value = typeof data === "string" ? data : data?.severity; if (!value) throw new Error("API не вернул важность"); button.textContent = value; }
                catch (e) { show(notice, e.message, true); } finally { button.disabled = false; }
            });
            if (canEdit) {
                const actions = document.createElement("div"); actions.className = "actions"; row.insertCell().append(actions);
                action(actions, "Изменить", () => openForm(check));
                action(actions, "Важность", () => openSeverity(check));
                if (canDelete) action(actions, "Удалить", async event => {
                    if (!window.confirm(`Удалить проверку «${check.name}»? Действие необратимо.`)) return;
                    const button = event.currentTarget; button.disabled = true;
                    try { await request(`${api}/${check.id}`, "DELETE"); show(notice, "Проверка удалена"); await load(); } catch(e) { show(notice,e.message,true); } finally { button.disabled = false; }
                }, "delete-button");
            }
        }
    }
    async function load() {
        const current = ++generation; count.textContent = "Загрузка…"; if (canEdit) byId("add-check").disabled = true;
        try {
            const [d,c] = await Promise.all([request(page.dataset.devices),request(api)]);
            if (current !== generation) return;
            if (!Array.isArray(d) || !Array.isArray(c)) throw new Error("Неожиданный формат списка API");
            devices=d; checks=c; populate(filters.elements.deviceId, devices, "Все устройства");
            if (initialDevice !== null) { if (devices.some(d=>String(d.id)===initialDevice)) filters.elements.deviceId.value=initialDevice; initialDevice=null; }
            if (canEdit) { populate(form.elements.deviceId, devices, "Выберите устройство"); byId("add-check").disabled = !devices.length; }
            render();
        } catch(e) { if (current === generation) { checks=[]; rows.replaceChildren(); count.textContent = "Не удалось загрузить"; show(notice,e.message,true); } }
    }
    filters.addEventListener("submit", e => { e.preventDefault(); render(); });
    filters.addEventListener("reset", () => setTimeout(render,0));
    byId("reload-checks").addEventListener("click", () => { show(notice, ""); load(); });
    function typeFields() {
        const type=form.elements.checkType.value, port=type === "TCP" || type === "SNMP", endpoint=type === "HTTP";
        byId("port-label").hidden=!port; form.elements.port.disabled=!port; form.elements.port.required=port;
        byId("endpoint-label").hidden=!endpoint; form.elements.endpoint.disabled=!endpoint; form.elements.endpoint.required=endpoint;
    }
    function openForm(check) {
        if (!canEdit || saving) return; editingId=check?.id ?? null; form.reset();
        if (check) {
            for (const k of ["deviceId","name","checkType","port","endpoint","intervalSeconds","timeoutMs","failureThreshold"]) form.elements.namedItem(k).value=check[k] ?? "";
            form.elements.enabled.checked=check.enabled;
        }
        typeFields(); byId("check-dialog-title").textContent=check ? "Редактирование проверки" : "Новая проверка";
        show(byId("form-error"),""); dialog.showModal();
    }
    async function openSeverity(check) {
        if (!canEdit || severitySaving || severityDialog.open) return;
        severitySaving=true;
        try {
            const data=await request(`${api}/${check.id}/severity`), value=typeof data === "string" ? data : data?.severity;
            if (!Array.from(severityForm.elements.severity.options).some(o=>o.value===value)) throw new Error("Неизвестная важность: " + String(value));
            severityId=check.id; severityForm.elements.severity.value=value;
            show(byId("severity-error"),""); severityDialog.showModal();
        } catch(e) { show(notice,e.message,true); } finally { severitySaving=false; }
    }
    if (canEdit) {
        byId("add-check").addEventListener("click",()=>openForm(null));
        form.elements.checkType.addEventListener("change",typeFields);
        for (const id of ["close-check","cancel-check"]) byId(id).addEventListener("click",()=>{if(!saving)dialog.close();});
        dialog.addEventListener("cancel",e=>{if(saving)e.preventDefault();});
        form.addEventListener("submit",async e=>{
            e.preventDefault(); if(saving)return;
            const f=form.elements, type=f.checkType.value;
            const payload={deviceId:Number(f.deviceId.value),name:f.name.value.trim(),checkType:type,port:f.port.disabled?null:Number(f.port.value),endpoint:f.endpoint.disabled?null:f.endpoint.value.trim(),intervalSeconds:Number(f.intervalSeconds.value),timeoutMs:Number(f.timeoutMs.value),failureThreshold:Number(f.failureThreshold.value),enabled:f.enabled.checked};
            const button=byId("save-check"), error=byId("form-error"); saving=true;button.disabled=true;show(error,"");
            try { await request(editingId===null?api:`${api}/${editingId}`,editingId===null?"POST":"PUT",payload);show(notice,editingId===null?"Проверка добавлена":"Изменения сохранены");dialog.close();await load(); }
            catch(e){show(error,e.message,true);} finally{saving=false;button.disabled=false;}
        });
        for(const id of ["close-severity","cancel-severity"])byId(id).addEventListener("click",()=>{if(!severitySaving)severityDialog.close();});
        severityDialog.addEventListener("cancel",e=>{if(severitySaving)e.preventDefault();});
        severityForm.addEventListener("submit",async e=>{
            e.preventDefault();if(severitySaving)return;severitySaving=true;const button=byId("save-severity");button.disabled=true;show(byId("severity-error"),"");
            try{await request(`${api}/${severityId}/severity?${new URLSearchParams({severity:severityForm.elements.severity.value})}`,"PUT");severityDialog.close();show(notice,"Важность сохранена");await load();}
            catch(e){show(byId("severity-error"),e.message,true);}finally{severitySaving=false;button.disabled=false;}
        });
    }
    load();
})();
