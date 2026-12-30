// 宿主壳 helper (生命周期/inject composable 直调无组件上下文时的统一挂载壳):
// 吃生命周期钩子 / inject 的 composable 直调没有组件上下文 —— createApp + defineComponent
// 挂到 jsdom div, setup 同步执行并收返回值; 返回 [result, app], 用例收尾调 app.unmount() 清理
// (触发 onUnmounted)。需要 KeepAlive 开合 / 路由等更重的壳时自建宿主组件 (见 use-keep-alive-refresh.test.ts)
import { createApp, defineComponent } from 'vue'
import type { App } from 'vue'

export function withSetup<T>(composable: () => T): [T, App] {
  let result: T | undefined
  const app = createApp(
    defineComponent({
      setup() {
        result = composable()
        return () => {} // 空渲染函数, 压掉「缺 render/template」警告
      },
    }),
  )
  app.mount(document.createElement('div'))
  if (result === undefined) throw new Error('withSetup: setup 未同步产出结果')
  return [result, app]
}
