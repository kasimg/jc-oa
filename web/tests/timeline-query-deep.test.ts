// @vitest-environment jsdom
// 业务时间线深链引导 (reconcile ticket 10): 异常中心跳转 /timeline?project=&doc= 时,
// 时间线页按路由查询初始化筛选, 同页查询变化重拉; KeepAlive 露面仍按当前筛选重拉.
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import type { Component } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

vi.mock('@/composables/useKeepAliveRefresh', () => ({
  useKeepAliveRefresh: (fn: () => void) => { fn() },
}))

vi.mock('@/data/bizTimeline', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/bizTimeline')>()
  return { ...actual, loadBizTimeline: vi.fn(async () => {}) }
})

import TimelinePage from '@/views/timeline/index.vue'
import { loadBizTimeline } from '@/data/bizTimeline'
import { flushPromises } from './helpers/flushPromises'

afterEach(() => {
  document.body.innerHTML = ''
  vi.clearAllMocks()
})

describe('业务时间线路由查询深链', () => {
  it('挂载与查询变化均按 ?project=&doc= 初始化筛选并真拉时间线', async () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/timeline', name: 'timeline', component: { render: () => null } },
        { path: '/other', name: 'other', component: { render: () => null } },
      ],
    })
    await router.push('/timeline?project=PRJ-A&doc=INV-001')
    await router.isReady()
    const app = createApp(defineComponent(() => () => h(TimelinePage as Component)))
    app.use(router)
    app.mount(host)
    await flushPromises()
    await nextTick()
    expect(loadBizTimeline).toHaveBeenCalledTimes(1)
    expect(vi.mocked(loadBizTimeline).mock.calls[0]?.[0]).toMatchObject({
      project: 'PRJ-A', doc: 'INV-001',
    })

    await router.push('/timeline?project=PRJ-B')
    await flushPromises()
    await nextTick()
    expect(loadBizTimeline).toHaveBeenCalledTimes(2)
    expect(vi.mocked(loadBizTimeline).mock.calls[1]?.[0]).toMatchObject({
      project: 'PRJ-B', doc: '',
    })

    // 失活页 (路由非 timeline) 的 query 变化不串扰
    await router.push('/other?project=PRJ-C')
    await flushPromises()
    expect(loadBizTimeline).toHaveBeenCalledTimes(2)
    app.unmount()
    host.remove()
  })
})
