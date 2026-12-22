package com.future.traveldecision.service;

import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.dto.TripCreatedVO;
import com.future.traveldecision.dto.TripListVO;
import com.future.traveldecision.dto.TripRatingVO;
import com.future.traveldecision.dto.TripRow;
import com.future.traveldecision.entity.Trip;
import com.future.traveldecision.exception.BizException;
import com.future.traveldecision.mapper.TripMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 行程服务（D4 先实现接口 7「选定方案生成行程」；D5 的列表/完成/取消/评分继续加在本类）。
 * 归属规则：trips 表不存 user_id，必须沿 plan → request.user_id 校验方案归属。
 */
@Service
public class TripService {

    private static final Logger log = LoggerFactory.getLogger(TripService.class);

    /** 行程状态（与表默认值、CHECK 约束一致）：planned 已计划 / completed 已完成 / cancelled 已取消 */
    private static final String STATUS_PLANNED = "planned";
    private static final String STATUS_COMPLETED = "completed";
    private static final String STATUS_CANCELLED = "cancelled";
    /** 合法状态集合：列表筛选参数只接受这三个值 */
    private static final Set<String> VALID_STATUSES = Set.of(STATUS_PLANNED, STATUS_COMPLETED, STATUS_CANCELLED);

    private final TripMapper tripMapper;

    public TripService(TripMapper tripMapper) {
        this.tripMapper = tripMapper;
    }

