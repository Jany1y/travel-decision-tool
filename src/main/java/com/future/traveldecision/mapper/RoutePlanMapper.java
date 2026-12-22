package com.future.traveldecision.mapper;

import com.future.traveldecision.entity.RoutePlan;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 路线方案表数据访问：
 *  - insert：插入方案并回填自增主键（后续生成行程需要 planId）；
 *  - countFastTransit：多条件 WHERE 1（课程必需 SQL 落点，报告/演示用）。
 */
@Mapper
public interface RoutePlanMapper {

    /** 新增一条方案，插入后把自增主键回填到 plan.id */
    @Insert("INSERT INTO route_plan (request_id, mode, distance_m, duration_s, transfers, fare, reason) "
            + "VALUES (#{requestId}, #{mode}, #{distanceM}, #{durationS}, #{transfers}, #{fare}, #{reason})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(RoutePlan plan);

    /**
     * 多条件 WHERE 1（课程必需 SQL 落点，报告/演示用，当前接口未直接调用）：
     * 统计某次查询中「公交、耗时不超过 maxDuration 秒、换乘不超过 maxTransfers 次」的方案数。
     * 四个条件同时生效：request_id + mode='transit' + duration_s <= maxDuration + transfers <= maxTransfers。
     */
    @Select("SELECT COUNT(*) FROM route_plan "
            + "WHERE request_id = #{requestId} "
            + "AND mode = 'transit' "
            + "AND duration_s <= #{maxDuration} "
            + "AND transfers <= #{maxTransfers}")
    int countFastTransit(@Param("requestId") Long requestId,
                         @Param("maxDuration") int maxDuration,
                         @Param("maxTransfers") int maxTransfers);
}
