(() => {
    'use strict';
    const loaded=new Map();
    function load(src) {
        if (!loaded.has(src)) loaded.set(src,new Promise((resolve,reject)=>{
            const script=document.createElement('script');
            script.src=src;
            script.onload=resolve;
            script.onerror=()=>{loaded.delete(src);reject(Error('Не удалось загрузить модуль экспорта.'));};
            document.head.append(script);
        }));
        return loaded.get(src);
    }
    function csv(report) {
        const escape=value=>{
            if (typeof value==='number') return String(value).replace('.',',');
            let text=String(value??'');
            if (/^[\s\u0000-\u001f]*[=+@\-＝＋＠－]/u.test(text) || /^[\r\n\t]/.test(text)) text="'"+text;
            return '"'+text.replaceAll('"','""')+'"';
        };
        const lines=[report.columns,...report.rows].map(row=>row.map(escape).join(';'));
        return new Blob(['\uFEFF',lines.join('\r\n')],{type:'text/csv;charset=utf-8'});
    }
    async function excel(report,base) {
        await load(base+'exceljs.min.js');
        const book=new ExcelJS.Workbook();
        book.creator='NetWatch';
        const sheet=book.addWorksheet('Отчёт',{views:[{state:'frozen',ySplit:4}]});
        const width=report.columns.length;
        [report.title,report.context,report.note].forEach((value,i)=>{
            sheet.mergeCells(i+1,1,i+1,width);
            const c=sheet.getCell(i+1,1);
            c.value=value;
            c.font={bold:i===0,size:i===0?16:11,color:{argb:i===0?'FFFFFFFF':'FF233951'}};
            c.alignment={vertical:'middle',wrapText:true,indent:1};
            c.fill={type:'pattern',pattern:'solid',fgColor:{argb:i===0?'FF133254':'FFEDF4FC'}};
            sheet.getRow(i+1).height=i===2?45:32;
        });
        const header=sheet.addRow(report.columns);
        header.height=32;
        header.eachCell((c,index)=>{
            const col=sheet.getColumn(index);
            col.width=Math.min(46,Math.max(16,report.columns[index-1].length+5,
                report.rows.reduce((n,row)=>Math.max(n,String(row[index-1]??'').length+2),0)));
            c.fill={type:'pattern',pattern:'solid',fgColor:{argb:'FF20637D'}};
            c.font={bold:true,color:{argb:'FFFFFFFF'}};
            c.alignment={vertical:'middle',wrapText:true};
        });
        report.rows.forEach((values,i)=>{
            const row=sheet.addRow(values);
            row.eachCell(c=>{
                c.alignment={vertical:'middle',wrapText:true};
                if (typeof c.value==='number' && !Number.isInteger(c.value)) c.numFmt='0.0#####';
                if (i%2) c.fill={type:'pattern',pattern:'solid',fgColor:{argb:'FFF0F6FC'}};
            });
        });
        sheet.autoFilter={from:{row:4,column:1},to:{row:4,column:width}};
        return new Blob([await book.xlsx.writeBuffer()],{type:'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'});
    }
    async function pdf(report,base) {
        await load(base+'pdfmake.min.js');
        await load(base+'vfs_fonts.js');
        const fmt=new Intl.NumberFormat('ru-RU',{maximumFractionDigits:6,useGrouping:false});
        const body=[report.columns.map(text=>({text,bold:true,color:'white',fillColor:'#163A59'}))];
        for(const row of report.rows) body.push(row.map(v=>({
            text:typeof v==='number'?fmt.format(v):String(v??'—'),
            alignment:typeof v==='number'?'right':'left'
        })));
        const widths=report.type==='incidents' && report.columns.length===9
            ? [34,80,'*',57,56,62,72,72,64] : report.columns.map(()=>'*');
        const definition={
            pageSize:report.columns.length>9?'A3':'A4',pageOrientation:'landscape',pageMargins:[26,30,26,38],
            info:{title:report.title,author:'NetWatch'},
            defaultStyle:{fontSize:9,color:'#20334B',lineHeight:1.15},
            footer:(n,total)=>({text:'NetWatch    /    '+n+' из '+total,alignment:'right',margin:[0,8,26,0]}),
            content:[
                {text:'NETWATCH     /     АНАЛИТИКА',fontSize:10,bold:true,color:'#156986'},
                {text:report.title,fontSize:19,bold:true,margin:[0,5,0,6]},
                {text:report.context+' · Строк — '+report.rows.length,fontSize:10},
                {text:report.note,margin:[0,5,0,14],color:'#4D6078'},
                report.rows.length?{table:{headerRows:1,dontBreakRows:true,widths,body},
                    layout:{fillColor:i=>i>0 && i%2===0?'#EDF4FA':null,vLineWidth:()=>0,
                        hLineWidth:()=>0.4,hLineColor:()=>'#C8D7E6',paddingTop:()=>5,paddingBottom:()=>5}}
                    :{text:'За этот период записей нет.'}
            ]
        };
        return new Promise((resolve,reject)=>{
            try { pdfMake.createPdf(definition).getBlob(resolve); } catch(e) {reject(e);}
        });
    }
    window.netwatchExport=async (report,format,base)=>{
        const blob=await ({xlsx:excel,csv,pdf})[format](report,base);
        const a=document.createElement('a');
        a.href=URL.createObjectURL(blob);
        a.download='netwatch-'+report.type+'-'+report.generatedAt.replace(/[^0-9]/g,'').slice(0,14)+'Z.'+format;
        document.body.append(a);
        a.click();
        a.remove();
        setTimeout(()=>URL.revokeObjectURL(a.href),60000);
    };
})();
