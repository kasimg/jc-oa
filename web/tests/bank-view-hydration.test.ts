// @vitest-environment jsdom
// E4③ 回归: /bank 视图要自己触发 fin 换水。banks.ts 刻意不 import costledger(单向依赖不成环),
// 所以直达 /bank 时若无人调 ensureFinBoot, 页面停在 mock 种子而写动作真落库 —— 刷新即「库里有、页面没有」。
// 进页即拉治理刀 (2026-11-11): mount 改 KeepAlive 宿主壳 (workreport-view 同款真实进页链路,
// useKeepAliveRefresh setup 期取路由桩) —— 首挂仍走 onMounted ensureFinBoot 单发, 露面重拉
// refreshFin 不在首挂跑 (跳过首挂防双发, 再露面才真发)。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { createApp, h, KeepAlive, nextTick } from 'vue'
import type { App } from 'vue'

const { ensureFinBoot, refreshFin } = vi.hoisted(() => {
  // 兄弟模块(settles 等)在缺省=全实 API 下会模块级发真请求, jsdom 里只是噪音; 本测试钉的是视图无条件调钩子
  vi.stubEnv('VITE_API_DOMAINS', 'mock')
  return {
    ensureFinBoot: vi.fn(() => Promise.resolve()),
    refreshFin: vi.fn(() => Promise.resolve()),
  }
})
vi.mock('@/data/costledger', () => ({ ensureFinBoot, refreshFin }))
// 页壳只吃 useRoute (useKeepAliveRefresh 取 KeepAlive 缓存键), 不装真 router —— 桩一个路由位
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: {}, name: 'bank', fullPath: '/bank' }),
}))

describe('/bank 视图换水触发', () => {
  beforeEach(() => {
    ensureFinBoot.mockClear()
    refreshFin.mockClear()
  })

  it('首挂 (KeepAlive onActivated) 调 ensureFinBoot 单发, refreshFin 不双跑', async () => {
    const BankView = (await import('@/views/bank/index.vue')).default
    // 刀5-F3 起视图 setup 期取 auth store (按钮点闸), 裸 app 挂载先备 pinia (drawer-migrate 同批先例)
    setActivePinia(createPinia())
    const el = document.createElement('div')
    document.body.appendChild(el)
    /** 真实进页链路: KeepAlive 宿主壳挂页壳 (onActivated 首挂即触发 → 进页拉数据) */
    const app: App = createApp({ render: () => h(KeepAlive, null, { default: () => h(BankView) }) })
    app.use(createPinia())
    app.mount(el)
    await nextTick()
    expect(ensureFinBoot).toHaveBeenCalledTimes(1)
    expect(refreshFin).not.toHaveBeenCalled() // 首挂换水走 onMounted 原路, 露面重拉不双发
    app.unmount()
    el.remove()
  })
})
