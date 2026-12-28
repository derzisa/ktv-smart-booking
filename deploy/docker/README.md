# 本地 Docker Compose 一键演示（M5-02）

一条命令在本机拉起完整演示环境：MySQL 8 + Redis + RabbitMQ + Nacos 3.1.1 + 4 个 Spring Boot 服务 + 2 个前端站点。
不依赖宿主机已启动的 MySQL / Nacos / Java 服务，前端为 production 构建、无 mock。

## 1. 前置条件

- Docker Desktop 已安装且 daemon 运行中（`docker info` 能返回 ServerVersion）。
- 至少 6 GB 内存给 Docker（首次构建要跑 Maven + pnpm）。
- 宿主机端口空闲：`3307`（MySQL）、`6379`（Redis）、`5672`（RabbitMQ AMQP）、`15672`（RabbitMQ 管理台）、`8848`、`8080`（Nacos 服务端/控制台）、`9000`（网关）、`5173`（H5）、`5174`（管理端）。
  被占用时改 `.env` 里对应 `*_HOST_PORT` 即可。
- 首次构建需要访问 Docker Hub、Maven Central、npm registry。

## 2. 变量

```bash
cp deploy/docker/.env.example deploy/docker/.env
```

`.env` 里**必填**项：

| 变量 | 说明 |
|---|---|
| `MYSQL_ROOT_PASSWORD` | MySQL root 密码；同时作为三个服务的 `MYSQL_PASSWORD` |
| `JWT_SECRET` | JWT 签名密钥，**至少 32 字节**；user-service 与 gateway 必须一致 |
| `RABBITMQ_DEFAULT_PASS` | RabbitMQ 默认账号密码（`RABBITMQ_DEFAULT_USER` 默认 `ktv`）；transaction-service 连接 MQ 也用它 |

`.env` 已被 `deploy/docker/.gitignore` 忽略，禁止提交真实值。

预约按房锁开关（可选，默认 `guard`）：

| 变量 | 说明 |
|---|---|
| `BOOKING_LOCK_MODE` | `guard`（默认，不连 Redis，走 MySQL Guard）或 `redisson`（先抢 Redis 按房锁）；回滚改回 `guard` 重启即可 |
| `REDIS_HOST_PORT` | Redis 映射到宿主机的端口，默认 6379 |

超时关单 MQ（RabbitMQ，M6-20 基建）：

| 变量 | 说明 |
|---|---|
| `RABBITMQ_DEFAULT_USER` / `RABBITMQ_DEFAULT_PASS` | RabbitMQ 管理台与 transaction-service 连接账号密码；密码必填且只放 `.env` |
| `RABBITMQ_HOST_PORT` | AMQP 端口映射到宿主机，默认 5672 |
| `RABBITMQ_MANAGEMENT_HOST_PORT` | 管理台端口映射到宿主机，默认 15672 |
| `BOOKING_TIMEOUT_MQ_ENABLED` | 超时关单 MQ 总开关，默认 `false`（纯 30s 扫描兜底，不连 MQ）；`true` 启用 MQ 延迟消息主路（M6-22 起生效），回滚改回 `false` 重启即可 |

V4 异步落库（RabbitMQ，M6-25~M6-29，默认 `sync`/`false` 零行为变化）：

| 变量 | 默认 | 说明 |
|---|---|---|
| `BOOKING_PERSIST_MODE` | `sync` | `sync`（同步落库，行为与 V3 一致）或 `async`（创建返回 202 + `reservationId`，由 MQ 消费端落库，前端轮询 `creation-status`） |
| `BOOKING_PERSIST_MQ_ENABLED` | `false` | V4 落库 MQ 独立开关；`false` 不声明/不监听/不发布落库消息、不连 MQ；仅 `BOOKING_PERSIST_MODE=async` 且本开关 `true` 才走异步 |
| `BOOKING_PERSIST_ASYNC_HOLD_TTL_SECONDS` | `60` | `async` 下 Lua hold 存活秒数（比同步 30s 长，覆盖 MQ 排队 + 消费 + 重试；过期后由 DB Guard 终审兜底） |
| `BOOKING_PERSIST_MQ_MAX_RETRIES` | `3` | 消费端系统异常最大重试次数；总尝试次数 = 1 次首投 + 最多 3 次重试，达上限标记 `FAILED(50001)` 并进死信队列 |