    /**
     * 选定方案生成行程。
     * 1) 校验方案存在且属于当前用户（否则 404/1003，不泄露「方案存在但不属于你」）；
     * 2) 预检是否已生成行程（409/1201，给前端明确提示）；
     * 3) 插入时仍可能并发重复，由 plan_id 唯一约束兜底，捕获 DuplicateKeyException 同样转 409/1201。
     * 只做一条 INSERT，天然原子，不需要显式事务。
     *
     * @param userId 当前登录用户 ID（来自 Session，不信任前端传参）
     * @param planId 用户选定的方案 ID
     */
    public TripCreatedVO createTrip(Long userId, Long planId) {
        if (planId == null) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, "方案编号不能为空");
        }

        // 1. 归属校验：JOIN 查询，只能查到本人方案；查不到统一按 404 返回
        if (tripMapper.countOwnedPlan(planId, userId) == 0) {
            throw BizException.notFound(ErrorCodes.NOT_FOUND, "方案不存在或无权访问");
        }

        // 2. 重复选定预检（正常流程给出友好提示；极端并发由唯一约束兜底）
        if (tripMapper.countByPlanId(planId) > 0) {
            throw BizException.conflict(ErrorCodes.TRIP_EXISTS, "该方案已生成行程，请勿重复选定");
        }

        // 3. 插入行程，状态固定为 planned
        Trip trip = new Trip();
        trip.setPlanId(planId);
        trip.setStatus(STATUS_PLANNED);
        try {
            tripMapper.insert(trip);
        } catch (DuplicateKeyException e) {
            throw BizException.conflict(ErrorCodes.TRIP_EXISTS, "该方案已生成行程，请勿重复选定");
        }

        log.info("生成行程完成 userId={} planId={} tripId={}", userId, planId, trip.getId());
        return new TripCreatedVO(trip.getId(), trip.getStatus());
    }

    /**
     * 接口 8：查询当前用户的行程列表（可按状态筛选）。
     * status 为空或空白串时不过滤；非 planned/completed/cancelled 返回 400/1000。
     * 归属由 SQL 中的 JOIN（trips → route_plan → route_request）保证，只返回本人数据。
     *
     * @param userId 当前登录用户 ID（来自 Session）
     * @param status 可选状态筛选
     */
    public List<TripListVO> listTrips(Long userId, String status) {
        String normalized = trimToNull(status);
        if (normalized != null && !VALID_STATUSES.contains(normalized)) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, "行程状态不合法");
        }

        List<TripRow> rows = tripMapper.selectByUser(userId, normalized);
        List<TripListVO> list = new ArrayList<>(rows.size());
        for (TripRow r : rows) {
            list.add(new TripListVO(r.getTripId(), r.getFromPlace(), r.getToPlace(), r.getMode(),
                    r.getDistanceM(), r.getDurationS(), r.getTransfers(), r.getFare(), r.getReason(),
                    r.getStatus(), r.getRating(), r.getComment(), r.getDepartTime(), r.getCreatedAt()));
        }
        return list;
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    /**
     * 接口 9：完成行程（仅 planned → completed）。
     * 归属、状态校验与并发兜底见 {@link #transition}。
     *
     * @param userId 当前登录用户 ID（来自 Session）
     * @param tripId 行程 ID
     */
    public TripCreatedVO completeTrip(Long userId, Long tripId) {
        TripCreatedVO resp = transition(userId, tripId, STATUS_COMPLETED, "完成");
        log.info("完成行程 userId={} tripId={}", userId, tripId);
        return resp;
    }

    /**
     * 接口 10：取消行程（逻辑取消，仅 planned → cancelled，不物理删除，保留统计口径）。
     * 归属、状态校验与并发兜底见 {@link #transition}。
     *
     * @param userId 当前登录用户 ID（来自 Session）
     * @param tripId 行程 ID
     */
    public TripCreatedVO cancelTrip(Long userId, Long tripId) {
        TripCreatedVO resp = transition(userId, tripId, STATUS_CANCELLED, "取消");
        log.info("取消行程 userId={} tripId={}", userId, tripId);
        return resp;
    }

    /**
     * 行程终态迁移（planned → target）：完成/取消共用。
     * 1) 沿 trips → route_plan → route_request 查本人行程，查不到 404/1003（不区分不存在与越权）；
     * 2) 预检状态：仅 planned 可迁移，否则 409/1202；
     * 3) UPDATE 仍带「归属 + 原状态」条件，影响 0 行说明并发下状态已变，同样转 409/1202。
     */
    private TripCreatedVO transition(Long userId, Long tripId, String targetStatus, String action) {
        Trip trip = tripMapper.selectOwnedTrip(tripId, userId);
        if (trip == null) {
            throw BizException.notFound(ErrorCodes.NOT_FOUND, "行程不存在或无权访问");
        }
        if (!STATUS_PLANNED.equals(trip.getStatus())) {
            throw BizException.conflict(ErrorCodes.TRIP_STATUS_INVALID, "当前状态不允许" + action);
        }

        int rows = tripMapper.updateStatus(tripId, userId, STATUS_PLANNED, targetStatus);
        if (rows == 0) {
            throw BizException.conflict(ErrorCodes.TRIP_STATUS_INVALID, "当前状态不允许" + action);
        }
        return new TripCreatedVO(tripId, targetStatus);
    }

    /**
     * 接口 11：评分留言（仅 completed 且未评分，每行程仅一次）。
     * 1) 参数校验：评分必填 1–5；留言去首尾空格，空白视为无留言（存 NULL），不超过 500 字
     *    （Controller 已有 @Valid，这里兜底并方便 Service 单测直接覆盖）；
     * 2) 查本人行程，查不到 404/1003；
     * 3) 仅 completed 可评分（否则 409/1202）；已评分则 409/1203；
     * 4) UPDATE 带「归属 + status='completed' + rating IS NULL」条件，影响 0 行说明被并发评分，转 409/1203。
     *
     * @param userId  当前登录用户 ID（来自 Session）
     * @param tripId  行程 ID
     * @param rating  评分 1–5
     * @param comment 留言，可空
     */
    public TripRatingVO rateTrip(Long userId, Long tripId, Integer rating, String comment) {
        if (rating == null || rating < 1 || rating > 5) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, "评分必须为 1-5 星");
        }
        String normalizedComment = trimToNull(comment);
        if (normalizedComment != null && normalizedComment.length() > 500) {
            throw BizException.badRequest(ErrorCodes.PARAM_INVALID, "留言不能超过 500 字");
        }

        Trip trip = tripMapper.selectOwnedTrip(tripId, userId);
        if (trip == null) {
            throw BizException.notFound(ErrorCodes.NOT_FOUND, "行程不存在或无权访问");
        }
        if (!STATUS_COMPLETED.equals(trip.getStatus())) {
            throw BizException.conflict(ErrorCodes.TRIP_STATUS_INVALID, "仅已完成的行程可以评分");
        }
        if (trip.getRating() != null) {
            throw BizException.conflict(ErrorCodes.TRIP_ALREADY_RATED, "该行程已评分，请勿重复评分");
        }

        int rows = tripMapper.updateRating(tripId, userId, rating, normalizedComment);
        if (rows == 0) {
            // completed 是终态、状态不会回退，预检通过后影响 0 行只可能是被并发评分：rating IS NULL 条件兜底
            throw BizException.conflict(ErrorCodes.TRIP_ALREADY_RATED, "该行程已评分，请勿重复评分");
        }

        log.info("评分完成 userId={} tripId={} rating={}", userId, tripId, rating);
        return new TripRatingVO(tripId, rating, normalizedComment);
    }
}
