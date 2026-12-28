/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_APP_TITLE: string
  readonly VITE_API_BASE_URL: string
  readonly VITE_PROXY_TARGET?: string
  readonly VITE_USER_SERVICE_TARGET?: string
  /** M4 管理端接口 mock 开关（后端就绪后置 false 并删除 m4Mock.ts） */
  readonly VITE_M4_MOCK?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}

// Element Plus 按需样式为 .mjs 资源，无类型声明；显式声明避免 vue-tsc 报错
declare module 'element-plus/es/components/*/style/css'
