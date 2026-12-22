package com.future.traveldecision.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.exception.BizException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Agent 输出 JSON 校验器（PRD §7.2）：
 *  - 支持模型偶尔包裹的 markdown 代码块，自动提取第一个 { 到最后一个 } 之间的内容；
 *  - 结构/范围/mode 去重/recommended_mode 必须在 plans 中/非负校验；
 *  - 任一不通过抛 AgentOutputInvalidException（可重试），不满足契约的数据绝不落库；
 *  - 模型识别出「自然语言缺少起终点/时间」时输出 {"error":"..."}，转为 400 提示用户改用表单。
 */
@Component
public class AgentJsonValidator {

    /** 允许的出行方式（与 route_plan.mode 的 CHECK 约束一致） */
    private static final Set<String> MODES = Set.of("transit", "driving", "riding", "walking");

    /** 模型可能输出的出发时间格式 */
    private static final DateTimeFormatter[] TIME_FORMATS = {
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ISO_LOCAL_DATE_TIME
    };

    private final ObjectMapper objectMapper;

    public AgentJsonValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 校验模型最终输出并转成内部决策对象。
     *
     * @throws AgentOutputInvalidException JSON 结构或取值不符合契约（调用方可重试一次）
     * @throws BizException                自然语言缺项（缺起终点/出发时间），HTTP 400 提示用户
     */
    public AgentDecision validate(String raw) {
        String json = extractJson(raw);
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception e) {
            throw new AgentOutputInvalidException("JSON 解析失败");
        }
        if (root == null || !root.isObject()) {
            throw new AgentOutputInvalidException("输出不是 JSON 对象");
        }

