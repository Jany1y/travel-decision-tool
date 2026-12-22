package com.future.traveldecision.smoke;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.service.tool.ToolExecutionResult;

/**
 * D1 最小连通冒烟（不依赖 Spring，直接 main 运行）：
 *  步骤1：连高德 MCP，打印 tools/list（工具清单只能来自这里），调用一次 maps_geo；
 *  步骤2：DeepSeek 工具调用循环——让模型通过 MCP 工具查“武汉光谷广场”的经纬度，最后输出 JSON。
 *
 * 运行前必须设置环境变量：AMAP_KEY、DEEPSEEK_API_KEY（可选 DEEPSEEK_BASE_URL、APP_MCP_AMAP_URL）。
 * 密钥只从环境变量读取，日志里不打印密钥；MCP 传输层日志默认关闭，避免把含 key 的 URL 打出来。
 *
 * 用法（Windows，工程根目录 travel-decision/）：
 *   mvn -q compile exec:java "-Dexec.mainClass=com.future.traveldecision.smoke.AgentSmokeMain"
 * 或在 IDEA 里直接运行本类。
 */
public class AgentSmokeMain {

    /** 允许暴露给模型的工具白名单（名称以 tools/list 实际返回为准，预期为 maps_*） */
    private static final List<String> TOOL_WHITELIST = List.of(
            "maps_geo", "maps_weather", "maps_direction_transit_integrated",
            "maps_direction_driving", "maps_direction_bicycling", "maps_direction_walking");

    private static final int MAX_ROUNDS = 5;

