-- ==========================================================================
-- Agent 智能出行决策系统 —— 测试数据（须先执行 schema.sql）
--
-- 数据说明：
--   3 个账号（1 管理员 + 2 普通用户）、4 次历史查询快照、12 条方案、3 条行程
--   测试账号口令（明文仅用于本机演示登录，不属于密钥）：
--     admin / admin123（管理员）
--     zhanghao / user123（普通用户，行程数据主要属于他）
--     lisi / user123（普通用户，用于验证「仅本人数据」隔离）
--   密码列存的是 BCrypt 哈希，由 spring-security-crypto 生成，与后端 matches 校验一致
--
-- 演示覆盖点：
--   请求 1 缺 walking 方案（演示「部分方式无方案」）
--   请求 1 的行程已完成并评分 5（演示闭环 + 多条件 WHERE 2）
--   请求 2 的行程已取消；请求 3 的行程为 planned（演示状态机）
--   请求 4 同一 OD 再查一次但未选定（演示热门 OD 聚合 + 查询与行程解耦）
-- ==========================================================================

USE travel_decision;

-- --------------------------------------------------------------------------
-- 1. users
-- --------------------------------------------------------------------------
INSERT INTO users (id, username, password, role) VALUES
    (1, 'admin',    '$2a$10$dJu49FxZKQjvsCuEVIgVoO2s..F8SwQ1dV/LWxXd5eavjK3hoUkoq', 'admin'),
    (2, 'zhanghao', '$2a$10$pr1Syo3KrOpXFDY7h1vjC.quttwr4OTPNuB507bDHcILH.q833chK', 'user'),
    (3, 'lisi',     '$2a$10$O8j1f1msrC090l2LoLnvm.1zSoRvuz9od23i/txC.rA2qvSGU2IfS', 'user');

-- --------------------------------------------------------------------------
-- 2. route_request（4 次比选事件，含查询时刻的天气快照）
-- --------------------------------------------------------------------------
INSERT INTO route_request
    (id, user_id, from_place, from_lng, from_lat, to_place, to_lng, to_lat,
     depart_time, weather, temperature, rain_prob, created_at) VALUES
    (1, 2, '光谷广场',   114.401000, 30.506000, '武汉天河机场', 114.208000, 30.784000,
     '2026-12-21 08:30:00', '多云', 12.5, 20, '2026-12-20 09:12:00'),
    (2, 2, '光谷广场',   114.401000, 30.506000, '楚河汉街',     114.343000, 30.556000,
     '2026-12-21 18:00:00', '小雨',  8.0, 70, '2026-12-21 09:05:00'),
    (3, 3, '汉口火车站', 114.255000, 30.620000, '楚河汉街',     114.343000, 30.556000,
     '2026-12-22 10:00:00', '晴',   15.0,  5, '2026-12-21 20:30:00'),
    (4, 2, '光谷广场',   114.401000, 30.506000, '武汉天河机场', 114.208000, 30.784000,
     '2026-12-23 07:00:00', '阴',   10.0, 10, '2026-12-22 08:40:00');

-- --------------------------------------------------------------------------
-- 3. route_plan（每请求每方式一行，唯一约束 (request_id, mode)）
--    mode：transit 公交 / driving 驾车 / riding 骑行 / walking 步行
--    fare 为 NULL 表示该方式无票价概念；transfers 非公交方式记 0
-- --------------------------------------------------------------------------
INSERT INTO route_plan
    (id, request_id, mode, distance_m, duration_s, transfers, fare, reason) VALUES
    -- 请求 1：光谷广场 → 天河机场（步行超长无方案，故意缺 walking）
    (1,  1, 'transit', 38000, 4200, 1, 8.00, '地铁 2 号线直达，避开早高峰拥堵，仅 1 次换乘且不受天气影响'),
    (2,  1, 'driving', 42000, 3300, 0, NULL, '耗时最短，但早高峰机场高速易拥堵，且需支付停车费'),
    (3,  1, 'riding',  40000, 9000, 0, NULL, '距离过长，骑行体力消耗大，不推荐'),
    -- 请求 2：光谷广场 → 楚河汉街（4 种方式齐全，天气小雨 70% 降水）
    (4,  2, 'transit', 12000, 2400, 1, 2.00, '降水概率 70%，公交可避雨，票价低'),
    (5,  2, 'driving', 14000, 1800, 0, NULL, '耗时最短，但雨天市区路段易缓行'),
    (6,  2, 'riding',  13000, 3300, 0, NULL, '雨天骑行不安全，不推荐'),
    (7,  2, 'walking', 11000, 8100, 0, NULL, '距离较长且降雨概率高，不推荐'),
    -- 请求 3：汉口火车站 → 楚河汉街（transit 满足「1800s 内且换乘 ≤1」）
    (8,  3, 'transit',  9000, 1800, 0, 2.00, '地铁直达无换乘，30 分钟可达，晴天无需担心延误'),
    (9,  3, 'driving', 11000, 1200, 0, NULL, '更快但市区停车不便，费用不透明'),
    (10, 3, 'walking',  9500, 7000, 0, NULL, '近 10 公里，步行耗时过长'),
    -- 请求 4：再查一次同一 OD（未选定，用于热门 OD 统计）
    (11, 4, 'transit', 38000, 4200, 1, 8.00, '与上次一致，地铁仍是稳妥选择'),
    (12, 4, 'driving', 42000, 3300, 0, NULL, '清晨出发路况好，驾车时间可控');

-- --------------------------------------------------------------------------
-- 4. trips（3 条行程，分别处于 completed / cancelled / planned）
--    归属由 plan → request → users 推导，故本表不含 user_id
-- --------------------------------------------------------------------------
INSERT INTO trips (id, plan_id, status, rating, `comment`, created_at) VALUES
    (1, 1, 'completed', 5,    '地铁准点，天气给力，比预计早到十分钟', '2026-12-21 12:10:00'),
    (2, 5, 'cancelled', NULL, NULL,                                   '2026-12-21 17:20:00'),
    (3, 8, 'planned',   NULL, NULL,                                   '2026-12-21 20:35:00');

-- ==========================================================================
-- 附：课程必需 SQL 的验收查询（对应 docs/Architecture.md 第 9 节，可直接执行核对）
--
-- 多表连接 1：某用户全部方案对比
--   SELECT u.username, r.from_place, r.to_place, r.depart_time, p.mode, p.duration_s, p.fare
--   FROM route_request r JOIN users u ON r.user_id = u.id
--   JOIN route_plan p ON p.request_id = r.id WHERE u.id = 2 ORDER BY r.id, p.mode;
--
-- 多表连接 2：行程列表（含方案与请求信息）
--   SELECT t.id, t.status, t.rating, r.from_place, r.to_place, p.mode, p.duration_s
--   FROM trips t JOIN route_plan p ON t.plan_id = p.id
--   JOIN route_request r ON p.request_id = r.id WHERE r.user_id = 2 ORDER BY t.id;
--
-- 多条件 WHERE 1：
--   SELECT * FROM route_plan
--   WHERE request_id = 3 AND mode = 'transit' AND duration_s <= 1800 AND transfers <= 1;
--
-- 多条件 WHERE 2：
--   SELECT * FROM trips WHERE status = 'completed' AND rating >= 4;
--
-- 聚合统计：
--   SELECT mode, COUNT(*) cnt, AVG(duration_s) avg_s FROM route_plan GROUP BY mode;
--
-- 热门 OD：
--   SELECT from_place, to_place, COUNT(*) cnt FROM route_request
--   GROUP BY from_place, to_place ORDER BY cnt DESC;
-- ==========================================================================
