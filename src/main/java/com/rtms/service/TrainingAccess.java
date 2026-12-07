package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.Horse;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** Kiểm tra quyền và định dạng câu chữ cho Flow 02 (BR-35: dd/MM/yyyy). */
final class TrainingAccess {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private TrainingAccess() {
    }

    /** Chỉ Head Trainer phụ trách ngựa mới được lập và sửa giáo án, buổi tập của ngựa đó (BR-12). */
    static void requireResponsibleTrainer(Horse horse, AuthUser user) {
        boolean responsible = user.role() == RoleCode.HEAD_TRAINER && horse.getTrainer() != null
                && horse.getTrainer().getId().equals(user.id());
        if (!responsible) {
            throw ApiException.forbidden("Chỉ Head Trainer phụ trách ngựa này mới thao tác được giáo án của ngựa.");
        }
    }

    /** Head Trainer phụ trách hoặc Club Manager (đóng giáo án). */
    static void requireTrainerOrManager(Horse horse, AuthUser user) {
        if (user.role() == RoleCode.CLUB_MANAGER) return;
        requireResponsibleTrainer(horse, user);
    }

    /** Chủ ngựa chỉ xem ngựa của mình; Groom chỉ xem ngựa trong ô chuồng mình phụ trách. */
    static void checkCanView(Horse horse, AuthUser user) {
        CareAccess.checkCanViewHorse(horse, user);
    }

    static String date(LocalDate d) {
        return CareAccess.date(d);
    }

    static String dateTime(java.time.LocalDateTime d) {
        return d == null ? "" : d.format(DATE_TIME);
    }
}
