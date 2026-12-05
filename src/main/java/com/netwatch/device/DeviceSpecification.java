
package com.netwatch.device;

import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class DeviceSpecification {

    private DeviceSpecification() {
    }

    public static Specification<Device> filter(
            String name,
            DeviceType deviceType,
            Boolean enabled) {

        return (root, query, cb) -> {

            List<Predicate> predicates = new ArrayList<>();

            if (name != null && !name.isBlank()) {

                String value = name.strip()
                        .toLowerCase(Locale.ROOT)
                        .replace("!", "!!")
                        .replace("%", "!%")
                        .replace("_", "!_");

                predicates.add(
                        cb.like(
                                cb.lower(root.<String>get("name")),
                                "%" + value + "%",
                                '!'
                        )
                );
            }

            if (deviceType != null) {
                predicates.add(
                        cb.equal(root.get("deviceType"), deviceType)
                );
            }

            if (enabled != null) {
                predicates.add(
                        cb.equal(root.get("enabled"), enabled)
                );
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
