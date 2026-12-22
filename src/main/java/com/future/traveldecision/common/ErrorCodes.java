package com.future.traveldecision.common;

/**
 * 业务错误码（与 docs/Architecture.md §9 异常处理表一致）。
 * 1xxx：通用业务；11xx：账号相关；2xxx：外部服务/Agent。
 */
public final class ErrorCodes {

    /** 成功 */
    public static final int OK = 0;

    /** 参数不合法（HTTP 400） */
    public static final int PARAM_INVALID = 1000;
    /** 未登录（HTTP 401），前端跳转 login.html */
    public static final int UNAUTHORIZED = 1001;
    /** 无权限（HTTP 403） */
    public static final int FORBIDDEN = 1002;
    /** 资源不存在或无权访问（HTTP 404） */
    public static final int NOT_FOUND = 1003;

    /** 用户名已存在（HTTP 409） */
    public static final int USERNAME_EXISTS = 1101;
    /** 用户名或密码错误（HTTP 400，登录失败不返回 401 以免触发前端跳登录） */
    public static final int LOGIN_FAILED = 1102;

    /** 该方案已生成行程，不可重复选定（HTTP 409，D4 接口 7） */
    public static final int TRIP_EXISTS = 1201;
    /** 行程当前状态不允许该操作：重复完成、取消已完成/已取消行程、对未完成行程评分（HTTP 409，D5 接口 9–11） */
    public static final int TRIP_STATUS_INVALID = 1202;
    /** 行程已评分，不可重复评分（HTTP 409，D5 接口 11） */
    public static final int TRIP_ALREADY_RATED = 1203;

    /** 外部 MCP / LLM 不可用（HTTP 502/504） */
    public static final int EXTERNAL_UNAVAILABLE = 2001;
    /** Agent 输出不合法（HTTP 502） */
    public static final int AGENT_OUTPUT_INVALID = 2002;

    /** 未知异常（HTTP 500） */
    public static final int SYSTEM_ERROR = 9999;

    private ErrorCodes() {
    }
}
