package com.netwatch.report;

import com.netwatch.sla.service.SlaService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

@Service
public class ReportService {
    private final NamedParameterJdbcTemplate db;
    private final SlaService sla;

    public ReportService(NamedParameterJdbcTemplate db, SlaService sla) {
        this.db = db;
        this.sla = sla;
    }

    public record Report(String title, String note, Instant generatedAt, Instant from, Instant to,
                         List<String> columns, List<List<Object>> rows) {}

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Report generate(String type, Long deviceId, Instant from, Instant to, BigDecimal target) {
        Instant now = Instant.now();
        if (from == null || to == null || !to.isAfter(from) || to.isAfter(now)
                || Duration.between(from,to).compareTo(Duration.ofDays(31)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid reporting period");
        }
        var args = new MapSqlParameterSource()
                .addValue("start",from.atOffset(ZoneOffset.UTC))
                .addValue("end",to.atOffset(ZoneOffset.UTC))
                .addValue("device",deviceId,java.sql.Types.BIGINT);
        if (deviceId != null && !Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM devices WHERE id=:device)",args,Boolean.class))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Device not found");
        }
        if ("sla".equals(type)) {
            if (target == null || target.signum() <= 0 || target.compareTo(BigDecimal.valueOf(100)) > 0
                    || target.stripTrailingZeros().scale() > 6) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid target");
            }
            return availability(now,from,to,args,target);
        }
        ReportQueries spec = switch (type) {
            case "summary" -> ReportQueries.SUMMARY;
            case "devices" -> ReportQueries.DEVICES;
            case "incidents" -> ReportQueries.INCIDENTS;
            case "interfaces" -> ReportQueries.INTERFACES;
            case "triggers" -> ReportQueries.TRIGGERS;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unknown report");
        };
        List<List<Object>> rows = db.query(spec.sql,args,(rs,n) -> {
            int size = rs.getMetaData().getColumnCount();
            if (size != spec.columns.size()) throw new IllegalStateException("Report column mismatch");
            List<Object> values = new ArrayList<>(size);
            for (int i=1; i<=size; i++) {
                Object value = rs.getObject(i);
                values.add(value instanceof java.sql.Timestamp ts ? ts.toInstant().toString() : value);
            }
            return values;
        });
        return new Report(spec.title,spec.note,now,from,to,spec.columns,rows);
    }

    private Report availability(Instant now, Instant from, Instant to, MapSqlParameterSource args, BigDecimal target) {
        var checks = db.query("""
                SELECT c.id, d.name FROM monitoring_checks c JOIN devices d ON d.id=c.device_id
                WHERE (:device IS NULL OR d.id=:device) AND c.created_at < :end
                ORDER BY d.id,c.id
                """,args,(rs,n)->Map.entry(rs.getLong(1),rs.getString(2)));
        List<List<Object>> rows = new ArrayList<>();
        for (var check : checks) {
            var data = sla.calculate(check.getKey(),from,to,target);
            String status = switch (data.target().status()) {
                case MET -> "Цель достигнута";
                case BREACHED -> "Цель нарушена";
                case INSUFFICIENT_DATA -> "Недостаточно данных";
            };
            rows.add(Arrays.asList(check.getValue(),data.checkName(),data.checkType(),data.enabled()?"Да":"Нет",
                    data.coverage().availabilityPercent(),data.coverage().coveragePercent(),
                    data.coverage().downtimeSeconds(),data.incidents().outageCount(),
                    data.reliability().mttrSeconds(),data.reliability().mtbfSeconds(),status));
        }
        return new Report("SLA и доступность", "Цель "+target.toPlainString()+" %. Доступность рассчитана по известному времени. Покрытие отражает долю периода с данными UP или DOWN. Включены отключённые проверки с историей и проверки без данных.",
                now,from,to,List.of("Устройство","Проверка","Тип","Вкл. сейчас","Доступность, %","Покрытие, %",
                "DOWN, с","Отказы","MTTR, с","MTBF, с","Результат"),rows);
    }
}