**V4 回滚顺序（必须按此顺序，避免漏单/重复）：**

1. 保持 `BOOKING_PERSIST_MQ_ENABLED=true`，先把 `BOOKING_PERSIST_MODE` 从 `async` 切回 `sync` 并重启 transaction-service；此时新单直接同步落库返回 200，消费端监听仍在，存量队列里的落库消息会被继续消费排空；
2. 确认 `ktv.booking.persist.queue` 的 `messages`、`messages_unacknowledged` 都为 0（管理台或 `rabbitmqctl list_queues name messages messages_unacknowledged`）；
3. 再关闭 `BOOKING_PERSIST_MQ_ENABLED=false` 并重启；此时不声明队列、不建 MQ 连接、不发布消息；
4. 不要先关 `BOOKING_PERSIST_MQ_ENABLED`：队列里未消费的消息会变成孤儿，`async` 已返回 202 的单可能永远不落库。

> `async` 资格还要求 `BOOKING_SEAT_MODE=lua` 且 Redis 可用；`seat=db` 或 Redis 不可用时自动回落 `sync` 返回 200。`lock.mode` 在 `async` 下不生效（消费端由 DB Guard 终审）。

## 3. 命令

在仓库根目录执行：

```bash
# 拉起（首次会构建 4 个后端镜像 + 2 个前端镜像，耗时取决于网络）
docker compose -f deploy/docker/compose.yaml up -d --build

# 查看状态
docker compose -f deploy/docker/compose.yaml ps

# 跟踪日志
docker compose -f deploy/docker/compose.yaml logs -f gateway

# 停止（保留数据卷）
docker compose -f deploy/docker/compose.yaml down

# 彻底重置（删除 MySQL/Nacos 数据卷，下次 up 重新执行初始化 SQL）
docker compose -f deploy/docker/compose.yaml down -v
```

只改某个服务时：

```bash
docker compose -f deploy/docker/compose.yaml up -d --build --no-deps store-service
```

## 4. 访问地址

| 入口 | 地址 |
|---|---|
| 用户端 H5 | http://localhost:5173 |
| 管理端 | http://localhost:5174 |
| 网关 | http://localhost:9000 |
| Nacos 控制台 | http://localhost:8080 （服务端 8848） |
| RabbitMQ 管理台 | http://localhost:15672 （账号密码为 `.env` 的 `RABBITMQ_DEFAULT_USER` / `RABBITMQ_DEFAULT_PASS`） |

### 演示账号（仅本地演示数据，由 `init/90-demo-accounts.sql` 写入）

| 角色 | 手机号 | 密码 |
|---|---|---|
| 总部管理员（role=1） | `18800000000` | `Admin@12345` |
| 门店员工（role=2，演示·西湖文化广场店） | `18800000002` | `Store@12345` |
| 顾客 | `18800000001` | `Customer@12345` |

密码在库里只存 BCrypt 哈希。生产/真实环境不要使用这些账号。

## 5. 拓扑

```text
浏览器 :5173 / :5174
   └─ Nginx（每站点一个容器，静态 dist + SPA fallback）
        └─ gateway:9000（/api 反代，路径不重写）
             ├─ user-service:8082
             ├─ store-service:8081
             └─ transaction-service:8083
                  ├─ mysql:3306（ktv_user_db / ktv_store_db / ktv_transaction_db）
                  ├─ redis:6379（预约按房锁，V2；Redis 故障自动回 Guard）
                  └─ rabbitmq:5672（超时关单延迟消息 M6-20；V4 落库队列 ktv.booking.persist.queue，默认开关 false 不连）
所有 Spring 服务注册到 nacos:8848
```

## 6. MySQL 初始化顺序

MySQL 数据卷为空时，`/docker-entrypoint-initdb.d` 按文件名顺序执行：

| 顺序 | 文件 | 内容 |
|---|---|---|
| 10 | `deploy/sql/V1__create_store_tables.sql` | 建 `ktv_store_db` + 门店 5 表 |
| 20 | `deploy/sql/V2__create_user_tables.sql` | 建 `ktv_user_db` + 顾客/员工表 |
| 30 | `deploy/docker/init/30-demo-stores.sql` | 6 家演示门店（城市覆盖杭州/宁波/上海/苏州/南京） |
| 40 | `deploy/sql/V3__seed_store_demo_data.sql` | 包厢类型、套餐、每店 3 个包厢（依赖 30 的门店） |
| 50 | `deploy/sql/V4__create_transaction_tables.sql` | 建 `ktv_transaction_db` + 预约/订单/Guard/开门事件 |
| 60 | `deploy/docker/init/60-guard-rows.sql` | 为每个包厢补一条 `room_booking_guard` 行（设计文档 §18 要求，缺了创建预约会 40401） |
| 90 | `deploy/docker/init/90-demo-accounts.sql` | 总部/门店员工/顾客演示账号 |

