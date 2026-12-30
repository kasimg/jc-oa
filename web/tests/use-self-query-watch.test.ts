// @vitest-environment jsdom
// useSelfQueryWatch 行为测试：
// 覆盖单值 getter 与数组 getter 在「当前路由匹配时触发」「切去他页（模拟 KeepAlive 失活）后改变 query 不触发」
// 「切回原路由后再次改变 query 恢复触发」三种情况。
import { describe, expect, it, vi } from 'vitest'
import { KeepAlive, createApp, defineComponent, h, nextTick, ref } from 'vue'
import type { App, Component, Ref } from 'vue'
import { createMemoryHistory, createRouter, useRoute } from 'vue-router'
import type { Router } from 'vue-router'
import { useSelfQueryWatch } from '@/composables/useSelfQueryWatch'
import { flushPromises } from './helpers/flushPromises'

interface Shell {
  singleCb: ReturnType<typeof vi.fn>
  tupleCb: ReturnType<typeof vi.fn>
  show: Ref<boolean>
  router: Router
  app: App
  host: HTMLDivElement
}

async function buildShell(): Promise<Shell> {
  const singleCb = vi.fn()
  const tupleCb = vi.fn()
  const show = ref(true)
  const Host: Component = {
    name: 'SelfQueryHost',
    setup() {
      const route = useRoute()
      useSelfQueryWatch('self', () => route.query.tab, singleCb)
      useSelfQueryWatch('self', () => [route.query.id, route.query.billId], tupleCb)
      return () => h('div', 'host')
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
      { path: '/self', name: 'self', component: Host },
      { path: '/other', name: 'other', component: { name: 'OtherPage', render: () => h('div', 'other') } },
    ],
  })
  const host = document.createElement('div')
  document.body.appendChild(host)
  await router.push('/self?tab=a&id=1&billId=10')
  await router.isReady()
  const app = createApp(ShellComp)
  app.use(router)
  app.mount(host)
  await nextTick()
  await flushPromises()
  return { singleCb, tupleCb, show, router, app, host }
}

async function nav(s: Shell, to: string, keepActive: boolean): Promise<void> {
  s.show.value = keepActive
  await s.router.push(to)
  await nextTick()
  await flushPromises()
}

describe('useSelfQueryWatch', () => {
  it('单值与数组 getter：匹配路由时触发，切去他页失活时不触发，切回原路由恢复触发', async () => {
    const s = await buildShell()
    try {
      // 1. 当前路由匹配时，单值与数组变化均触发
      await nav(s, '/self?tab=b&id=2&billId=20', true)
      expect(s.singleCb).toHaveBeenCalledTimes(1)
      expect(s.singleCb.mock.calls[0]?.[0]).toBe('b')
      expect(s.tupleCb).toHaveBeenCalledTimes(1)
      expect(s.tupleCb.mock.calls[0]?.[0]).toEqual(['2', '20'])

      // 2. 切去他页（模拟 KeepAlive 失活）后改变 query，均不触发
      s.singleCb.mockClear()
      s.tupleCb.mockClear()
      await nav(s, '/other?tab=c&id=3&billId=30', false)
      await nav(s, '/other?tab=d&id=4&billId=40', false)
      expect(s.singleCb).not.toHaveBeenCalled()
      expect(s.tupleCb).not.toHaveBeenCalled()

      // 3. 切回原路由后再次改变 query，恢复触发
      await nav(s, '/self?tab=e&id=5&billId=50', true)
      expect(s.singleCb).toHaveBeenCalledTimes(1)
      expect(s.singleCb.mock.calls[0]?.[0]).toBe('e')
      expect(s.tupleCb).toHaveBeenCalledTimes(1)
      expect(s.tupleCb.mock.calls[0]?.[0]).toEqual(['5', '50'])
    } finally {
      s.app.unmount()
      s.host.remove()
    }
  })
})
