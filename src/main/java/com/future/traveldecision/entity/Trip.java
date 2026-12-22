package com.future.traveldecision.entity;

import java.time.LocalDateTime;

/**
 * 行程实体：对应 trips 表（id / plan_id / status / rating / comment / created_at）。
 * 说明：表中故意不存 user_id，归属由 plan → request → users 推导；
 *      comment 列名是 MySQL 关键字，写 SQL 时必须加反引号。
 */
public class Trip {

    private Long id;
    /** 选定方案 ID（外键 → route_plan.id，UNIQUE：一个方案只能生成一次行程） */
    private Long planId;
    /** 状态：planned 已计划 / completed 已完成 / cancelled 已取消 */
    private String status;
    /** 评分 1–5，仅 completed 且未评分时可写入 */
    private Integer rating;
    /** 留言（≤500 字），可为空 */
    private String comment;
    /** 创建时间（数据库默认当前时间） */
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getPlanId() {
        return planId;
    }

    public void setPlanId(Long planId) {
        this.planId = planId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getRating() {
        return rating;
    }

    public void setRating(Integer rating) {
        this.rating = rating;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
