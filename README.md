# Agent 智能出行决策系统（travel-decision）

> 高校《数据库实训 2》课程项目 · 报告题目《Agent 智能出行决策系统设计与实现》
>
> 城市日常出行场景：用户输入起点、终点、出发时间（可选自然语言），后端 Agent 调用外部高德地图 MCP 获取公交/驾车/骑行/步行方案与天气，校验后落库；用户比选并「选定」生成行程，可完成/取消/评分；管理员只读查看用户列表与全站统计。Agent 的定位是**决策参谋**：只给候选方案、排序与理由，不替用户做选择。

## 当前状态（截至 2026-12-22）

- **后端接口 1–13 已全部实现**，统一返回 `{code, message, data}`，登录态用 `HttpSession` + 拦截器（`/api/**` 未登录 401、`/api/admin/**` 非 admin 403）。
- **前端四个页面已实现**（原生 HTML/CSS/JS，无构建工具）：`login.html` 登录/注册、`compare.html` 方案比选与历史快照、`trips.html` 我的行程（完成/取消/评分）、`admin.html` 管理员后台（统计 + 用户列表）；已用无头浏览器完成前后端联调，页面截图见工作区 `docs/screenshots/`。
- 自动化测试 `mvn test` 覆盖服务层、接口切片、Agent 工具循环与 Mapper XML 绑定，**不依赖数据库与密钥**（当前 155 用例全绿）；真实 MySQL + 高德 MCP + DeepSeek 主链路已实机验证。

## 技术栈

| 组件 | 版本 / 选型 |
|---|---|
| JDK | Java 17 |
| 构建 | Maven 3.9.x |
| 框架 | Spring Boot 3.5.16 |
| Agent | LangChain4j BOM 1.25.0（`langchain4j-open-ai` + `langchain4j-mcp` 1.25.0-beta35），低层 API + 手写工具循环（≤5 轮、单工具 25s 硬超时、失败重试 1 次） |
| LLM | DeepSeek `deepseek-chat`（`https://api.deepseek.com/v1`） |
| MCP | 高德地图 MCP（Streamable HTTP，`https://mcp.amap.com/mcp?key=...`） |
| ORM | MyBatis 3.0.5（注解 + XML） |
| 数据库 | MySQL 8.0（库名 `travel_decision`，4 表 3 外键） |
| 密码 | `spring-security-crypto` BCrypt |

## 目录结构

```
travel-decision/
├─ pom.xml
├─ sql/
│   ├─ schema.sql                  # 建库建表、约束、索引、注释（可重复执行）
│   └─ data.sql                    # 演示数据：3 账号 / 4 查询 / 12 方案 / 3 行程（三种状态）
├─ src/main/
│   ├─ java/com/future/traveldecision/
│   │   ├─ controller/             # AuthController / PlanController / TripController / AdminController
│   │   ├─ service/                # AuthService / PlanCompareService / TripService / AdminService
│   │   ├─ mapper/                 # User / RouteRequest / RoutePlan / Trip / Stats
│   │   ├─ entity/  dto/           # 表实体与请求响应对象
│   │   ├─ agent/                  # PlanDecisionAgent、McpToolInvoker、AgentJsonValidator、PromptTemplates、AgentClientFactory
│   │   ├─ interceptor/ config/    # 登录与角色拦截器、BCrypt 配置
│   │   ├─ exception/ common/      # BizException、GlobalExceptionHandler、Result、ErrorCodes
│   │   └─ smoke/AgentSmokeMain    # 最小连通冒烟 main（D1）
│   └─ resources/
│       ├─ application.yml         # 配置；密钥只走环境变量 / 本地私有文件
│       ├─ mapper/*.xml            # 复杂 SQL（三表 JOIN、带条件更新、聚合）
│       ├─ logback.xml             # 日志（关闭传输层日志，避免打印含 key 的 URL）
│       └─ static/                 # 页面：login / compare / trips / admin + js / css
└─ src/test/                       # 自动化测试（不依赖 DB 与密钥）
```

