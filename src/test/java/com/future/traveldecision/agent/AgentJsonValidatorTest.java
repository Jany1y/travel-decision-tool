package com.future.traveldecision.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.exception.BizException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AgentJsonValidator 单元测试：不依赖 Spring、数据库、密钥。
 * 覆盖合法 JSON、markdown 代码块包裹、以及 3 组以上畸形 JSON 被拦截。
 */
class AgentJsonValidatorTest {

    private final AgentJsonValidator validator = new AgentJsonValidator(new ObjectMapper());

    /** 构造一份合法的模型输出（JSON 文本） */
    private String validJson() {
        return """
                {
                  "from_place": "光谷广场",
                  "from_lng": 114.401234,
                  "from_lat": 30.506789,
                  "to_place": "天河机场",
                  "to_lng": 114.123456,
                  "to_lat": 30.123456,
                  "depart_time": "2026-12-23 08:00:00",
                  "weather": {"weather": "多云", "temperature": 12.5, "rain_prob": 20},
                  "plans": [
                    {"mode": "transit", "distance_m": 42000, "duration_s": 5400, "transfers": 1, "fare": 8.0, "reason": "换乘少、票价低"},
                    {"mode": "driving", "distance_m": 40000, "duration_s": 3000, "transfers": 0, "fare": null, "reason": "耗时最短"}
                  ],
                  "recommended_mode": "transit",
                  "summary": "推荐公交，换乘少、票价低"
                }
                """;
    }

    @Test
    void 合法JSON_解析成功且字段正确() {
        AgentDecision d = validator.validate(validJson());

        assertEquals("光谷广场", d.fromPlace());
        assertEquals("天河机场", d.toPlace());
        assertEquals(0, new BigDecimal("114.401234").compareTo(d.fromLng()));
        assertEquals(0, new BigDecimal("30.506789").compareTo(d.fromLat()));
        assertEquals(LocalDateTime.of(2026, 12, 23, 8, 0, 0), d.departTime());
        assertNotNull(d.weather());
        assertEquals("多云", d.weather().weather());
        assertEquals(0, new BigDecimal("12.5").compareTo(d.weather().temperature()));
        assertEquals(20, d.weather().rainProb());
        assertEquals(2, d.plans().size());
        assertEquals("transit", d.plans().get(0).mode());
        assertEquals(42000, d.plans().get(0).distanceM());
        assertEquals(5400, d.plans().get(0).durationS());
        assertEquals(1, d.plans().get(0).transfers());
        assertEquals(0, new BigDecimal("8.00").compareTo(d.plans().get(0).fare()));
        assertEquals("transit", d.recommendedMode());
        assertEquals("推荐公交，换乘少、票价低", d.summary());
    }

    @Test
    void markdown代码块包裹的JSON_能自动提取() {
        String raw = "```json\n" + validJson() + "\n```";
        AgentDecision d = validator.validate(raw);
        assertEquals("光谷广场", d.fromPlace());
    }

    @Test
    void 输出前后有多余文字_能截取JSON对象() {
        String raw = "好的，结果如下：\n" + validJson() + "\n以上。";
        AgentDecision d = validator.validate(raw);
        assertEquals("transit", d.recommendedMode());
    }

    @Test
    void mode重复_被拦截() {
        String raw = validJson().replace(
                "\"mode\": \"driving\"", "\"mode\": \"transit\"");
        AgentOutputInvalidException e = assertThrows(AgentOutputInvalidException.class,
                () -> validator.validate(raw));
        assertTrue(e.getMessage().contains("mode 重复"));
    }

    @Test
    void recommended_mode不在plans中_被拦截() {
        String raw = validJson().replace("\"recommended_mode\": \"transit\"",
                "\"recommended_mode\": \"walking\"");
        AgentOutputInvalidException e = assertThrows(AgentOutputInvalidException.class,
                () -> validator.validate(raw));
        assertTrue(e.getMessage().contains("recommended_mode"));
    }

    @Test
    void plans为空_被拦截() {
        String raw = validJson().replaceAll("(?s)\"plans\": \\[.*?],\\s*\"recommended_mode\"",
                "\"plans\": [],\n  \"recommended_mode\"");
        assertTrue(!raw.contains("\"distance_m\""));
        AgentOutputInvalidException e = assertThrows(AgentOutputInvalidException.class,
                () -> validator.validate(raw));
        assertTrue(e.getMessage().contains("plans"));
    }

    @Test
    void 距离为负数_被拦截() {
        String raw = validJson().replace("\"distance_m\": 42000", "\"distance_m\": -1");
        AgentOutputInvalidException e = assertThrows(AgentOutputInvalidException.class,
                () -> validator.validate(raw));
        assertTrue(e.getMessage().contains("distance_m"));
    }

    @Test
    void 降水概率越界_被拦截() {
        String raw = validJson().replace("\"rain_prob\": 20", "\"rain_prob\": 120");
        AgentOutputInvalidException e = assertThrows(AgentOutputInvalidException.class,
                () -> validator.validate(raw));
        assertTrue(e.getMessage().contains("rain_prob"));
    }

    @Test
    void 缺少经纬度_被拦截() {
        String raw = validJson().replace("\"from_lng\": 114.401234,", "");
        AgentOutputInvalidException e = assertThrows(AgentOutputInvalidException.class,
                () -> validator.validate(raw));
        assertTrue(e.getMessage().contains("from_lng"));
    }

    @Test
    void 非JSON文本_被拦截() {
        assertThrows(AgentOutputInvalidException.class, () -> validator.validate("抱歉，我无法完成"));
    }

    @Test
    void 耗时非整数_被拦截() {
        String raw = validJson().replace("\"duration_s\": 5400", "\"duration_s\": 5400.5");
        AgentOutputInvalidException e = assertThrows(AgentOutputInvalidException.class,
                () -> validator.validate(raw));
        assertTrue(e.getMessage().contains("duration_s"));
    }

    @Test
    void 天气为null_允许且不阻断() {
        String raw = validJson().replace("{\"weather\": \"多云\", \"temperature\": 12.5, \"rain_prob\": 20}", "null");
        AgentDecision d = validator.validate(raw);
        assertEquals(null, d.weather());
        assertEquals(2, d.plans().size());
    }

    @Test
    void 自然语言缺项error_转为400业务异常() {
        BizException e = assertThrows(BizException.class,
                () -> validator.validate("{\"error\":\"缺少出发时间，请使用表单补充\"}"));
        assertEquals(ErrorCodes.PARAM_INVALID, e.getCode());
        assertEquals(400, e.getHttpStatus());
        assertTrue(e.getMessage().contains("出发时间"));
    }
}
