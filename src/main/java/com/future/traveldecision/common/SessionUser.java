package com.future.traveldecision.common;

import java.io.Serializable;

/**
 * 登录态对象：放在 HttpSession 里，字段为当前最简身份信息。
 * 不存密码、不存 token，session.invalidate() 即失效。
 */
public class SessionUser implements Serializable {

    /** Session 属性名，拦截器与 Controller 统一用这个常量取值 */
    public static final String SESSION_KEY = "LOGIN_USER";

    private Long userId;
    private String username;
    private String role;

    public SessionUser() {
    }

    public SessionUser(Long userId, String username, String role) {
        this.userId = userId;
        this.username = username;
        this.role = role;
    }

    /** 是否管理员：拦截器与前端导航据此区分权限 */
    public boolean isAdmin() {
        return "admin".equals(role);
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }
}
