# KTV 智能预约与门店运营平台

面向连锁 KTV 的多门店预约与运营平台：支持按任意时间区间预约包厢、套餐下单、订单模拟支付、到点自动开门（模拟）、管理端运营查看，以及 AI 智能预约助手。

## 1. 功能概览

**用户端 H5**

- 注册登录、浏览门店 / 包厢 / 套餐
- 选包厢 + 任意时间区间 + 套餐创建预约，生成待支付订单
- 模拟支付、取消预约、待支付超时自动关闭并释放占用
- 到点自动触发模拟开门、到点自动完成
- AI 智能预约助手：对话式查门店、查房间、查套餐、预订与取消（确认后执行）

**管理端 Web**

- 员工登录与员工管理（总部 / 门店两级权限）
- 门店、包厢、套餐管理
- 预约、订单、开门记录查询
- 门店账号只能查看本店数据

## 2. 架构

4 个微服务、5 个业务模块：

| 模块 | 端口 | 职责 |
|---|---|---|
| `ktv-gateway` | 9000 | 唯一对外入口，路由与 JWT 鉴权 |
| `store-service` | 8081 | 门店、包厢类型、包厢、套餐 |
| `user-service` | 8082 | 顾客与员工账号、登录、资料 |
| `transaction-service` | 8083 | 预约 booking、订单 order、开门事件 device |
| `ai-assistant-service` | 8084 | AI 智能预约助手（经 Feign 调用 `transaction-service` 与 `store-service` 内部只读接口） |

公共模块 `ktv-common` 提供统一响应、错误码、异常、Jackson、JWT、MyBatis-Plus 配置。

**中间件**：MySQL 8（业务数据）、Redis（AI 会话与确认令牌、可选座位表与按房锁）、RabbitMQ（可选异步落库与延迟关单消息）、Nacos 3.1.1（注册与配置）。

**预约并发**：同一包厢同一时间区间不允许重叠，由 MySQL 行锁（`room_booking_guard`）+ 冲突 SQL 保证；可通过配置启用 Redis 按房锁、Redis + Lua 座位表与 RabbitMQ 异步落库，开关默认走 MySQL 保守路径。

## 3. 目录结构

```
ktv-smart-booking/
├── AGENTS.md / README.md
├── backend/
│   ├── pom.xml                  ← 父 POM（聚合 + dependencyManagement）
│   ├── ktv-common/              ← 统一响应、错误码、异常、Jackson、JWT、MP 配置
│   ├── ktv-gateway/             ← Spring Cloud Gateway（9000，唯一对外入口）
│   ├── user-service/            ← 8082
│   ├── store-service/           ← 8081
│   ├── transaction-service/     ← 8083（booking / order / device；/internal/ai/** 供 AI 服务调用）
│   └── ai-assistant-service/    ← 8084（/api/ai/**：对话、工具调用、两阶段确认）
├── frontend/
│   ├── user-web/                ← Vue 3 + Vite + TS + Vant 4（移动 H5，5173）
│   └── admin-web/               ← Vue 3 + Vite + TS + Element Plus（PC，5174）
├── deploy/
│   ├── sql/                     ← 建表与演示数据脚本
│   ├── docker/                  ← 本地 Docker Compose 一键演示
│   └── nginx/                   ← 前端 Nginx 配置
├── docs/
│   ├── api/openapi.yaml         ← 接口契约
│   ├── standards/               ← 后端代码规范（类内方法排布）
│   └── architecture/            ← AI 服务架构说明
└── scripts/
    └── ai-eval/                 ← AI 助手真实模型回归脚本
```

## 4. 技术栈

| 层 | 选型 |
|---|---|
| 语言 | Java 21（LTS） |
| 框架 | Spring Boot 4.0.9 |
| 微服务 | Spring Cloud 2025.1.x + Spring Cloud Alibaba 2025.1.x |
| 注册/配置 | Nacos 3.1.1（单机） |
| 网关 | Spring Cloud Gateway |
| 服务调用 | OpenFeign |
| ORM | MyBatis-Plus 3.5.18（`mybatis-plus-spring-boot4-starter`） |
| 数据库 | MySQL 8.x / InnoDB |
| 缓存 | Redis（AI 会话、确认令牌、可选座位表与按房锁） |
| 消息队列 | RabbitMQ 4（Spring AMQP） |
| 接口文档 | springdoc-openapi 3.0.x |
| 构建 | Maven 3.9.x |
| 用户端 H5 | Vue 3 + Vite + TypeScript + Vant 4 + Pinia + Vue Router |
| 管理端 Web | Vue 3 + Vite + TypeScript + Element Plus + Pinia + Vue Router |
| 包管理 | pnpm |

