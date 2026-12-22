package com.future.traveldecision.dto;

/**
 * 用户展示对象：只暴露 id / username / role，绝不返回 password 哈希。
 */
public record UserVO(Long id, String username, String role) {
}
