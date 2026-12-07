package com.rtms.dto.request;

import com.rtms.entity.enums.QueueReason;
import jakarta.validation.constraints.NotNull;

/** Club Manager nhận hồ sơ nhưng chưa có ô chuồng hoặc thiếu nhân sự: đưa vào hàng chờ (BR-56). */
public record WaitQueueRequest(@NotNull(message = "Vui lòng chọn lý do chờ.") QueueReason queueReason) {}
