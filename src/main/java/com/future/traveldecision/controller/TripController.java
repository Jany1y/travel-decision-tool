package com.future.traveldecision.controller;

import com.future.traveldecision.common.Result;
import com.future.traveldecision.common.SessionUser;
import com.future.traveldecision.dto.CreateTripReq;
import com.future.traveldecision.dto.RateTripReq;
import com.future.traveldecision.dto.TripCreatedVO;
import com.future.traveldecision.dto.TripListVO;
import com.future.traveldecision.dto.TripRatingVO;
import com.future.traveldecision.service.TripService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 行程接口（D4 实现接口 7；D5 继续加接口 8–11）：
 *   POST /api/trips   选定方案生成行程（planned）
 *   GET  /api/trips   我的行程列表（可按 status 筛选）
 * 登录校验由 AuthInterceptor 统一完成，当前用户 ID 只从 Session 取。
 */
@RestController
@RequestMapping("/api/trips")
public class TripController {

    private final TripService tripService;

    public TripController(TripService tripService) {
        this.tripService = tripService;
    }

    /** 接口 7：选定方案生成行程 */
    @PostMapping
    public Result<TripCreatedVO> create(@Valid @RequestBody CreateTripReq req, HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionUser.SESSION_KEY);
        return Result.ok(tripService.createTrip(user.getUserId(), req.planId()));
    }

    /** 接口 8：我的行程列表（status 可选，为空返回全部） */
    @GetMapping
    public Result<List<TripListVO>> list(@RequestParam(required = false) String status, HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionUser.SESSION_KEY);
        return Result.ok(tripService.listTrips(user.getUserId(), status));
    }

    /** 接口 9：完成行程（planned → completed） */
    @PatchMapping("/{id}/complete")
    public Result<TripCreatedVO> complete(@PathVariable Long id, HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionUser.SESSION_KEY);
        return Result.ok(tripService.completeTrip(user.getUserId(), id));
    }

    /** 接口 10：取消行程（逻辑取消，planned → cancelled，不物理删除） */
    @DeleteMapping("/{id}")
    public Result<TripCreatedVO> cancel(@PathVariable Long id, HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionUser.SESSION_KEY);
        return Result.ok(tripService.cancelTrip(user.getUserId(), id));
    }

    /** 接口 11：评分留言（仅 completed 且未评分） */
    @PostMapping("/{id}/rating")
    public Result<TripRatingVO> rate(@PathVariable Long id, @Valid @RequestBody RateTripReq req, HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionUser.SESSION_KEY);
        return Result.ok(tripService.rateTrip(user.getUserId(), id, req.rating(), req.comment()));
    }
}
