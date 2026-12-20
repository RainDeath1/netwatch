(() => {
    'use strict';
    const el = id => document.getElementById(id);
    const cfg = el('accounts').dataset;
    const form = el('form'), dialog = el('editor');
    const roles = {ROLE_ADMIN:'Администратор', ROLE_OPERATOR:'Оператор', ROLE_VIEWER:'Наблюдатель'};
    const errors = new Map([
        ['Incorrect current password','Текущий пароль указан неверно.'],
        ['Password must change','Новый пароль совпадает с текущим.'],
        ['Username or email already exists','Логин или почта уже заняты.'],
        ['Email already exists','Эта почта уже занята.'],
        ['Invalid email address','Проверьте адрес электронной почты.'],
        ['Invalid full name','Укажите имя и фамилию.'],
        ['Cannot remove the last active administrator','Должен остаться хотя бы один активный администратор.'],
        ['Account changed','Данные учётной записи изменились. Войдите снова.']
    ]);
    let users = [], mode = 'self', target, busy = false, generation = 0;

    async function request(url, method = 'GET', data) {
        if (!url) throw Error('Не задан адрес запроса. Обновите страницу.');
        const headers = {Accept:'application/json, application/problem+json'};
        if (data) {
            headers[cfg.header] = cfg.token;
            headers['Content-Type'] = 'application/json';
        }
        const response = await fetch(url, {method, headers, cache:'no-store', body:JSON.stringify(data)})
            .catch(() => { throw Error('Нет связи с сервером. Обновите данные перед повтором.'); });
        if (response.status === 401 || response.redirected) {
            location.replace(cfg.login);
            throw Error('Требуется вход.');
        }
        if (!response.ok) {
            if (url === cfg.password && response.status === 404) {
                throw Error('Обработчик смены пароля недоступен (HTTP 404). Проверьте PUT /api/auth/password.');
            }
            const problem = await response.json().catch(() => ({}));
            const messages = {400:'Проверьте заполненные поля.',403:'Доступ запрещён или сеанс истёк. Обновите страницу.',
                404:'Пользователь не найден.',409:'Конфликт изменений. Обновите список.'};
            throw Error(errors.get(problem?.detail) || messages[response.status] || 'Ошибка сервера. Обновите данные.');
        }
        return method === 'GET' ? response.json() : null;
    }

    function node(tag, text, style) {
        const n = document.createElement(tag);
        n.textContent = text;
        if (style) n.className = style;
        return n;
    }

    function render() {
        const query = el('search').value.trim().toLowerCase(), state = el('state').value;
        const matches = users.filter(u => (!state || String(u.enabled) === state)
            && [u.username,u.fullName,u.email].some(v => (v || '').toLowerCase().includes(query)));
        el('count').textContent = matches.length + ' из ' + users.length;
        const list = el('list');
        list.replaceChildren();
        for (const u of matches) {
            const tr = list.insertRow(), self = u.username === cfg.self;
            const name = tr.insertCell();
            name.append(node('strong',u.username + (self ? ' (вы)' : '')),node('small',u.fullName || '—'));
            tr.insertCell().textContent = u.email;
            tr.insertCell().textContent = u.roles.map(r => roles[r] || r).join(', ') || '—';
            tr.insertCell().append(node('span',u.enabled ? 'Активен' : 'Заблокирован',u.enabled ? 'tag good' : 'tag danger'));
            const actions = node('div','','tools');
            tr.insertCell().append(actions);
            const button = (label, action) => {
                const b = node('button',label,'refresh');
                b.onclick = () => edit(action,u);
                actions.append(b);
            };
            button('Изменить','profile');
            if (!self) {
                button('Роль','roles');
                button('Сбросить пароль','password');
                button(u.enabled ? 'Заблокировать' : 'Разблокировать','enabled');
            }
        }
        if (!matches.length) {
            const cell = list.insertRow().insertCell();
            cell.colSpan = 5;
            cell.className = 'empty';
            cell.textContent = 'Пользователи не найдены.';
        }
    }

    function notice(text, failed = false) {
        el('notice').textContent = text;
        el('notice').classList.toggle('failed',failed);
    }

    async function reload(message = '') {
        const id = ++generation;
        notice('Загрузка…');
        try {
            const data = await request(cfg.api);
            if (id !== generation) return;
            users = data;
            render();
            notice(message);
        } catch (e) {
            if (id !== generation) return;
            users = [];
            render();
            notice([message,e.message].join(' '),true);
        }
    }

    function edit(action, user = {}) {
        mode = action;
        target = user;
        form.reset();
        el('error').textContent = '';
        const toggle = user.enabled ? 'Заблокировать' : 'Разблокировать';
        const [title,fields,hint] = {
            create:['Новый пользователь',['username','fullName','email','role','password','repeat'],'Учётная запись сразу станет активной.'],
            profile:['Изменить профиль',['fullName','email'],'Логин остаётся прежним.'],
            roles:['Изменить роль',['role'],'Выбранная роль заменит все прежние. При изменении прав потребуется повторный вход.'],
            password:['Сбросить пароль',['password','repeat'],'Новый пароль заменит старый. Действующие сеансы завершатся.'],
            enabled:[toggle,[],user.enabled ? 'Пользователь потеряет доступ до разблокировки.' : 'Пользователь снова сможет войти.']
        }[action];
        el('title').textContent = title + (user.username ? ' · ' + user.username : '');
        el('hint').textContent = hint;
        el('save').textContent = action === 'enabled' ? toggle : action === 'create' ? 'Создать' : 'Сохранить';
        for (const input of form.querySelectorAll('input,select')) {
            input.closest('label').hidden = input.disabled = !fields.includes(input.name);
            input.value = input.name === 'role' ? (user.roles?.[0] || 'ROLE_VIEWER') : user[input.name] || '';
        }
        dialog.showModal();
    }

    form.onsubmit = async event => {
        event.preventDefault();
        if (busy) return;
        const values = Object.fromEntries(new FormData(form));
        el('error').textContent = '';
        busy = true;
        el('save').disabled = true;
        if (dialog) el('cancel').disabled = true;
        try {
            if ('password' in values) {
                if (values.password !== values.repeat) throw Error('Пароли не совпадают.');
                if (!values.password.trim() || new TextEncoder().encode(values.password).length > 72)
                    throw Error('Проверьте длину пароля и наличие символов кроме пробелов.');
                delete values.repeat;
            }
            for (const key of ['email','fullName','username']) if (key in values) values[key] = values[key].trim();
            if (mode === 'self') {
                await request(cfg.password,'PUT',{currentPassword:values.currentPassword,newPassword:values.password});
                form.reset();
                location.replace(cfg.login);
                return;
            }
            if (mode === 'create') {
                await request(cfg.api,'POST',values);
                el('state').value = el('search').value = '';
            } else {
                const suffix = mode === 'profile' ? '' : '/' + mode;
                if (mode === 'enabled') values.enabled = !target.enabled;
                await request(cfg.api + '/' + target.id + suffix,'PUT',values);
            }
            dialog.close();
            reload(mode === 'create' ? 'Пользователь создан.' : 'Изменения сохранены.');
        } catch (e) {
            el('error').textContent = e.message;
        } finally {
            busy = false;
            el('save').disabled = false;
            if (dialog) el('cancel').disabled = false;
        }
    };
    if (dialog) {
        dialog.oncancel = e => { if (busy) e.preventDefault(); };
        dialog.onclose = () => form.reset();
        el('cancel').onclick = () => dialog.close();
        el('create').onclick = () => edit('create');
        el('search').oninput = el('state').onchange = render;
        el('reload').onclick = () => reload();
        reload();
    }
})();
