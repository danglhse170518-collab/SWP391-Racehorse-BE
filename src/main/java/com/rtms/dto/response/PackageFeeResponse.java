package com.rtms.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Một khoản phí gói tháng của một ngựa và tình trạng thanh toán. */
public record PackageFeeResponse(Long costEntryId, Long horseId, String horseName, Long ownerId, String ownerName,
                                 String description, BigDecimal amount, LocalDate costDate, boolean paid,
                                 LocalDateTime paidAt, String reference, Long pendingOrderCode, String pendingCheckoutUrl) {}
