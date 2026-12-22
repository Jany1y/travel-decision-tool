package com.future.traveldecision.agent;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Agent 校验通过后的结构化决策结果（内部对象，不直接返回前端）。
 * 所有数值来自外部 MCP 工具返回，由 AgentJsonValidator 做范围校验后才允许落库。
 */
public record AgentDecision(
        String fromPlace,
        BigDecimal fromLng,
        BigDecimal fromLat,
        String toPlace,
        BigDecimal toLng,
        BigDecimal toLat,
        LocalDateTime departTime,
        Weather weather,
        List<PlanItem> plans,
        String recommendedMode,
        String summary
) {

    /** 天气快照（字段可空：天气查询失败时不阻断主流程） */
    public record Weather(String weather, BigDecimal temperature, Integer rainProb) {
    }

    /** 单个出行方式方案 */
    public record PlanItem(
            String mode,
            int distanceM,
            int durationS,
            int transfers,
            BigDecimal fare,
            String reason
    ) {
    }
}
