package com.future.traveldecision.dto;

/**
 * 评分成功后的响应对象（POST /api/trips/{id}/rating）：行程 ID、评分与留言（无留言时为 null）。
 */
public record TripRatingVO(Long tripId, Integer rating, String comment) {
}
