package com.future.traveldecision.agent;

import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.exception.BizException;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 出行决策 Agent（手写 function-calling 工具循环）：
 *  1) 从外部 MCP 的 tools/list 取真实工具清单（白名单过滤），不硬编码自建工具；
 *  2) 最多 5 轮工具调用；每轮把模型返回的 tool_calls 逐个交给 McpToolInvoker 执行并回填结果；
 *  3) 模型不再请求工具时得到最终 JSON，交给 AgentJsonValidator 校验；
 *  4) 校验失败带错误原因重问一次模型（≤1 次），仍失败返回 2002，绝不把脏数据交给落库层。
 */
@Component
public class PlanDecisionAgent {

    private static final Logger log = LoggerFactory.getLogger(PlanDecisionAgent.class);

    /** 允许暴露给模型的 MCP 工具白名单（名称以高德 MCP tools/list 实际返回为准） */
    private static final List<String> TOOL_WHITELIST = List.of(
            "maps_geo",
            "maps_weather",
            "maps_direction_transit_integrated",
            "maps_direction_driving",
            "maps_direction_bicycling",
            "maps_direction_walking");

    private static final String GEO_TOOL = "maps_geo";

    private final AgentClientFactory clientFactory;
    private final McpToolInvoker toolInvoker;
    private final AgentJsonValidator validator;

    @Value("${app.mcp.max-tool-rounds:5}")
    private int maxToolRounds;

    public PlanDecisionAgent(AgentClientFactory clientFactory,
                             McpToolInvoker toolInvoker,
                             AgentJsonValidator validator) {
        this.clientFactory = clientFactory;
        this.toolInvoker = toolInvoker;
        this.validator = validator;
    }

    /**
     * 执行一次出行方案比选（仅取数 + 生成结构化结果，不写数据库）。
     *
     * @throws BizException 2001 外部服务不可用 / 2002 输出不合法 / 1000 自然语言缺项
     */
    public AgentDecision decide(AgentInput input) {
        // 1. 取真实工具清单（工具只能来自外部 MCP tools/list）
        McpClient mcpClient = clientFactory.getMcpClient();
        List<ToolSpecification> allTools;
        try {
            allTools = mcpClient.listTools();
        } catch (Exception e) {
            log.error("获取 MCP 工具清单失败: {}", e.toString());
            throw BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "外部出行服务暂时不可用，请稍后再试");
        }
        List<String> allNames = allTools.stream().map(ToolSpecification::name).toList();
        log.info("MCP tools/list 返回 {} 个工具: {}", allTools.size(), allNames);

        List<ToolSpecification> allowedTools = allTools.stream()
                .filter(t -> TOOL_WHITELIST.contains(t.name()))
                .toList();
        List<String> allowedNames = allowedTools.stream().map(ToolSpecification::name).toList();
        log.info("白名单过滤后可用工具 {} 个: {}", allowedNames.size(), allowedNames);
        if (!allowedNames.contains(GEO_TOOL)) {
            log.error("MCP 工具清单缺少 {}，现有工具: {}", GEO_TOOL, allNames);
            throw BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "外部出行服务暂时不可用，请稍后再试");
        }

        // 2. 构造提示词
        ChatModel chatModel = clientFactory.getChatModel();
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from(PromptTemplates.systemPrompt(allowedNames)));
        messages.add(UserMessage.from(PromptTemplates.userPrompt(input)));

        // 3. 工具调用循环（最多 maxToolRounds 轮）
        int rounds = Math.max(1, maxToolRounds);
        for (int round = 1; round <= rounds; round++) {
            ChatResponse response = chat(chatModel, ChatRequest.builder()
                    .messages(messages)
                    .toolSpecifications(allowedTools)
                    .build());
            AiMessage ai = response.aiMessage();
            List<ToolExecutionRequest> requests = ai.toolExecutionRequests();

            if (requests == null || requests.isEmpty()) {
                // 模型给出最终回答：校验 JSON（失败重试 ≤1 次）
                return validateWithRetry(chatModel, messages, ai.text());
            }

            log.info("Agent 第 {}/{} 轮请求工具: {}", round, rounds,
                    requests.stream().map(ToolExecutionRequest::name).toList());
            messages.add(ai);
            for (ToolExecutionRequest req : requests) {
                String resultText = toolInvoker.invoke(round, req);
                messages.add(ToolExecutionResultMessage.from(req, resultText == null ? "" : resultText));
            }
        }

        log.warn("Agent 超过最大工具轮次 {} 仍未产出最终 JSON", rounds);
        throw BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "方案生成超时，请稍后重试");
    }

    /**
     * 校验模型最终输出；首次不合法时带错误原因重问一次（不带工具，要求直接输出 JSON）。
     * 第二次仍不合法抛 2002。
     */
    private AgentDecision validateWithRetry(ChatModel chatModel, List<ChatMessage> messages, String raw) {
        try {
            return validator.validate(raw);
        } catch (AgentOutputInvalidException first) {
            log.warn("Agent 输出校验失败，准备重试一次: {}", first.getMessage());
            messages.add(AiMessage.from(raw == null ? "" : raw));
            messages.add(UserMessage.from("上一次输出不符合要求：" + first.getMessage()
                    + "。请只输出符合契约的 JSON 对象，不要输出 markdown 代码块或任何解释文字。"));
            String secondRaw;
            try {
                ChatResponse retryResp = chatModel.chat(ChatRequest.builder().messages(messages).build());
                secondRaw = retryResp.aiMessage().text();
            } catch (BizException e) {
                throw e;
            } catch (Exception e) {
                log.error("Agent 校验重试调用大模型失败: {}", e.toString());
                throw BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "外部出行服务暂时不可用，请稍后再试");
            }
            try {
                return validator.validate(secondRaw);
            } catch (AgentOutputInvalidException second) {
                log.warn("Agent 输出重试后仍不合法: {}", second.getMessage());
                throw BizException.badGateway(ErrorCodes.AGENT_OUTPUT_INVALID, "方案解析失败，请稍后重试");
            }
        }
    }

    private ChatResponse chat(ChatModel model, ChatRequest request) {
        try {
            return model.chat(request);
        } catch (Exception e) {
            log.error("调用大模型失败: {}", e.toString());
            throw BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "外部出行服务暂时不可用，请稍后再试");
        }
    }
}
