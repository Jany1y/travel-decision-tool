package com.future.traveldecision.agent;

import java.time.LocalDateTime;

/**
 * Agent 输入：表单字段完整时传表单值；只填自然语言时表单字段为 null，由 Agent 解析。
 * text 为可选的补充说明（表单与自然语言同时存在时作为补充上下文）。
 */
public record AgentInput(String fromPlace, String toPlace, LocalDateTime departTime, String text) {

    /** 表单字段是否完整（起点、终点、出发时间都有） */
    public boolean hasForm() {
        return fromPlace != null && !fromPlace.isBlank()
                && toPlace != null && !toPlace.isBlank()
                && departTime != null;
    }
}
