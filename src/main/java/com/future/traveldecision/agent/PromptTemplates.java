package com.future.traveldecision.agent;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Agent 提示词模板。
 * 工具名由运行时 MCP tools/list 的实际返回填充，不在代码里假设不存在的工具。
 * 最终 JSON 契约与 docs/PRD.md §7.2 一致，并补充 from_lng/from_lat/to_lng/to_lat
 * 四个坐标字段（来自 maps_geo 的返回值，用于 route_request 落库）。
 */
public final class PromptTemplates {

    private static final DateTimeFormatter PROMPT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private PromptTemplates() {
    }

    /** 系统提示词：角色、工具使用顺序、禁止编造、最终 JSON 契约 */
    public static String systemPrompt(List<String> toolNames) {
        String tools = String.join("、", toolNames);
        return """
                你是一个城市日常出行决策助手，只做「决策参谋」：调用工具获取真实数据，给出候选方案、推荐方式和推荐理由，不替用户做最终选择。

                可用工具（全部来自外部 MCP 的 tools/list，只允许使用以下工具）：%s

                工作步骤（必须遵守）：
                1. 先调用 maps_geo 把起点、终点解析为经纬度，从结果中取经度 lng、纬度 lat 以及所在城市名。
                2. 依次查询四种出行方式：maps_direction_transit_integrated（公交，需要起点/终点城市名与经纬度）、maps_direction_driving、maps_direction_bicycling、maps_direction_walking。
                3. 调用 maps_weather 查询目的城市的天气。
                4. 所有数字（距离、耗时、换乘次数、票价、温度、降水概率、经纬度）必须直接来自工具返回，禁止估算、换算或编造；某个方式工具报错或无结果时跳过该方式，不要编造；天气工具失败时 weather 置为 null。
                5. 最多调用工具 5 轮，之后必须直接输出最终 JSON。
                6. 若给定出发时间，depart_time 必须原样使用给定值；若只给了自然语言，则从自然语言中解析出发时间并保证晚于当前时间。

                最终只输出一个 JSON 对象，不要 markdown 代码块，不要任何解释文字，结构如下：
                {
                  "from_place": "起点名称",
                  "from_lng": 114.401234,
                  "from_lat": 30.506789,
                  "to_place": "终点名称",
                  "to_lng": 114.123456,
                  "to_lat": 30.123456,
                  "depart_time": "2026-12-23 08:00:00",
                  "weather": {"weather": "多云", "temperature": 12.5, "rain_prob": 20},
                  "plans": [
                    {"mode": "transit", "distance_m": 42000, "duration_s": 5400, "transfers": 1, "fare": 8.0, "reason": "换乘少、票价低"}
                  ],
                  "recommended_mode": "transit",
                  "summary": "推荐公交：换乘少、票价低，且步行距离短"
                }

                约束：
                - mode 只能取 transit/driving/riding/walking，且每个最多出现一次；plans 至少 1 条；recommended_mode 必须是 plans 中已有的 mode。
                - distance_m、duration_s 为非负整数；transfers 为非负整数（非公交方式填 0）；fare 为 null 或非负数字（公交票价，其他方式可为 null）。
                - rain_prob 为 0 到 100 的整数或 null；temperature 为 -50 到 60 的数字或 null。
                - reason 不超过 200 字；summary 不超过 500 字。
                - 若用户只给了自然语言但缺少起点、终点或出发时间，无法唯一确定，则只输出 {"error": "缺少什么，请用户改用表单补充"}，不要调用工具。
                """.formatted(tools);
    }

    /** 用户提示词：表单优先；只填自然语言时交给模型解析 */
    public static String userPrompt(AgentInput input) {
        StringBuilder sb = new StringBuilder();
        if (input.hasForm()) {
            sb.append("请为以下行程比选方案：\n");
            sb.append("起点：").append(input.fromPlace()).append("\n");
            sb.append("终点：").append(input.toPlace()).append("\n");
            sb.append("出发时间：").append(input.departTime().format(PROMPT_TIME)).append("\n");
            sb.append("当前时间：").append(LocalDateTime.now().format(PROMPT_TIME)).append("\n");
            if (input.text() != null && !input.text().isBlank()) {
                sb.append("用户补充说明：").append(input.text().trim()).append("\n");
            }
        } else {
            sb.append("请解析下面的自然语言出行需求，并比选出行方案：\n");
            sb.append(input.text() == null ? "" : input.text().trim()).append("\n");
            sb.append("当前时间：").append(LocalDateTime.now().format(PROMPT_TIME)).append("\n");
        }
        sb.append("现在开始调用工具，最终只输出 JSON。");
        return sb.toString();
    }
}
