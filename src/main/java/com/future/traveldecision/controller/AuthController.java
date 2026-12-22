package com.future.traveldecision.controller;

import com.future.traveldecision.common.Result;
import com.future.traveldecision.common.SessionUser;
import com.future.traveldecision.dto.LoginReq;
import com.future.traveldecision.dto.RegisterReq;
import com.future.traveldecision.dto.UserVO;
import com.future.traveldecision.service.AuthService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 账号接口（接口 1–4）：
 *   POST /api/auth/register  注册（成功后自动登录）
 *   POST /api/auth/login     登录（写 Session）
 *   GET  /api/auth/me        当前登录用户（页面刷新/导航判断用）
 *   POST /api/auth/logout    登出（session.invalidate）
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** 接口 1：注册。注册成功即写入 Session 自动登录，前端可直接跳转首页 */
    @PostMapping("/register")
    public Result<UserVO> register(@Valid @RequestBody RegisterReq req, HttpSession session) {
        SessionUser user = authService.register(req);
        session.setAttribute(SessionUser.SESSION_KEY, user);
        return Result.ok(toVO(user));
    }

    /** 接口 2：登录。校验通过后把最简身份写入 Session */
    @PostMapping("/login")
    public Result<UserVO> login(@Valid @RequestBody LoginReq req, HttpSession session) {
        SessionUser user = authService.login(req);
        session.setAttribute(SessionUser.SESSION_KEY, user);
        return Result.ok(toVO(user));
    }

    /** 接口 3：当前登录用户；未登录由拦截器统一返回 401 */
    @GetMapping("/me")
    public Result<UserVO> me(HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute(SessionUser.SESSION_KEY);
        return Result.ok(toVO(user));
    }

    /** 接口 4：登出。使 Session 立即失效，旧 JSESSIONID 不再可用 */
    @PostMapping("/logout")
    public Result<Void> logout(HttpSession session) {
        session.invalidate();
        return Result.ok();
    }

    /** 登录态转展示对象：不包含密码字段 */
    private UserVO toVO(SessionUser user) {
        return new UserVO(user.getUserId(), user.getUsername(), user.getRole());
    }
}
