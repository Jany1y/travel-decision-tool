package com.future.traveldecision.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 路线查询请求实体：对应 route_request 表（一次比选事件一行，含查询时刻天气快照）。
 * 主键 id 由数据库自增，插入后通过 useGeneratedKeys 回填。
 */
public class RouteRequest {

    private Long id;
    /** 发起用户 ID（外键 → users.id） */
    private Long userId;
    private String fromPlace;
    /** 起点经度（地理编码结果，保留 6 位小数） */
    private BigDecimal fromLng;
    private BigDecimal fromLat;
    private String toPlace;
    private BigDecimal toLng;
    private BigDecimal toLat;
    /** 计划出发时间 */
    private LocalDateTime departTime;
    /** 天气现象快照（可空） */
    private String weather;
    /** 气温快照（可空） */
    private BigDecimal temperature;
    /** 降水概率快照 0–100（可空） */
    private Integer rainProb;
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getFromPlace() {
        return fromPlace;
    }

    public void setFromPlace(String fromPlace) {
        this.fromPlace = fromPlace;
    }

    public BigDecimal getFromLng() {
        return fromLng;
    }

    public void setFromLng(BigDecimal fromLng) {
        this.fromLng = fromLng;
    }

    public BigDecimal getFromLat() {
        return fromLat;
    }

    public void setFromLat(BigDecimal fromLat) {
        this.fromLat = fromLat;
    }

    public String getToPlace() {
        return toPlace;
    }

    public void setToPlace(String toPlace) {
        this.toPlace = toPlace;
    }

    public BigDecimal getToLng() {
        return toLng;
    }

    public void setToLng(BigDecimal toLng) {
        this.toLng = toLng;
    }

    public BigDecimal getToLat() {
        return toLat;
    }

    public void setToLat(BigDecimal toLat) {
        this.toLat = toLat;
    }

    public LocalDateTime getDepartTime() {
        return departTime;
    }

    public void setDepartTime(LocalDateTime departTime) {
        this.departTime = departTime;
    }

    public String getWeather() {
        return weather;
    }

    public void setWeather(String weather) {
        this.weather = weather;
    }

    public BigDecimal getTemperature() {
        return temperature;
    }

    public void setTemperature(BigDecimal temperature) {
        this.temperature = temperature;
    }

    public Integer getRainProb() {
        return rainProb;
    }

    public void setRainProb(Integer rainProb) {
        this.rainProb = rainProb;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
