package com.future.traveldecision.service;

import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.common.SessionUser;
import com.future.traveldecision.dto.LoginReq;
import com.future.traveldecision.dto.RegisterReq;
import com.future.traveldecision.entity.User;
import com.future.traveldecision.exception.BizException;
import com.future.traveldecision.mapper.UserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账号服务：注册（BCrypt 加密 + 用户名唯一 + 角色固定 user）与登录校验。
 * 会话写入由 Controller 负责（Service 不依赖 Servlet API，便于单元测试）。
 */
@Service
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    public AuthService(UserMapper userMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * 注册新用户，返回可放入 Session 的登录态。
     * 1) 先查用户名是否已存在（给出友好提示）；
     * 2) 插入时仍可能并发冲突，由 username 唯一约束兜底，捕获 DuplicateKeyException 转业务异常；
     * 3) 角色固定为 user，管理员账号只能由测试数据预置。
     */
    @Transactional
    public SessionUser register(RegisterReq req) {
        String username = req.username().trim();
        if (userMapper.findByUsername(username) != null) {
            throw BizException.conflict(ErrorCodes.USERNAME_EXISTS, "用户名已存在，请更换");
        }

        User user = new User();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(req.password()));
        user.setRole("user");
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw BizException.conflict(ErrorCodes.USERNAME_EXISTS, "用户名已存在，请更换");
        }
        return new SessionUser(user.getId(), user.getUsername(), user.getRole());
    }

    /**
     * 登录校验：用户名不存在与密码错误返回同一句提示，避免被枚举用户名。
     * 返回登录态，由 Controller 写入 Session。
     */
    public SessionUser login(LoginReq req) {
        User user = userMapper.findByUsername(req.username().trim());
        if (user == null || !passwordEncoder.matches(req.password(), user.getPassword())) {
            throw BizException.badRequest(ErrorCodes.LOGIN_FAILED, "用户名或密码错误");
        }
        return new SessionUser(user.getId(), user.getUsername(), user.getRole());
    }
}
