package com.future.traveldecision.exception;

/**
 * 业务异常：携带业务码与 HTTP 状态，由 GlobalExceptionHandler 统一转成 Result。
 */
public class BizException extends RuntimeException {

    /** 业务错误码（ErrorCodes 常量） */
    private final int code;
    /** HTTP 状态码 */
    private final int httpStatus;

    public BizException(int httpStatus, int code, String message) {
        super(message);
        this.httpStatus = httpStatus;
        this.code = code;
    }

    /** 参数或业务规则不合法：400 */
    public static BizException badRequest(int code, String message) {
        return new BizException(400, code, message);
    }

    /** 与现有数据冲突：409（如用户名已存在、重复选定） */
    public static BizException conflict(int code, String message) {
        return new BizException(409, code, message);
    }

    /** 资源不存在或非本人：404 */
    public static BizException notFound(int code, String message) {
        return new BizException(404, code, message);
    }

    /** 外部服务（MCP / LLM）不可用或响应异常：502 */
    public static BizException badGateway(int code, String message) {
        return new BizException(502, code, message);
    }

    public int getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