## 快速开始

### 1. 环境要求

- JDK 17（若本机默认是 JDK 8，编译/运行前需设置 `JAVA_HOME` 指向 JDK 17）
- Maven 3.9.x
- MySQL 8.0，已启动并知道 root 账号密码

### 2. 配置密钥（二选一：环境变量 / 本地私有文件，不要写进 `application.yml`）

**方式 A（推荐本地开发）**：在 `src/main/resources/` 下新建 `application-local.yml`（已被 `.gitignore` 忽略，不会被提交），只写要覆盖的项：

```yaml
spring:
  datasource:
    password: 你的MySQL密码

app:
  ai:
    api-key: 你的DeepSeek key
  mcp:
    amap-key: 你的高德key
```

`application.yml` 已通过 `spring.config.import: optional:classpath:application-local.yml` 可选导入该文件（文件不存在也不影响启动），其中的值优先于 `application.yml` 中的 `${环境变量:默认值}`。

**方式 B**：设置环境变量，变量与 `application.yml` 中的占位符一一对应：

| 变量 | 是否必填 | 说明 |
|---|---|---|
| `DB_PASSWORD` | 必填（启动应用时） | MySQL 密码 |
| `DB_USERNAME` | 可选 | 默认 `root` |
| `DB_URL` | 可选 | 默认 `jdbc:mysql://localhost:3306/travel_decision?...` |
| `AMAP_KEY` | 调用比选时必填 | 高德地图 Web 服务 key |
| `DEEPSEEK_API_KEY` | 调用比选时必填 | DeepSeek API key |
| `APP_MCP_AMAP_URL` | 可选 | 覆盖高德 MCP 地址（默认由 `AMAP_KEY` 拼接；演练故障时可指向不可达地址） |
| `DEEPSEEK_BASE_URL` | 可选 | 默认 `https://api.deepseek.com/v1` |

> 未配置 `DB_PASSWORD`（且 `application-local.yml` 无密码）时应用无法启动；缺 `AMAP_KEY` / `DEEPSEEK_API_KEY` 应用仍可启动，登录、行程、管理员接口正常，调用「方案比选」时返回 `2001 外部出行服务暂时不可用`。
>
> 前提交前确认 `git status` 里**没有** `application-local.yml`（已被忽略）；`application.yml` 中只保留 `${...}` 占位符。

### 3. 初始化数据库

在 `travel-decision` 目录执行（必须带 `--default-character-set=utf8mb4`）：

```bash
mysql --default-character-set=utf8mb4 -u root -p < sql/schema.sql
mysql --default-character-set=utf8mb4 -u root -p < sql/data.sql
```

`schema.sql` 会 `DROP DATABASE IF EXISTS travel_decision` 后重建，可重复执行（演示前重置数据也用它）。

### 4. 启动

命令行（Git Bash）：

```bash
export JAVA_HOME="D:\\AAAProgram Files\\Java\\jdk-17"     # 按本机 JDK 17 路径修改
export DB_PASSWORD=你的MySQL密码
export AMAP_KEY=你的高德key
export DEEPSEEK_API_KEY=你的DeepSeek key
"D:\\AAAProgram Files\\Maven\\apache-maven-3.9.9\\bin\\mvn" spring-boot:run
```

或在 IDEA 中运行 `com.future.traveldecision.TravelDecisionApplication`（Run Configuration 的 Environment variables 里配置上述变量；IDEA 的 Maven 设置需指向本机 Maven 3.9.9，不要用空模板 `~/.m2/settings.xml`）。

启动成功后访问 `http://localhost:8080`：未登录会跳到登录页，登录后普通用户进入「方案比选」，管理员进入「管理员后台」。

### 5. 演示账号（来自 `sql/data.sql`）

