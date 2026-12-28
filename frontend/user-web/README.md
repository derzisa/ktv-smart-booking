# frontend/user-web — 用户端 H5

KTV 智能预约平台的顾客端（移动浏览器 + 微信内置浏览器）。

**功能**：登录注册、门店 / 包厢 / 套餐浏览、按时间区间预约、订单模拟支付、我的预约、AI 智能预约助手。

## 技术栈

Vue 3.5 + Vite 8 + TypeScript 5.9 + Vant 4.10 + Pinia 4 + Vue Router 5，包管理 pnpm。

> TypeScript 锁在 5.9：vue-tsc 3.3 不支持 TS 7（TS 7 移除了 `./lib/tsc` 导出），装最新版会直接报 `ERR_PACKAGE_PATH_NOT_EXPORTED`。

## 命令

```bash
pnpm install      # 安装依赖
pnpm dev          # 开发服务器，默认 5173
pnpm build        # 类型检查 + 生产构建（产物在 dist/）
pnpm preview      # 预览构建产物
pnpm lint         # ESLint，--max-warnings 0
pnpm typecheck    # 只做类型检查
```

## 目录

```
src/
├── api/          # 一个后端模块一个文件；mock/ 是本地假数据与 adapter
├── components/   # 通用组件（PageState 是三态容器）
├── views/        # 页面
├── router/       # 路由表
├── stores/       # Pinia
├── utils/        # request.ts（唯一可 import axios 的文件）、format.ts、auth.ts
├── types/        # 与后端契约对齐的 TS 类型
└── styles/
```

## 环境变量

`.env.development` / `.env.test` / `.env.production` 三套，只放非敏感配置，必须入库；真实密钥只能写 `.env.local`（已忽略）。

| 变量 | 说明 |
|---|---|
| `VITE_APP_TITLE` | 页面标题 |
| `VITE_APP_ENV` | 环境标识，自检页会显示 |
| `VITE_API_BASE_URL` | 请求层 baseURL，默认 `/api` |
| `VITE_USE_MOCK` | `true` 时挂载本地 mock adapter |

## Mock

`src/api/mock/` 挂在 axios adapter 层，不是在各 api 函数里写 `if (mock)`。这样"带 token / 解包 / 401 / toast"四条拦截器逻辑在 mock 模式下同样执行，不会出现"mock 通了、真接口全崩"。

自检页上可切换场景，也可直接用 URL：

- `?mock=empty` — 空数据
- `?mock=error` — 服务端 500 错误
- `?mockDelay=5000` — 把延迟拉到 5 秒，用来看"加载中"

接真后端时把 `VITE_USE_MOCK` 置 `false`。

## 约定（见 AGENTS.md §3）

- `Long` 型 ID 一律按 `string` 处理，不转 number
- 金额一律整数分，展示用 `formatAmount()`
- 时间提交必须 `toApiDateTime()`（带 `+08:00`），**禁止** `new Date().toISOString()`
- 业务错误只判断 `code`（如 40901 区间冲突），不用 `message` 做逻辑
- 组件一律 `<script setup lang="ts">`，Options API 会被 lint 拦下
