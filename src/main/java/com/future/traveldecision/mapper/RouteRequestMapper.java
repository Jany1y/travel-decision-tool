package com.future.traveldecision.mapper;

import com.future.traveldecision.dto.HistoryRow;
import com.future.traveldecision.entity.RouteRequest;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 路线查询请求表数据访问：
 *  - insert：注解 SQL，插入后回填自增主键；
 *  - selectHistoryByUser：多表连接查询（route_request × users × route_plan），SQL 写在 mapper/RouteRequestMapper.xml 便于报告引用。
 */
@Mapper
public interface RouteRequestMapper {

    /** 新增一次查询请求，插入后把自增主键回填到 request.id */
    @Insert("INSERT INTO route_request "
            + "(user_id, from_place, from_lng, from_lat, to_place, to_lng, to_lat, depart_time, weather, temperature, rain_prob) "
            + "VALUES (#{userId}, #{fromPlace}, #{fromLng}, #{fromLat}, #{toPlace}, #{toLng}, #{toLat}, "
            + "#{departTime}, #{weather}, #{temperature}, #{rainProb})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(RouteRequest request);

    /**
     * 查询某用户最近 limit 次查询及其全部方案（多表连接，SQL 见 RouteRequestMapper.xml）。
     * 同时 JOIN users 表校验归属，保证只能查到本人数据。
     */
    List<HistoryRow> selectHistoryByUser(@Param("userId") Long userId, @Param("limit") int limit);
}
