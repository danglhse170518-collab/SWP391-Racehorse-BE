package com.rtms.service;

/** Phát (đồng bộ, cùng giao dịch) khi Head Trainer phụ trách một ngựa thay đổi; Flow 02 huỷ buổi tập tương lai của ngựa. */
public record HorseTrainerChanged(Long horseId, Long oldTrainerId, Long newTrainerId) {
}
