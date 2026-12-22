# Agent 智能出行决策系统

> 基于 Spring Boot 与 LangChain4j 的城市出行方案决策助手：输入起点、终点与出发时间（或一句自然语言），由 Agent 调用高德地图 MCP 获取多方式路线与天气，校验落库后供用户比选、选定、跟踪与评价。

![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.16-6DB33F?logo=springboot&logoColor=white)
![MyBatis](https://img.shields.io/badge/MyBatis-3.0.5-000000)
![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1?logo=mysql&logoColor=white)
![LangChain4j](https://img.shields.io/badge/LangChain4j-1.25.0-1C9D8F)

---

## 目录

- [核心能力](#核心能力)
- [系统架构](#系统架构)
- [技术栈](#技术栈)
- [目录结构](#目录结构)
- [快速开始](#快速开始)
- [接口文档](#接口文档)
- [数据模型](#数据模型)
- [Agent 设计](#agent-设计)
- [测试](#测试)
- [安全与工程约束](#安全与工程约束)
- [常见问题](#常见问题)

---

## 核心能力

| 模块 | 说明 |
|---|---|
| 账号与鉴权 | 注册、登录、登出、获取当前用户；`HttpSession` + 拦截器鉴权，BCrypt 存储密码，角色分为 `user` / `admin` |
| 方案比选 | 支持**表单三要素**（起点、终点、出发时间）与**自然语言**两种输入；Agent 调用高德 MCP 获取公交、驾车、骑行、步行方案及出发时段天气，输出结构化候选方案、推荐项与理由 |
| 历史快照 | 每次比选连同全部方案与天气快照落库，可在外部服务不可用时回看历史结果 |
| 行程管理 | 选定候选方案生成行程；支持完成、逻辑取消（不物理删除）；已完成行程支持 1–5 星评分与留言；状态机严格校验 |
| 管理后台 | 管理员只读查看用户列表与全站统计：用户/查询/方案/行程计数、按出行方式聚合、热门 OD Top5、行程状态分布 |
| 内置前端 | 原生 HTML/CSS/JS 四个页面（登录、比选、行程、管理后台），随应用一同部署，无额外构建步骤 |

Agent 的定位是**决策参谋**：只负责收集外部数据、整理候选方案并给出排序建议，最终选择始终由用户完成。

---

## 系统架构

```
┌──────────────────────────────────────────────────────────────┐
│                    浏览器（static/ 静态页面）                 │
│   login.html   compare.html   trips.html   admin.html        │
│          fetch('/api/...')  ·  Session Cookie                │
└──────────────────────────────┬───────────────────────────────┘
                               │ HTTP / JSON
┌──────────────────────────────▼───────────────────────────────┐
│                    Spring Boot 3.5.16                        │
│  AuthInterceptor（登录态 / 角色）   GlobalExceptionHandler    │
│  ┌──────────────┬───────────────────┬─────────────────────┐  │
│  │ AuthService  │ PlanCompareService│ TripService / Admin │  │
│  └──────┬───────┴─────────┬─────────┴──────────┬──────────┘  │
│         │                 │                    │             │
│         │        ┌────────▼─────────┐          │             │
│         │        │ PlanDecisionAgent│          │             │
│         │        │ 工具循环 ≤5 轮    │          │             │
│         │        │ 单工具 25s 超时   │          │             │
│         │        │ 失败重试 1 次     │          │             │
│         │        │ JSON 校验失败重问 │          │             │
│         │        └───┬──────────┬───┘          │             │
│         │            │          │              │             │
│         │     ┌──────▼───┐  ┌───▼─────────┐    │             │
│         │     │ DeepSeek │  │ 高德 MCP    │    │             │
│         │     │ Chat API │  │ (Streamable │    │             │
│         │     │ (OpenAI  │  │  HTTP)      │    │             │
│         │     │ 兼容)    │  └─────────────┘    │             │
│         │     └──────────┘                     │             │
│  ┌──────▼────────────────────────┬─────────────▼───────────┐ │
│  │ MyBatis Mapper（注解 + XML）   │ StatsMapper（聚合）     │ │
│  └──────────────┬────────────────┴─────────────┬───────────┘ │
└─────────────────┼──────────────────────────────┼─────────────┘
                  │                              │
        ┌─────────▼─────────┐          ┌─────────▼─────────┐
        │    MySQL 8.0      │          │   DeepSeek API    │
        │  travel_decision  │          │   高德地图 MCP     │
        └───────────────────┘          └───────────────────┘
```

一次「方案比选」的完整链路：

1. 校验输入（表单三要素或自然语言），构造 Agent 输入；
2. Agent 先做地点解析与天气查询，再按需调用路线规划工具；
3. 工具返回结果经白名单过滤后回填给模型，模型输出结构化 JSON；
4. `AgentJsonValidator` 校验字段合法性，不合法则携带错误重问一次；
5. 在**单个数据库事务**内写入 1 条 `route_request`（含天气快照）与 N 条 `route_plan`，返回候选方案与推荐结果。

---

## 技术栈

| 分类 | 选型 |
|---|---|
| 语言与运行时 | Java 17 |
| 构建 | Maven 3.9.x |
| 框架 | Spring Boot 3.5.16（Web、Validation） |
| Agent | LangChain4j BOM 1.25.0：`langchain4j-open-ai`、`langchain4j-mcp` |
| 大模型 | DeepSeek `deepseek-chat`（OpenAI 兼容接口） |
| 地图服务 | 高德地图 MCP（Streamable HTTP） |
| 持久层 | MyBatis 3.0.5（注解 + XML） |
| 数据库 | MySQL 8.0（InnoDB、utf8mb4） |
| 密码哈希 | `spring-security-crypto` BCrypt |
| 前端 | 原生 HTML / CSS / JavaScript（无框架、无构建） |

---

## 目录结构

```
travel-decision/
├─ pom.xml
├─ sql/
│  ├─ schema.sql                  # 建库建表、约束、索引、注释
│  └─ data.sql                    # 初始化演示数据（账号、查询、方案、行程）
└─ src/
   ├─ main/
   │  ├─ java/com/future/traveldecision/
   │  │  ├─ TravelDecisionApplication.java
   │  │  ├─ controller/           # Auth / Plan / Trip / Admin 接口层
   │  │  ├─ service/              # AuthService、PlanCompareService、TripService、AdminService
   │  │  ├─ mapper/               # User / RouteRequest / RoutePlan / Trip / Stats
   │  │  ├─ entity/  dto/         # 数据库实体与请求响应对象
   │  │  ├─ agent/                # PlanDecisionAgent、McpToolInvoker、AgentJsonValidator、
   │  │  │                        # PromptTemplates、AgentClientFactory
   │  │  ├─ interceptor/ config/  # 登录/角色拦截器、Web 配置、BCrypt 配置
   │  │  ├─ exception/ common/    # BizException、GlobalExceptionHandler、Result、ErrorCodes
   │  │  └─ smoke/                # AgentSmokeMain：最小连通冒烟入口
   │  └─ resources/
   │     ├─ application.yml       # 应用配置（密钥仅保留占位符）
   │     ├─ logback.xml           # 日志配置
   │     ├─ mapper/*.xml          # 复杂 SQL（多表 JOIN、条件更新、聚合）
   │     └─ static/               # 静态前端页面与资源
   └─ test/                       # 单元测试与接口切片测试
```

---

## 快速开始

### 1. 环境要求

- JDK 17
- Maven 3.9+
- MySQL 8.0（已启动，具备建库权限的账号）

### 2. 配置密钥

`application.yml` 中不包含任何明文密钥，仅提供环境变量占位符，并可选导入本地私有配置 `application-local.yml`（已加入 `.gitignore`）。以下两种方式任选其一：

**方式 A：本地私有配置（推荐用于开发）**

在 `src/main/resources/` 下新建 `application-local.yml`：

```yaml
spring:
  datasource:
    password: <你的 MySQL 密码>

app:
  ai:
    api-key: <你的 DeepSeek API Key>
  mcp:
    amap-key: <你的高德地图 Web 服务 Key>
```

**方式 B：环境变量**

| 变量 | 是否必填 | 说明 |
|---|---|---|
| `DB_PASSWORD` | 启动必填 | MySQL 密码 |
| `DB_USERNAME` | 可选 | 默认 `root` |
| `DB_URL` | 可选 | 默认 `jdbc:mysql://localhost:3306/travel_decision?...` |
| `AMAP_KEY` | 比选功能必填 | 高德地图 Web 服务 Key |
| `DEEPSEEK_API_KEY` | 比选功能必填 | DeepSeek API Key |
| `APP_MCP_AMAP_URL` | 可选 | 覆盖高德 MCP 地址（默认由 `AMAP_KEY` 拼接） |
| `DEEPSEEK_BASE_URL` | 可选 | 默认 `https://api.deepseek.com/v1` |

> 未配置 `AMAP_KEY` 或 `DEEPSEEK_API_KEY` 时应用仍可启动，登录、行程、管理接口正常，调用方案比选返回 `2001`。

### 3. 初始化数据库

在项目根目录执行（Windows 下建议指定 `--default-character-set=utf8mb4`）：

```bash
mysql --default-character-set=utf8mb4 -u root -p < sql/schema.sql
mysql --default-character-set=utf8mb4 -u root -p < sql/data.sql
```

`schema.sql` 会按外键依赖逆序删除并重建 4 张表，可重复执行（会清空已有数据）。

### 4. 启动应用

```bash
export JAVA_HOME=/path/to/jdk-17
mvn spring-boot:run
```

或使用 IDE 运行 `com.future.traveldecision.TravelDecisionApplication`。

启动成功后访问 <http://localhost:8080>，未登录将跳转至登录页。

### 5. 演示账号

`sql/data.sql` 预置以下账号：

| 用户名 | 密码 | 角色 | 预置数据 |
|---|---|---|---|
| `admin` | `admin123` | admin | 可查看用户列表与全站统计 |
| `zhanghao` | `user123` | user | 已完成（5 星）、已取消行程各 1 条；另有未选定方案可用于演示完整流程 |
| `lisi` | `user123` | user | 1 条 `planned` 状态行程，用于验证用户间数据隔离 |

> 以上账号仅用于本地体验，部署到公网前请修改或删除。

---

## 接口文档

所有接口统一返回：

```json
{ "code": 0, "message": "success", "data": {} }
```

`code = 0` 表示成功，非 0 表示业务/系统错误。

| # | 方法 | 路径 | 说明 |
|---|---|---|---|
| 1 | POST | `/api/auth/register` | 注册并自动登录（`role` 固定为 `user`） |
| 2 | POST | `/api/auth/login` | 登录，写入 Session |
| 3 | GET | `/api/auth/me` | 当前登录用户 |
| 4 | POST | `/api/auth/logout` | 登出，Session 立即失效 |
| 5 | POST | `/api/plans/compare` | 方案比选：表单或自然语言 → Agent → 单事务落库 |
| 6 | GET | `/api/plans/history?limit=10` | 本人最近查询快照（含方案与天气，降级回看用） |
| 7 | POST | `/api/trips` | 选定方案生成行程（`{ "planId": 11 }`） |
| 8 | GET | `/api/trips?status=` | 我的行程列表，可按状态筛选 |
| 9 | PATCH | `/api/trips/{id}/complete` | 完成行程（`planned → completed`） |
| 10 | DELETE | `/api/trips/{id}` | 取消行程（逻辑取消，`planned → cancelled`） |
| 11 | POST | `/api/trips/{id}/rating` | 评分留言（仅 `completed` 且未评分的行程） |
| 12 | GET | `/api/admin/users` | 管理员：只读用户列表（不返回密码） |
| 13 | GET | `/api/admin/stats` | 管理员：全站统计 |

请求示例：

```jsonc
// POST /api/plans/compare —— 表单模式
{ "fromPlace": "南京南站", "toPlace": "新街口", "departTime": "2026-12-22T18:00" }

// POST /api/plans/compare —— 自然语言模式
{ "text": "明天早上 8 点从南京南站到新街口，怎么走比较好？" }

// POST /api/trips/{id}/rating
{ "rating": 5, "comment": "换乘少，时间准" }
```

错误码：

| code | HTTP | 含义 |
|---|---|---|
| `1000` | 400 | 请求参数非法 |
| `1001` | 401 | 未登录 |
| `1002` | 403 | 无权限 |
| `1003` | 404 | 资源不存在或无权访问 |
| `1101` | 409 | 用户名已存在 |
| `1102` | 400 | 用户名或密码错误 |
| `1201` | 409 | 该方案已生成行程 |
| `1202` | 409 | 当前状态不允许该操作 |
| `1203` | 409 | 行程已评分 |
| `2001` | 502 | 外部出行服务不可用 |
| `2002` | 502 | Agent 输出不合法 |
| `9999` | 500 | 系统异常 |

鉴权规则：`/api/**` 未登录返回 `1001`；`/api/admin/**` 非 `admin` 角色返回 `1002`。所有行程操作均校验归属（他人或不存在均返回 `1003`，避免泄露资源是否存在）。

---

## 数据模型

```
users 1 ─── N route_request 1 ─── N route_plan 1 ─── 1 trips
```

| 表 | 说明 | 关键约束 |
|---|---|---|
| `users` | 用户账号 | `username` 唯一；`role ∈ {user, admin}`；密码为 BCrypt 哈希 |
| `route_request` | 一次比选请求（含出发时段天气快照） | 外键 → `users`；`rain_prob ∈ [0,100]`；索引 `(user_id, created_at)`、`(from_place, to_place)` |
| `route_plan` | 候选方案（每请求每方式最多一条） | 外键 → `route_request`；`(request_id, mode)` 唯一；`mode ∈ {transit, driving, riding, walking}` |
| `trips` | 选定方案生成的行程 | 外键 → `route_plan`；`plan_id` 唯一（1:1）；`status ∈ {planned, completed, cancelled}`；`rating ∈ [1,5]` |

设计要点：

- `trips` 不冗余 `user_id`，归属通过 `plan → request → users` 推导，避免传递依赖；
- 天气字段挂在请求而非单个方案上，符合「一次请求一份天气快照」的语义；
- 取消行程使用状态变更而非物理删除，保留历史数据；
- 复杂查询（三表 JOIN、带归属与状态条件的 UPDATE、聚合统计）落在 MyBatis XML 中。

---

## Agent 设计

| 要点 | 实现 |
|---|---|
| 调用方式 | LangChain4j 低层 API + 手写工具循环，不依赖框架自动编排 |
| 工具白名单 | 仅允许 6 个工具：`maps_geo`、`maps_weather`、`maps_direction_transit_integrated`、`maps_direction_driving`、`maps_direction_bicycling`、`maps_direction_walking` |
| 工具循环上限 | 最多 5 轮，防止无限调用 |
| 超时控制 | 单次工具调用硬超时 25 秒，失败重试 1 次 |
| 输出校验 | `AgentJsonValidator` 校验 JSON 结构与字段合法性；不合法时携带错误信息重问 1 次，仍失败返回 `2002` |
| 异常兜底 | 外部服务不可用统一返回 `2001`；不向前端透出上游原始错误与密钥 |
| 日志脱敏 | 关闭传输层日志，避免打印含 key 的请求 URL |

工具调用失败时按「尽量给出可用结果」原则降级：例如天气缺失不影响路线方案返回，部分出行方式缺失时仅返回成功获取的方案。

---

## 测试

```bash
mvn test
```

测试不依赖本地数据库与外网密钥：服务层使用 Mockito，接口层使用 `@WebMvcTest`，Agent 链路通过 mock 的 `ChatModel` / `McpClient` 覆盖工具循环、超时重试、轮次上限与 JSON 校验重问，并包含不连库的 MyBatis XML 绑定测试。

---

## 安全与工程约束

- **密钥不入库**：`application.yml` 只保留环境变量占位符；真实密钥放在被忽略的 `application-local.yml` 或环境变量中；
- **密码安全**：BCrypt 哈希存储；登录失败不区分「用户不存在」与「密码错误」；
- **越权防护**：用户身份一律取自 Session，不接受请求体传入的 `userId`；管理员接口做角色校验；
- **Session 安全**：Cookie 设置 `HttpOnly`、`SameSite=Lax`，超时 30 分钟，登出立即失效；
- **输入校验**：Bean Validation 统一校验请求体，异常由全局处理器转换为统一响应。

---

## 常见问题

**`release version 17 not supported`**
`JAVA_HOME` 指向了 JDK 8，请切换为 JDK 17。

**启动报数据库连接失败 / `Access denied`**
未配置 `spring.datasource.password` 或环境变量 `DB_PASSWORD`。

**方案比选返回 `2001`**
检查 `amap-key` / `DEEPSEEK_API_KEY` 是否有效；高德 Key 需开通 Web 服务。若 `APP_MCP_AMAP_URL` 配置错误也会导致该错误。

**方案比选返回 `2002`**
模型两次输出均未通过 JSON 校验，可稍后重试或检查模型服务状态。

**重复执行 `schema.sql` 后数据丢失**
`schema.sql` 会删除并重建全部表，属于预期行为；重新执行 `data.sql` 即可恢复初始数据。

**想恢复初始演示数据**
停止应用后重新执行 `sql/schema.sql` 与 `sql/data.sql`。