版本升级与新增第三方依赖需经评审（见 [`AGENTS.md`](AGENTS.md) §2.7）。

## 5. 本机环境要求

| 组件 | 要求 |
|---|---|
| JDK | 21（如系统默认不是 21，构建/运行需显式设置 `JAVA_HOME`） |
| Maven | 3.9.x |
| Node / pnpm | Node 22.x / pnpm 11.x |
| Nacos | 3.1.1 单机，8848 服务端 / 8080 控制台 |
| MySQL | 8.x，3306；三个库：`ktv_user_db` / `ktv_store_db` / `ktv_transaction_db` |
| Redis | 本地 6379（AI 会话与确认需 `GETDEL`，要求 Redis ≥ 6.2）；按需启用 |
| RabbitMQ | 4.x，5672 / 管理台 15672（默认 `guest / guest`）；按需启用，开关默认关闭 |
| Docker | 可选，提供本机 Docker Compose 一键演示（无需宿主机 MySQL/Nacos/Java） |

## 6. 启动与构建

### 6.0 Docker Compose 一键演示（推荐）

本机安装 Docker Desktop 后，在仓库根目录：

```bash
cp deploy/docker/.env.example deploy/docker/.env
# 填 MYSQL_ROOT_PASSWORD、JWT_SECRET（>=32 字节）
docker compose -f deploy/docker/compose.yaml up -d --build
```

- H5：http://localhost:5173
- 管理端：http://localhost:5174
- 网关：http://localhost:9000
- Nacos 控制台：http://localhost:8080

启动参数、演示账号、初始化顺序与排障见 [`deploy/docker/README.md`](deploy/docker/README.md)。该环境仅用于本机演示。

### 6.1 初始化数据库

按顺序执行（只增不改）：

```bash
mysql -uroot -p < deploy/sql/V1__create_store_tables.sql
mysql -uroot -p < deploy/sql/V2__create_user_tables.sql
mysql -uroot -p < deploy/sql/V3__seed_store_demo_data.sql
mysql -uroot -p < deploy/sql/V4__create_transaction_tables.sql
```

### 6.2 启动 Nacos

```bash
sh startup.sh -m standalone   # Windows: startup.cmd -m standalone
# 控制台 http://localhost:8080/nacos
```

### 6.3 后端

必须注入两个环境变量（**禁止写进任何文件或提交**）：

- `JWT_SECRET`：≥ 32 字节；`user-service` 与 `ktv-gateway` **两个进程都要配且一致**
- `MYSQL_PASSWORD`：本机 MySQL root 密码

```bash
cd backend
JWT_SECRET=<至少32字节> MYSQL_PASSWORD=<本机密码> \
mvn -DskipTests package

# 分别启动（顺序：Nacos → store/user/transaction/ai-assistant → gateway）
java -jar store-service/target/*.jar
java -jar user-service/target/*.jar
java -jar transaction-service/target/*.jar
java -jar ai-assistant-service/target/*.jar
java -jar ktv-gateway/target/*.jar
```

AI 助手额外环境变量（仅 `ai-assistant-service` 需要；默认 `KTV_AI_ENABLED=false` 不连模型、`/api/ai/**` 返回 50301）：`KTV_AI_ENABLED=true`、`AI_BASE_URL`（OpenAI 兼容地址）、`AI_MODEL`、`AI_API_KEY`；Redis 沿用 `REDIS_HOST/REDIS_PORT`（默认 `127.0.0.1:6379`）。

端口：gateway 9000、store 8081、user 8082、transaction 8083、ai-assistant 8084。走网关统一入口 `http://localhost:9000/api/...`。

### 6.4 前端

```bash
cd frontend/user-web && pnpm install && pnpm dev            # http://localhost:5173
cd frontend/admin-web && pnpm install && pnpm dev --port 5174  # http://localhost:5174
```

Mock 开关（`.env.development`）：

- 用户端：`VITE_USE_MOCK`（全量）、`VITE_USE_MOCK_BOOKING`（只拦预约/订单）；接真后端时均设 `false`
- 管理端：`VITE_M4_MOCK=false` 才走真实接口

## 7. 测试与校验

```bash
# 后端全量测试（需 MySQL 与 JWT_SECRET）
cd backend && mvn test

# 单个服务
mvn -pl transaction-service -am test

# 前端
cd frontend/user-web && pnpm typecheck && pnpm lint && pnpm build
cd frontend/admin-web && pnpm lint && pnpm build
```

AI 助手真实模型回归脚本（需后端与模型已启动，通过环境变量传入测试账号）：

```bash
AI_EVAL_PHONE=<手机号> AI_EVAL_PASSWORD=<密码> node scripts/ai-eval/run.mjs
```
