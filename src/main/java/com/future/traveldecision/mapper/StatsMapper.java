package com.future.traveldecision.mapper;

import com.future.traveldecision.dto.ModeStat;
import com.future.traveldecision.dto.OdStat;
import com.future.traveldecision.dto.StatusStat;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 管理员统计聚合查询（接口 13，全部只读）：
 *  - countUsers / countRequests / countTrips：三张业务表的总行数（简单单表 COUNT，注解即可）；
 *  - selectByMode / selectStatusDist / selectTopOd：GROUP BY 聚合查询，SQL 见 mapper/StatsMapper.xml。
 */
@Mapper
public interface StatsMapper {

    /** 总用户数 */
    @Select("SELECT COUNT(*) FROM users")
    long countUsers();

    /** 总查询请求数 */
    @Select("SELECT COUNT(*) FROM route_request")
    long countRequests();

    /** 总行程数（含已取消，状态分布由 statusDist 区分） */
    @Select("SELECT COUNT(*) FROM trips")
    long countTrips();

    /** 按出行方式：方案数 COUNT + 平均耗时 AVG（秒，四舍五入），SQL 见 StatsMapper.xml */
    List<ModeStat> selectByMode();

    /** 行程状态分布：按 status 分组计数，SQL 见 StatsMapper.xml */
    List<StatusStat> selectStatusDist();

    /** 热门起终点 OD：按 (from_place, to_place) 分组计数，取前 limit 条，SQL 见 StatsMapper.xml */
    List<OdStat> selectTopOd(@Param("limit") int limit);
}
