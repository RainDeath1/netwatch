(() => {
    'use strict';
    const page = document.getElementById('topology-page'); if (!page) return;
    const $ = id => document.getElementById(id), api = page.dataset.api, edit = page.dataset.canEdit === 'true', admin = page.dataset.admin === 'true';
    const svg = $('network-map'), NS = 'http://www.w3.org/2000/svg';
    let maps = [], devices = [], links = [], checks = [], current = null, selected = null, dirty = false, busy = false, action = null, linkId = null, edgeIndex = null, detailVersion = 0;
    let alarms = new Map(), utilization = new Map(), alarmsKnown = false, liveBusy = false, refreshEpoch = 0, lldpPreview = null;
    const severityRank = {WARNING:1,MINOR:2,AVERAGE:3,MAJOR:4,CRITICAL:5};
    const severityColor = {WARNING:"#eab308",MINOR:"#f59e0b",AVERAGE:"#fb923c",MAJOR:"#f87171",CRITICAL:"#dc2626"};
    let view = {x:0,y:0,w:1000,h:650};
    const colors = {UP:'#34d399',DOWN:'#f87171',UNKNOWN:'#94a3b8',DISABLED:'#64748b',DIAGRAM:'#a78bfa'};
    const el = (tag,attrs={},text) => {const n=document.createElementNS(NS,tag); for(const [k,v] of Object.entries(attrs))n.setAttribute(k,String(v)); if(text!=null)n.textContent=text;return n;};
    const txt = (tag,text,cls) => {const n=document.createElement(tag); n.textContent=text??'—'; if(cls)n.className=cls;return n;};
    const same = (a,b) => String(a)===String(b);
    const device = id => devices.find(d=>same(d.id,id));
    const pos = id => current?.nodes.find(n=>same(n.deviceId,id));
    const visibleLinks = () => links.filter(l=>pos(l.sourceDeviceId)&&pos(l.targetDeviceId)&&device(l.sourceDeviceId)&&device(l.targetDeviceId));
    const diagramLinks = () => (current?.edges??[]).map((e,i)=>({...e,id:i,status:'DIAGRAM',linkType:'СХЕМА',diagram:true})).filter(e=>pos(e.sourceDeviceId)&&pos(e.targetDeviceId)&&device(e.sourceDeviceId)&&device(e.targetDeviceId));
    const fmt = v => v==null?'—':String(v);
    const shorten = (s,n=24) => String(s??'—').length>n?String(s).slice(0,n-1)+'…':String(s??'—');
    async function request(path,method='GET',body) {
        const options={method,headers:{Accept:'application/json'},cache:'no-store'};
        if(method==='GET') options.signal=AbortSignal.timeout(15000);
        if(method!=='GET'){
            const token=await request(page.dataset.csrf);
            options.headers[token.headerName]=token.token;
            if(body!==undefined){options.headers['Content-Type']='application/json';options.body=JSON.stringify(body);}
        }
        const response=await fetch(path,options);
        if(response.status===401){location.assign(page.dataset.login);throw Error('Сессия завершена');}
        if(response.status===204)return null;
        const raw=await response.text();let data;try{data=JSON.parse(raw);}catch{data=null;}
        if(!response.ok)throw Error(`HTTP ${response.status}: ${data?.detail||data?.message||data?.title||response.statusText}`);
        if(data===null)throw Error('API вернул неожиданный ответ');return data;
    }
    function notice(message,error=false){const n=$('map-notice');n.textContent=message;n.classList.toggle('error',error);n.hidden=!message;}
    function opts(select,items,placeholder,selectedValue){if(!select)return;select.replaceChildren();if(placeholder!==null)select.append(new Option(placeholder,''));for(const [id,name] of items)select.append(new Option(name,id));if(selectedValue!=null)select.value=selectedValue;}
    function status(d){if(!d.enabled)return 'DISABLED';const active=checks.filter(c=>same(c.deviceId,d.id)&&c.enabled);if(active.some(c=>c.status==='DOWN'))return 'DOWN';if(active.length&&active.every(c=>c.status==='UP'))return 'UP';return 'UNKNOWN';}
    function linkStatus(l){return Object.hasOwn(colors,l.status)?l.status:'UNKNOWN';}
    function traffic(l){const u=utilization.get(String(l.id));if(l.diagram||!u)return null;const values=(key)=>[u.source,u.target].filter(v=>v?.fresh===true&&v[key]!=null&&Number.isFinite(Number(v[key]))).map(v=>Number(v[key]));const rx=values('inUtilization'),tx=values('outUtilization');return {rx:rx.length?Math.max(...rx):null,tx:tx.length?Math.max(...tx):null};}
    function trafficLabel(l){const t=traffic(l);if(!t||t.rx==null&&t.tx==null)return l.diagram?'Без опроса':'Нет свежих данных';const p=v=>v==null?'—':v.toFixed(1)+'%';return `Rx ${p(t.rx)} / Tx ${p(t.tx)}`;}
    function nodeIcon(type){const g=el('g',{class:'device-symbol',transform:'translate(13 9)',fill:'none',stroke:'#94a3b8','stroke-width':1.4});if(type==='ROUTER'){g.append(el('circle',{cx:9,cy:9,r:8}),el('path',{d:'M3 9H15M9 3V15M12 6L15 9 12 12'}));}else if(type==='SWITCH'){g.append(el('rect',{x:0,y:2,width:19,height:14,rx:2}));for(let i=0;i<4;i++)g.append(el('rect',{x:3+i*4,y:7,width:2,height:3}));}else if(type==='FIREWALL'){g.append(el('path',{d:'M1 2H17V10Q9 20 1 10ZM1 7H17M6 2V7M12 7V14'}));}else{g.append(el('rect',{x:1,y:1,width:17,height:7,rx:2}),el('rect',{x:1,y:10,width:17,height:7,rx:2}),el('circle',{cx:14,cy:4.5,r:1}),el('circle',{cx:14,cy:13.5,r:1}));}return g;}
    function setView(){svg.setAttribute('viewBox',`${view.x} ${view.y} ${view.w} ${view.h}`);}
    function fit(){const ns=current?.nodes||[];if(!ns.length){view={x:0,y:0,w:1000,h:650};}else{const x=Math.min(...ns.map(n=>n.x))-40,y=Math.min(...ns.map(n=>n.y))-40;const w=Math.max(850,Math.max(...ns.map(n=>n.x))+240-x),h=Math.max(500,Math.max(...ns.map(n=>n.y))+150-y);view={x,y,w,h};}setView();}
    function zoom(factor,anchor={x:view.x+view.w/2,y:view.y+view.h/2}){const w=Math.max(250,Math.min(200000,view.w*factor)),f=w/view.w;view={x:anchor.x+(view.x-anchor.x)*f,y:anchor.y+(view.y-anchor.y)*f,w,h:view.h*f};setView();}
    function point(event){const p=svg.createSVGPoint();p.x=event.clientX;p.y=event.clientY;return p.matrixTransform(svg.getScreenCTM().inverse());}
    function draw(){
        svg.replaceChildren();const defs=el('defs'),pattern=el('pattern',{id:'map-grid',width:30,height:30,patternUnits:'userSpaceOnUse'});pattern.append(el('path',{d:'M30 0H0V30',fill:'none',stroke:'#263449','stroke-width':0.6}));defs.append(pattern);svg.append(defs,el('rect',{x:-200000,y:-200000,width:400000,height:400000,fill:'url(#map-grid)'}));
        if(!current||!current.nodes.length){svg.append(el('text',{x:500,y:280,'text-anchor':'middle',fill:'#94a3b8','font-size':18},current?'Добавьте оборудование на карту':'Создайте карту сети'));return;}
        const edges=[...visibleLinks(),...diagramLinks()], groups=new Map();for(const l of edges){const key=[l.sourceDeviceId,l.targetDeviceId].sort((a,b)=>a-b).join(':');const group=groups.get(key)||[];group.push(l);groups.set(key,group);}
        for(const group of groups.values())group.forEach((l,i)=>{
            const a=pos(l.sourceDeviceId),b=pos(l.targetDeviceId),x1=a.x+90,y1=a.y+40,x2=b.x+90,y2=b.y+40;
            const dx=x2-x1,dy=y2-y1,len=Math.hypot(dx,dy)||1,shift=(i-(group.length-1)/2)*18*(Number(l.sourceDeviceId)<Number(l.targetDeviceId)?1:-1);
            const ox=-dy/len*shift,oy=dx/len*shift,coords={x1:x1+ox,y1:y1+oy,x2:x2+ox,y2:y2+oy};
            const g=el('g',{class:'map-link',tabindex:0,role:'button','aria-label':`${l.name} ${linkStatus(l)}`,[l.diagram?'data-edge':'data-link']:l.id});
            g.append(el('line',{...coords,class:'hit'}),el('line',{...coords,class:'visible',stroke:colors[linkStatus(l)],'stroke-width':2.5,'stroke-dasharray':['UNKNOWN','DIAGRAM'].includes(linkStatus(l))?'7 5':'none'}),el('text',{x:(x1+x2)/2+ox,y:(y1+y2)/2+oy-7,'text-anchor':'middle'},shorten(l.name,30)));if(!l.diagram){g.append(el('text',{x:(x1+x2)/2+ox,y:(y1+y2)/2+oy+12,'text-anchor':'middle',class:'link-traffic'},trafficLabel(l)));}svg.append(g);
        });
        for(const n of current.nodes){const d=device(n.deviceId);if(!d)continue;const st=status(d);const g=el('g',{transform:`translate(${n.x} ${n.y})`,class:`map-node ${edit?'editable':''} ${same(selected,d.id)?'selected':''}`,tabindex:0,role:'button','aria-label':`${d.name} ${st}`,'data-node':d.id});
            g.append(el('rect',{width:180,height:80,rx:9,fill:'#172638',stroke:colors[st],'stroke-width':2}),nodeIcon(d.deviceType),el('text',{x:37,y:20},shorten(d.name,20)),el('text',{x:13,y:39,class:'secondary'},shorten(d.host,26)),el('text',{x:13,y:62,class:'secondary'},d.deviceType),el('text',{x:167,y:62,class:'node-status','text-anchor':'end',style:`fill:${colors[st]}`},st));const list=alarms.get(String(d.id))??[];if(alarmsKnown&&list.length){const worst=list.reduce((a,b)=>(severityRank[b.severity]??0)>(severityRank[a.severity]??0)?b:a);g.append(el('rect',{x:116,y:-12,width:64,height:20,rx:6,fill:severityColor[worst.severity]??'#64748b',class:'alarm-badge'}),el('text',{x:148,y:2,'text-anchor':'middle',class:'alarm-count'},`${list.length} ${worst.severity==='CRITICAL'?'CRIT':worst.severity==='MAJOR'?'MAJ':worst.severity==='AVERAGE'?'AVG':worst.severity==='WARNING'?'WARN':'MIN'}`));}rcaBadge(g,d.id);svg.append(g);
        }
    }
    function controls(){if(edit){if(document.activeElement!==$('add-node'))opts($('add-node'),devices.filter(d=>!pos(d.id)).map(d=>[d.id,d.name]),'Выберите устройство',$('add-node').value);for(const id of ['add-device-node','add-all-nodes','remove-node','auto-layout','save-map','new-link','new-edge','rename-map'])$(id).disabled=!current; $('remove-node').disabled=!current||!selected; $('save-map').disabled=!current||!dirty; if(admin)$('delete-map').disabled=!current;} $('map-status').textContent=current?`${current.nodes.length} узлов · ${visibleLinks().length} SNMP-связей · ${diagramLinks().length} условных${dirty?' · Есть несохранённые изменения':''}`:'Нет выбранной карты';}
    function button(label,fn,cls='refresh'){const b=txt('button',label,cls);b.type='button';b.addEventListener('click',()=>run(fn));return b;}
    function renderTable(){const body=$('map-links');body.replaceChildren();const rows=[...visibleLinks(),...diagramLinks()];for(const l of rows){const r=document.createElement('tr');for(const s of [l.name,`${device(l.sourceDeviceId)?.name??l.sourceDeviceId} / ${fmt(l.sourceInterfaceName)}`,`${device(l.targetDeviceId)?.name??l.targetDeviceId} / ${fmt(l.targetInterfaceName)}`,l.linkType])r.append(txt('td',s));r.append(txt('td',l.diagram?'Без опроса':linkStatus(l),`map-status-cell ${linkStatus(l).toLowerCase()}`));r.append(txt('td',trafficLabel(l)));const actions=document.createElement('td');actions.className='actions';if(l.diagram){actions.append(button('Подробнее',()=>showEdge(l.id)));if(edit){actions.append(button('Изменить',()=>openEdge(l.id)));actions.append(button('Убрать',()=>{current.edges.splice(l.id,1);setDirty();render();}));}}else{actions.append(button('Подробнее',()=>showLink(l.id)));if(edit)actions.append(button('Изменить',()=>openLink(l.id)));if(admin)actions.append(button('Удалить',async()=>{if(confirm(`Удалить соединение «${l.name}» из общей топологии?`)){await request(`${api}/links/${l.id}`,'DELETE');await refresh();notice('Соединение удалено');}},'refresh delete-button'));}r.append(actions);body.append(r);}if(!rows.length){const r=document.createElement('tr'),c=txt('td','Нет соединений на карте','empty');c.colSpan=7;r.append(c);body.append(r);}}
    function render(){draw();controls();renderTable();}
    function setDirty(){dirty=true;controls();}
    function okDiscard(){return !dirty||confirm('Не сохранять изменения карты?');}
    async function loadMaps(preferred){maps=await request(`${api}/maps`);opts($('map-select'),maps.map(m=>[m.id,m.name]),null,preferred??maps[0]?.id);if($('map-select').value)await loadMap($('map-select').value);else{current=null;selected=null;dirty=false;fit();render();}}
    async function loadMap(id){current=await request(`${api}/maps/${id}`);$('node-menu').hidden=true;current.edges??=[];selected=null;dirty=false;fit();render();$('map-detail').textContent='Выберите устройство или соединение.';}
    async function refresh(){const [top,allChecks]=await Promise.all([request(api),request('/api/checks')]);devices=top.nodes;links=top.links;checks=allChecks; if(current){const before=current.nodes.length;current.nodes=current.nodes.filter(n=>device(n.deviceId));current.edges=(current.edges??[]).filter(e=>pos(e.sourceDeviceId)&&pos(e.targetDeviceId));if(before!==current.nodes.length&&edit)dirty=true;}render();}
    async function run(fn){if(busy)return;refreshEpoch++;busy=true;try{await fn();}catch(e){notice(e.message,true);}finally{busy=false;}}
    function nodeDetail(id){detailVersion++;selected=id;const d=device(id);if(!d)return;const box=$('map-detail');box.replaceChildren(txt('strong',`${d.name} · ${d.host} · ${status(d)}`));const list=checks.filter(c=>same(c.deviceId,id));box.append(txt('p',list.length?list.map(c=>`${c.name}: ${c.enabled?c.status:'DISABLED'}`).join('\n'):'Нет проверок'));const open=alarms.get(String(id))??[];box.append(txt('strong',alarmsKnown?`Открытые аварии: ${open.length}`:'Состояние аварий не получено'));for(const a of open){const line=txt('p',`${a.severity} · ${a.title} · ${new Date(a.openedAt).toLocaleString('ru-RU')}`);line.style.color=severityColor[a.severity]??'';box.append(line);}for(const [label,url] of [['Проверки','/checks'],['Аварии','/incidents'],['Метрики','/metrics']]){const a=txt('a',label);a.href=url+'?deviceId='+encodeURIComponent(id)+(url==='/incidents'?'&status=OPEN':'');box.append(a);}const actions=txt('button','Действия устройства','refresh');actions.type='button';actions.onclick=()=>openNodeMenu(id);box.append(actions);controls();}
    function openNodeMenu(id){nodeDetail(id);draw();const d=device(id),menu=$('node-menu');if(!d)return;menu.replaceChildren(txt('strong',d.name));for(const [label,url] of [['Проверки','/checks'],['Активные аварии','/incidents'],['Метрики и интерфейсы','/metrics']]){const a=txt('a',label);a.href=url+'?deviceId='+encodeURIComponent(id)+(url==='/incidents'?'&status=OPEN':'');menu.append(a);}if(edit){menu.append(button('Добавить SNMP-связь',()=>openLink(null)),button('Добавить условную связь',()=>openEdge(null)),(()=>{const b=txt('button','Убрать с карты','refresh');b.type='button';b.onclick=()=>{$('remove-node').click();menu.hidden=true;};return b;})());}menu.append(button('Закрыть',()=>{menu.hidden=true;}));menu.hidden=false;}
    async function activeIncidents(){const result=new Map();const seen=new Set();for(let offset=0;offset<10000;offset+=500){const page=await request('/api/incidents/history?status=OPEN&limit=500&offset='+offset);if(!Array.isArray(page.items))throw Error('Неверный формат истории аварий');for(const a of page.items){if(a.deviceId==null||seen.has(a.id))continue;seen.add(a.id);const key=String(a.deviceId);if(!result.has(key))result.set(key,[]);result.get(key).push(a);}if(!page.hasNext)return result;}throw Error('Слишком много открытых аварий для карты; откройте журнал');}
    async function liveRefresh(){if(liveBusy||busy||action||document.hidden||!current||document.querySelector('dialog[open]'))return;liveBusy=true;const epoch=refreshEpoch,map=current;const rcaJob=updateRca();const label=$('live-status');label.textContent='Обновление…';try{const [top,allChecks,incidentResult]=await Promise.all([request(api),request('/api/checks'),activeIncidents().then(value=>({value}),error=>({error}))]);if(!Array.isArray(top.nodes)||!Array.isArray(top.links)||!Array.isArray(allChecks))throw Error('Неверный формат топологии');const relevant=top.links.filter(l=>pos(l.sourceDeviceId)&&pos(l.targetDeviceId)&&device(l.sourceDeviceId)&&device(l.targetDeviceId));const next=new Map();let failures=0;for(let i=0;i<relevant.length;i+=6){await Promise.all(relevant.slice(i,i+6).map(async l=>{try{next.set(String(l.id),await request(`${api}/links/${l.id}/utilization`));}catch{failures++;}}));if(epoch!==refreshEpoch||map!==current||action||busy)return;}if(epoch!==refreshEpoch||map!==current||action||busy||document.querySelector('dialog[open]'))return;devices=top.nodes;links=top.links;checks=allChecks;alarmsKnown=!incidentResult.error;alarms=incidentResult.value??new Map();utilization=next;if(selected&&!device(selected)){selected=null;$('node-menu').hidden=true;}draw();renderTable();controls();if(selected&&device(selected))nodeDetail(selected);const warnings=[incidentResult.error?'аварии не получены':null,failures?`ошибки утилизации: ${failures}`:null].filter(Boolean);label.textContent='Обновлено '+new Date().toLocaleTimeString('ru-RU')+(warnings.length?' · '+warnings.join('; '):'');}catch(e){label.textContent='Не обновлено: '+e.message;}finally{await rcaJob;liveBusy=false;if(label.textContent==='Обновление…')label.textContent='Обновление отложено';}}
    async function showLink(id){$('node-menu').hidden=true;const ticket=++detailVersion;const l=links.find(l=>same(l.id,id));if(!l)return;selected=null;draw();controls();const box=$('map-detail');box.textContent=`${l.name} · ${linkStatus(l)}\nЗагрузка утилизации…`;try{const u=await request(`${api}/links/${id}/utilization`);if(ticket!==detailVersion)return;box.textContent=`${l.name} · ${u.status??linkStatus(l)}\n`+[ ['Источник',u.source],['Назначение',u.target] ].map(([name,v])=>`${name}: ${v?.fresh?`Rx ${fmt(v.inBps)} бит/с (${fmt(v.inUtilization)} %), Tx ${fmt(v.outBps)} бит/с (${fmt(v.outUtilization)} %)`:'Нет свежих метрик'}`).join('\n');}catch(e){if(ticket===detailVersion)box.textContent=`${l.name}\n${e.message}`;}}
    function addNode(id){if(!current||!device(id)||pos(id))return;let n=0;while(current.nodes.some(p=>Math.abs(p.x-(60+(n%4)*230))<190&&Math.abs(p.y-(60+Math.floor(n/4)*150))<85))n++;current.nodes.push({deviceId:Number(id),x:60+(n%4)*230,y:60+Math.floor(n/4)*150});setDirty();}
    $('map-select').addEventListener('change',()=>{const id=$('map-select').value;if(!okDiscard()){$('map-select').value=current.id;return;}run(async()=>{try{await loadMap(id);setTimeout(liveRefresh,0);}catch(e){$('map-select').value=current?.id??'';throw e;}});});
    $('refresh-map').addEventListener('click',()=>run(refresh).then(liveRefresh));$('map-live').addEventListener('change',()=>{if($('map-live').checked)liveRefresh();});setInterval(()=>{if($('map-live').checked)liveRefresh();},10000);
    svg.addEventListener('contextmenu',e=>{const n=e.target.closest('[data-node]');if(n){e.preventDefault();if(!busy)openNodeMenu(n.dataset.node);}});svg.addEventListener('dblclick',e=>{const n=e.target.closest('[data-node]');if(n&&!busy)openNodeMenu(n.dataset.node);});$('zoom-out').addEventListener('click',()=>zoom(1.25));$('zoom-in').addEventListener('click',()=>zoom(.8));$('fit-map').addEventListener('click',fit);$('full-map').addEventListener('click',()=>run(()=>document.fullscreenElement?document.exitFullscreen():$('map-workspace').requestFullscreen()));
    svg.addEventListener('wheel',e=>{e.preventDefault();zoom(e.deltaY>0?1.15:.87,point(e));},{passive:false});
    svg.addEventListener('pointerdown',e=>{if(e.button!==0||action||busy)return;const g=e.target.closest('[data-node]'),link=e.target.closest('[data-link]'),edge=e.target.closest('[data-edge]');if(edge){showEdge(Number(edge.dataset.edge));return;}if(link){run(()=>showLink(link.dataset.link));return;}const p=point(e);if(g){$('node-menu').hidden=true;nodeDetail(g.dataset.node);const n=pos(g.dataset.node);action={type:edit?'node':'select',id:e.pointerId,node:n,x:p.x-n.x,y:p.y-n.y,startX:e.clientX,startY:e.clientY,moved:false};draw();}else{action={type:'pan',id:e.pointerId,lastX:e.clientX,lastY:e.clientY};}svg.setPointerCapture(e.pointerId);});
    svg.addEventListener('pointermove',e=>{if(!action||action.id!==e.pointerId)return;if(action.type==='node'){if(!action.moved&&Math.hypot(e.clientX-action.startX,e.clientY-action.startY)<4)return;action.moved=true;const p=point(e);action.node.x=Math.round(Math.max(0,Math.min(100000,p.x-action.x)));action.node.y=Math.round(Math.max(0,Math.min(100000,p.y-action.y)));setDirty();draw();}else if(action.type==='pan'){const m=svg.getScreenCTM();view.x-=(e.clientX-action.lastX)/m.a;view.y-=(e.clientY-action.lastY)/m.d;action.lastX=e.clientX;action.lastY=e.clientY;setView();}});
    for(const event of ['pointerup','pointercancel','lostpointercapture'])svg.addEventListener(event,()=>{action=null;});
    svg.addEventListener('keydown',e=>{if(e.key!=='Enter'&&e.key!==' ')return;const n=e.target.closest('[data-node]'),l=e.target.closest('[data-link]'),edge=e.target.closest('[data-edge]');if(edge){e.preventDefault();showEdge(Number(edge.dataset.edge));}else if(n){e.preventDefault();nodeDetail(n.dataset.node);draw();}else if(l){e.preventDefault();run(()=>showLink(l.dataset.link));}});
    if(edit){
        $('new-map').addEventListener('click',()=>run(async()=>{if(!okDiscard())return;const name=prompt('Название карты');if(!name?.trim())return;const m=await request(`${api}/maps`,'POST',{name:name.trim()});await loadMaps(m.id);notice('Карта создана');}));
        $('rename-map').addEventListener('click',()=>{if(!current||busy)return;const name=prompt('Название карты',current.name);if(name?.trim()){current.name=name.trim();setDirty();}});
        if(admin)$('delete-map').addEventListener('click',()=>run(async()=>{if(current&&confirm(`Удалить карту «${current.name}»? Оборудование и связи сохранятся.`)){await request(`${api}/maps/${current.id}`,'DELETE');await loadMaps();notice('Карта удалена');}}));
        $('add-device-node').addEventListener('click',()=>{if(busy)return;addNode($('add-node').value);render();});$('add-all-nodes').addEventListener('click',()=>{if(busy)return;for(const d of devices)addNode(d.id);fit();render();});$('remove-node').addEventListener('click',()=>{if(!selected||!current||busy)return;current.nodes=current.nodes.filter(n=>!same(n.deviceId,selected));current.edges=current.edges.filter(e=>pos(e.sourceDeviceId)&&pos(e.targetDeviceId));selected=null;$('node-menu').hidden=true;setDirty();render();});$('auto-layout').addEventListener('click',()=>{if(!current||busy)return;current.nodes.forEach((n,i)=>{n.x=60+(i%4)*230;n.y=60+Math.floor(i/4)*150;});setDirty();fit();render();});
        $('save-map').addEventListener('click',()=>run(async()=>{if(!current)return;const saved=await request(`${api}/maps/${current.id}`,'PUT',{name:current.name,revision:current.revision,nodes:current.nodes,edges:current.edges});current=saved;dirty=false;maps=await request(`${api}/maps`);opts($('map-select'),maps.map(m=>[m.id,m.name]),null,current.id);render();notice('Карта сохранена');}));
        $('new-edge').addEventListener('click',()=>run(()=>openEdge(null)));$('close-edge').addEventListener('click',()=>$('edge-dialog').close());
        $('edge-form').addEventListener('submit',e=>{e.preventDefault();if(busy)return;const f=$('edge-form').elements,err=$('edge-error');const a=Number(f.sourceDeviceId.value),b=Number(f.targetDeviceId.value),name=f.name.value.trim();const src=Math.min(a,b),dst=Math.max(a,b);if(!name||!a||!b||a===b||current.edges.some((l,i)=>i!==edgeIndex&&same(l.sourceDeviceId,src)&&same(l.targetDeviceId,dst))){err.textContent='Укажите разные устройства, название и уникальную пару';err.hidden=false;return;}const edge={sourceDeviceId:src,targetDeviceId:dst,name};if(edgeIndex==null)current.edges.push(edge);else current.edges[edgeIndex]=edge;setDirty();render();$('edge-dialog').close();});
        $('new-link').addEventListener('click',()=>run(()=>openLink(null)));$('close-link').addEventListener('click',()=>$('link-dialog').close());
        const f=$('link-form').elements;
        for(const side of ['source','target'])f[`${side}DeviceId`].addEventListener('change',()=>run(()=>loadPorts(side)));
        $('link-form').addEventListener('submit',e=>{e.preventDefault();run(async()=>{const error=$('link-error');error.hidden=true;try{const data={name:f.name.value.trim(),linkType:f.linkType.value,sourceDeviceId:Number(f.sourceDeviceId.value),targetDeviceId:Number(f.targetDeviceId.value),sourceInterfaceId:Number(f.sourceInterfaceId.value),targetInterfaceId:Number(f.targetInterfaceId.value)};if(data.sourceDeviceId===data.targetDeviceId)throw Error('Выберите два разных устройства');if(!data.sourceInterfaceId||!data.targetInterfaceId)throw Error('Сначала обнаружьте интерфейсы обоих устройств');await request(`${api}/links${linkId==null?'':'/'+linkId}`,linkId==null?'POST':'PUT',data);$('link-dialog').close();await refresh();notice('Соединение сохранено');}catch(e){error.textContent=e.message;error.hidden=false;}});});
        window.addEventListener('beforeunload',e=>{if(dirty){e.preventDefault();e.returnValue='';}});
    }
    function showEdge(id){$('node-menu').hidden=true;detailVersion++;const e=current?.edges?.[id];if(!e)return;selected=null;draw();controls();$('map-detail').textContent=`${e.name} · Условная связь\n${device(e.sourceDeviceId)?.name} — ${device(e.targetDeviceId)?.name}\nНе опрашивается; статус и утилизация отсутствуют.`;}
    function openEdge(id){if(!edit||!current)return;edgeIndex=id;const f=$('edge-form').elements,e=id==null?null:current.edges[id],ds=current.nodes.map(n=>device(n.deviceId)).filter(Boolean);f.name.value=e?.name??'';opts(f.sourceDeviceId,ds.map(d=>[d.id,d.name]),'Выберите устройство',e?.sourceDeviceId??selected);opts(f.targetDeviceId,ds.map(d=>[d.id,d.name]),'Выберите устройство',e?.targetDeviceId);$('edge-error').hidden=true;$('edge-dialog').showModal();}
    async function loadPorts(side,value){const f=$('link-form').elements,select=f[`${side}InterfaceId`],id=f[`${side}DeviceId`].value;opts(select,[],'Выберите порт');if(!id)return;const rows=await request(`/api/devices/${id}/interfaces`);if(f[`${side}DeviceId`].value!==id)return;opts(select,rows.map(i=>[i.id,`${i.name} (#${i.interfaceIndex})`]),rows.length?'Выберите порт':'Нет обнаруженных интерфейсов',value);}
    async function openLink(id){if(!edit||!current)return;const f=$('link-form').elements,l=id==null?null:await request(`${api}/links/${id}`);linkId=id;f.name.value=l?.name??'';f.linkType.value=l?.linkType??'ETHERNET';if(!f.linkType.value)throw Error('Этот тип соединения пока не поддерживается редактором');const ds=current.nodes.map(n=>device(n.deviceId)).filter(Boolean);for(const side of ['source','target'])opts(f[`${side}DeviceId`],ds.map(d=>[d.id,`${d.name} (${d.host})`]),'Выберите устройство',l?.[`${side}DeviceId`]);if(!l&&selected)f.sourceDeviceId.value=selected;await Promise.all(['source','target'].map(side=>loadPorts(side,l?.[`${side}InterfaceId`])));$('link-error').hidden=true;$('link-dialog').showModal();}
    function resultTree(parent,value){if(value===null||typeof value!=='object'){parent.append(txt('span',String(value??'—')));return;}if(Array.isArray(value)){if(!value.length){parent.append(txt('p','Нет записей'));return;}for(const [i,item] of value.entries()){const details=document.createElement('details');details.open=i<3;details.append(txt('summary',item?.name??item?.title??`Запись ${i+1}`));resultTree(details,item);parent.append(details);}return;}const dl=document.createElement('dl');dl.className='map-result';for(const [key,item] of Object.entries(value)){dl.append(txt('dt',key));const dd=document.createElement('dd');resultTree(dd,item);dl.append(dd);}parent.append(dl);}
    // RCA covers all enabled devices. It never changes node health or saved positions.
    let rcaWindow = null, rcaVersion = 0, rcaSignature = '';
    const roles = new Map();
    const output = $('rca-output');
    const roleNames = {root:'Кандидат', effect:'Следствие?', peer:'Связано'};
    function rcaBadge(g, id) {
        const role = roles.get(String(id));
        if (!role) return;
        const label = roleNames[role];
        g.setAttribute('aria-label', g.getAttribute('aria-label')+' · RCA '+label);
        g.append(el('rect',{x:0,y:-12,width:104,height:20,rx:6,class:'rca-badge '+role}),
            el('text',{x:52,y:2,'text-anchor':'middle',class:'rca-label'},label));
    }
    function clearRca(message) {
        rcaVersion++;
        rcaWindow = null;
        roles.clear();
        rcaSignature = '';
        $('rca-clear').hidden = true;
        $('rca-key').hidden = true;
        output.textContent = message;
        draw();
    }
    function renderRca(data) {
        if (!Array.isArray(data.groups)) throw Error('Некорректный ответ RCA');
        const signature = JSON.stringify([data.windowSeconds,data.groups,devices.map(d=>[d.id,d.name])]);
        if (signature === rcaSignature) return;
        roles.clear();
        output.replaceChildren(txt('strong',`Аварий: ${data.incidentCount} · Групп: ${data.groupCount} · Коррелированных: ${data.correlatedGroupCount}`));
        output.append(txt('p',data.incidentCount
            ? 'Все устройства сети. Кандидат — первый сетевой сбой в группе. Зависимость требует проверки.'
            : 'Подходящих открытых аварий нет.', 'muted'));
        const priority = {root:3,effect:2,peer:1};
        for (const group of data.groups) {
            const root = group.rootCandidate;
            const card = txt('section','','rca-group');
            const title = root ? 'Вероятная первопричина и связанные аварии'
                : group.correlated ? 'Связанные аварии · причина не установлена'
                : group.incidents.length > 1 ? 'Несколько сбоев на одном устройстве' : 'Отдельная авария';
            card.append(txt('strong', title));
            for (const f of group.incidents) {
                const key = String(f.deviceId);
                const role = !group.correlated ? null : !root ? 'peer'
                    : same(f.incidentId,root.incidentId) ? 'root'
                    : same(f.deviceId,root.deviceId) ? 'peer' : 'effect';
                if (role && priority[role] > (priority[roles.get(key)]||0)) roles.set(key,role);
                const row = txt('div','','rca-row');
                const port = f.interfaceName ? ' / '+f.interfaceName : '';
                const name = device(f.deviceId)?.name ?? 'Устройство №'+key;
                const type = f.kind === 'LINK_DOWN' ? 'Обрыв порта' : f.kind;
                const details = txt('div','');
                details.append(txt('strong', name+port),txt('div',`№${f.incidentId} · ${type} · ${f.name||'Без названия'}`,'muted'));
                row.append(txt('span',roleNames[role]||'Локально','rca-tag '+(role||'')),details,
                    txt('time',new Date(f.openedAt).toLocaleString('ru-RU')));
                card.append(row);
            }
            output.append(card);
        }
        $('rca-key').hidden = roles.size===0;
        rcaSignature = signature;
    }
    async function updateRca() {
        if (rcaWindow===null) return;
        const mapAtStart=current, epochAtStart=refreshEpoch;
        const ticket = ++rcaVersion;
        try {
            const data = await request(`${api}/rca?windowSeconds=${rcaWindow}`);
            if (ticket!==rcaVersion || mapAtStart!==current || epochAtStart!==refreshEpoch || action) return;
            renderRca(data);
            $('rca-time').textContent = 'Анализ на '+new Date(data.analyzedAt).toLocaleTimeString('ru-RU');
        } catch(e) {
            if (ticket!==rcaVersion || mapAtStart!==current || epochAtStart!==refreshEpoch || action) return;
            clearRca('Ошибка RCA. '+e.message);
            $('rca-time').textContent = '';
            return;
        }
        draw();
    }
    function resetRca() {
        clearRca('Запустите анализ открытых аварий.');
        $('rca-time').textContent = '';
    }
    $('rca-clear').addEventListener('click',resetRca);
    $('rca-window').addEventListener('input',resetRca);
    $('run-rca').addEventListener('click',()=>run(async()=>{
        const n = Number($('rca-window').value);
        resetRca();
        if (!Number.isInteger(n)||n<1||n>3600) {
            output.textContent='Введите целое число от 1 до 3600 секунд.';
            return;
        }
        rcaWindow=n;
        $('rca-clear').hidden=false;
        output.textContent='Анализ…';
        await updateRca();
    }));

    if(edit){const f=$('lldp-form'),out=$('lldp-result'),err=$('lldp-error'),persist=$('persist-lldp');const invalidate=()=>{lldpPreview=null;persist.disabled=true;out.replaceChildren();err.hidden=true;};const params=()=>new URLSearchParams({sourceCheckId:f.elements.sourceCheckId.value,targetCheckId:f.elements.targetCheckId.value,linkType:f.elements.linkType.value});
        $('open-lldp').addEventListener('click',()=>{invalidate();const available=checks.filter(c=>c.checkType==='SNMP'&&c.enabled&&device(c.deviceId)?.enabled);for(const side of ['source','target'])opts(f.elements[side+'CheckId'],available.map(c=>[c.id,`${device(c.deviceId)?.name} / ${c.name} (#${c.id})`]),'Выберите SNMP-проверку');$('lldp-dialog').showModal();});$('close-lldp').addEventListener('click',()=>{if(!busy)$('lldp-dialog').close();});$('lldp-dialog').addEventListener('cancel',e=>{if(busy)e.preventDefault();});f.addEventListener('change',invalidate);
        async function discover(save){const q=params(),a=checks.find(c=>same(c.id,q.get('sourceCheckId'))),b=checks.find(c=>same(c.id,q.get('targetCheckId')));if(!a||!b||same(a.deviceId,b.deviceId)){err.textContent='Выберите проверки разных устройств';err.hidden=false;return;}if(save&&(lldpPreview!==q.toString()||!confirm('Повторно опросить устройства и сохранить найденные LLDP-связи?')))return;persist.disabled=true;$('preview-lldp').disabled=true;const fields=[...f.querySelectorAll('select')];fields.forEach(x=>x.disabled=true);err.hidden=true;out.textContent='Опрос LLDP…';try{q.set('persist',String(save));const r=await request(`${api}/discovery/lldp?${q}`,'POST');out.replaceChildren(txt('strong',save?'Результат сохранения':'Результат предпросмотра'));resultTree(out,r);if(save){lldpPreview=null;await refresh();notice('LLDP: запрос сохранения выполнен');}else{q.delete('persist');lldpPreview=q.toString();persist.disabled=false;}}catch(e){err.textContent=e.message;err.hidden=false;out.textContent='Обнаружение не завершено';lldpPreview=null;}finally{fields.forEach(x=>x.disabled=false);$('preview-lldp').disabled=false;}}
        f.addEventListener('submit',e=>{e.preventDefault();run(()=>discover(false));});persist.addEventListener('click',()=>run(()=>discover(true)));}
    run(async()=>{await refresh();await loadMaps();}).then(liveRefresh);
})();
