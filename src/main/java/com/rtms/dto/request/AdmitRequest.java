package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;

public record AdmitRequest(
        /** Ô chuồng; để trống = dùng ô đã giữ khi hẹn ngày đến. */
        Integer stallId,

        /** HLV phụ trách; để trống thì hệ thống chọn HLV đang phụ trách ít ngựa nhất (BR-57). */
        Long trainerId,

        /** Bác sĩ thú y phụ trách; để trống thì chọn bác sĩ đang phụ trách ít ngựa nhất. */
        Long vetId
) {
    public AdmitRequest(Integer stallId) {
        this(stallId, null, null);
    }
}
