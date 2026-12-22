package com.future.traveldecision.dto;

import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * 方案比选请求体（POST /api/plans/compare）：
 *  - 表单完整（fromPlace + toPlace + departTime）时按表单查询，text 作为补充说明；
 *  - 表单不完整但填写了 text 时，由 Agent 从自然语言解析起终点与出发时间；
 *  - 两者都不满足时由 Service 返回 400 中文提示。
 */
public record CompareReq(
        @Size(max = 100, message = "起点名称不能超过 100 个字符")
        String fromPlace,

        @Size(max = 100, message = "终点名称不能超过 100 个字符")
        String toPlace,

        /** 出发时间，格式 yyyy-MM-ddTHH:mm（前端 datetime-local 的原生格式） */
        LocalDateTime departTime,

        @Size(max = 300, message = "自然语言描述不能超过 300 个字符")
        String text
) {
}
