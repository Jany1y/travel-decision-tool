package com.future.traveldecision.service;

import com.future.traveldecision.agent.AgentDecision;
import com.future.traveldecision.agent.AgentInput;
import com.future.traveldecision.agent.PlanDecisionAgent;
import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.dto.CompareReq;
import com.future.traveldecision.dto.CompareResp;
import com.future.traveldecision.dto.HistoryRow;
import com.future.traveldecision.dto.HistoryVO;
import com.future.traveldecision.entity.RoutePlan;
import com.future.traveldecision.entity.RouteRequest;
import com.future.traveldecision.exception.BizException;
import com.future.traveldecision.mapper.RoutePlanMapper;
import com.future.traveldecision.mapper.RouteRequestMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * PlanCompareService 单元测试（Mockito，不连数据库、不需要密钥）：
 *  - 比选成功：单事务写 1 条请求 + N 条方案，响应带主键；
 *  - 外部服务失败：抛 2001，请求/方案表不产生任何写入；
 *  - 出发时间早于当前时间、表单与自然语言都为空：直接 400，不调用 Agent；
 *  - 历史快照：多表连接结果按 requestId 聚合为请求 + 方案列表。
 */
class PlanCompareServiceTest {

    private PlanDecisionAgent decisionAgent;
    private RouteRequestMapper requestMapper;
    private RoutePlanMapper planMapper;
    private TransactionTemplate transactionTemplate;
    private PlanCompareService service;

    @BeforeEach
    void setUp() {
        decisionAgent = mock(PlanDecisionAgent.class);
        requestMapper = mock(RouteRequestMapper.class);
        planMapper = mock(RoutePlanMapper.class);
        transactionTemplate = mock(TransactionTemplate.class);

        // 让 TransactionTemplate.execute 直接执行回调（模拟事务内部逻辑）
        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        service = new PlanCompareService(decisionAgent, requestMapper, planMapper, transactionTemplate);
    }

    private AgentDecision sampleDecision() {
        return new AgentDecision(
                "光谷广场", new BigDecimal("114.4012341"), new BigDecimal("30.5067891"),
                "天河机场", new BigDecimal("114.1234561"), new BigDecimal("30.1234561"),
                LocalDateTime.now().plusDays(1),
                new AgentDecision.Weather("多云", new BigDecimal("12.5"), 20),
                List.of(
                        new AgentDecision.PlanItem("transit", 42000, 5400, 1, new BigDecimal("8.5"), "换乘少、票价低"),
                        new AgentDecision.PlanItem("driving", 40000, 3000, 0, null, "耗时最短")),
                "transit",
                "推荐公交，换乘少、票价低");
    }

    @Test
    void 比选成功_单事务写入1条请求与N条方案() {
        when(decisionAgent.decide(any(AgentInput.class))).thenReturn(sampleDecision());
        when(requestMapper.insert(any(RouteRequest.class))).thenAnswer(invocation -> {
            RouteRequest r = invocation.getArgument(0);
            r.setId(100L);
            return 1;
        });
        AtomicLong planId = new AtomicLong(200L);
        when(planMapper.insert(any(RoutePlan.class))).thenAnswer(invocation -> {
            RoutePlan p = invocation.getArgument(0);
            p.setId(planId.getAndIncrement());
            return 1;
        });

        LocalDateTime depart = LocalDateTime.now().plusDays(1).withNano(0);
        CompareReq req = new CompareReq("光谷广场", "天河机场", depart, null);
        CompareResp resp = service.compare(7L, req);

        // 响应字段
        assertEquals(100L, resp.requestId());
        assertEquals("光谷广场", resp.fromPlace());
        assertEquals("天河机场", resp.toPlace());
        assertEquals(depart, resp.departTime());
        assertEquals(2, resp.plans().size());
        assertEquals(200L, resp.plans().get(0).planId());
        assertEquals(201L, resp.plans().get(1).planId());
        assertEquals("transit", resp.recommendedMode());
        assertEquals("多云", resp.weather().weather());

        // 落库的请求实体：userId 来自登录态、经纬度保留 6 位、天气快照写入
        ArgumentCaptor<RouteRequest> reqCaptor = ArgumentCaptor.forClass(RouteRequest.class);
        verify(requestMapper, times(1)).insert(reqCaptor.capture());
        RouteRequest saved = reqCaptor.getValue();
        assertEquals(7L, saved.getUserId());
        assertEquals("光谷广场", saved.getFromPlace());
        assertEquals(0, new BigDecimal("114.401234").compareTo(saved.getFromLng()));
        assertEquals(0, new BigDecimal("30.506789").compareTo(saved.getFromLat()));
        assertEquals(0, new BigDecimal("114.123456").compareTo(saved.getToLng()));
        assertEquals(depart, saved.getDepartTime());
        assertEquals("多云", saved.getWeather());
        assertEquals(20, saved.getRainProb());

        // 两条方案都挂在同一请求下
        ArgumentCaptor<RoutePlan> planCaptor = ArgumentCaptor.forClass(RoutePlan.class);
        verify(planMapper, times(2)).insert(planCaptor.capture());
        assertEquals(100L, planCaptor.getAllValues().get(0).getRequestId());
        assertEquals("transit", planCaptor.getAllValues().get(0).getMode());
        assertEquals(0, new BigDecimal("8.50").compareTo(planCaptor.getAllValues().get(0).getFare()));
        assertNull(planCaptor.getAllValues().get(1).getFare());
    }

