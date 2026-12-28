import { fileURLToPath, URL } from 'node:url'

import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import { defineConfig, loadEnv } from 'vite'

// 说明：所有 /api 统一走网关 9000（与 deploy/nginx/*.conf 一致）。
// 早期 /api/auth、/api/staff、/api/customers 直连 8082 的分流已废弃，
// 网关已覆盖 user/store/transaction 全部路由。
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const gateway = env.VITE_PROXY_TARGET || 'http://localhost:9000'

  return {
    plugins: [
      vue(),
      AutoImport({
        imports: ['vue', 'vue-router', 'pinia'],
        dts: 'src/types/auto-imports.d.ts',
        resolvers: [ElementPlusResolver()]
      }),
      Components({
        resolvers: [ElementPlusResolver()],
        dts: 'src/types/components.d.ts'
      })
    ],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url))
      }
    },
    server: {
      // 两前端统一基准（ADR-002 方案B）：admin-web 固定 5174，strictPort 防止端口被静默顺延
      port: 5174,
      strictPort: true,
      proxy: {
        // 所有 /api 统一走网关（全链路路径一致，不重写）
        '/api': {
          target: gateway,
          changeOrigin: true
        }
      }
    }
  }
})
