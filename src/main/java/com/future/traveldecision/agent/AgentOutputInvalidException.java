package com.future.traveldecision.agent;

/**
 * Agent 最终输出不满足 JSON 契约（格式错误、字段缺失、越界等）。
 * PlanDecisionAgent 捕获它后会带错误原因重问一次模型（最多 1 次）。
 */
public class AgentOutputInvalidException extends RuntimeException {

    public AgentOutputInvalidException(String message) {
        super(message);
    }
}
