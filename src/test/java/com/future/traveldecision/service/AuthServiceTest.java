package com.future.traveldecision.service;

import com.future.traveldecision.common.ErrorCodes;
import com.future.traveldecision.common.SessionUser;
import com.future.traveldecision.dto.LoginReq;
import com.future.traveldecision.dto.RegisterReq;
import com.future.traveldecision.entity.User;
import com.future.traveldecision.exception.BizException;
import com.future.traveldecision.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AuthService 单元测试：用 Mockito 隔离 UserMapper，不需要数据库与 Spring 容器。
 * 覆盖注册（成功 / 重名）、登录（成功 / 密码错误 / 用户不存在）。
 */
class AuthServiceTest {

    private UserMapper userMapper;
    private PasswordEncoder encoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        encoder = new BCryptPasswordEncoder();
        authService = new AuthService(userMapper, encoder);
    }

    @Test
    void 注册成功_角色固定user_密码存BCrypt哈希() {
        when(userMapper.findByUsername("newuser")).thenReturn(null);
        when(userMapper.insert(any(User.class))).thenAnswer(invocation -> {
            // 模拟数据库自增主键回填（@Options(useGeneratedKeys=true)）
            User u = invocation.getArgument(0);
            u.setId(100L);
            return 1;
        });

        SessionUser result = authService.register(new RegisterReq("newuser", "secret123"));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(captor.capture());
        User saved = captor.getValue();

        assertEquals("user", saved.getRole(), "注册角色必须固定为 user");
        assertNotEquals("secret123", saved.getPassword(), "不得存明文密码");
        assertTrue(encoder.matches("secret123", saved.getPassword()), "哈希应能被 BCrypt 校验通过");
        assertEquals(100L, result.getUserId());
        assertEquals("newuser", result.getUsername());
        assertFalse(result.isAdmin());
    }

    @Test
    void 注册重名_返回409与1101() {
        when(userMapper.findByUsername("zhanghao")).thenReturn(new User());

        BizException e = assertThrows(BizException.class,
                () -> authService.register(new RegisterReq("zhanghao", "secret123")));

        assertEquals(409, e.getHttpStatus());
        assertEquals(ErrorCodes.USERNAME_EXISTS, e.getCode());
    }

    @Test
    void 登录成功_返回登录态() {
        User stored = new User();
        stored.setId(2L);
        stored.setUsername("zhanghao");
        stored.setPassword(encoder.encode("user123"));
        stored.setRole("user");
        when(userMapper.findByUsername("zhanghao")).thenReturn(stored);

        SessionUser result = authService.login(new LoginReq("zhanghao", "user123"));

        assertEquals(2L, result.getUserId());
        assertEquals("zhanghao", result.getUsername());
        assertEquals("user", result.getRole());
    }

    @Test
    void 登录密码错误_返回400与1102() {
        User stored = new User();
        stored.setId(2L);
        stored.setUsername("zhanghao");
        stored.setPassword(encoder.encode("user123"));
        stored.setRole("user");
        when(userMapper.findByUsername("zhanghao")).thenReturn(stored);

        BizException e = assertThrows(BizException.class,
                () -> authService.login(new LoginReq("zhanghao", "wrong-pass")));

        assertEquals(400, e.getHttpStatus());
        assertEquals(ErrorCodes.LOGIN_FAILED, e.getCode());
        assertEquals("用户名或密码错误", e.getMessage());
    }

    @Test
    void 注册并发重名_唯一约束冲突转409与1101() {
        // find 检查通过，但插入时被其他并发请求抢先占用用户名 → DuplicateKeyException 兜底
        when(userMapper.findByUsername("zhanghao")).thenReturn(null);
        when(userMapper.insert(any(User.class)))
                .thenThrow(new DuplicateKeyException("Duplicate entry 'zhanghao' for key 'users.uk_users_username'"));

        BizException e = assertThrows(BizException.class,
                () -> authService.register(new RegisterReq("zhanghao", "secret123")));

        assertEquals(409, e.getHttpStatus());
        assertEquals(ErrorCodes.USERNAME_EXISTS, e.getCode());
    }

    @Test
    void 注册用户名首尾空格_入库前去空格() {
        when(userMapper.findByUsername("newuser")).thenReturn(null);
        when(userMapper.insert(any(User.class))).thenAnswer(invocation -> {
            ((User) invocation.getArgument(0)).setId(101L);
            return 1;
        });

        SessionUser result = authService.register(new RegisterReq("  newuser  ", "secret123"));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(captor.capture());
        assertEquals("newuser", captor.getValue().getUsername());
        assertEquals("newuser", result.getUsername());
    }

    @Test
    void 登录用户名首尾空格_去空格后校验通过() {
        User stored = new User();
        stored.setId(2L);
        stored.setUsername("zhanghao");
        stored.setPassword(encoder.encode("user123"));
        stored.setRole("user");
        when(userMapper.findByUsername("zhanghao")).thenReturn(stored);

        SessionUser result = authService.login(new LoginReq("  zhanghao  ", "user123"));

        assertEquals(2L, result.getUserId());
        verify(userMapper).findByUsername("zhanghao");
    }

    @Test
    void 登录用户不存在_与密码错误提示一致_避免枚举用户名() {
        when(userMapper.findByUsername("nobody")).thenReturn(null);

        BizException e = assertThrows(BizException.class,
                () -> authService.login(new LoginReq("nobody", "whatever")));

        assertEquals(ErrorCodes.LOGIN_FAILED, e.getCode());
        assertEquals("用户名或密码错误", e.getMessage());
    }
}
