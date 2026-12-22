package com.future.traveldecision.service;

import com.future.traveldecision.dto.ModeStat;
import com.future.traveldecision.dto.OdStat;
import com.future.traveldecision.dto.StatsVO;
import com.future.traveldecision.dto.StatusStat;
import com.future.traveldecision.dto.UserVO;
import com.future.traveldecision.entity.User;
import com.future.traveldecision.mapper.StatsMapper;
import com.future.traveldecision.mapper.UserMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理员服务（接口 12、13，全部只读）：
 *  - listUsers：用户列表（只暴露 id/username/role，不含密码哈希）；
 *  - stats：全站统计（计数 + 按方式聚合 + 热门 OD Top 5 + 行程状态分布）。
 * 权限由 AuthInterceptor 对 /api/admin/** 统一校验（仅 admin）。
 */
@Service
public class AdminService {

    /** 四种出行方式固定展示顺序（与 route_plan.mode 的 CHECK 约束一致：transit/driving/riding/walking） */
    private static final List<String> MODES = List.of("transit", "driving", "riding", "walking");
    /** 三种行程状态固定展示顺序 */
    private static final List<String> STATUSES = List.of("planned", "completed", "cancelled");
    /** 热门 OD 取前 5 */
    private static final int TOP_OD_LIMIT = 5;

    private final UserMapper userMapper;
    private final StatsMapper statsMapper;

    public AdminService(UserMapper userMapper, StatsMapper statsMapper) {
        this.userMapper = userMapper;
        this.statsMapper = statsMapper;
    }

    /** 接口 12：管理员查看用户列表（只读，无启停/编辑） */
    public List<UserVO> listUsers() {
        List<User> users = userMapper.selectAll();
        List<UserVO> list = new ArrayList<>(users.size());
        for (User u : users) {
            // 只取 id/username/role：即使实体带出密码哈希，也不会进入响应
            list.add(new UserVO(u.getId(), u.getUsername(), u.getRole()));
        }
        return list;
    }

    /**
     * 接口 13：管理员全站统计。
     * 三个总数为全表 COUNT（tripCount 含已取消行程，状态分布由 statusDist 区分）；
     * byMode 与 statusDist 固定顺序返回并补全无数据的项，方便前端直接画图；
     * topOd 取查询次数最多的前 5 个起终点对。
     */
    public StatsVO stats() {
        long userCount = statsMapper.countUsers();
        long requestCount = statsMapper.countRequests();
        long tripCount = statsMapper.countTrips();
        List<ModeStat> byMode = mergeByMode(statsMapper.selectByMode());
        List<OdStat> topOd = statsMapper.selectTopOd(TOP_OD_LIMIT);
        List<StatusStat> statusDist = mergeStatusDist(statsMapper.selectStatusDist());
        return new StatsVO(userCount, requestCount, tripCount, byMode, topOd, statusDist);
    }

    /** 按固定顺序整理出行方式聚合结果；SQL 没查到的（count=0）方式补 0 */
    private static List<ModeStat> mergeByMode(List<ModeStat> rows) {
        Map<String, ModeStat> byName = new HashMap<>();
        for (ModeStat row : rows) {
            byName.put(row.getMode(), row);
        }
        List<ModeStat> result = new ArrayList<>(MODES.size());
        for (String mode : MODES) {
            ModeStat hit = byName.get(mode);
            if (hit != null) {
                result.add(hit);
            } else {
                ModeStat zero = new ModeStat();
                zero.setMode(mode);
                zero.setCount(0L);
                zero.setAvgDurationS(0);
                result.add(zero);
            }
        }
        return result;
    }

    /** 按固定顺序整理状态分布；SQL 没查到的（count=0）状态补 0 */
    private static List<StatusStat> mergeStatusDist(List<StatusStat> rows) {
        Map<String, Long> counts = new HashMap<>();
        for (StatusStat row : rows) {
            counts.put(row.getStatus(), row.getCount());
        }
        List<StatusStat> result = new ArrayList<>(STATUSES.size());
        for (String status : STATUSES) {
            StatusStat item = new StatusStat();
            item.setStatus(status);
            item.setCount(counts.getOrDefault(status, 0L));
            result.add(item);
        }
        return result;
    }
}
