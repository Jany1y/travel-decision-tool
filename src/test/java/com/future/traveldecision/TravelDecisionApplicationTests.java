package com.future.traveldecision;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 冒烟单测：不启动 Spring 容器，因此不需要数据库与任何密钥环境变量。
 *
 * 作用：验证 spring-security-crypto 已正确引入，且 sql/data.sql 里的
 * BCrypt 哈希与演示口令匹配，避免 D2 写登录时才发现口令对不上。
 *
 * 原模板里的 @SpringBootTest contextLoads 会在没有 DB 环境变量时启动失败，
 * 故改为纯单元测试；待 D2 有测试库配置后再补集成测试。
 */
class TravelDecisionApplicationTests {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Test
    void 管理员口令与测试数据哈希匹配() {
        // 与 sql/data.sql 中 id=1 admin 的哈希保持一致
        String hash = "$2a$10$dJu49FxZKQjvsCuEVIgVoO2s..F8SwQ1dV/LWxXd5eavjK3hoUkoq";
        assertTrue(encoder.matches("admin123", hash), "admin/admin123 应能登录");
        assertFalse(encoder.matches("admin124", hash), "错误口令必须校验失败");
    }

    @Test
    void 普通用户口令与测试数据哈希匹配() {
        // 与 sql/data.sql 中 id=2 zhanghao 的哈希保持一致
        String hash = "$2a$10$pr1Syo3KrOpXFDY7h1vjC.quttwr4OTPNuB507bDHcILH.q833chK";
        assertTrue(encoder.matches("user123", hash), "zhanghao/user123 应能登录");
        assertFalse(encoder.matches("user124", hash), "错误口令必须校验失败");
    }
}
