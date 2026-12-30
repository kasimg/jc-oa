// @vitest-environment jsdom
// useKeepAliveRefresh 宿主壳四钉 (多标签刀1 口径, 语义见 composable 头注释):
// ① 露面(含首启 —— KeepAlive 下 onMounted/onActivated 双触发)reload 恰一次, 不双发;
// ② 离开记 window.scrollY, 回来恢复到当次记录;
// ③ 恢复后 SCROLL_POS 该键被清 —— 两次往返, 第二次回来 scrollTo 收到当次值不再吃旧值;
// ④ key 是 setup 时固化的 routeTabKey: 离开后换路由再回来, 恢复的仍是固化键记录的格子
//    (routeTabKey: 带 params 的路由取 fullPath, 其余取 name —— 见 utils/route-key.ts)。
// 宿主壳形态: 真实 vue-router(memory history) + <KeepAlive> 包宿主组件, v-if 切换触发
// deactivated/activated。不复用 withSetup: 它只够裸挂 composable, KeepAlive 开合须自建壳。
// jsdom 的 window.scrollTo 会报 Not implemented 噪音, 桩掉; scrollY 是自带 setter 的访问器, 直接赋值。
import { afterEach, describe, expect, it, vi } from 'vitest'
import { KeepAlive, createApp, defineComponent, h, nextTick, ref } from 'vue'
import type { App, Component, Ref } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import type { Router } from 'vue-router'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { flushPromises } from './helpers/flushPromises'

interface Shell {
  reload: ReturnType<typeof vi.fn>
  scrollTo: ReturnType<typeof vi.fn>
  show: Ref<boolean>
  router: Router
  app: App
  host: HTMLDivElement
}

/** 建壳: 路由先落到 path 再挂载 (routeTabKey 在 setup 时固化, 挂载前 currentRoute 必须就位)。
 *  每例独立 app 且用唯一 fullPath 当键 (/page/<用例名>) —— SCROLL_POS 是 composable 的模块级
 *  Map 且不导出, 键不重复即天然隔离, 防跨用例串格。 */
async function buildShell(path: string): Promise<Shell> {
  const reload = vi.fn()
  const scrollTo = vi.fn()
  window.scrollTo = scrollTo
  const show = ref(false)
  // 宿主用普通 options 对象而非 defineComponent: 文件只留 ShellComp 一处组件定义
  // (vue/one-component-per-file 按调用点计数, 仓内先例是把挂载/定义收成单点)
  const Host: Component = {
    name: 'KeepAliveHost',
    setup() {
      useKeepAliveRefresh(reload)
      return () => h('div', '宿主')
    },
  }
  const ShellComp = defineComponent({
    name: 'Shell',
    setup() {
      return () => h(KeepAlive, () => (show.value ? h(Host) : null))
    },
  })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/page/:id', name: 'page', component: Host },
      { path: '/other', name: 'other', component: { name: 'OtherPage', render: () => h('div', 'other') } },
    ],
  })
  const host = document.createElement('div')
  document.body.appendChild(host)
  // 先导航后 install: install 时已 started 就不再发初始导航, 免「No match for ""」警告
  await router.push(path)
  await router.isReady()
  const app = createApp(ShellComp)
  app.use(router)
  app.mount(host)
  return { reload, scrollTo, show, router, app, host }
}

/** 开/关宿主: v-if 切换走 KeepAlive 的 deactivated/activated, nextTick + flushPromises 等钩子跑完 */
async function toggle(s: Shell, on: boolean): Promise<void> {
  s.show.value = on
  await nextTick()
  await flushPromises()
}

const origScrollTo = window.scrollTo

afterEach(() => {
  window.scrollTo = origScrollTo
  window.scrollY = 0
})

describe('useKeepAliveRefresh (KeepAlive 宿主壳)', () => {
  it('① 露面即 reload 恰一次: 首启双触发不双发, 离开不拉, 再露面再拉', async () => {
    const s = await buildShell('/page/first-show')
    await toggle(s, true)
    expect(s.reload).toHaveBeenCalledTimes(1)
    await toggle(s, false)
    await toggle(s, true)
    expect(s.reload).toHaveBeenCalledTimes(2)
    s.app.unmount()
    s.host.remove()
  })

  it('② 离开记 window.scrollY, 回来恢复; 无记录时回顶', async () => {
    const s = await buildShell('/page/scroll-restore')
    await toggle(s, true)
    expect(s.scrollTo).toHaveBeenCalledWith({ top: 0 }) // 首启无记录 → 回顶
    window.scrollY = 240
    await toggle(s, false) // 离开: 记 240
    await toggle(s, true) // 回来: 恢复
    expect(s.scrollTo).toHaveBeenLastCalledWith({ top: 240 })
    s.app.unmount()
    s.host.remove()
  })

  it('③ 恢复后该键记录被清: 两次往返, 第二次 scrollTo 收到当次值不吃旧值', async () => {
    const s = await buildShell('/page/scroll-clear')
    await toggle(s, true)
    window.scrollY = 240
    await toggle(s, false)
    await toggle(s, true)
    expect(s.scrollTo).toHaveBeenLastCalledWith({ top: 240 })
    window.scrollY = 0
    await toggle(s, false) // 第二次离开: 重新记当次值 0
    await toggle(s, true)
    expect(s.scrollTo).toHaveBeenLastCalledWith({ top: 0 }) // 不是旧值 240
    s.app.unmount()
    s.host.remove()
  })

  it('④ key 是 setup 时固化的 routeTabKey: 离开后换路由, 回来恢复的仍是固化键的格子', async () => {
    const s = await buildShell('/page/frozen-key')
    await toggle(s, true)
    expect(s.reload).toHaveBeenCalledTimes(1)
    window.scrollY = 66
    await toggle(s, false) // 离开时 currentRoute 仍是 /page/frozen-key
    await s.router.push('/other') // currentRoute 换成 other (无 params → 键应为 'other')
    await toggle(s, true) // 回来: 若 key 吃了 currentRoute 就会去读 'other' 的空格子 → 回顶
    expect(s.reload).toHaveBeenCalledTimes(2)
    expect(s.scrollTo).toHaveBeenLastCalledWith({ top: 66 }) // 66 记在固化键 /page/frozen-key 名下
    s.app.unmount()
    s.host.remove()
  })
})
