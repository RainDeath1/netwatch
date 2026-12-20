(() => {
    'use strict';
    const el = id => document.getElementById(id);
    const root = el('notice').dataset;
    const states = {PENDING:['В очереди','caution'],PROCESSING:['Отправляется','neutral'],
        SENT:['Отправлено','good'],FAILED:['Ошибка','danger']};
    const channel = item => item.channel === 'TELEGRAM' ? 'Telegram' : 'Email';
    const event = item => item.eventType === 'RECOVERY' ? 'Восстановление' : 'Авария';
    const time = t => t ? new Date(t).toLocaleString('ru-RU') : '—';
    const admin = !!el('settings');
    const size = 20;
    let rules = false, page = 0, version = 0, saving = false, editing = null;
    let query = new URLSearchParams();

    function node(tag, text, cls) {
        const n = document.createElement(tag);
        n.textContent = text ?? '—';
        if (cls) n.className = cls;
        return n;
    }
    function info(text, error=false) {
        el('summary').classList.toggle('bad',error);
        el('summary').textContent = text;
    }
    async function request(path,method='GET',body) {
        const headers = {Accept:'application/json'};
        if (method !== 'GET') headers[root.header] = root.token;
        if (body) headers['Content-Type'] = 'application/json';
        let response;
        try {
            response = await fetch(root.api+path, {method,headers,body:JSON.stringify(body),cache:'no-store',mode:'same-origin'});
        } catch {
            throw new Error('Нет ответа от NetWatch. Обновите список перед повторной попыткой.');
        }
        if (response.redirected || response.status === 401) {
            location.replace(root.login);
            throw new Error('Сеанс завершён.');
        }
        if (!response.ok) {
            const errors = {400:method === 'GET'?'Проверьте период и ID аварии.':'Проверьте название и адрес получателя.',
                403:'Доступ запрещён. Обновите страницу и проверьте права.',
                404:'Запись не найдена. Обновите список.',409:'Конфликт изменений. Обновите список.'};
            throw new Error(errors[response.status] || 'Ошибка сервера (HTTP '+response.status+').');
        }
        return response.status === 204 ? null : response.json();
    }
    function details(item) {
        el('caption').textContent = 'Отправка №'+item.id;
        const fields = [['Создано',time(item.createdAt)],['Событие',event(item)+' №'+item.incidentId],
            ['ID правила',item.settingId], [channel(item),item.recipient],
            ['Статус',states[item.status]?.[0] ?? item.status],['Попыток',item.attemptCount],
            ['Последняя попытка',time(item.lastAttemptAt)]];
        if (item.status === 'PENDING') fields.push(['Следующая попытка',time(item.nextAttemptAt)]);
        if (item.sentAt) fields.push(['Отправлено',time(item.sentAt)]);
        if (item.errorMessage) fields.push(['Ошибка отправки',item.errorMessage]);
        fields.push(['Сообщение',item.message]);
        el('details').querySelector('dl').replaceChildren(...fields.flatMap(([k,v])=>[node('dt',k),node('dd',v)]));
        el('details').showModal();
        el('details').scrollTop = 0;
    }
    function row(item) {
        const tr = document.createElement('tr');
        function cell(text,sub) {
            const c = tr.insertCell();
            c.textContent = text;
            if (sub) c.append(node('small',sub));
            return c;
        }
        function button(cell,title,action) {
            const b = node('button',title);
            b.onclick = action;
            cell.append(b);
        }
        function badge([title,color]) { tr.insertCell().append(node('span',title,'tag '+color)); }
        if (rules) {
            cell('№'+item.id);
            cell(item.name,'От '+item.minSeverity);
            cell(channel(item),item.recipient);
            cell(item.notifyOnRecovery?'Да':'Нет');
            badge(item.enabled?['Включено','good']:['Отключено','neutral']);
            const actions = tr.insertCell();
            button(actions,'Изменить',()=>edit(item));
            button(actions,item.enabled?'Отключить':'Включить',()=>toggle(item));
        } else {
            cell(time(item.createdAt),'№'+item.id);
            cell(event(item)+' №'+item.incidentId,item.settingId?'Правило №'+item.settingId:'');
            cell(channel(item),item.recipient);
            badge(states[item.status] ?? [item.status,'neutral']);
            cell(item.attemptCount);
            button(tr.insertCell(),'Подробнее',()=>details(item));
        }
        return tr;
    }
    async function load(number=0, notice='') {
        const seq = ++version;
        const params = rules ? new URLSearchParams() : new URLSearchParams(query);
        if (rules && el('enabled').value) params.set('enabled',el('enabled').value);
        params.set('limit',size+1);
        params.set('offset',size*number);
        el('prev').disabled = el('next').disabled = true;
        el('rows').replaceChildren();
        info('Загрузка…');
        try {
            const items = await request((rules?'/settings?':'/history?')+params);
            if (seq !== version) return;
            if (!items.length && number) return load(0,notice);
            page = number;
            el('rows').replaceChildren(...items.slice(0,size).map(row));
            el('prev').disabled = page === 0;
            el('next').disabled = items.length <= size;
            info(notice+(items.length?'Страница '+(page+1)+' · Записей на странице '+Math.min(size,items.length):
                rules?'Правил не найдено.':'Отправок не найдено.'));
        } catch (e) {
            if (seq === version) info(notice+e.message,true);
        }
    }
    function show(settings) {
        if (saving) return;
        rules = settings && admin;
        el('filter').hidden = el('zone').hidden = rules;
        el('history').setAttribute('aria-pressed',String(!rules));
        if (admin) {
            el('settings').setAttribute('aria-pressed',String(rules));
            el('controls').hidden = !rules;
        }
        const titles = rules?['ID','Название / порог','Получатель','Восстановление','Статус','Действия']:
            ['Создано','Событие','Получатель','Статус','Попытки','Детали'];
        el('head').replaceChildren(...titles.map(t=>node('th',t)));
        load();
    }
    el('history').onclick = ()=>show(false);
    el('refresh').onclick = ()=>load();
    el('prev').onclick = ()=>load(page-1);
    el('next').onclick = ()=>load(page+1);
    el('filter').onreset = ()=>{query = new URLSearchParams(); load();};
    el('filter').onsubmit = e=>{
        e.preventDefault();
        const next = new URLSearchParams();
        for (const [k,v] of new FormData(e.target)) {
            if (v) next.set(k,['from','to'].includes(k)?new Date(v).toISOString():v);
        }
        if (next.has('from') && next.has('to') && next.get('from') >= next.get('to')) {
            info('Конец периода должен быть позже начала.',true);
            return;
        }
        query = next;
        load();
    };

    const form = el('rule');
    function field(key) {return form.elements.namedItem(key);}
    function address() {
        const email = field('channel').value === 'EMAIL';
        el('address').textContent = email?'Адрес электронной почты':'ID чата Telegram';
        const input = field('recipient');
        input.type = email?'email':'text';
        input.placeholder = email?'alerts@example.org':'Например, -1001234567890';
        if (email) input.removeAttribute('pattern');
        else input.pattern = '-?[1-9][0-9]{0,18}';
    }
    function edit(item) {
        if (saving) return;
        editing = item;
        form.reset();
        el('error').textContent = '';
        el('title').textContent = item?'Правило №'+item.id:'Новое правило';
        field('channel').disabled = field('recipient').disabled = !!item;
        if (item) field('channel').value = item.channel;
        address();
        if (item) {
            for (const key of ['name','recipient','minSeverity']) field(key).value = item[key];
            for (const key of ['enabled','notifyOnRecovery']) field(key).checked = item[key];
        }
        el('editor').showModal();
    }
    async function toggle(item) {
        const label = item.enabled?'Отключить':'Включить';
        if (saving || !confirm(label+' правило «'+item.name+'» для '+item.recipient+'?')) return;
        saving = true;
        try {
            await request('/settings/'+item.id+'/enabled?enabled='+!item.enabled,'PUT');
            await load(page,'Правило №'+item.id+(item.enabled?' отключено. ':' включено. '));
        } catch(e) {info(e.message,true);}
        finally {saving=false;}
    }
    if (admin) {
        el('settings').onclick = ()=>show(true);
        el('enabled').onchange = ()=>load();
        el('add').onclick = ()=>edit(null);
        el('cancel').onclick = ()=>el('editor').close();
        el('editor').oncancel = e=>{if(saving)e.preventDefault();};
        field('channel').onchange = ()=>{field('recipient').value='';address();};
        form.onsubmit = async e=>{
            e.preventDefault();
            if (saving) return;
            const data = {};
            for (const key of ['name','channel','recipient','minSeverity']) data[key]=field(key).value.trim();
            for (const key of ['enabled','notifyOnRecovery']) data[key]=field(key).checked;
            if (data.enabled && !editing?.enabled && !confirm('Включить отправку для '+data.recipient+'?')) return;
            saving = el('save').disabled = el('cancel').disabled = true;
            try {
                const result = await request('/settings'+(editing?'/'+editing.id:''),editing?'PUT':'POST',data);
                el('editor').close();
                el('enabled').value='';
                await load(editing?page:0,'Правило №'+result.id+' сохранено. ');
            } catch (err) {el('error').textContent=err.message;}
            finally {saving = el('save').disabled = el('cancel').disabled = false;}
        };
    }
    show(false);
})();
