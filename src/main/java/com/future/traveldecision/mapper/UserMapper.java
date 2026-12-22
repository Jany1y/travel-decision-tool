package com.future.traveldecision.mapper;

import com.future.traveldecision.entity.User;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 用户表数据访问：全部使用 #{} 参数绑定，不做字符串拼接。
 */
@Mapper
public interface UserMapper {

    /** 按用户名查用户（登录校验、注册唯一性校验用） */
    @Select("SELECT id, username, password, role FROM users WHERE username = #{username} LIMIT 1")
    User findByUsername(@Param("username") String username);

    /** 新增用户：插入后把自增主键回填到 user.id */
    @Insert("INSERT INTO users (username, password, role) VALUES (#{username}, #{password}, #{role})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(User user);

    /** 管理员用户列表（只读）：只查 id/username/role，SQL 里就不带 password 列，按 id 升序 */
    @Select("SELECT id, username, role FROM users ORDER BY id ASC")
    List<User> selectAll();
}
