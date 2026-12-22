package com.future.traveldecision.controller;

import com.future.traveldecision.common.Result;
import com.future.traveldecision.dto.StatsVO;
import com.future.traveldecision.dto.UserVO;
import com.future.traveldecision.service.AdminService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理员接口（/api/admin/**，仅 role=admin 可访问，由 AuthInterceptor 拦截校验）：
 *   GET /api/admin/users   用户列表（只读）
 *   GET /api/admin/stats   全站统计（D5 接口 13）
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    /** 接口 12：用户列表（只读，不返回密码） */
    @GetMapping("/users")
    public Result<List<UserVO>> users() {
        return Result.ok(adminService.listUsers());
    }

    /** 接口 13：全站统计（计数 + 按方式聚合 + 热门 OD + 状态分布） */
    @GetMapping("/stats")
    public Result<StatsVO> stats() {
        return Result.ok(adminService.stats());
    }
}
