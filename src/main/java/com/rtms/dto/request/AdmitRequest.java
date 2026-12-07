package com.rtms.dto.request;

import jakarta.validation.constraints.Positive;

public record AdmitRequest(
        /** Ô chuồng; để trống = dùng ô đã giữ khi hẹn ngày đến. */
        @Positive Integer stallId,

        /** HLV phụ trách; để trống thì hệ thống chọn HLV đang phụ trách ít ngựa nhất (BR-57). */
        @Positive Long trainerId,

        /** Bác sĩ thú y phụ trách; để trống thì chọn bác sĩ đang phụ trách ít ngựa nhất. */
        @Positive Long vetId
) {
    public AdmitRequest(Integer stallId) {
        this(stallId, null, null);
    }
}
