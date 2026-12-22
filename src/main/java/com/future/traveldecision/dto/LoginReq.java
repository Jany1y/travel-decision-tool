package com.future.traveldecision.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 登录请求体：用户名、密码均为必填。
 * 密码长度不在此处强校验（由注册时保证 6-50 位），避免登录失败时泄露「密码长度规则」。
 */
public record LoginReq(
        @NotBlank(message = "用户名不能为空")
        @Size(max = 30, message = "用户名过长")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(max = 50, message = "密码过长")
        String password
) {
}
