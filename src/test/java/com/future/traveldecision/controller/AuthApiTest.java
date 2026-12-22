package com.future.traveldecision.controller;

import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.common.SessionUser;
import com.future.traveldecision.exception.BizException;
import com.future.traveldecision.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 接口切片测试（@WebMvcTest）：只加载 Spring MVC 切片，不连数据库、不需要密钥。
 * 验证：拦截器 401/403、@Valid 校验、统一 Result 结构、注册成功写 Session。
 */
@WebMvcTest(AuthController.class)
class AuthApiTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @Test
    void 未登录访问me_返回401与业务码1001() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1001))
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void 普通用户访问admin接口_返回403与业务码1002() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionUser.SESSION_KEY, new SessionUser(2L, "zhanghao", "user"));

        mockMvc.perform(get("/api/admin/anything").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1002));
    }

    @Test
    void 登录参数为空_返回400与中文校验提示() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1000))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void 注册密码过短_返回400与校验提示() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"newuser\",\"password\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1000))
                .andExpect(jsonPath("$.message").value("密码长度需为 6-50 位"));
    }

    @Test
    void 注册成功_返回用户信息并写入Session() throws Exception {
        when(authService.register(any())).thenReturn(new SessionUser(9L, "newuser", "user"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"newuser\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(9))
                .andExpect(jsonPath("$.data.username").value("newuser"))
                .andExpect(jsonPath("$.data.role").value("user"))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(result -> {
                    // 注册成功应写入 Session，供后续登录态使用
                    MockHttpSession s = (MockHttpSession) result.getRequest().getSession(false);
                    assertNotNull(s, "应已创建 Session");
                    assertNotNull(s.getAttribute(SessionUser.SESSION_KEY), "注册成功后应自动登录");
                });
    }

    @Test
    void 登录成功_返回用户信息并写入Session() throws Exception {
        when(authService.login(any())).thenReturn(new SessionUser(2L, "zhanghao", "user"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"zhanghao\",\"password\":\"user123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(2))
                .andExpect(jsonPath("$.data.username").value("zhanghao"))
                .andExpect(jsonPath("$.data.role").value("user"))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(result -> {
                    MockHttpSession s = (MockHttpSession) result.getRequest().getSession(false);
                    assertNotNull(s, "登录成功应写入 Session");
                    assertNotNull(s.getAttribute(SessionUser.SESSION_KEY), "Session 应包含登录态");
                });
    }

    @Test
    void 登录失败_返回400与业务码1102() throws Exception {
        when(authService.login(any()))
                .thenThrow(BizException.badRequest(ErrorCodes.LOGIN_FAILED, "用户名或密码错误"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"zhanghao\",\"password\":\"wrong-pass\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1102))
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test
    void 注册重名_返回409与业务码1101() throws Exception {
        when(authService.register(any()))
                .thenThrow(BizException.conflict(ErrorCodes.USERNAME_EXISTS, "用户名已存在，请更换"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"zhanghao\",\"password\":\"secret123\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(1101))
                .andExpect(jsonPath("$.message").value("用户名已存在，请更换"));
    }

    @Test
    void 注册时前端传入role为admin_角色仍固定user() throws Exception {
        // RegisterReq 不接收 role 字段（Jackson 忽略未知字段），即使请求体带 role 也不影响结果
        when(authService.register(any())).thenReturn(new SessionUser(9L, "newuser", "user"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"newuser\",\"password\":\"secret123\",\"role\":\"admin\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.role").value("user"));
    }

    @Test
    void 当前登录用户_返回Session中的用户信息且不含密码() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionUser.SESSION_KEY, new SessionUser(2L, "zhanghao", "user"));

        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(2))
                .andExpect(jsonPath("$.data.username").value("zhanghao"))
                .andExpect(jsonPath("$.data.role").value("user"))
                .andExpect(jsonPath("$.data.password").doesNotExist());
    }

    @Test
    void 登出_使Session立即失效() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionUser.SESSION_KEY, new SessionUser(2L, "zhanghao", "user"));

        mockMvc.perform(post("/api/auth/logout").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(result -> assertThrows(IllegalStateException.class,
                        () -> session.getAttribute(SessionUser.SESSION_KEY)));

        // 登出后再访问需要登录的接口应返回 401
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    void 请求体不是合法JSON_返回400与统一提示() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1000))
                .andExpect(jsonPath("$.message").value("请求体格式不正确"));
    }

    @Test
    void 访问不存在的接口_返回404与业务码1003() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionUser.SESSION_KEY, new SessionUser(2L, "zhanghao", "user"));

        mockMvc.perform(get("/api/not-exist").session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    void 管理员会话访问admin路径_通过角色校验而非403() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionUser.SESSION_KEY, new SessionUser(1L, "admin", "admin"));

        // D5 管理员接口尚未实现，因此处理链最后落到「资源不存在」404；关键是未被拦截器 403 拒绝
        mockMvc.perform(get("/api/admin/anything").session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(1003));
    }
}