| 用户名 | 密码 | 角色 | 说明 |
|---|---|---|---|
| `admin` | `admin123` | admin | 管理员：用户列表、统计 |
| `zhanghao` | `user123` | user | 普通用户：行程 1 已完成评分 5、行程 2 已取消；请求 4 的方案 11/12 未选定，可用于演示「选定→完成→评分」 |
| `lisi` | `user123` | user | 普通用户：行程 3 为 `planned`，用于验证数据隔离 |

## 接口一览

| # | 方法 | 路径 | 说明 |
|---|---|---|---|
| 1 | POST | `/api/auth/register` | 注册（自动登录，role 固定 `user`） |
| 2 | POST | `/api/auth/login` | 登录（写 Session） |
| 3 | GET | `/api/auth/me` | 当前登录用户 |
| 4 | POST | `/api/auth/logout` | 登出（Session 立即失效） |
| 5 | POST | `/api/plans/compare` | 方案比选：表单三要素或自然语言 → Agent → 单事务落库 1 请求 + N 方案 |
| 6 | GET | `/api/plans/history?limit=10` | 本人最近查询快照（含方案，降级回看用） |
| 7 | POST | `/api/trips` | 选定方案生成行程（`{planId}`） |
| 8 | GET | `/api/trips?status=` | 我的行程列表（三表 JOIN，可按状态筛） |
| 9 | PATCH | `/api/trips/{id}/complete` | 完成行程（`planned → completed`） |
| 10 | DELETE | `/api/trips/{id}` | 逻辑取消行程（`planned → cancelled`，不删行） |
| 11 | POST | `/api/trips/{id}/rating` | 评分留言（仅 `completed` 且未评分，`rating` 1–5，`comment` ≤500） |
| 12 | GET | `/api/admin/users` | 管理员只读用户列表（不返回密码） |
| 13 | GET | `/api/admin/stats` | 管理员全站统计（计数、按方式聚合、热门 OD Top5、状态分布） |

常见错误码：`1000` 参数非法(400)、`1001` 未登录(401)、`1002` 无权限(403)、`1003` 不存在/无权访问(404)、`1101` 用户名已存在(409)、`1102` 用户名或密码错误(400)、`1201` 该方案已生成行程(409)、`1202` 当前状态不允许该操作(409)、`1203` 已评分(409)、`2001` 外部服务不可用(502)、`2002` Agent 输出不合法(502)、`9999` 系统异常(500)。

## 自动化测试

```bash
export JAVA_HOME="D:\\AAAProgram Files\\Java\\jdk-17"
"D:\\AAAProgram Files\\Maven\\apache-maven-3.9.9\\bin\\mvn" test
```

测试不依赖数据库与外网密钥：服务层用 Mockito，接口层用 `@WebMvcTest`，Agent 链路（工具循环、超时重试、JSON 校验重问、轮次上限）用 mock 的 `ChatModel` / `McpClient`；另有不连库的 MyBatis XML 绑定测试。

## 相关文档

课程文档位于工作区根目录 `../docs/`：`PRD.md`、`Architecture.md`、`Roadmap.md`、`D1_执行说明.md`～`D6_执行说明.md`、`测试报告.md`；协作约定与现状见 `../AGENTS.md`。

## 常见问题

- **`release version 17 not supported`**：`JAVA_HOME` 指到了 JDK 8，改成 JDK 17。
- **启动报数据库连接失败 / `Access denied`**：`application-local.yml` 里没有写 `spring.datasource.password`，环境变量也没设 `DB_PASSWORD`。
- **比选返回 `2001`**：检查 `application-local.yml` 或环境变量中的 `amap-key` / `AMAP_KEY`、`api-key` / `DEEPSEEK_API_KEY` 是否有效；高德 key 需已实名开通 Web 服务。
- **IDEA 依赖标红 / 没有 Maven 面板**：确认 Maven 设置为本机 Maven（`conf/settings.xml` 指向 D 盘本地仓库），必要时删除工程缓存后 `File → Open` 选 `pom.xml`。
- **想重新演示**：重新执行 `schema.sql` + `data.sql` 即可回到初始数据。
