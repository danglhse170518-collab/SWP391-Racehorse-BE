package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.repository.*;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Dữ liệu tự tạo và tự xoá (ngoài transaction của test) cho các test đồng thời trên một buổi tập DONE. */
class FlowConcurrencyFixture {
    final TransactionTemplate tx;
    final UserRepository users;
    final RoleRepository roles;
    final HorseRepository horses;
    final StableAreaRepository areas;
    final StallRepository stalls;
    final TrainingPlanRepository plans;
    final TrainingPlanTemplateRepository templates;
    final TrainingSessionRepository sessions;
    final VitalSignRepository vitalSigns;
    final ThresholdAlertRepository alerts;
    final NotificationRepository notifications;

    final List<Long> userIds = new ArrayList<>();
    User trainer, vet, vet2, owner;
    Integer areaId, stallId;
    Long horseId, planId, sessionId;

    FlowConcurrencyFixture(TransactionTemplate tx, UserRepository users, RoleRepository roles, HorseRepository horses,
                           StableAreaRepository areas, StallRepository stalls, TrainingPlanRepository plans,
                           TrainingPlanTemplateRepository templates, TrainingSessionRepository sessions,
                           VitalSignRepository vitalSigns, ThresholdAlertRepository alerts, NotificationRepository notifications) {
        this.tx = tx; this.users = users; this.roles = roles; this.horses = horses; this.areas = areas; this.stalls = stalls;
        this.plans = plans; this.templates = templates; this.sessions = sessions; this.vitalSigns = vitalSigns;
        this.alerts = alerts; this.notifications = notifications;
    }

    private User user(String email, RoleCode role) {
        User u = users.save(User.builder().role(roles.findByCode(role).orElseThrow()).fullName("CC " + role)
                .email(email).phone(String.format("09%08d", Math.abs(email.hashCode()) % 100_000_000))
                .passwordHash("x").emailVerified(true).build());
        userIds.add(u.getId());
        return u;
    }

    static AuthUser auth(User u) {
        return new AuthUser(u.getId(), u.getEmail(), u.getRole().getCode(), Set.of(), false, "t", Instant.now());
    }

    void create(String tag, SessionIntensity intensity) {
        tx.executeWithoutResult(s -> {
            trainer = user(tag + "-ht@flow2.test", RoleCode.HEAD_TRAINER);
            vet = user(tag + "-v1@flow2.test", RoleCode.VETERINARIAN);
            vet2 = user(tag + "-v2@flow2.test", RoleCode.VETERINARIAN);
            owner = user(tag + "-ow@flow2.test", RoleCode.HORSE_OWNER);
            StableArea area = areas.save(StableArea.builder().name("Khu " + tag + System.nanoTime()).build());
            areaId = area.getId();
            Stall stall = stalls.save(Stall.builder().area(area).code("S-" + tag).build());
            stallId = stall.getId();
            Horse h = horses.save(Horse.builder().code(tag).name("Ngựa " + tag).photoUrl("/uploads/h.jpg").sex(HorseSex.MALE)
                    .birthDate(LocalDate.now().minusYears(4)).owner(owner).trainer(trainer).vet(vet).stall(stall)
                    .healthStatus(HealthStatus.ELIGIBLE).lifeStatus(LifeStatus.ACTIVE).build());
            horseId = h.getId();
            TrainingPlan p = plans.save(TrainingPlan.builder().horse(h).trainer(trainer)
                    .template(templates.findByActiveTrueOrderByIdAsc().stream().filter(t -> t.getPhase() == TrainingPhase.BASE).findFirst().orElseThrow())
                    .phase(TrainingPhase.BASE).startDate(LocalDate.now().minusDays(5)).endDate(LocalDate.now().plusDays(30))
                    .status(PlanStatus.ACTIVE).build());
            planId = p.getId();
            TrainingSession ts = sessions.save(TrainingSession.builder().plan(p).sessionDate(LocalDate.now())
                    .startTime(LocalTime.of(8, 0)).distanceM(1400).surface(Surface.TURF).intensity(intensity)
                    .status(SessionStatus.DONE).build());
            ts.setCompletedAt(LocalDateTime.now().minusHours(2));
            sessionId = sessions.save(ts).getId();
        });
    }

    void cleanUp() {
        tx.executeWithoutResult(s -> {
            if (sessionId != null) {
                alerts.deleteAll(alerts.findAll().stream().filter(a -> a.getVitalSign().getSession().getId().equals(sessionId)).toList());
                vitalSigns.deleteAll(vitalSigns.findBySession_IdOrderByRecordedAtDescIdDesc(sessionId));
            }
            notifications.deleteAll(notifications.findAll().stream().filter(n -> userIds.contains(n.getUser().getId())).toList());
            if (planId != null) {
                sessions.deleteAll(sessions.findByPlan_IdOrderBySessionDateAscStartTimeAscIdAsc(planId));
                plans.deleteById(planId);
            }
            if (horseId != null) horses.deleteById(horseId);
            if (stallId != null) stalls.deleteById(stallId);
            if (areaId != null) areas.deleteById(areaId);
            userIds.forEach(users::deleteById);
        });
    }
}
