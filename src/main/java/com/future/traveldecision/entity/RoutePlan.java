package com.future.traveldecision.entity;

import java.math.BigDecimal;

/**
 * 路线方案实体：对应 route_plan 表（每个请求每种出行方式一行，UNIQUE(request_id, mode)）。
 */
public class RoutePlan {

    private Long id;
    /** 所属查询请求 ID（外键 → route_request.id） */
    private Long requestId;
    /** 出行方式：transit / driving / riding / walking */
    private String mode;
    /** 距离（米） */
    private Integer distanceM;
    /** 预计耗时（秒） */
    private Integer durationS;
    /** 换乘次数（非公交为 0） */
    private Integer transfers;
    /** 票价（元），可为空 */
    private BigDecimal fare;
    /** Agent 给出的推荐理由（≤200 字） */
    private String reason;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getRequestId() {
        return requestId;
    }

    public void setRequestId(Long requestId) {
        this.requestId = requestId;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public Integer getDistanceM() {
        return distanceM;
    }

    public void setDistanceM(Integer distanceM) {
        this.distanceM = distanceM;
    }

    public Integer getDurationS() {
        return durationS;
    }

    public void setDurationS(Integer durationS) {
        this.durationS = durationS;
    }

    public Integer getTransfers() {
        return transfers;
    }

    public void setTransfers(Integer transfers) {
        this.transfers = transfers;
    }

    public BigDecimal getFare() {
        return fare;
    }

    public void setFare(BigDecimal fare) {
        this.fare = fare;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
