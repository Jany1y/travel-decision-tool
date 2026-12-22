package com.future.traveldecision.service;

import com.future.traveldecision.agent.AgentDecision;
import com.future.traveldecision.agent.AgentInput;
import com.future.traveldecision.agent.PlanDecisionAgent;
import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.dto.CompareReq;
import com.future.traveldecision.dto.CompareResp;
import com.future.traveldecision.dto.HistoryRow;
import com.future.traveldecision.dto.HistoryVO;
import com.future.traveldecision.dto.PlanVO;
import com.future.traveldecision.dto.WeatherVO;
import com.future.traveldecision.entity.RoutePlan;
import com.future.traveldecision.entity.RouteRequest;
import com.future.traveldecision.exception.BizException;
import com.future.traveldecision.mapper.RoutePlanMapper;
import com.future.traveldecision.mapper.RouteRequestMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 比选服务（接口 5 / 6）：
 *  - compare：校验参数 → 调 PlanDecisionAgent 获取真实数据 → 单事务写 route_request + route_plan；
 *      Agent 外部调用不在数据库事务内，事务只包住两次 INSERT，避免长事务占着连接；
 *      任一步失败整体回滚，不产生半成品数据。
 *  - history：查询本人最近 N 次查询快照（多表连接，见 RouteRequestMapper.xml）。
 */
@Service
public class PlanCompareService {

    private static final Logger log = LoggerFactory.getLogger(PlanCompareService.class);

    /** 单个请求最多 4 种方式（与 (request_id, mode) 唯一约束配合） */
    private static final int MAX_HISTORY_LIMIT = 20;

    private final PlanDecisionAgent decisionAgent;
    private final RouteRequestMapper requestMapper;
    private final RoutePlanMapper planMapper;
    private final TransactionTemplate transactionTemplate;

    public PlanCompareService(PlanDecisionAgent decisionAgent,
                              RouteRequestMapper requestMapper,
                              RoutePlanMapper planMapper,
                              TransactionTemplate transactionTemplate) {
        this.decisionAgent = decisionAgent;
        this.requestMapper = requestMapper;
        this.planMapper = planMapper;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * 方案比选并落库。
     *
     * @param userId 当前登录用户 ID（来自 Session，不信任前端传参）
     * @param req    表单字段与可选自然语言
     */
    public CompareResp compare(Long userId, CompareReq req) {
        String from = trimToNull(req.fromPlace());
        String to = trimToNull(req.toPlace());
        LocalDateTime depart = req.departTime();
        String text = trimToNull(req.text());

        boolean formComplete = from != null && to != null && depart != null;
        if (!formComplete && text == null) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, "请填写起点、终点和出发时间，或输入自然语言描述");
        }
        if (depart != null && !depart.isAfter(LocalDateTime.now())) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, "出发时间必须晚于当前时间");
        }

        // 表单完整时只把表单值传下去（text 仅作补充说明）；否则交给 Agent 解析自然语言
        AgentInput input = formComplete
                ? new AgentInput(from, to, depart, text)
                : new AgentInput(null, null, null, text);

        // 1. 调 Agent（含 MCP 工具调用 + 大模型 + JSON 校验）；失败直接抛异常，不写任何数据
        AgentDecision decision = decisionAgent.decide(input);

        // 2. 表单优先：表单完整时以用户输入的名称为准；纯自然语言使用 Agent 解析结果
        String finalFrom = formComplete ? from : trimToNull(decision.fromPlace());
        String finalTo = formComplete ? to : trimToNull(decision.toPlace());
        if (finalFrom == null || finalTo == null) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, "无法识别起点或终点，请使用表单补充");
        }
        if (finalFrom.length() > 100 || finalTo.length() > 100) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, "起点或终点名称不能超过 100 个字符");
        }
        LocalDateTime finalDepart = formComplete ? depart : decision.departTime();
        if (finalDepart == null) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, "无法识别出发时间，请使用表单补充");
        }
        if (!finalDepart.isAfter(LocalDateTime.now())) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, "出发时间必须晚于当前时间");
        }

        // 3. 组装请求实体（经纬度保留 6 位小数，与 DECIMAL(9,6) 对齐）
        RouteRequest request = new RouteRequest();
        request.setUserId(userId);
        request.setFromPlace(finalFrom);
        request.setFromLng(decision.fromLng().setScale(6, RoundingMode.HALF_UP));
        request.setFromLat(decision.fromLat().setScale(6, RoundingMode.HALF_UP));
        request.setToPlace(finalTo);
        request.setToLng(decision.toLng().setScale(6, RoundingMode.HALF_UP));
        request.setToLat(decision.toLat().setScale(6, RoundingMode.HALF_UP));
        request.setDepartTime(finalDepart);
        AgentDecision.Weather weather = decision.weather();
        if (weather != null) {
            request.setWeather(weather.weather());
            request.setTemperature(weather.temperature());
            request.setRainProb(weather.rainProb());
        }

        // 4. 单事务落库：route_request 一行 + route_plan 最多 4 行
        CompareResp resp = transactionTemplate.execute(status -> {
            requestMapper.insert(request);
            List<PlanVO> planVOs = new ArrayList<>();
            for (AgentDecision.PlanItem item : decision.plans()) {
                RoutePlan plan = new RoutePlan();
                plan.setRequestId(request.getId());
                plan.setMode(item.mode());
                plan.setDistanceM(item.distanceM());
                plan.setDurationS(item.durationS());
                plan.setTransfers(item.transfers());
                plan.setFare(item.fare());
                plan.setReason(clip(item.reason(), 200));
                planMapper.insert(plan);
                planVOs.add(new PlanVO(plan.getId(), plan.getMode(), plan.getDistanceM(),
                        plan.getDurationS(), plan.getTransfers(), plan.getFare(), plan.getReason()));
            }
            WeatherVO weatherVO = weather == null ? null
                    : new WeatherVO(weather.weather(), weather.temperature(), weather.rainProb());
            return new CompareResp(request.getId(), finalFrom, finalTo, finalDepart,
                    weatherVO, planVOs, decision.recommendedMode(), decision.summary());
        });
        log.info("比选落库完成 userId={} requestId={} plans={}",
                userId, request.getId(), decision.plans().size());
        return resp;
    }

    /**
     * 查询本人最近 limit 次查询快照（含方案列表），按创建时间倒序。
     */
    public List<HistoryVO> history(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_HISTORY_LIMIT));
        List<HistoryRow> rows = requestMapper.selectHistoryByUser(userId, safeLimit);

        // 多表连接结果是「请求 × 方案」的扁平行，这里按 requestId 聚合成一次查询 + 方案列表
        Map<Long, HistoryVO> byRequest = new LinkedHashMap<>();
        for (HistoryRow row : rows) {
            HistoryVO vo = byRequest.get(row.getRequestId());
            if (vo == null) {
                vo = new HistoryVO(row.getRequestId(), row.getFromPlace(), row.getToPlace(),
                        row.getDepartTime(), row.getWeather(), row.getTemperature(), row.getRainProb(),
                        row.getCreatedAt(), new ArrayList<>());
                byRequest.put(row.getRequestId(), vo);
            }
            if (row.getPlanId() != null) {
                vo.plans().add(new PlanVO(row.getPlanId(), row.getMode(), row.getDistanceM(),
                        row.getDurationS(), row.getTransfers(), row.getFare(), row.getReason()));
            }
        }
        return new ArrayList<>(byRequest.values());
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String clip(String s, int maxLen) {
        if (s == null) {
            return null;
        }
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
