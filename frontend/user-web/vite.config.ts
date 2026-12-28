import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { VantResolver } from 'unplugin-vue-components/resolvers'
import pxToViewport from 'postcss-px-to-viewport-8-plugin'

/**
 * 用户端 H5 构建配置
 *
 * 说明（对齐 AGENTS §4.2 / §7.4）：
 * - Vant 组件按需引入（unplugin-vue-components），不整包注册
 * - 移动端适配：px → vw，设计基准 375（Vant 官方推荐做法，Vant 自身样式同为 375 基准）
 * - `@` 别名指向 src，跨目录引用不再写 ../../
 * - 不配置 server.proxy：网关属于 M2，且 API 契约未冻结（D-03），本阶段只跑本地 mock
 */
export default defineConfig({
  plugins: [
    vue(),
    Components({
      dts: 'src/components.d.ts',
      resolvers: [VantResolver()],
    }),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    host: true,
    port: 5173,
    // 所有 /api 统一走网关 9000（与 deploy/nginx/*.conf 一致）。
    // 早期按前缀直连服务的分流已废弃：网关已覆盖 user/store/transaction 全部路由，
    // dev 与容器行为一致，网关鉴权在开发环境同样生效。
    proxy: {
      '/api': { target: 'http://localhost:9000', changeOrigin: true },
    },
  },
  optimizeDeps: {
    // 把按需引入的 Vant 运行时与样式显式列进预构建。
    // 不列的话，开发期首次打开某个页面会中途发现新依赖 → 重新预构建 → 整页 reload，
    // 控制台会闪一次 dynamic import 失败。列全后一次构建到底，dev 也更稳。
    // 新增 Vant 组件时在此补一行。
    include: [
      'vant/es',
      'vant/es/toast/style',
      'vant/es/dialog/style',
      'vant/es/button/style/index',
      'vant/es/cell/style/index',
      'vant/es/cell-group/style/index',
      'vant/es/empty/style/index',
      'vant/es/nav-bar/style/index',
      'vant/es/skeleton/style/index',
      'vant/es/checkbox/style/index',
      'vant/es/tab/style/index',
      'vant/es/tabs/style/index',
      'vant/es/tag/style/index',
      'vant/es/tabbar/style/index',
      'vant/es/tabbar-item/style/index',
      'vant/es/field/style/index',
      'vant/es/icon/style/index',
      'vant/es/list/style/index',
      'vant/es/popup/style/index',
      'vant/es/picker/style/index',
      'vant/es/time-picker/style/index',
    ],
  },
  css: {
    postcss: {
      plugins: [
        pxToViewport({
          unitToConvert: 'px',
          viewportWidth: 375,
          unitPrecision: 5,
          propList: ['*'],
          viewportUnit: 'vw',
          fontViewportUnit: 'vw',
          selectorBlackList: ['ignore-vw'],
          minPixelValue: 1,
          mediaQuery: false,
          replace: true,
          exclude: [],
          landscape: false,
        }),
      ],
    },
  },
  build: {
    // 微信内置浏览器（X5 / WKWebView）仍有 ES2018 级别的内核，不采用更激进的目标
    target: 'es2018',
    sourcemap: false,
  },
})
