import pluginVue from 'eslint-plugin-vue'
import tseslint from 'typescript-eslint'

// 说明：未开启 no-undef。TS 的未定义标识符检查由 vue-tsc（pnpm build）负责，
// ESLint 只做代码风格与 Vue/TS 规则，避免与 auto-import 的全局声明打架。
const vueConfigs = pluginVue.configs['flat/recommended'].map((config) => ({
  ...config,
  files: ['**/*.vue']
}))

export default tseslint.config(
  {
    name: 'app/ignores',
    ignores: [
      'dist/**',
      'node_modules/**',
      'src/types/auto-imports.d.ts',
      'src/types/components.d.ts'
    ]
  },
  ...tseslint.configs.recommended,
  ...vueConfigs,
  {
    name: 'app/vue-typescript',
    files: ['**/*.vue'],
    languageOptions: {
      parserOptions: {
        parser: tseslint.parser,
        extraFileExtensions: ['.vue']
      }
    },
    rules: {
      // 视图组件按 HomeView / MockDemoView 命名；App.vue 是根组件，允许单词
      'vue/multi-word-component-names': 'off'
    }
  }
)
