package com.future.traveldecision.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 方案比选响应（POST /api/plans/compare）：一次请求落库后的完整结果。
 */
public record CompareResp(
        Long requestId,
        String fromPlace,
        String toPlace,
        LocalDateTime departTime,
        WeatherVO weather,
        List<PlanVO> plans,
        String recommendedMode,
        String summary
) {
}
