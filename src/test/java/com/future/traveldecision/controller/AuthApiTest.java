package com.future.traveldecision.controller;

import com.future.traveldecision.common.SessionUser;
import com.future.traveldecision.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertNotNull;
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
}
