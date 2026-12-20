(() => {
    const el = id => document.getElementById(id);
    const root = el('audit'), form = el('filters');
    const actions = {
        AUTH_LOGIN:'Вход в систему', AUTH_LOGOUT:'Выход из системы', AUTH_BASIC_FAILURE:'Ошибка авторизации API',
        USER_PASSWORD_CHANGE:'Смена своего пароля', USER_PASSWORD_RESET:'Сброс пароля',
        USER_ROLE:'Смена роли', USER_ACCESS:'Изменение доступа', CHECK_SEVERITY:'Изменение важности проверки',
        DEVICE_SNMP_DELETE:'Удаление профиля SNMP', DEVICE_SNMP_UPDATE:'Настройка SNMP',
        DEVICE_METRICS:'Сбор метрик', DEVICE_SYSTEM:'Сбор системных метрик', DEVICE_DISCOVERY:'Поиск интерфейсов',
        LINK_DISCOVERY:'Поиск соединений LLDP', AUDIT_READ:'Просмотр журнала аудита'
    };
    const nouns = {USER:'пользователя',DEVICE:'устройства',CHECK:'проверки',TRIGGER:'триггера',
        MAP:'карты',LINK:'соединения',NOTIFICATION:'правила уведомлений'};
    const verbs = {CREATE:'Создание',UPDATE:'Изменение',DELETE:'Удаление',ACCESS:'Изменение активности'};
    for (const [type,noun] of Object.entries(nouns))
        for (const [verb,title] of Object.entries(verbs)) actions[type+'_'+verb] = title+' '+noun;
    const results = {SUCCESS:'Успешно',DENIED:'Доступ запрещён',FAILURE:'Ошибка'};
    const changes = {ROLE_ADMIN:'Администратор',ROLE_OPERATOR:'Оператор',ROLE_VIEWER:'Наблюдатель',
        RULE_ON:'Включено',RULE_OFF:'Отключено',BLOCKED:'Блокировка',ENABLED:'Разблокировка'};
    let page = 0, serial = 0, filters = new URLSearchParams();
    function row(event) {
        const tr = document.createElement('tr');
        const action = [actions[event.action] || event.action, changes[event.change]].filter(Boolean).join(' · ');
        const fields = [new Date(event.time).toLocaleString('ru-RU'),event.username,action,
            event.entityId,results[event.result],event.status,event.ip];
        fields.forEach((value,i) => {
            const cell = tr.insertCell();
            cell.textContent = value ?? '—';
            if (i === 4 && Object.hasOwn(results,event.result)) cell.className = event.result;
        });
        return tr;
    }
    async function load(number) {
        const current = ++serial;
        const params = new URLSearchParams(filters);
        params.set('page', number);
        el('prev').disabled = el('next').disabled = true;
        el('summary').textContent = 'Загрузка…';
        el('events').replaceChildren();
        try {
            const response = await fetch(root.dataset.api+'?'+params,{cache:'no-store',headers:{Accept:'application/json'}});
            if (current !== serial) return;
            if (response.status === 401 || response.redirected) return location.assign(root.dataset.login);
            if (!response.ok) {
                el('summary').textContent = response.status === 403 ? 'Доступ запрещён' :
                    response.status === 400 ? 'Проверьте параметры поиска' : 'Ошибка загрузки журнала (HTTP '+response.status+')';
                return;
            }
            const data = await response.json();
            if (current !== serial) return;
            page = data.page;
            el('events').replaceChildren(...data.items.map(row));
            el('summary').textContent = data.items.length ? 'Страница '+(page+1)+' · Записей на странице '+data.items.length : 'Событий не найдено';
            el('prev').disabled = !page;
            el('next').disabled = !data.hasNext;
        } catch {
            if (current === serial) el('summary').textContent = 'Не удалось загрузить журнал. Попробуйте обновить страницу.';
        }
    }
    form.onsubmit = e => {
        e.preventDefault();
        const query = new URLSearchParams(new FormData(form));
        for (const key of ['from','to']) {
            if (query.get(key)) query.set(key,new Date(query.get(key)).toISOString());
            else query.delete(key);
        }
        if (query.has('from') && query.has('to') && query.get('from') >= query.get('to')) {
            el('summary').textContent = 'Конец периода должен быть позже начала.';
            return;
        }
        filters = query;
        load(0);
    };
    form.onreset = () => { filters = new URLSearchParams(); load(0); };
    el('prev').onclick = () => load(page-1);
    el('next').onclick = () => load(page+1);
    el('reload').onclick = () => load(0);
    load(0);
})();
