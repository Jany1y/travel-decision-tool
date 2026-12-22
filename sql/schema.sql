-- ==========================================================================
-- Agent 智能出行决策系统 —— 建库建表脚本（MySQL 8.0）
-- 课程：《数据库实训 2》   配套：../docs/Architecture.md 第 4 节
--
-- 结构：4 张表、3 个外键、3 条 ER 关系
--   users 1:N route_request 1:N route_plan 1:1 trips
-- 约束：主键 / 外键 / 非空 / 唯一(3 处) / 默认值 / CHECK，共 6 类
--
-- 执行方式（Windows，环境变量里给 DB 凭据，脚本内不含任何密钥）：
--   mysql -u <用户名> -p < sql/schema.sql
--   mysql -u <用户名> -p < sql/data.sql
-- 说明：脚本可重复执行；重复执行会先按「先子后父」顺序删表再重建，
--       会清空已有数据，正式演示前请勿在已录入数据后重复运行。
-- ==========================================================================

CREATE DATABASE IF NOT EXISTS travel_decision
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE travel_decision;

-- 重建时按依赖逆序删除（子表在前，父表在后）
DROP TABLE IF EXISTS trips;
DROP TABLE IF EXISTS route_plan;
DROP TABLE IF EXISTS route_request;
DROP TABLE IF EXISTS users;

-- --------------------------------------------------------------------------
-- 表 1：users（用户）
-- 业务实体：系统使用者，区分普通用户与管理员两类角色
-- 已确认：不加启停列，管理员对用户只有只读查看权限
-- --------------------------------------------------------------------------
CREATE TABLE users (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户编号',
    username    VARCHAR(30)  NOT NULL                COMMENT '登录名',
    password    VARCHAR(100) NOT NULL                COMMENT 'BCrypt 哈希（60 字符）',
    role        VARCHAR(10)  NOT NULL DEFAULT 'user' COMMENT '角色：user 普通用户 / admin 管理员',
    PRIMARY KEY (id),
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT chk_users_role CHECK (role IN ('user', 'admin'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户表';

-- --------------------------------------------------------------------------
-- 表 2：route_request（路线查询请求）
-- 业务实体：一次「方案比选」事件，挂住该次的全部方案与天气快照
-- 天气三列是「一次请求一个快照」，跟着请求走而非跟着方案走，不属于冗余
-- --------------------------------------------------------------------------
CREATE TABLE route_request (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '请求编号',
    user_id      BIGINT       NOT NULL                COMMENT '发起用户（FK → users.id）',
    from_place   VARCHAR(100) NOT NULL                COMMENT '起点名称',
    from_lng     DECIMAL(9,6) NOT NULL                COMMENT '起点经度（地理编码结果）',
    from_lat     DECIMAL(9,6) NOT NULL                COMMENT '起点纬度（地理编码结果）',
    to_place     VARCHAR(100) NOT NULL                COMMENT '终点名称',
    to_lng       DECIMAL(9,6) NOT NULL                COMMENT '终点经度',
    to_lat       DECIMAL(9,6) NOT NULL                COMMENT '终点纬度',
    depart_time  DATETIME     NOT NULL                COMMENT '计划出发时间',
    weather      VARCHAR(30)      NULL                COMMENT '出发时段天气现象快照',
    temperature  DECIMAL(4,1)     NULL                COMMENT '气温（℃）快照',
    rain_prob    TINYINT          NULL                COMMENT '降水概率（%）快照',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    CONSTRAINT fk_request_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_request_rain_prob CHECK (rain_prob BETWEEN 0 AND 100),
    KEY idx_req_user_created (user_id, created_at),
    KEY idx_req_od (from_place, to_place)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '路线查询请求表';

-- --------------------------------------------------------------------------
-- 表 3：route_plan（路线方案）
-- 业务实体：一次请求下每种出行方式的候选方案（每请求每方式最多一行）
-- --------------------------------------------------------------------------
CREATE TABLE route_plan (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '方案编号',
    request_id  BIGINT       NOT NULL                COMMENT '所属请求（FK → route_request.id）',
    mode        VARCHAR(10)  NOT NULL                COMMENT '出行方式：transit/driving/riding/walking',
    distance_m  INT          NOT NULL                COMMENT '距离（米）',
    duration_s  INT          NOT NULL                COMMENT '预计耗时（秒）',
    transfers   TINYINT      NOT NULL DEFAULT 0      COMMENT '换乘次数（非公交方式为 0）',
    fare        DECIMAL(6,2)     NULL                COMMENT '票价（元），驾车/骑行/步行可为空',
    reason      VARCHAR(200)     NULL                COMMENT 'Agent 给出的推荐理由',
    PRIMARY KEY (id),
    CONSTRAINT fk_plan_request FOREIGN KEY (request_id) REFERENCES route_request (id),
    CONSTRAINT uk_plan_req_mode UNIQUE (request_id, mode),
    CONSTRAINT chk_plan_mode CHECK (mode IN ('transit', 'driving', 'riding', 'walking')),
    CONSTRAINT chk_plan_distance CHECK (distance_m >= 0),
    CONSTRAINT chk_plan_duration CHECK (duration_s >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '路线方案表';

-- --------------------------------------------------------------------------
-- 表 4：trips（行程）
-- 业务实体：用户「选定」某个方案后生成的行程，含完成/取消状态与评价
-- 故意不存 user_id：归属由 plan → request → users 推导，消除传递依赖（3NF）
-- plan_id 唯一约束把「方案 1:1 行程」在数据库层表达出来
-- --------------------------------------------------------------------------
CREATE TABLE trips (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '行程编号',
    plan_id     BIGINT       NOT NULL                COMMENT '选定方案（FK → route_plan.id），一个方案只能生成一次行程',
    -- 注意：'completed' 有 9 个字符，长度不能小于 9（原设计 VARCHAR(8) 会在插入测试数据时报 Data too long）
    status      VARCHAR(10)  NOT NULL DEFAULT 'planned' COMMENT '状态：planned/completed/cancelled',
    rating      TINYINT          NULL                COMMENT '评分（1–5），仅完成后的行程可评',
    `comment`   VARCHAR(500)     NULL                COMMENT '留言（comment 是关键字，统一加反引号）',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    CONSTRAINT fk_trip_plan FOREIGN KEY (plan_id) REFERENCES route_plan (id),
    CONSTRAINT uk_trip_plan UNIQUE (plan_id),
    CONSTRAINT chk_trip_status CHECK (status IN ('planned', 'completed', 'cancelled')),
    CONSTRAINT chk_trip_rating CHECK (rating BETWEEN 1 AND 5)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '行程表';

-- --------------------------------------------------------------------------
-- 建表结果自查（执行后可肉眼核对：4 表、3 外键）
-- SELECT TABLE_NAME, TABLE_COMMENT FROM information_schema.TABLES
--   WHERE TABLE_SCHEMA = 'travel_decision';
-- SELECT CONSTRAINT_NAME, TABLE_NAME, CONSTRAINT_TYPE
--   FROM information_schema.TABLE_CONSTRAINTS
--   WHERE TABLE_SCHEMA = 'travel_decision' ORDER BY TABLE_NAME, CONSTRAINT_TYPE;
-- --------------------------------------------------------------------------
