package com.rtms.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Lịch sử thành tích: giải trước khi về trung tâm (PREVIOUS) và giải chạy khi ở trung tâm (CENTER). */
public record RaceHistoryResponse(Long horseId, String horseName, int raceCount, int wins, BigDecimal totalPrize,
                                  List<Item> races) {

    public record Item(String source, Long entryId, String raceName, LocalDate raceDate, String location,
                       Integer distanceM, Integer finishPosition, String finishTime, BigDecimal prizeAmount,
                       boolean notFinished) {}
}
