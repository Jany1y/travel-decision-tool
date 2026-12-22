package com.future.traveldecision.agent;

import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.exception.BizException;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Agent 外部客户端工厂：懒加载 DeepSeek ChatModel 与高德 MCP 客户端。
 *
 * 设计要点：
 *  1) 密钥只从环境变量（application.yml 的占位符）读取，日志不打印密钥与含 key 的 URL；
 *  2) 懒加载：即使未配置 AMAP_KEY / DEEPSEEK_API_KEY，应用也能正常启动（账号等功能可用），
 *     只有真正调用比选接口时才返回「外部出行服务暂时不可用」；
 *  3) 客户端在应用关闭时统一 close，避免 MCP 会话/线程泄漏。
 */
@Component
public class AgentClientFactory {

    private static final Logger log = LoggerFactory.getLogger(AgentClientFactory.class);

    /** DeepSeek OpenAI 兼容接口地址（.../v1） */
    @Value("${app.ai.base-url:https://api.deepseek.com/v1}")
    private String aiBaseUrl;

    @Value("${app.ai.api-key:}")
    private String aiApiKey;

    @Value("${app.ai.model:deepseek-chat}")
    private String aiModel;

    @Value("${app.ai.temperature:0.2}")
    private double aiTemperature;

    @Value("${app.ai.timeout-seconds:40}")
    private long aiTimeoutSeconds;

    /** 高德 MCP 完整地址；为空时用 amapKey 拼 https://mcp.amap.com/mcp?key=... */
    @Value("${app.mcp.amap-url:}")
    private String amapUrl;

    @Value("${app.mcp.amap-key:}")
    private String amapKey;

    @Value("${app.mcp.tool-timeout-seconds:25}")
    private long toolTimeoutSeconds;

    private volatile ChatModel chatModel;
    private volatile McpClient mcpClient;

    /** 获取（懒加载）DeepSeek 对话模型；未配置 key 时抛业务异常 2001 */
    public ChatModel getChatModel() {
        ChatModel local = chatModel;
        if (local == null) {
            synchronized (this) {
                local = chatModel;
                if (local == null) {
                    if (isBlank(aiApiKey)) {
                        log.error("未配置 DEEPSEEK_API_KEY，无法调用大模型");
                        throw BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "外部出行服务暂时不可用，请稍后再试");
                    }
                    local = OpenAiChatModel.builder()
                            .baseUrl(aiBaseUrl)
                            .apiKey(aiApiKey)
                            .modelName(aiModel)
                            .temperature(aiTemperature)
                            .timeout(Duration.ofSeconds(aiTimeoutSeconds))
                            // 重试由业务侧显式控制（工具超时重试 1 次、JSON 校验重试 1 次）
                            .maxRetries(0)
                            .logRequests(false)
                            .logResponses(false)
                            .build();
                    chatModel = local;
                }
            }
        }
        return local;
    }

    /** 获取（懒加载）高德 MCP 客户端；未配置 key 或地址时抛业务异常 2001 */
    public McpClient getMcpClient() {
        McpClient local = mcpClient;
        if (local == null) {
            synchronized (this) {
                local = mcpClient;
                if (local == null) {
                    String url = resolveAmapUrl();
                    if (url == null) {
                        log.error("未配置 AMAP_KEY 或 app.mcp.amap-url，无法连接高德 MCP");
                        throw BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "外部出行服务暂时不可用，请稍后再试");
                    }
                    StreamableHttpMcpTransport transport = StreamableHttpMcpTransport.builder()
                            .url(url)
                            .timeout(Duration.ofSeconds(toolTimeoutSeconds))
                            // 传输层请求日志会打印含 key 的 URL，必须关闭
                            .logRequests(false)
                            .logResponses(false)
                            .build();
                    local = new DefaultMcpClient.Builder()
                            .key("amap")
                            .transport(transport)
                            .toolExecutionTimeout(Duration.ofSeconds(toolTimeoutSeconds))
                            .build();
                    mcpClient = local;
                }
            }
        }
        return local;
    }

    /** 解析高德 MCP 地址：优先 app.mcp.amap-url，否则用 AMAP_KEY 拼接；都没有返回 null */
    private String resolveAmapUrl() {
        if (!isBlank(amapUrl)) {
            return amapUrl.trim();
        }
        if (!isBlank(amapKey)) {
            return "https://mcp.amap.com/mcp?key=" + amapKey.trim();
        }
        return null;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /** 应用关闭时释放 MCP 客户端资源 */
    @PreDestroy
    public void shutdown() {
        McpClient local = mcpClient;
        if (local != null) {
            try {
                local.close();
            } catch (Exception e) {
                log.warn("关闭 MCP 客户端时出现异常: {}", e.toString());
            }
            mcpClient = null;
        }
    }
}
