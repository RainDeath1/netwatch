(() => {
    const form = document.getElementById('nw-logout');
    if (!form || form.dataset.ready) return;
    form.dataset.ready = 'true';
    const button = form.querySelector('button');
    const alert = form.querySelector('[role=alert]');
    const login = new URL(form.dataset.login, location.href);
    function isLogin(response) {
        const url = new URL(response.url);
        return response.ok && url.origin === location.origin && url.pathname === login.pathname;
    }
    function warn(text) {
        alert.querySelector('span').textContent = text + ' · 21.0.2';
        alert.hidden = false;
        button.disabled = false;
    }
    form.addEventListener('submit', async event => {
        event.preventDefault();
        if (button.disabled) return;
        button.disabled = true;
        alert.hidden = true;
        try {
            const options = {mode:'same-origin',credentials:'same-origin',cache:'no-store'};
            // Read a current token from the protected page, including after a browser history restore.
            const page = await fetch(form.dataset.check, options);
            if (isLogin(page)) return location.replace(login.href);
            if (!page.ok) return warn('Не удалось проверить сеанс. HTTP ' + page.status);
            const doc = new DOMParser().parseFromString(await page.text(), 'text/html');
            const current = doc.getElementById('nw-logout');
            const identity = '.account .identity strong';
            if (!current || !doc.querySelector(identity)?.textContent ||
                doc.querySelector(identity).textContent !== form.closest('.account').querySelector('.identity strong').textContent)
                return warn('Страница устарела или пользователь сменился. Выход отменён.');
            const token = current.elements.namedItem(form.dataset.param)?.value;
            if (!token) return warn('Не удалось получить токен выхода.');
            const response = await fetch(form.action, {...options,method:'POST',
                headers:{[form.dataset.header]:token},body:new URLSearchParams({[form.dataset.param]:token})});
            if (isLogin(response)) return location.replace(response.url);
            const reason = response.headers.get('X-NetWatch-Logout') === 'csrf' ? 'Токен отклонён.' : '';
            const check = await fetch(form.dataset.check, options);
            if (isLogin(check)) return location.replace(login.href);
            warn('Выход не подтверждён. HTTP ' + response.status + '. ' + reason +
                (check.ok ? ' Сеанс активен.' : ' Проверка сеанса HTTP ' + check.status + '.'));
        } catch {
            warn('Не удалось подтвердить выход. Проверьте соединение с NetWatch.');
        }
    });
})();
