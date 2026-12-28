/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** 页面标题前缀 */
  readonly VITE_APP_TITLE: string
  /** 当前构建环境标识，用于自检页展示 */
  readonly VITE_APP_ENV: 'development' | 'test' | 'production'
  /** 请求层 baseURL，默认 /api（AGENTS §5.1） */
  readonly VITE_API_BASE_URL: string
  /** 'true' 时请求层挂载本地 mock adapter（全量 mock，离线开发用） */
  readonly VITE_USE_MOCK: string
  /**
   * 'true' 时只拦交易域接口（/bookings、/orders）走 mock，其余放行到真实后端。
   * 用于 transaction-service 未部署、store/user 服务已就绪的过渡期。
   */
  readonly VITE_USE_MOCK_BOOKING: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
