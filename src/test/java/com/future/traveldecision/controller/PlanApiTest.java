package com.future.traveldecision.controller;

import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.common.SessionUser;
import com.future.traveldecision.dto.CompareResp;
import com.future.traveldecision.dto.HistoryVO;
import com.future.traveldecision.dto.PlanVO;
import com.future.traveldecision.dto.WeatherVO;
import com.future.traveldecision.exception.BizException;
import com.future.traveldecision.service.PlanCompareService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 方案接口切片测试（@WebMvcTest）：不连数据库、不调用真实 MCP / DeepSeek。
 * 验证：未登录 401、参数校验 400、成功 200 与统一 Result 结构、登录用户 ID 取自 Session。
 */
@WebMvcTest(PlanController.class)
class PlanApiTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlanCompareService planCompareService;

    private MockHttpSession loginSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionUser.SESSION_KEY, new SessionUser(2L, "zhanghao", "user"));
        return session;
    }

    @Test
    void 未登录调用比选_返回401与1001() throws Exception {
        mockMvc.perform(post("/api/plans/compare")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromPlace\":\"光谷广场\",\"toPlace\":\"天河机场\",\"departTime\":\"2026-12-23T08:00\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1001));
        verifyNoInteractions(planCompareService);
    }

    @Test
    void 比选成功_返回请求ID方案列表与推荐方式() throws Exception {
        LocalDateTime depart = LocalDateTime.of(2026, 12, 23, 8, 0);
        CompareResp resp = new CompareResp(
                100L, "光谷广场", "天河机场", depart,
                new WeatherVO("多云", new BigDecimal("12.5"), 20),
                List.of(new PlanVO(200L, "transit", 42000, 5400, 1, new BigDecimal("8.00"), "换乘少")),
                "transit", "推荐公交");
        when(planCompareService.compare(eq(2L), any())).thenReturn(resp);

        mockMvc.perform(post("/api/plans/compare").session(loginSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromPlace\":\"光谷广场\",\"toPlace\":\"天河机场\",\"departTime\":\"2026-12-23T08:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.requestId").value(100))
                .andExpect(jsonPath("$.data.fromPlace").value("光谷广场"))
                .andExpect(jsonPath("$.data.plans[0].planId").value(200))
                .andExpect(jsonPath("$.data.plans[0].mode").value("transit"))
                .andExpect(jsonPath("$.data.recommendedMode").value("transit"))
                .andExpect(jsonPath("$.data.weather.weather").value("多云"));

        // 用户 ID 必须取自 Session（登录态），而不是请求体
        verify(planCompareService).compare(eq(2L), any());
    }

    @Test
    void 自然语言超过300字_返回400参数校验错误() throws Exception {
        String longText = "从".repeat(301);
        mockMvc.perform(post("/api/plans/compare").session(loginSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"" + longText + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1000))
                .andExpect(jsonPath("$.message").value("自然语言描述不能超过 300 个字符"));
        verifyNoInteractions(planCompareService);
    }

    @Test
    void 历史快照_返回本人查询列表() throws Exception {
        HistoryVO vo = new HistoryVO(100L, "光谷广场", "天河机场",
                LocalDateTime.of(2026, 12, 23, 8, 0), "多云", new BigDecimal("12.5"), 20,
                LocalDateTime.of(2026, 12, 22, 10, 0),
                List.of(new PlanVO(200L, "transit", 42000, 5400, 1, new BigDecimal("8.00"), "换乘少")));
        when(planCompareService.history(2L, 10)).thenReturn(List.of(vo));

        mockMvc.perform(get("/api/plans/history").session(loginSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].requestId").value(100))
                .andExpect(jsonPath("$.data[0].plans[0].mode").value("transit"));
    }

    @Test
    void 历史快照_支持limit参数并原样透传给服务层() throws Exception {
        when(planCompareService.history(2L, 5)).thenReturn(List.of());

        mockMvc.perform(get("/api/plans/history?limit=5").session(loginSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());

        verify(planCompareService).history(2L, 5);
    }

    @Test
    void 比选参数非法_返回400与业务码1000() throws Exception {
        when(planCompareService.compare(eq(2L), any()))
                .thenThrow(BizException.badRequest(ErrorCodes.PARAM_INVALID, "出发时间必须晚于当前时间"));

        mockMvc.perform(post("/api/plans/compare").session(loginSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromPlace\":\"光谷广场\",\"toPlace\":\"天河机场\",\"departTime\":\"2020-01-01T08:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1000))
                .andExpect(jsonPath("$.message").value("出发时间必须晚于当前时间"));
    }

    @Test
    void 比选外部服务不可用_返回502与业务码2001() throws Exception {
        when(planCompareService.compare(eq(2L), any()))
                .thenThrow(BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "外部出行服务暂时不可用，请稍后再试"));

        mockMvc.perform(post("/api/plans/compare").session(loginSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromPlace\":\"光谷广场\",\"toPlace\":\"天河机场\",\"departTime\":\"2099-01-01T08:00\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value(2001))
                .andExpect(jsonPath("$.message").value("外部出行服务暂时不可用，请稍后再试"));
    }

    @Test
    void Agent输出两次非法_返回502与业务码2002() throws Exception {
        when(planCompareService.compare(eq(2L), any()))
                .thenThrow(BizException.badGateway(ErrorCodes.AGENT_OUTPUT_INVALID, "方案解析失败，请稍后重试"));

        mockMvc.perform(post("/api/plans/compare").session(loginSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromPlace\":\"光谷广场\",\"toPlace\":\"天河机场\",\"departTime\":\"2099-01-01T08:00\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value(2002))
                .andExpect(jsonPath("$.message").value("方案解析失败，请稍后重试"));
    }

    @Test
    void 比选请求体不是合法JSON_返回400与统一提示() throws Exception {
        mockMvc.perform(post("/api/plans/compare").session(loginSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1000))
                .andExpect(jsonPath("$.message").value("请求体格式不正确"));
        verifyNoInteractions(planCompareService);
    }
}
