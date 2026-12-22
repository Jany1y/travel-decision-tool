package com.future.traveldecision.dto;

/**
 * 热门起终点 OD 统计（接口 13 的 topOd 项）：同一 fromPlace → toPlace 的查询次数，按次数倒序取前 N。
 */
public class OdStat {

    private String fromPlace;
    private String toPlace;
    private Long count;

    public String getFromPlace() {
        return fromPlace;
    }

    public void setFromPlace(String fromPlace) {
        this.fromPlace = fromPlace;
    }

    public String getToPlace() {
        return toPlace;
    }

    public void setToPlace(String toPlace) {
        this.toPlace = toPlace;
    }

    public Long getCount() {
        return count;
    }

    public void setCount(Long count) {
        this.count = count;
    }
}
