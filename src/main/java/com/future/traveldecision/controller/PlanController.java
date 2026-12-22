package com.future.traveldecision.controller;

import com.future.traveldecision.common.Result;
import com.future.traveldecision.common.SessionUser;
import com.future.traveldecision.dto.CompareReq;
import com.future.traveldecision.dto.CompareResp;
import com.future.traveldecision.dto.HistoryVO;
import com.future.traveldecision.service.PlanCompareService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 方案比选接口（接口 5 / 6）：
 *   POST /api/plans/compare   调 Agent 获取 4 种方式 + 天气，校验后单事务落库
 *   GET  /api/plans/history   本人最近 N 次查询快照（含方案，供降级演示/历史回看）
 * 登录校验由 AuthInterceptor 统一完成，这里直接从 Session 取当前用户 ID。
 */
@RestController
@RequestMapping("/api/plans")
public class PlanController {

    private final PlanCompareService planCompareService;

    public PlanController(PlanCompareService planCompareService) {
        this.planCompareService = planCompareService;
    }

    /** 接口 5：方案比选 */
    @PostMapping("/compare")
    public Result<CompareResp> compare(@Valid @RequestBody CompareReq req, HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionUser.SESSION_KEY);
        return Result.ok(planCompareService.compare(user.getUserId(), req));
    }

    /** 接口 6：历史查询快照（仅本人，limit 默认 10，服务层限制 1–20） */
    @GetMapping("/history")
    public Result<List<HistoryVO>> history(@RequestParam(defaultValue = "10") int limit, HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionUser.SESSION_KEY);
        return Result.ok(planCompareService.history(user.getUserId(), limit));
    }
}
