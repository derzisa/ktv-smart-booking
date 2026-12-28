import pluginVue from 'eslint-plugin-vue'
import tseslint from 'typescript-eslint'

/**
 * ESLint 扁平配置（ESLint 10）
 * 只引入 eslint-plugin-vue 与 typescript-eslint 两个规则来源，不额外引入样式类插件。
 */

const vueConfigs = pluginVue.configs['flat/essential']

// eslint-plugin-vue 的 flat 配置里，解析器挂在 `files` 限定为 *.vue 的那一段
const vueParserConfig = vueConfigs.find((config) => Array.isArray(config.files) && config.files.length > 0)
const vueParser = vueParserConfig?.languageOptions?.parser

export default [
  {
    ignores: ['dist/**', 'node_modules/**', 'screenshots/**', 'public/**', 'src/components.d.ts'],
  },

  ...vueConfigs,
  ...tseslint.configs.recommended,

  {
    // typescript-eslint 的 base 段把 TS 解析器设成了全局解析器，这里对 .vue 还原：
    // 外层用 vue-eslint-parser 解析 SFC，<script lang="ts"> 再委托给 TS 解析器
    files: ['**/*.vue'],
    languageOptions: {
      parser: vueParser,
      parserOptions: {
        parser: tseslint.parser,
        sourceType: 'module',
      },
    },
  },

  {
    files: ['**/*.{ts,vue}'],
    rules: {
      // AGENTS §7.4：组件一律 script setup，禁止 Options API
      'vue/component-api-style': ['error', ['script-setup']],
      'vue/multi-word-component-names': ['error', { ignores: ['App'] }],

      '@typescript-eslint/no-unused-vars': [
        'error',
        { argsIgnorePattern: '^_', varsIgnorePattern: '^_' },
      ],
      '@typescript-eslint/consistent-type-imports': [
        'error',
        { prefer: 'type-imports', fixStyle: 'inline-type-imports' },
      ],

      eqeqeq: ['error', 'always'],
      'prefer-const': 'error',
      'no-var': 'error',
      'no-console': ['error', { allow: ['warn', 'error'] }],
      'no-debugger': 'error',
    },
  },
]
