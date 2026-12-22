package com.future.traveldecision.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 历史查询快照（GET /api/plans/history）：一次查询及其方案列表。
 */
public record HistoryVO(
        Long requestId,
        String fromPlace,
        String toPlace,
        LocalDateTime departTime,
        String weather,
        BigDecimal temperature,
        Integer rainProb,
        LocalDateTime createdAt,
        List<PlanVO> plans
) {
}
