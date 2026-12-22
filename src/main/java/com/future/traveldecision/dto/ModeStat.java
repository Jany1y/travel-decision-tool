package com.future.traveldecision.dto;

/**
 * 按出行方式聚合统计（接口 13 的 byMode 项）：count 为该方式方案数，avgDurationS 为平均耗时（秒，四舍五入）。
 * 无数据的方式由 Service 补全为 count=0、avgDurationS=0。
 */
public class ModeStat {

    private String mode;
    private Long count;
    private Integer avgDurationS;

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public Long getCount() {
        return count;
    }

    public void setCount(Long count) {
        this.count = count;
    }

    public Integer getAvgDurationS() {
        return avgDurationS;
    }

    public void setAvgDurationS(Integer avgDurationS) {
        this.avgDurationS = avgDurationS;
    }
}
