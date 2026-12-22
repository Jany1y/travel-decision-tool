package com.future.traveldecision.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.common.Result;
import com.future.traveldecision.common.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 登录与角色拦截器（同时承担 Admin 校验）：
 *   - 拦截 /api/**（登录、注册在 WebConfig 中放行）；
 *   - 无 Session 登录态 → HTTP 401 + code 1001，前端收到后跳 login.html；
 *   - /api/admin/** 且角色不是 admin → HTTP 403 + code 1002。
 * 静态页面不拦截，由页面脚本调 /api/auth/me 自行判断跳转。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final ObjectMapper objectMapper;

    public AuthInterceptor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 放行 CORS 预检请求（同源部署用不到，但避免以后跨域调试时被拦）
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }

        // 取已有 Session（不新建），避免未登录请求产生空会话
        HttpSession session = request.getSession(false);
        SessionUser user = session == null ? null : (SessionUser) session.getAttribute(SessionUser.SESSION_KEY);

        if (user == null) {
            writeJson(response, 401, ErrorCodes.UNAUTHORIZED, "请先登录");
            return false;
        }

        // 管理员接口：路径以 /api/admin/ 开头时必须 role = admin
        String uri = request.getRequestURI();
        if (uri.startsWith("/api/admin") && !user.isAdmin()) {
            writeJson(response, 403, ErrorCodes.FORBIDDEN, "无权限访问管理员接口");
            return false;
        }
        return true;
    }

    /** 直接写 JSON 响应，不走 Controller，保证 401/403 也是统一结构 */
    private void writeJson(HttpServletResponse response, int status, int code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.fail(code, message)));
    }
}
