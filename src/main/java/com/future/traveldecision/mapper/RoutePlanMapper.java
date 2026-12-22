package com.future.traveldecision.mapper;

import com.future.traveldecision.entity.RoutePlan;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;

/**
 * 路线方案表数据访问：插入方案并回填自增主键（后续生成行程需要 planId）。
 */
@Mapper
public interface RoutePlanMapper {

    /** 新增一条方案，插入后把自增主键回填到 plan.id */
    @Insert("INSERT INTO route_plan (request_id, mode, distance_m, duration_s, transfers, fare, reason) "
            + "VALUES (#{requestId}, #{mode}, #{distanceM}, #{durationS}, #{transfers}, #{fare}, #{reason})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(RoutePlan plan);
}
