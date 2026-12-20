(() => {
    'use strict';
    const $ = id => document.getElementById(id);
    const urls = $('reports').dataset;
    const device = $('device'), type = $('type'), period = $('period');
    const limit = 50, zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
    const decimal = new Intl.NumberFormat('ru-RU',{maximumFractionDigits:6});
    const date = s => new Date(s).toLocaleString('ru-RU');
    let snapshot, page, request, exporting=false;

    function notice(message, error=false) {
        $('notice').textContent=message;
        $('notice').classList.toggle('bad',error);
    }
    async function get(path,signal) {
        const r=await fetch(path,{signal,cache:'no-store',headers:{Accept:'application/json'}});
        if (r.redirected || r.status===401) {
            location.assign(urls.login);
            throw Error('Требуется вход');
        }
        if (r.status===404) {
            const url=new URL(path,location.href);
            if (url.searchParams.has('deviceId')) {
                throw Error('HTTP 404. Проверьте выбранное устройство и доступность API отчётов ('+url.pathname+').');
            }
            throw Error('HTTP 404. Маршрут API не найден ('+url.pathname+'). Проверьте установку и перезапуск приложения.');
        }
        if (!r.ok) throw Error(({400:'Проверьте период, время компьютера и цель SLA.',403:'Нет доступа.'})[r.status]||'Ошибка API '+r.status);
        return r.json();
    }
    function field(name, visible) {
        const el=$(name);
        el.parentElement.hidden=el.disabled=!visible;
    }
    function local(ms) {
        return new Date(ms-new Date(ms).getTimezoneOffset()*60000).toISOString().slice(0,19);
    }
    function update() {
        request?.abort();
        snapshot=null;
        $('preview').hidden=true;
        notice('Период до 31 суток. Время в зоне '+zone+'. Начало включено, конец исключён.');
        const custom=period.value==='custom';
        field('from',custom);
        field('to',custom);
        field('target',type.value==='sla');
        if (!custom || !$('from').value && !$('to').value) {
            const now=Date.now();
            $('from').value=local(now-(Number(period.value)||24)*3600000);
            $('to').value=local(now);
        }
    }
    function cell(row, name, value) {
        const el=document.createElement(name);
        el.textContent=typeof value==='number'?decimal.format(value):value??'—';
        if (typeof value==='number') el.className='number';
        if (['OPEN','PROBLEM','CRITICAL','DOWN','Цель нарушена'].includes(value)) el.className='bad';
        if (['RESOLVED','NORMAL','UP','Цель достигнута'].includes(value)) el.className='good';
        if (['UNKNOWN','Недостаточно данных'].includes(value)) el.className='warning';
        row.append(el);
    }
    function render() {
        const {rows}=snapshot, start=page*limit, end=Math.min(start+limit,rows.length);
        $('rows').replaceChildren();
        for (const data of rows.slice(start,end)) {
            const row=$('rows').insertRow();
            data.forEach(v=>cell(row,'td',v));
        }
        $('count').textContent=rows.length?(start+1)+'–'+end+' из '+rows.length:'За этот период записей нет.';
        $('prev').disabled=!page;
        $('next').disabled=end>=rows.length;
        $('rows').closest('.table-wrap').scrollTop=0;
    }
    $('filters').oninput=update;
    $('filters').onsubmit=async event=>{
        event.preventDefault();
        update();
        const from=new Date($('from').value),to=new Date($('to').value);
        if (!(from<to) || to>Date.now() || to-from>31*86400000)
            return notice('Выберите период до 31 суток с окончанием не позже текущего времени.',true);
        const query=new URLSearchParams({from:from.toISOString(),to:to.toISOString()});
        if (device.value) query.set('deviceId',device.value);
        if (type.value==='sla') query.set('target',$('target').valueAsNumber);
        request=new AbortController();
        const {signal}=request;
        notice('Формируется отчёт…');
        try {
            const report=await get(urls.api+'/'+type.value+'?'+query,signal);
            if (signal.aborted) return;
            const context=[device.selectedOptions[0].text,date(report.from)+' — '+date(report.to),zone,'Сформирован '+date(report.generatedAt)].join(' · ');
            const dates=report.columns.map(c=>['Последний опрос','Открыта','Восстановлена','Последнее срабатывание','Последнее восстановление','Последний замер'].includes(c));
            const rows=report.rows.map(row=>row.map((v,i)=>dates[i] && v!=null?date(v):v));
            snapshot={...report,rows,context,type:type.value};
            $('title').textContent=report.title;
            $('context').textContent=context;
            $('note').textContent=report.note;
            $('head').replaceChildren();
            const header=$('head').insertRow();
            report.columns.forEach(c=>cell(header,'th',c));
            page=0;
            render();
            $('preview').hidden=false;
            notice('Строк в отчёте — '+rows.length+'. Прочерк означает отсутствие данных.');
        } catch(e) {
            if(!signal.aborted) notice(e.message,true);
        }
    };
    $('prev').onclick=()=>{page--;render();};
    $('next').onclick=()=>{page++;render();};
    $('export').onclick=async event=>{
        const format=event.target.dataset.format;
        if (!format || !snapshot || exporting) return;
        const report=snapshot;
        exporting=true;
        const buttons=$('export').querySelectorAll('button');
        buttons.forEach(b=>b.disabled=true);
        notice('Подготовка файла…');
        try {
            await window.netwatchExport(report,format,urls.vendor);
            if (snapshot===report) notice('Файл подготовлен. Строк — '+report.rows.length+'.');
        } catch(e) {
            if (snapshot===report) notice('Ошибка экспорта. '+e.message,true);
        } finally {
            exporting=false;
            buttons.forEach(b=>b.disabled=false);
        }
    };
    get(urls.devices).then(data=>{
        for (const d of data.content??data) device.add(new Option(d.name+' ('+d.host+')',d.id));
        $('build').disabled=false;
        update();
    }).catch(e=>notice('Ошибка загрузки устройств. '+e.message,true));
})();
