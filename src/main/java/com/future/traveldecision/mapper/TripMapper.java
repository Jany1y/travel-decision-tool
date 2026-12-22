package com.future.traveldecision.mapper;

import com.future.traveldecision.dto.TripRow;
import com.future.traveldecision.entity.Trip;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 行程表数据访问：
 *  - countOwnedPlan：沿 plan → request 链路校验方案归属（JOIN route_request，只认当前用户）；
 *  - countByPlanId：查该方案是否已生成过行程（友好提示，并发兜底仍靠 uk_trip_plan 唯一约束）；
 *  - insert：新增行程并回填自增主键。
 * D5 的行程列表（多表 JOIN）与状态更新 SQL 将放到 mapper/TripMapper.xml。
 */
@Mapper
public interface TripMapper {

    /**
     * 统计方案是否属于当前用户：route_plan JOIN route_request，要求 request.user_id = userId。
     * 返回 1 表示本人方案，0 表示方案不存在或属于其他用户（统一按 404 处理，不区分两种情况）。
     */
    @Select("SELECT COUNT(*) FROM route_plan p "
            + "JOIN route_request r ON r.id = p.request_id "
            + "WHERE p.id = #{planId} AND r.user_id = #{userId}")
    int countOwnedPlan(@Param("planId") Long planId, @Param("userId") Long userId);

    /** 查询某方案已生成的行程数：用于重复选定时的友好提示（0 或 1） */
    @Select("SELECT COUNT(*) FROM trips WHERE plan_id = #{planId}")
    int countByPlanId(@Param("planId") Long planId);

    /** 新增一条行程（初始状态 planned），插入后把自增主键回填到 trip.id */
    @Insert("INSERT INTO trips (plan_id, status) VALUES (#{planId}, #{status})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Trip trip);

    /**
     * 查询当前用户的行程列表（多表 JOIN：trips ⋈ route_plan ⋈ route_request），
     * 按行程创建时间倒序；status 为 null 时不过滤状态。SQL 见 mapper/TripMapper.xml。
     */
    List<TripRow> selectByUser(@Param("userId") Long userId, @Param("status") String status);

    /**
     * 查询单条行程并校验归属（trips ⋈ route_plan ⋈ route_request，要求 r.user_id = userId）。
     * 查不到（不存在或属于他人）返回 null，统一按 404 处理。SQL 见 mapper/TripMapper.xml。
     */
    Trip selectOwnedTrip(@Param("tripId") Long tripId, @Param("userId") Long userId);

    /**
     * 按「归属 + 当前状态」条件更新行程状态（仅 planned→completed / planned→cancelled）。
     * 返回影响行数：0 表示行程不存在/非本人/状态已被并发改变，调用方按情况转 404 或 409。
     * SQL 见 mapper/TripMapper.xml。
     */
    int updateStatus(@Param("id") Long id, @Param("userId") Long userId,
                     @Param("fromStatus") String fromStatus, @Param("toStatus") String toStatus);

    /**
     * 写入评分与留言（带归属 + 状态 + 未评分条件的 UPDATE）：
     * WHERE 同时限制 id、当前登录用户归属、status='completed'、rating IS NULL。
     * 返回影响行数：completed 为终态，预检通过后影响 0 行只可能是被并发评分，调用方转 409/1203。
     * SQL 见 mapper/TripMapper.xml。
     */
    int updateRating(@Param("id") Long id, @Param("userId") Long userId,
                     @Param("rating") Integer rating, @Param("comment") String comment);

    /**
     * 多条件 WHERE 2（课程必需 SQL 落点，报告/演示用，当前接口未直接调用）：
     * 查询某用户「已完成且评分 >= minRating」的优质行程。
     * 条件：r.user_id + t.status='completed' + t.rating >= minRating（需要日期范围时可再加 created_at BETWEEN）。
     * SQL 见 mapper/TripMapper.xml。
     */
    List<Trip> selectGoodCompleted(@Param("userId") Long userId, @Param("minRating") int minRating);
}
