package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.Horse;
import com.rtms.exception.ApiException;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Kiểm tra quyền xem ngựa và định dạng câu chữ cho Flow 04 (BR-35: dd/MM/yyyy, 500.000 đ). */
final class CareAccess {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private CareAccess() {
    }

    /** Chủ ngựa chỉ xem ngựa của mình; Groom chỉ xem ngựa mình đang chăm (chính hoặc trực thay). */
    static void checkCanViewHorse(Horse horse, AuthUser user) {
        switch (user.role()) {
            case HORSE_OWNER -> {
                if (horse.getOwner() == null || !horse.getOwner().getId().equals(user.id())) {
                    throw ApiException.forbidden("Bạn chỉ xem được ngựa của mình.");
                }
            }
            case GROOM -> {
                if (!GroomAssignmentService.caresForToday(horse, user.id())) {
                    throw ApiException.forbidden("Bạn chỉ xem được ngựa mình đang chăm (Groom chính hoặc đang trực thay).");
                }
            }
            default -> { }
        }
    }

    static void requirePrimaryVet(Horse horse, Long actor) {
        if (horse.getVet() == null || !horse.getVet().getId().equals(actor)) {
            throw ApiException.forbidden("Chỉ bác sĩ phụ trách ngựa được thực hiện thao tác này.");
        }
    }

    static String date(LocalDate d) {
        return d == null ? "" : d.format(DATE);
    }

    static String dateTime(java.time.LocalDateTime d) {
        return d == null ? "" : d.format(DATE_TIME);
    }

    static String qty(BigDecimal q) {
        return q == null ? "0" : q.stripTrailingZeros().toPlainString();
    }

    static String money(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.ROOT);
        symbols.setGroupingSeparator('.');
        return new DecimalFormat("#,##0", symbols).format(amount == null ? BigDecimal.ZERO : amount) + " đ";
    }

    static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
