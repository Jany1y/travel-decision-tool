package com.future.traveldecision.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 我的行程列表项（GET /api/trips）：行程 + 对应方案 + 查询请求的展示字段。
 * rating/comment 仅在已评分时有值，其余为 null。
 */
public record TripListVO(
        Long tripId,
        String fromPlace,
        String toPlace,
        String mode,
        Integer distanceM,
        Integer durationS,
        Integer transfers,
        BigDecimal fare,
        String reason,
        String status,
        Integer rating,
        String comment,
        LocalDateTime departTime,
        LocalDateTime createdAt
) {
}