    @Test
    void 外部服务失败_返回2001且零落库() {
        when(decisionAgent.decide(any(AgentInput.class))).thenThrow(
                BizException.badGateway(ErrorCodes.EXTERNAL_UNAVAILABLE, "外部出行服务暂时不可用，请稍后再试"));

        CompareReq req = new CompareReq("光谷广场", "天河机场", LocalDateTime.now().plusDays(1), null);
        BizException e = assertThrows(BizException.class, () -> service.compare(7L, req));

        assertEquals(ErrorCodes.EXTERNAL_UNAVAILABLE, e.getCode());
        assertEquals(502, e.getHttpStatus());
        verifyNoInteractions(requestMapper, planMapper);
        verify(transactionTemplate, never()).execute(any());
    }

    @Test
    void 出发时间早于当前时间_直接400且不调用Agent() {
        CompareReq req = new CompareReq("光谷广场", "天河机场", LocalDateTime.now().minusHours(1), null);
        BizException e = assertThrows(BizException.class, () -> service.compare(7L, req));

        assertEquals(ErrorCodes.PARAM_INVALID, e.getCode());
        assertTrue(e.getMessage().contains("出发时间"));
        verifyNoInteractions(decisionAgent, requestMapper, planMapper);
    }

    @Test
    void 表单为空且无自然语言_直接400() {
        CompareReq req = new CompareReq("  ", null, null, " ");
        BizException e = assertThrows(BizException.class, () -> service.compare(7L, req));

        assertEquals(ErrorCodes.PARAM_INVALID, e.getCode());
        verifyNoInteractions(decisionAgent, requestMapper, planMapper);
    }

    @Test
    void 纯自然语言_使用Agent解析的起终点与时间落库() {
        LocalDateTime parsedTime = LocalDateTime.now().plusDays(2).withNano(0);
        AgentDecision decision = new AgentDecision(
                "武汉大学", new BigDecimal("114.361234"), new BigDecimal("30.541234"),
                "楚河汉街", new BigDecimal("114.271234"), new BigDecimal("30.561234"),
                parsedTime, null,
                List.of(new AgentDecision.PlanItem("walking", 3000, 2400, 0, null, "距离近")),
                "walking", "步行即可");
        when(decisionAgent.decide(any(AgentInput.class))).thenReturn(decision);
        when(requestMapper.insert(any(RouteRequest.class))).thenAnswer(invocation -> {
            ((RouteRequest) invocation.getArgument(0)).setId(300L);
            return 1;
        });
        when(planMapper.insert(any(RoutePlan.class))).thenAnswer(invocation -> {
            ((RoutePlan) invocation.getArgument(0)).setId(400L);
            return 1;
        });

        CompareReq req = new CompareReq(null, null, null, "明天下午从武汉大学去楚河汉街");
        CompareResp resp = service.compare(7L, req);

        assertEquals("武汉大学", resp.fromPlace());
        assertEquals("楚河汉街", resp.toPlace());
        assertEquals(parsedTime, resp.departTime());
        assertNull(resp.weather());
        assertEquals(1, resp.plans().size());
        assertEquals("walking", resp.plans().get(0).mode());
        verify(requestMapper, times(1)).insert(any(RouteRequest.class));
        verify(planMapper, times(1)).insert(any(RoutePlan.class));
    }

    @Test
    void 历史快照_按requestId聚合方案且limit被限制在1到20() {
        HistoryRow r1 = new HistoryRow();
        r1.setRequestId(1L);
        r1.setFromPlace("光谷广场");
        r1.setToPlace("天河机场");
        r1.setDepartTime(LocalDateTime.of(2026, 12, 23, 8, 0));
        r1.setWeather("多云");
        r1.setTemperature(new BigDecimal("12.5"));
        r1.setRainProb(20);
        r1.setCreatedAt(LocalDateTime.of(2026, 12, 22, 10, 0));
        r1.setPlanId(11L);
        r1.setMode("transit");
        r1.setDistanceM(42000);
        r1.setDurationS(5400);
        r1.setTransfers(1);
        r1.setFare(new BigDecimal("8.00"));
        r1.setReason("换乘少");

        HistoryRow r2 = new HistoryRow();
        r2.setRequestId(1L);
        r2.setFromPlace("光谷广场");
        r2.setToPlace("天河机场");
        r2.setPlanId(12L);
        r2.setMode("driving");
        r2.setDistanceM(40000);
        r2.setDurationS(3000);
        r2.setTransfers(0);

        when(requestMapper.selectHistoryByUser(eq(7L), anyInt())).thenReturn(List.of(r1, r2));

        List<HistoryVO> list = service.history(7L, 999);

        // limit 上限 20
        verify(requestMapper).selectHistoryByUser(7L, 20);
        assertEquals(1, list.size());
        assertEquals("光谷广场", list.get(0).fromPlace());
        assertEquals(2, list.get(0).plans().size());
        assertEquals("transit", list.get(0).plans().get(0).mode());
        assertEquals("driving", list.get(0).plans().get(1).mode());
    }
}