    public static void main(String[] args) throws Exception {
        // ---------- 读取环境变量 ----------
        String amapKey = System.getenv("AMAP_KEY");
        String deepseekKey = System.getenv("DEEPSEEK_API_KEY");
        requireEnv("AMAP_KEY", amapKey);
        requireEnv("DEEPSEEK_API_KEY", deepseekKey);
        String amapUrl = System.getenv().getOrDefault("APP_MCP_AMAP_URL",
                "https://mcp.amap.com/mcp?key=" + amapKey);
        String deepseekBaseUrl = System.getenv().getOrDefault("DEEPSEEK_BASE_URL",
                "https://api.deepseek.com/v1");

        // 打印时不显示完整 URL（避免泄露 key）
        System.out.println("[冒烟] MCP 端点: " + amapUrl.replace(amapKey, "***")
                + " | LLM: " + deepseekBaseUrl + " / deepseek-chat");

        // ---------- 步骤 1：MCP 连通 + tools/list + maps_geo ----------
        StreamableHttpMcpTransport transport = StreamableHttpMcpTransport.builder()
                .url(amapUrl)
                .timeout(Duration.ofSeconds(25))
                // 传输层请求日志默认关闭（URL 含 key），调试时自行打开
                .logRequests(false)
                .logResponses(false)
                .build();

        try (McpClient mcp = new DefaultMcpClient.Builder()
                .key("amap")
                .transport(transport)
                .toolExecutionTimeout(Duration.ofSeconds(25))
                .build()) {

            System.out.println("\n===== 步骤 1.1 MCP tools/list =====");
            List<ToolSpecification> allTools = mcp.listTools();
            System.out.println("共发现 " + allTools.size() + " 个工具：");
            for (ToolSpecification t : allTools) {
                String desc = t.description();
                System.out.println(" - " + t.name() + " : " + (desc == null ? "" : abbreviate(desc, 60)));
            }

            // 只保留白名单工具
            List<ToolSpecification> allowed = allTools.stream()
                    .filter(t -> TOOL_WHITELIST.contains(t.name()))
                    .toList();
            System.out.println("白名单过滤后可用工具 " + allowed.size() + " 个");
            if (allowed.stream().noneMatch(t -> t.name().equals("maps_geo"))) {
                fail("未在 tools/list 中找到 maps_geo，请对照上面的实际工具名调整 TOOL_WHITELIST");
            }
            // 打印 maps_geo 的入参 schema，便于确认参数名
            for (ToolSpecification t : allowed) {
                if (t.name().equals("maps_geo")) {
                    System.out.println("maps_geo 入参 schema: " + abbreviate(String.valueOf(t.parameters()), 400));
                }
            }

            System.out.println("\n===== 步骤 1.2 直接调用 maps_geo =====");
            ToolExecutionRequest geoReq = ToolExecutionRequest.builder()
                    .id("smoke-geo-1")
                    .name("maps_geo")
                    .arguments("{\"address\":\"武汉光谷广场\",\"city\":\"武汉\"}")
                    .build();
            ToolExecutionResult geoResult = mcp.executeTool(geoReq);
            System.out.println("isError=" + geoResult.isError());
            System.out.println("result=" + abbreviate(String.valueOf(geoResult.resultText()), 500));
            if (geoResult.isError()) {
                fail("maps_geo 调用失败，检查高德 key 是否有效、是否为 Web 服务类型");
            }

            // ---------- 步骤 2：DeepSeek 工具调用循环 ----------
            System.out.println("\n===== 步骤 2 DeepSeek 工具调用循环 =====");
            ChatModel model = OpenAiChatModel.builder()
                    .baseUrl(deepseekBaseUrl)
                    .apiKey(deepseekKey)
                    .modelName("deepseek-chat")
                    .temperature(0.2)
                    .timeout(Duration.ofSeconds(40))
                    .maxRetries(0) // 重试由业务侧显式控制
                    .logRequests(false)
                    .logResponses(false)
                    .build();

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(SystemMessage.from(
                    "你是出行助手。工具只能来自外部 MCP 清单。任务：查询指定地点的经纬度。"
                            + "必须先调用 maps_geo 工具获取坐标，然后只输出一个 JSON 对象，"
                            + "形如 {\"place\":\"...\",\"lng\":114.123456,\"lat\":30.123456}，"
                            + "不要输出任何其他文字、不要使用 markdown 代码块。"));
            messages.add(UserMessage.from("地点：武汉光谷广场"));

            for (int round = 1; round <= MAX_ROUNDS; round++) {
                System.out.println("--- 第 " + round + " 轮 ---");
                ChatResponse resp = model.chat(ChatRequest.builder()
                        .messages(messages)
                        .toolSpecifications(allowed)
                        .build());
                AiMessage ai = resp.aiMessage();

                if (ai.toolExecutionRequests() == null || ai.toolExecutionRequests().isEmpty()) {
                    System.out.println("模型最终输出：" + ai.text());
                    if (ai.text() == null || !ai.text().contains("lng")) {
                        fail("模型没有按约定输出含 lng/lat 的 JSON");
                    }
                    System.out.println("\n[PASS] 冒烟全部通过：MCP tools/list、maps_geo、DeepSeek 工具调用循环均正常");
                    return;
                }

                messages.add(ai);
                for (ToolExecutionRequest req : ai.toolExecutionRequests()) {
                    long start = System.currentTimeMillis();
                    ToolExecutionResult result = mcp.executeTool(req);
                    long cost = System.currentTimeMillis() - start;
                    System.out.println("工具调用: " + req.name() + " args=" + abbreviate(req.arguments(), 200)
                            + " 耗时=" + cost + "ms isError=" + result.isError()
                            + " 结果摘要=" + abbreviate(String.valueOf(result.resultText()), 200));
                    if (result.isError()) {
                        fail("工具执行出错：" + req.name());
                    }
                    messages.add(ToolExecutionResultMessage.from(req, String.valueOf(result.resultText())));
                }
            }
            fail("超过 " + MAX_ROUNDS + " 轮模型仍在调用工具，未产出最终回答");
        }
    }

    private static void requireEnv(String name, String value) {
        if (value == null || value.isBlank()) {
            System.err.println("[FAIL] 缺少环境变量 " + name + "，请先设置后再运行（不要把密钥写进代码）");
            System.exit(2);
        }
    }

    private static String abbreviate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private static void fail(String msg) {
        System.err.println("\n[FAIL] " + msg);
        System.exit(1);
    }
}
