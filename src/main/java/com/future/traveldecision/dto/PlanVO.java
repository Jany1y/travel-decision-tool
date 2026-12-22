package com.future.traveldecision.dto;

import java.math.BigDecimal;

/**
 * 路线方案展示对象：planId 为落库后的主键，后续「选定方案生成行程」需要传回。
 */
public record PlanVO(
        Long planId,
        String mode,
        Integer distanceM,
        Integer durationS,
        Integer transfers,
        BigDecimal fare,
        String reason
) {
}