        // 模型无法从自然语言确定起终点/出发时间时的约定输出
        JsonNode errorNode = root.get("error");
        if (errorNode != null && !errorNode.isNull() && !errorNode.asText().isBlank()) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, errorNode.asText().trim());
        }

        String fromPlace = requiredText(root, "from_place", 100);
        String toPlace = requiredText(root, "to_place", 100);
        BigDecimal fromLng = coord(root, "from_lng", -180, 180);
        BigDecimal fromLat = coord(root, "from_lat", -90, 90);
        BigDecimal toLng = coord(root, "to_lng", -180, 180);
        BigDecimal toLat = coord(root, "to_lat", -90, 90);

        LocalDateTime departTime = null;
        JsonNode dtNode = root.get("depart_time");
        if (dtNode != null && !dtNode.isNull()) {
            String s = dtNode.asText("").trim();
            if (!s.isEmpty()) {
                departTime = parseTime(s);
            }
        }

        AgentDecision.Weather weather = parseWeather(root.get("weather"));

        JsonNode plansNode = root.get("plans");
        if (plansNode == null || !plansNode.isArray() || plansNode.size() == 0) {
            throw new AgentOutputInvalidException("plans 不能为空");
        }
        List<AgentDecision.PlanItem> plans = new ArrayList<>();
        Set<String> seenModes = new HashSet<>();
        for (JsonNode p : plansNode) {
            if (!p.isObject()) {
                throw new AgentOutputInvalidException("plans 元素必须是对象");
            }
            String mode = p.path("mode").asText("").trim();
            if (!MODES.contains(mode)) {
                throw new AgentOutputInvalidException("mode 非法: " + mode);
            }
            if (!seenModes.add(mode)) {
                throw new AgentOutputInvalidException("mode 重复: " + mode);
            }
            int distanceM = nonNegativeInt(p, "distance_m");
            int durationS = nonNegativeInt(p, "duration_s");
            int transfers = 0;
            JsonNode transfersNode = p.get("transfers");
            if (transfersNode != null && !transfersNode.isNull()) {
                transfers = flexibleInt(transfersNode, "transfers");
                if (transfers < 0 || transfers > 100) {
                    throw new AgentOutputInvalidException("transfers 超出范围");
                }
            }
            BigDecimal fare = null;
            JsonNode fareNode = p.get("fare");
            if (fareNode != null && !fareNode.isNull()) {
                if (!fareNode.isNumber()) {
                    throw new AgentOutputInvalidException("fare 不是数字");
                }
                double fv = fareNode.doubleValue();
                if (!Double.isFinite(fv) || fv < 0 || fv >= 10000) {
                    throw new AgentOutputInvalidException("fare 超出范围");
                }
                fare = fareNode.decimalValue().setScale(2, RoundingMode.HALF_UP);
            }
            String reason = p.hasNonNull("reason") ? clip(p.get("reason").asText().trim(), 200) : null;
            plans.add(new AgentDecision.PlanItem(mode, distanceM, durationS, transfers, fare, reason));
        }

        String recommended = root.path("recommended_mode").asText("").trim();
        if (!seenModes.contains(recommended)) {
            throw new AgentOutputInvalidException("recommended_mode 必须是 plans 中的 mode");
        }

        String summary = root.hasNonNull("summary") ? clip(root.get("summary").asText().trim(), 500) : "";

        return new AgentDecision(fromPlace, fromLng, fromLat, toPlace, toLng, toLat,
                departTime, weather, plans, recommended, summary);
    }

    /** 去掉 markdown 代码块并截取最外层 JSON 对象 */
    private String extractJson(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new AgentOutputInvalidException("模型未返回内容");
        }
        String s = raw.trim();
        if (s.startsWith("```")) {
            int firstLineEnd = s.indexOf('\n');
            if (firstLineEnd > 0) {
                s = s.substring(firstLineEnd + 1);
            }
            int fenceEnd = s.lastIndexOf("```");
            if (fenceEnd >= 0) {
                s = s.substring(0, fenceEnd);
            }
            s = s.trim();
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new AgentOutputInvalidException("未找到 JSON 对象");
        }
        return s.substring(start, end + 1);
    }

    private String requiredText(JsonNode root, String field, int maxLen) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull() || !node.isTextual() || node.asText().isBlank()) {
            throw new AgentOutputInvalidException(field + " 缺失或为空");
        }
        String v = node.asText().trim();
        if (v.length() > maxLen) {
            throw new AgentOutputInvalidException(field + " 超过长度限制");
        }
        return v;
    }

    private BigDecimal coord(JsonNode root, String field, double min, double max) {
        JsonNode node = root.get(field);
        if (node == null || !node.isNumber()) {
            throw new AgentOutputInvalidException(field + " 缺失或不是数字");
        }
        double v = node.doubleValue();
        if (!Double.isFinite(v) || v < min || v > max) {
            throw new AgentOutputInvalidException(field + " 超出范围");
        }
        return node.decimalValue();
    }

    private LocalDateTime parseTime(String s) {
        for (DateTimeFormatter f : TIME_FORMATS) {
            try {
                return LocalDateTime.parse(s, f);
            } catch (DateTimeParseException ignored) {
                // 尝试下一个格式
            }
        }
        throw new AgentOutputInvalidException("depart_time 格式不正确");
    }

    /** 天气对象：整体可为 null；字段缺失或非法按契约置 null 或报错 */
    private AgentDecision.Weather parseWeather(JsonNode w) {
        if (w == null || w.isNull()) {
            return null;
        }
        if (!w.isObject()) {
            throw new AgentOutputInvalidException("weather 必须是对象或 null");
        }
        String weatherText = null;
        JsonNode weatherNode = w.get("weather");
        if (weatherNode != null && !weatherNode.isNull()) {
            String t = weatherNode.asText("").trim();
            if (!t.isEmpty()) {
                weatherText = clip(t, 30);
            }
        }
        BigDecimal temperature = null;
        JsonNode tempNode = w.get("temperature");
        if (tempNode != null && !tempNode.isNull()) {
            if (!tempNode.isNumber()) {
                throw new AgentOutputInvalidException("temperature 不是数字");
            }
            double tv = tempNode.doubleValue();
            if (!Double.isFinite(tv) || tv < -50 || tv > 60) {
                throw new AgentOutputInvalidException("temperature 超出 -50~60");
            }
            temperature = tempNode.decimalValue().setScale(1, RoundingMode.HALF_UP);
        }
        Integer rainProb = null;
        JsonNode rainNode = w.get("rain_prob");
        if (rainNode != null && !rainNode.isNull()) {
            rainProb = flexibleInt(rainNode, "rain_prob");
            if (rainProb < 0 || rainProb > 100) {
                throw new AgentOutputInvalidException("rain_prob 超出 0~100");
            }
        }
        if (weatherText == null && temperature == null && rainProb == null) {
            return null;
        }
        return new AgentDecision.Weather(weatherText, temperature, rainProb);
    }

    private int nonNegativeInt(JsonNode parent, String field) {
        JsonNode node = parent.get(field);
        if (node == null || node.isNull() || !node.isNumber()) {
            throw new AgentOutputInvalidException(field + " 缺失或不是数字");
        }
        int v = flexibleInt(node, field);
        if (v < 0) {
            throw new AgentOutputInvalidException(field + " 不能为负数");
        }
        return v;
    }

    /** 接受整数或值为整数的浮点数（模型可能输出 5400.0） */
    private int flexibleInt(JsonNode node, String field) {
        if (!node.isNumber()) {
            throw new AgentOutputInvalidException(field + " 不是数字");
        }
        double v = node.doubleValue();
        if (!Double.isFinite(v) || v != Math.rint(v) || v < Integer.MIN_VALUE || v > Integer.MAX_VALUE) {
            throw new AgentOutputInvalidException(field + " 必须是整数");
        }
        return (int) v;
    }

    private static String clip(String s, int maxLen) {
        if (s == null) {
            return null;
        }
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
