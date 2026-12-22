package com.future.traveldecision.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 行程评分留言的请求体（POST /api/trips/{id}/rating）。
 * 评分必填 1–5 星；留言可空，最多 500 字。
 */
public record RateTripReq(
        @NotNull(message = "评分不能为空")
        @Min(value = 1, message = "评分必须为 1-5 星")
        @Max(value = 5, message = "评分必须为 1-5 星")
        Integer rating,
        @Size(max = 500, message = "留言不能超过 500 字")
        String comment
) {
}
