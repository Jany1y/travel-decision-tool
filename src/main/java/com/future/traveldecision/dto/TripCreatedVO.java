package com.future.traveldecision.dto;

/**
 * 生成行程后的响应对象（POST /api/trips）：新行程主键与初始状态（固定 planned）。
 */
public record TripCreatedVO(Long tripId, String status) {
}
