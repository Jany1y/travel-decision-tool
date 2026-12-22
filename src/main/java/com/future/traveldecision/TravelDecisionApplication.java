package com.future.traveldecision;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 应用入口：Agent 智能出行决策系统。
 *
 * 说明：启动前需设置环境变量 DB_PASSWORD（数据库密码）；
 * 只有调用「方案比选」时才需要 AMAP_KEY 与 DEEPSEEK_API_KEY。
 */
@SpringBootApplication
public class TravelDecisionApplication {

    public static void main(String[] args) {
        SpringApplication.run(TravelDecisionApplication.class, args);
    }

}
