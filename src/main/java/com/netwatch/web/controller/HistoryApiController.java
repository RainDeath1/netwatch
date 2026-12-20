package com.netwatch.web.controller;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read-only historical queries; existing collection and incident APIs are unchanged. */
@RestController
public class HistoryApiController {
    private final JdbcTemplate jdbc;

    public HistoryApiController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private OffsetDateTime time(String value) {
        if (value == null || value.isBlank()) return null;
        try { return OffsetDateTime.parse(value); }
        catch (RuntimeException e) { throw bad("Invalid date-time; use ISO-8601 with offset"); }
    }
    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private void range(OffsetDateTime from, OffsetDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) throw bad("from must be before to");
    }
    private void device(long id, Long interfaceId) {
        if (id <= 0 || (interfaceId != null && interfaceId <= 0)) throw bad("Invalid identifier");
        if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM devices WHERE id=?)", Boolean.class,id)))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Device not found");
        if (interfaceId != null && !Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM network_interfaces WHERE id=? AND device_id=?)", Boolean.class,interfaceId,id)))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Interface not found for device");
    }
    private String source(Long interfaceId) { return interfaceId == null ? " AND interface_id IS NULL" : " AND interface_id = ?"; }

    @GetMapping("/api/devices/{deviceId}/history/metric-names")
    public List<String> metricNames(@PathVariable("deviceId") long deviceId,
                                    @RequestParam(name="interfaceId",required=false) Long interfaceId) {
        device(deviceId,interfaceId);
        List<Object> args = new ArrayList<>(); args.add(deviceId); if(interfaceId!=null)args.add(interfaceId);
        return jdbc.queryForList("SELECT DISTINCT metric_name FROM metrics WHERE device_id=?"+source(interfaceId)+" ORDER BY metric_name",String.class,args.toArray());
    }

    public record Bucket(OffsetDateTime at, OffsetDateTime firstAt, OffsetDateTime lastAt, BigDecimal min, BigDecimal max, BigDecimal average, long count) {}
    public record MetricHistory(String metricName, String unit, OffsetDateTime from, OffsetDateTime to, long bucketSeconds, long sampleCount, BigDecimal min, BigDecimal max, BigDecimal average, BigDecimal latest, List<Bucket> buckets) {}
    @GetMapping("/api/devices/{deviceId}/history/metrics")
    public MetricHistory metrics(@PathVariable("deviceId") long deviceId,
                                 @RequestParam(name="interfaceId",required=false) Long interfaceId,
                                 @RequestParam("metricName") String name,
                                 @RequestParam("from") String fromText,
                                 @RequestParam("to") String toText) {
        OffsetDateTime from=time(fromText),to=time(toText); range(from,to);
        if(from==null||to==null||name.isBlank()||name.length()>255)throw bad("Metric name and date range are required");
        device(deviceId,interfaceId);
        long seconds=Math.max(1,Duration.between(from,to).getSeconds()+1);
        long step=Math.max(1,(long)Math.ceil(seconds/600.0));
        String where=" WHERE device_id=?"+source(interfaceId)+" AND metric_name=? AND collected_at>=? AND collected_at<? AND metric_value IS NOT NULL";
        List<Object> filter=new ArrayList<>();filter.add(deviceId);if(interfaceId!=null)filter.add(interfaceId);filter.add(name);filter.add(from);filter.add(to);
        List<Object> args=new ArrayList<>();args.add(step);args.add(from);args.addAll(filter);
        List<Bucket> buckets=jdbc.query("""
                SELECT date_bin(make_interval(secs => CAST(? AS double precision)),collected_at,CAST(? AS timestamptz)) AS bucket,
                       min(collected_at) AS first_at,max(collected_at) AS last_at,
                       min(metric_value) AS low,max(metric_value) AS high,avg(metric_value) AS mean,count(*) AS n
                FROM metrics
                """+where+" GROUP BY 1 ORDER BY 1",(rs,n)->new Bucket(rs.getObject("bucket",OffsetDateTime.class),rs.getObject("first_at",OffsetDateTime.class),rs.getObject("last_at",OffsetDateTime.class),rs.getBigDecimal("low"),rs.getBigDecimal("high"),rs.getBigDecimal("mean"),rs.getLong("n")),args.toArray());
        // Weighted average: each original observation contributes equally, regardless of bucket size.
        long total=buckets.stream().mapToLong(Bucket::count).sum();
        BigDecimal min=buckets.stream().map(Bucket::min).min(BigDecimal::compareTo).orElse(null),max=buckets.stream().map(Bucket::max).max(BigDecimal::compareTo).orElse(null);
        BigDecimal avg=total==0?null:buckets.stream().map(b->b.average().multiply(BigDecimal.valueOf(b.count()))).reduce(BigDecimal.ZERO,BigDecimal::add).divide(BigDecimal.valueOf(total),java.math.MathContext.DECIMAL64);
        List<Map<String,Object>> last=jdbc.queryForList("SELECT metric_value,unit FROM metrics"+where+" ORDER BY collected_at DESC,id DESC LIMIT 1",filter.toArray());
        return new MetricHistory(name,last.isEmpty()?null:(String)last.getFirst().get("unit"),from,to,step,total,min,max,avg,last.isEmpty()?null:(BigDecimal)last.getFirst().get("metric_value"),buckets);
    }

    public record IncidentRow(long id,String title,String deviceName,Long deviceId,String sourceType,String severity,String status,OffsetDateTime openedAt,OffsetDateTime resolvedAt,long durationSeconds) {}
    public record IncidentHistory(List<IncidentRow> items,boolean hasNext,int offset,int limit) {}
    /** Date range means incidents whose active lifetime overlaps the selected interval. */
    @GetMapping("/api/incidents/history")
    public IncidentHistory incidents(@RequestParam(name="from",required=false) String fromText,
                                     @RequestParam(name="to",required=false) String toText,
                                     @RequestParam(name="deviceId",required=false) Long deviceId,
                                     @RequestParam(name="status",required=false) String status,
                                     @RequestParam(name="severity",required=false) String severity,
                                     @RequestParam(name="limit",defaultValue="50") int limit,
                                     @RequestParam(name="offset",defaultValue="0") int offset) {
        OffsetDateTime from=time(fromText),to=time(toText);range(from,to);
        if(limit<1||limit>500||offset<0||deviceId!=null&&deviceId<=0)throw bad("Invalid pagination or device");
        if(status!=null&&!Set.of("OPEN","RESOLVED").contains(status))throw bad("Invalid status");
        if(severity!=null&&!Set.of("WARNING","MINOR","AVERAGE","MAJOR","CRITICAL").contains(severity))throw bad("Invalid severity");
        // A trigger incident may have no check_id. Resolve the trigger table through the actual FK.
        List<String> triggerTables=jdbc.queryForList("""
                SELECT DISTINCT target.relname FROM pg_constraint fk
                JOIN pg_class target ON target.oid=fk.confrelid
                JOIN pg_attribute a ON a.attrelid=fk.conrelid AND a.attnum=ANY(fk.conkey)
                WHERE fk.contype='f' AND fk.conrelid='incidents'::regclass AND a.attname='trigger_id'
                  AND EXISTS (SELECT 1 FROM pg_attribute ta WHERE ta.attrelid=target.oid AND ta.attname='device_id' AND NOT ta.attisdropped)
                """,String.class);
        if (triggerTables.isEmpty()) {
            // Some schema versions use a trigger reference without an FK constraint.
            triggerTables=jdbc.queryForList("""
                    SELECT table_name FROM information_schema.columns
                    WHERE table_schema=current_schema() AND table_name IN ('metric_triggers','triggers')
                      AND column_name IN ('id','device_id')
                    GROUP BY table_name HAVING count(DISTINCT column_name)=2
                    ORDER BY table_name
                    """,String.class);
        }
        String triggerTable=triggerTables.stream().filter(s->s.matches("[a-z_][a-z0-9_]*")).findFirst().orElse(null);
        String triggerJoin=triggerTable==null?"":" LEFT JOIN "+triggerTable+" t ON t.id=(to_jsonb(i)->>'trigger_id')::bigint ";
        String deviceExpr="COALESCE((to_jsonb(i)->>'device_id')::bigint,c.device_id"+(triggerTable==null?"":",t.device_id")+")";
        StringBuilder sql=new StringBuilder("SELECT i.id,i.title,d.name AS device_name,"+deviceExpr+" AS device_id,COALESCE(to_jsonb(i)->>'source_type',CASE WHEN to_jsonb(i)->>'trigger_id' IS NOT NULL THEN 'TRIGGER' ELSE 'CHECK' END) AS source_type,i.severity,i.status,i.opened_at,i.resolved_at,GREATEST(0,CAST(floor(extract(epoch FROM (COALESCE(i.resolved_at,CURRENT_TIMESTAMP)-i.opened_at))) AS bigint)) AS duration_seconds FROM incidents i LEFT JOIN monitoring_checks c ON c.id=i.check_id"+triggerJoin+" LEFT JOIN devices d ON d.id="+deviceExpr+" WHERE 1=1");
        List<Object> args=new ArrayList<>();
        if(from!=null){sql.append(" AND (i.resolved_at IS NULL OR i.resolved_at>?)");args.add(from);}
        if(to!=null){sql.append(" AND i.opened_at<?");args.add(to);}
        if(deviceId!=null){sql.append(" AND ").append(deviceExpr).append("=?");args.add(deviceId);}
        if(status!=null){sql.append(" AND i.status=?");args.add(status);}
        if(severity!=null){sql.append(" AND i.severity=?");args.add(severity);}
        sql.append(" ORDER BY i.opened_at DESC,i.id DESC LIMIT ? OFFSET ?");args.add(limit+1);args.add(offset);
        List<IncidentRow> items=jdbc.query(sql.toString(),(rs,n)->new IncidentRow(rs.getLong("id"),rs.getString("title"),rs.getString("device_name"),rs.getObject("device_id",Long.class),rs.getString("source_type"),rs.getString("severity"),rs.getString("status"),rs.getObject("opened_at",OffsetDateTime.class),rs.getObject("resolved_at",OffsetDateTime.class),rs.getLong("duration_seconds")),args.toArray());
        return new IncidentHistory(items.subList(0,Math.min(limit,items.size())),items.size()>limit,offset,limit);
    }
}
