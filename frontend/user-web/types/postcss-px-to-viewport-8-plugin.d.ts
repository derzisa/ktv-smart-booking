/**
 * postcss-px-to-viewport-8-plugin 未随包提供类型声明（无 .d.ts），
 * 这里补一份最小声明，避免 vite.config.ts 在 strict 下报"隐式 any"。
 * 若上游后续补了类型，可删除本文件。
 */
declare module 'postcss-px-to-viewport-8-plugin' {
  interface PxToViewportOptions {
    unitToConvert?: string
    viewportWidth?: number
    unitPrecision?: number
    propList?: string[]
    viewportUnit?: string
    fontViewportUnit?: string
    selectorBlackList?: string[]
    minPixelValue?: number
    mediaQuery?: boolean
    replace?: boolean
    exclude?: RegExp[]
    landscape?: boolean
    landscapeUnit?: string
    landscapeWidth?: number
  }

  /**
   * 返回的就是一个 postcss 插件对象：只声明最小结构（postcssPlugin 标识 + 任意钩子），
   * 避免把 postcss 的类型也拉进来（postcss 是 vite 的传递依赖，不在批准依赖清单里）。
   */
  interface PxToViewportPlugin {
    postcssPlugin: string
    [hook: string]: unknown
  }

  const plugin: (options?: PxToViewportOptions) => PxToViewportPlugin

  export default plugin
}
