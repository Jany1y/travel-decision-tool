package com.future.traveldecision.dto;

import java.math.BigDecimal;

/**
 * 天气快照展示对象（可空字段前端显示「—」）。
 */
public record WeatherVO(String weather, BigDecimal temperature, Integer rainProb) {
}
