package com.future.traveldecision.common;

/**
 * 统一响应结构：{ code, message, data }。
 * code = 0 表示成功；非 0 为业务错误码（见 ErrorCodes），HTTP 状态由响应头表达。
 */
public record Result<T>(int code, String message, T data) {

    /** 成功且带数据 */
    public static <T> Result<T> ok(T data) {
        return new Result<>(ErrorCodes.OK, "ok", data);
    }

    /** 成功且无数据 */
    public static <T> Result<T> ok() {
        return new Result<>(ErrorCodes.OK, "ok", null);
    }

    /** 失败：只带错误码与中文提示，data 为 null */
    public static <T> Result<T> fail(int code, String message) {
        return new Result<>(code, message, null);
    }
}
