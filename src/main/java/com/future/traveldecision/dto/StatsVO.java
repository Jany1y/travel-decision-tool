package com.future.traveldecision.dto;

import java.util.List;

/**
 * 管理员全站统计（GET /api/admin/stats）：
 *  - userCount    总用户数（users 全表）；
 *  - requestCount 总查询数（route_request 全表）；
 *  - tripCount    总行程数（trips 全表，含已取消，状态分布见 statusDist）；
 *  - byMode       按出行方式聚合（固定顺序 transit/driving/riding/walking，无数据补 0）；
 *  - topOd        热门起终点 OD Top 5；
 *  - statusDist   行程状态分布（固定顺序 planned/completed/cancelled，无数据补 0）。
 */
public record StatsVO(
        Long userCount,
        Long requestCount,
        Long tripCount,
        List<ModeStat> byMode,
        List<OdStat> topOd,
        List<StatusStat> statusDist
) {
}
