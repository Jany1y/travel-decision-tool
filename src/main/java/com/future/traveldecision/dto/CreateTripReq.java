package com.future.traveldecision.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 选定方案生成行程的请求体（POST /api/trips）。
 * 只接收方案编号；用户身份一律取自 Session，不接受前端传入 userId。
 */
public record CreateTripReq(
        @NotNull(message = "方案编号不能为空")
        @Positive(message = "方案编号不合法")
        Long planId
) {
}
