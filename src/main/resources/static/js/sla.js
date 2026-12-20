(() => {
    'use strict';
    const $ = id => document.getElementById(id);
    const urls = $('sla-page').dataset;
    const device = $('device'), check = $('check'), period = $('period');
    const labels = {MET:'Цель достигнута', BREACHED:'Цель нарушена', INSUFFICIENT_DATA:'Недостаточно данных'};
    const number = new Intl.NumberFormat('ru-RU', {maximumFractionDigits:6});
    const percent = v => v == null ? '—' : number.format(v) + ' %';
    const date = v => new Date(v).toLocaleString('ru-RU');
    let checks = [], current;

    function duration(v) {
        if (v == null) return '—';
        const s = Math.abs(v);
        if (s < 60) return number.format(s) + ' с';
        const parts = [Math.floor(s/86400), Math.floor(s/3600)%24, Math.floor(s/60)%60, Math.floor(s%60)];
        return parts.map((n,i) => n ? n + [' д',' ч',' мин',' с'][i] : '').filter(Boolean).join(' ');
    }
    function tag(type, value, style) {
        const node = document.createElement(type);
        if (value != null) node.textContent = value;
        if (style) node.className = style;
        return node;
    }
    function notice(text, error=false) {
        $('notice').textContent = text;
        $('notice').classList.toggle('error',error);
    }
    async function get(path, signal) {
        const res = await fetch(path, {headers:{Accept:'application/json'}, cache:'no-store', signal});
        if (res.redirected || res.status === 401) {
            location.assign(urls.login);
            throw Error('Требуется вход');
        }
        if (!res.ok) throw Error(({400:'Проверьте период, часы компьютера и цель SLA',403:'Нет доступа',404:'Проверка не найдена'})[res.status] || 'Ошибка API ' + res.status);
        return res.json();
    }
    function details(report, button) {
        for (const row of $('summary').querySelectorAll('button')) row.setAttribute('aria-pressed', String(row===button));
        const {coverage:c, target:t, reliability:r, incidents:i} = report;
        const panel = $('details');
        panel.hidden = false;
        panel.replaceChildren(tag('h2',report.checkName + ' · ' + report.checkType),
            tag('strong',labels[t.status],t.status),
            tag('p','Диапазон доступности за весь период от ' + percent(t.minimumAvailabilityPercent) +
                ' до ' + percent(t.maximumAvailabilityPercent) + '. Цель ' + percent(t.targetPercent) + '.'));
        function section(title, values) {
            const list = tag('dl');
            for (const [key,value,color] of values) {
                const item = tag('div');
                item.append(tag('dt',key,color),tag('dd',value));
                list.append(item);
            }
            panel.append(tag('h3',title),list);
        }
        section('Допустимый простой',[
            ['За весь период',duration(t.allowedDowntimeSeconds)],
            [t.remainingDowntimeSeconds<0?'Превышение':'Остаток по известным данным',duration(t.remainingDowntimeSeconds)],
            ['Известное время',duration(c.knownSeconds)],['Весь период',duration(c.totalSeconds)]
        ]);
        const values = [['Доступно',c.uptimeSeconds,'var(--green)'],['Недоступно',c.downtimeSeconds,'var(--red)'],
            ['Статус неизвестен',c.unknownSeconds,'var(--amber)'],['Нет наблюдений',c.noDataSeconds,'#93a5c0']];
        section('Результаты опроса',values.map(([key,v])=>[key,duration(v)]));
        const bar = tag('div',null,'sla-bar');
        bar.setAttribute('aria-hidden','true');
        values.forEach(([key,v,color],idx)=>{
            const segment=tag('span');
            segment.style.width=100*v/c.totalSeconds+'%';
            segment.style.background=color;
            segment.title=key+' · '+duration(v);
            bar.append(segment);
            panel.querySelectorAll('dl')[1].children[idx].firstChild.style.color=color;
        });
        panel.append(bar,tag('p','Интервал опроса ' + report.intervalSeconds + ' с. Результат учитывается до следующего опроса, максимум ' + report.maxSampleAgeSeconds + ' с.'));
        section('Аварии проверки и надёжность',[
            ['Периодов отказа',i.outageCount],['Простой по журналу',duration(i.recordedDowntimeSeconds)],
            ['Среднее восстановление (MTTR)',duration(r.mttrSeconds)],['Работа между отказами (MTBF)',duration(r.mtbfSeconds)]
        ]);
        panel.append(tag('p','Завершённых отказов — '+r.completedOutageCount+', интервалов работы между отказами — '+r.completedOperatingIntervalCount+'. Прочерк означает, что данных для среднего нет.'));
    }
    function reset() {
        current?.abort();
        $('results').hidden = $('details').hidden = true;
        $('summary').replaceChildren();
        notice('');
    }
    function choices() {
        const matches=checks.filter(c=>String(c.deviceId)===device.value);
        check.replaceChildren(new Option('Все проверки устройства',''),
            ...matches.map(c=>new Option(c.name+' · '+c.checkType+(c.enabled?'':' (отключена)'),c.id)));
        $('calculate').disabled=check.disabled=!matches.length;
        if (!matches.length) notice('Для этого устройства нет проверок.');
    }
    function local(d) {
        return new Date(+d-d.getTimezoneOffset()*60000).toISOString().slice(0,19);
    }
    function dates() {
        const custom=period.value==='custom';
        for (const field of [$('from'),$('to')]) field.disabled=field.parentElement.hidden=!custom;
        if (!custom || !$('to').value) {
            const now=new Date();
            $('to').value=local(now);
            $('from').value=local(new Date(+now-(Number(period.value)||24)*3600000));
        }
    }
    async function calculate(event) {
        event.preventDefault();
        reset();
        dates();
        const start=new Date($('from').value), end=new Date($('to').value);
        if (!(start<end) || end>Date.now() || end-start>31*86400000)
            return notice('Выберите период до 31 суток с окончанием не позже текущего времени.',true);
        const target=$('target').valueAsNumber;
        const query=new URLSearchParams({from:start.toISOString(),to:end.toISOString(),target:String(target)});
        const list=checks.filter(c=>String(c.deviceId)===device.value && (!check.value || String(c.id)===check.value));
        current=new AbortController();
        const {signal}=current;
        $('heading').textContent=device.selectedOptions[0].text+' · цель '+percent(target);
        $('range').textContent=date(start)+' — '+date(end)+' · '+Intl.DateTimeFormat().resolvedOptions().timeZone;
        $('results').hidden=false;
        let failed=0, done=0;
        for (const c of list) {
            notice('Расчёт… '+(done+1)+' из '+list.length);
            try {
                const report=await get(urls.api+'/'+encodeURIComponent(c.id)+'?'+query, signal);
                if (signal.aborted) return;
                const row=tag('button',null,'sla-row');
                row.type='button';
                row.setAttribute('aria-controls','details');
                row.setAttribute('aria-pressed','false');
                const name=tag('span');
                name.append(tag('small',report.checkType+' · №'+c.id+(report.enabled?'':' · отключена')),tag('strong',report.checkName));
                row.append(name);
                for (const [key,v] of [['Доступность',report.coverage.availabilityPercent],['Покрытие',report.coverage.coveragePercent]]) {
                    const cell=tag('span');
                    cell.append(tag('small',key),tag('b',percent(v)));
                    row.append(cell);
                }
                row.append(tag('b',labels[report.target.status],report.target.status));
                row.onclick=()=>{details(report,row);$('details').scrollIntoView({block:'nearest'});};
                $('summary').append(row);
                if ($('details').hidden) details(report,row);
            } catch (e) {
                if (signal.aborted) return;
                failed++;
                $('summary').append(tag('p',c.name+' — '+e.message,'error'));
            }
            done++;
        }
        notice(failed?'Ошибок расчёта — '+failed+'. Подробности в списке.':'Выберите строку проверки, чтобы посмотреть подробности.',failed>0);
    }
    $('sla-form').oninput=reset;
    $('sla-form').onsubmit=calculate;
    device.onchange=choices;
    period.onchange=dates;
    dates();
    (async()=>{
        const data=await Promise.all([get(urls.devices),get(urls.checks)]);
        const [devices,items]=data.map(d=>Array.isArray(d)?d:d.content);
        checks=items;
        if (!devices.length) return notice('В системе пока нет устройств.');
        device.replaceChildren(...devices.map(d=>new Option(d.name+' ('+d.host+')'+(d.enabled?'':' · отключено'),d.id)));
        device.disabled=false;
        const id=new URLSearchParams(location.search).get('deviceId');
        if (devices.some(d=>String(d.id)===id)) device.value=id;
        notice('');
        choices();
    })().catch(e=>notice('Не удалось загрузить список. '+e.message,true));
})();
