package com.future.traveldecision.exception;

import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.common.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理：所有异常统一返回 Result（{code, message, data}），不向页面暴露堆栈。
 * 错误码与 HTTP 状态对照见 docs/Architecture.md §9。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 业务异常：按异常自带的 HTTP 状态与业务码返回 */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<Result<Void>> handleBiz(BizException e) {
        log.info("业务异常: http={} code={} message={}", e.getHttpStatus(), e.getCode(), e.getMessage());
        return ResponseEntity.status(e.getHttpStatus())
                .body(Result.fail(e.getCode(), e.getMessage()));
    }

    /** @Valid 校验失败：取第一条字段错误信息返回，HTTP 400 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleValid(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .findFirst()
                .orElse("参数不合法");
        return ResponseEntity.badRequest()
                .body(Result.fail(ErrorCodes.PARAM_INVALID, message));
    }

    /** 请求体不是合法 JSON 或字段类型不匹配 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> handleUnreadable(HttpMessageNotReadableException e) {
        return ResponseEntity.badRequest()
                .body(Result.fail(ErrorCodes.PARAM_INVALID, "请求体格式不正确"));
    }

    /** 路径变量或查询参数类型不匹配（如 /api/trips/abc/complete 的 id 不是数字）：HTTP 400 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return ResponseEntity.badRequest()
                .body(Result.fail(ErrorCodes.PARAM_INVALID, "请求参数格式不正确"));
    }

    /** 访问不存在的静态资源/接口：统一 404 JSON，而不是 Whitelabel 错误页 */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Result<Void>> handleNotFound(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.fail(ErrorCodes.NOT_FOUND, "资源不存在"));
    }

    /** 兜底：未知异常记日志（含堆栈），返回 500 + 9999，不暴露内部细节 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnknown(Exception e) {
        log.error("系统异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.fail(ErrorCodes.SYSTEM_ERROR, "系统繁忙，请稍后再试"));
    }
}