> V1–V4 只补了 `CREATE DATABASE IF NOT EXISTS` + `USE` 两行头，表结构与演示数据语义未改。
> V3 原本假设库里已有门店，空库直跑会得到 0 家门店；所以 30 号文件在 V3 之前补演示门店。

## 7. 排障

| 现象 | 处理 |
|---|---|
| `up` 报端口被占用 | 改 `.env` 的 `MYSQL_HOST_PORT` / `GATEWAY_HOST_PORT` / `H5_HOST_PORT` / `ADMIN_HOST_PORT` / `NACOS_*_PORT` |
| gateway 无路由 | 确认四个服务在 Nacos 控制台 `http://localhost:8080` 已注册；`logs -f gateway` 看 `lb://` 解析 |
| 服务反复重启 | `logs -f <service>` 查 `MYSQL_PASSWORD` / `JWT_SECRET` 是否注入；JWT_SECRET 少于 32 字节会启动失败 |
| 初始化 SQL 没生效 | 只在**空数据卷**执行；改完 SQL 必须 `down -v` 再 `up` |
| 前端 404 / 白屏 | 确认容器 healthy：`docker compose ... ps`；Nginx 已配置 SPA fallback |
| 中文门店/套餐名乱码、按中文筛选查不到 | 初始化 SQL 由 mysql 客户端执行，已用 `mysql-client.cnf` 固定 utf8mb4；改过配置需 `down -v` 重建 |
| 支付报 500 `Table 'ktv_transaction_db.ORDERS' doesn't exist` | 本镜像已用 `--lower-case-table-names=1` 对齐 Windows；若自行改过 MySQL 参数，需 `down -v` 重建数据卷 |
| 构建很慢 | 首次要下载 Maven/npm 依赖；后续会命中层缓存。只改前端时可单独 `--build user-web` |
| Nacos 鉴权 | 本地演示已设 `NACOS_AUTH_ENABLE=false`；开启鉴权需同时给四个服务补 nacos 用户名/密码 |
| RabbitMQ 队列 TTL 改短不生效 | 队列级 `x-message-ttl` 在首次建队时固定，之后不能修改；改短 TTL 验证需在管理台删除队列或 `docker compose -f deploy/docker/compose.yaml down -v` 重建 RabbitMQ 数据卷（会清空队列与卷） |
| V4 异步落库回滚后队列还有消息 | 按上面「V4 回滚顺序」：先切 `BOOKING_PERSIST_MODE=sync` 保持 `BOOKING_PERSIST_MQ_ENABLED=true` 让消费端排空 `ktv.booking.persist.queue`，确认积压为 0 后再关 MQ 开关；管理台可查 `ktv.booking.persist.queue` / `ktv.booking.persist.dlq` 与 `ktv.booking.persist.exchange` |
| RabbitMQ 管理台登录失败 / 服务连不上 | 确认 `.env` 已填 `RABBITMQ_DEFAULT_PASS` 并重新 `up -d rabbitmq`；容器内服务账号取自 `RABBITMQ_DEFAULT_USER` / `RABBITMQ_DEFAULT_PASS` |
| 数据恢复 | `down -v` 后重新 `up` 会重跑全部初始化 SQL，回到初始演示数据 |

## 8. 边界

- 仅本机演示：不部署服务器、不配域名/HTTPS/CI/CD/K8s（M5-02 Non-goals）。
- 数据卷：`ktv-demo_mysql-data`、`ktv-demo_redis-data`、`ktv-demo_rabbitmq-data`、`ktv-demo_nacos-data`、`ktv-demo_nacos-logs`；`down -v` 一并删除。
- 服务端口映射到宿主机 `127.0.0.1:18081/18082/18083`（容器内仍是 8081–8083），避开本机 IDEA 进程占用；仅本机可访问，不要暴露到公网。
