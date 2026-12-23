package com.rtms.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One read per independently rendered dashboard section. No full roster or dossier loads. */
@Service
@RequiredArgsConstructor
public class ManagerDashboardService {
    private final JdbcTemplate jdbc;
    private final StaffAccountService accounts;

    public record Totals(long activeHorses, long accounts) {}

    public Totals totals() {
        // Match the unfiltered staff-accounts endpoint, including owners, except the hidden admin.
        String hidden = accounts.hiddenAccount();
        return jdbc.queryForObject("""
                SELECT (SELECT COUNT(*) FROM horses
                        WHERE deleted = false AND life_status = 'ACTIVE'
                          AND (registration_status IS NULL OR registration_status <> 'DRAFT')),
                       (SELECT COUNT(*) FROM users WHERE ? IS NULL OR LOWER(email) <> ?)
                """, (rs, i) -> new Totals(rs.getLong(1), rs.getLong(2)), hidden, hidden);
    }

    public Map<String, Long> stalls() {
        // An open assignment can block a nominally available stall even without an occupant.
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT category, COUNT(*) FROM (
                    SELECT CASE
                        WHEN h.id IS NOT NULL THEN 'OCCUPIED'
                        WHEN s.is_active = false AND s.status <> 'MAINTENANCE' THEN 'CLOSED'
                        WHEN s.status = 'AVAILABLE' AND EXISTS (
                            SELECT 1 FROM stall_assignments sa
                            WHERE sa.stall_id = s.id AND sa.moved_out_at IS NULL
                        ) THEN 'UNAVAILABLE'
                        ELSE s.status END AS category
                    FROM stalls s JOIN stable_areas a ON a.id = s.area_id
                    LEFT JOIN horses h ON h.stall_id = s.id AND h.deleted = false
                    WHERE a.is_medicine_store = false
                ) classified GROUP BY category
                """, rs -> { result.put(rs.getString(1), rs.getLong(2)); });
        return result;
    }

    public record Admission(long id, String status, long total, LocalDateTime submittedAt,
                            LocalDate arrivalDate, String shiftType, String horseName,
                            String horseCode, String ownerName) {}

    public List<Admission> admissions() {
        // Count all pending dossiers but join horse/owner details only for the first three per stage.
        return jdbc.query("""
                SELECT a.id, a.status, a.stage_total, a.submitted_at, a.arrival_date, a.shift_type,
                       h.name, h.code, u.full_name
                FROM (
                    SELECT id, horse_id, status, submitted_at, arrival_date, shift_type,
                           COUNT(*) OVER (PARTITION BY status) AS stage_total,
                           ROW_NUMBER() OVER (PARTITION BY status ORDER BY submitted_at, id) AS position_in_stage
                    FROM horse_admissions
                    WHERE status IN ('SUBMITTED', 'WAITING_STALL', 'SCHEDULED', 'RETURNED')
                ) a JOIN horses h ON h.id = a.horse_id
                LEFT JOIN users u ON u.id = h.owner_id
                WHERE a.position_in_stage <= 3
                ORDER BY a.status, a.position_in_stage
                """, (rs, i) -> new Admission(rs.getLong(1), rs.getString(2), rs.getLong(3),
                rs.getObject(4, LocalDateTime.class), rs.getObject(5, LocalDate.class),
                rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9)));
    }
}
