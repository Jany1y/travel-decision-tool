package com.future.traveldecision.dto;

/**
 * 行程状态分布（接口 13 的 statusDist 项）：planned / completed / cancelled 各有多少行程。
 * 无数据的状态由 Service 补全为 count=0。
 */
public class StatusStat {

    private String status;
    private Long count;

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getCount() {
        return count;
    }

    public void setCount(Long count) {
        this.count = count;
    }
}
