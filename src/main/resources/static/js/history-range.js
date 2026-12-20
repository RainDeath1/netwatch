(() => {
 'use strict';
 const local = d => { const p=n=>String(n).padStart(2,'0'); return `${d.getFullYear()}-${p(d.getMonth()+1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`; };
 function start(end, preset) {
   const d=new Date(end);
   const hours={'1h':1,'6h':6,'24h':24,'7d':168,'30d':720};
   if(hours[preset])return new Date(d.getTime()-hours[preset]*3600000);
   const months={'2m':2,'3m':3,'6m':6,'1y':12,'2y':24};
   if(months[preset]) {const day=d.getDate();d.setDate(1);d.setMonth(d.getMonth()-months[preset]);const last=new Date(d.getFullYear(),d.getMonth()+1,0).getDate();d.setDate(Math.min(day,last));return d;}
   return null;
 }
 function attach(preset,from,to,defaultPreset,onChange){
   function setPreset(){if(preset.value==='custom')return;const end=new Date(),begin=start(end,preset.value);from.value=begin?local(begin):'';to.value=begin?local(end):'';}
   preset.value=defaultPreset;setPreset();
   preset.addEventListener('change',()=>{setPreset();if(onChange)onChange();});
   for(const el of [from,to])el.addEventListener('change',()=>{preset.value='custom';});
   function range(){const a=from.value?new Date(from.value):null,b=to.value?new Date(to.value):null;if((a&&!Number.isFinite(+a))||(b&&!Number.isFinite(+b))||(a&&b&&a>=b))throw Error('Начало периода должно быть раньше конца');return {from:a,to:b};}
   function set(a,b){preset.value='custom';from.value=local(new Date(a));to.value=local(new Date(b));}
   return {range,set,refresh:setPreset,preset};
 }
 window.NetWatchHistory={attach,local};
})();
