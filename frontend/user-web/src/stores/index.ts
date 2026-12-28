import { createPinia } from 'pinia'

/**
 * 单例 Pinia 实例。
 * 单独导出是为了让非组件代码（如 utils/request.ts）也能在 app.use(pinia) 之前安全取到 store。
 */
export const pinia = createPinia()
