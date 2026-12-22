package com.future.traveldecision.agent;

import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.exception.BizException;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.service.tool.ToolExecutionResult;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * MCP 工具调用执行器：
 *  - 单次调用硬超时（默认 25 秒）；
 *  - 网络/超时类失败重试 1 次；
 *  - 每次调用打印结构化日志（轮次、工具名、脱敏参数、耗时、重试次数、结果摘要）；
 *  - maps_geo 失败直接终止整次比选；其他工具失败把错误文本回填给模型，由模型跳过该方式。
 */
@Component
public class McpToolInvoker {

    private static final Logger log = LoggerFactory.getLogger(McpToolInvoker.class);

    private static final String GEO_TOOL = "maps_geo";

    private final AgentClientFactory clientFactory;

    @Value("${app.mcp.tool-timeout-seconds:25}")
    private long timeoutSeconds;

    @Value("${app.mcp.tool-max-retries:1}")
    private int maxRetries;

    /** 工具调用线程池：daemon 线程，避免阻塞应用关闭 */
    private final ExecutorService executor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "mcp-tool-call");
        t.setDaemon(true);
        return t;
    });

    public McpToolInvoker(AgentClientFactory clientFactory) {
        this.clientFactory = clientFactory;
    }

    /**
     * 执行一次工具调用，返回给模型的结果文本。
     *
     * @param round 当前工具循环轮次（仅用于日志）
     * @param req   模型发起的工具调用请求（名称/参数来自外部 MCP tools/list）
     */
    public String invoke(int round, ToolExecutionRequest req) {
        // 客户端未配置时这里直接抛出 2001；放在重试之外避免无意义重试
        McpClient mcpClient = clientFactory.getMcpClient();
        int attempts = Math.max(0, maxRetries) + 1;
        Exception lastError = null;

        for (int attempt = 1; attempt <= attempts; attempt++) {
            long start = System.currentTimeMillis();
            try {
                ToolExecutionResult result = executeWithTimeout(mcpClient, req);
                long cost = System.currentTimeMillis() - start;
                boolean isError = result.isError();
                String text = result.resultText();
                log.info("MCP 工具调用 round={} tool={} args={} attempt={}/{} cost={}ms isError={} result={}",
                        round, req.name(), abbreviate(req.arguments(), 120), attempt, attempts, cost, isError, abbreviate(text, 200));

                if (isError || text == null || text.isBlank()) {
                    // 地理编码失败：没有坐标无法落库，整次比选失败（不重试，属于业务失败非网络抖动）
                    if (GEO_TOOL.equals(req.name())) {
                        throw BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "起点或终点地址解析失败，请检查地址是否正确");
                    }
                    // 其他工具：把失败信息回填给模型，由模型跳过该方式/忽略天气
                    return "工具调用失败或无结果：" + (text == null || text.isBlank() ? "空结果" : text);
                }
                return text;
            } catch (BizException e) {
                throw e;
            } catch (Exception e) {
                lastError = e;
                long cost = System.currentTimeMillis() - start;
                log.warn("MCP 工具调用失败 round={} tool={} attempt={}/{} cost={}ms error={}",
                        round, req.name(), attempt, attempts, cost, e.toString());
            }
        }

        log.error("MCP 工具调用重试后仍失败 round={} tool={} error={}", round, req.name(), String.valueOf(lastError));
        throw BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "外部出行服务暂时不可用，请稍后再试");
    }

    /** 用 Future.get 给阻塞式 MCP 调用加硬超时；超时后取消任务 */
    private ToolExecutionResult executeWithTimeout(McpClient mcpClient, ToolExecutionRequest req) throws Exception {
        Future<ToolExecutionResult> future = executor.submit(() -> mcpClient.executeTool(req));
        try {
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new IllegalStateException("MCP 工具调用超时（" + timeoutSeconds + "s）");
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("MCP 工具调用被中断");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception ex) {
                throw ex;
            }
            throw new IllegalStateException("MCP 工具调用异常: " + cause);
        }
    }

    private static String abbreviate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
