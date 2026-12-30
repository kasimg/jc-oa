// @vitest-environment jsdom
// 顶栏全局功能搜索的壳子接线 (2026-11-12): 胶囊挂在顶栏, 数据源吃壳子过滤后的 menuGroups ——
// 组件单测 (tests/menu-search.test.ts) 只能证明「给它什么就能搜什么」, 这条钉住「壳子给的是权限内那份」。
import { createPinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import App from '@/App.vue'
import { router } from '@/router'
import { flushPromises } from './helpers/flushPromises'

let mounted: { app: VueApp; host: HTMLElement } | null = null

function teardown(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

/** 会话 menus 按真库链形状注入: 这里用「项目助理」, 只该搜得到自己那份 */
async function mountShell(menus: string[] | undefined): Promise<HTMLElement> {
  vi.stubGlobal('localStorage', {
    // 三键 (user/name/role) 齐备才过 stores/auth 的形状守卫, 缺 role 会判为无效会话 (全放行)
    getItem: () => JSON.stringify({ user: 'search_smoke', name: '搜索冒烟账号', role: '项目助理', menus }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  const host = document.createElement('div')
  document.body.appendChild(host)
  await router.replace('/')
  await router.isReady()
  app.mount(host)
  mounted = { app, host }
  await flushPromises()
  return host
}

const q = (el: HTMLElement, name: string): HTMLElement | null =>
  el.querySelector<HTMLElement>(`[data-test="${name}"]`)

beforeEach(() => {
  teardown()
})

afterEach(() => {
  teardown()
  vi.unstubAllGlobals()
})

describe('顶栏全局功能搜索', () => {
  it('顶栏有胶囊; 点开后搜的是当前会话权限内的菜单', async () => {
    const el = await mountShell(['projects', 'task'])
    const trigger = q(el, 'search-trigger')
    expect(trigger, '顶栏搜索胶囊不在').not.toBeNull()

    trigger?.click()
    await flushPromises()
    const input = el.querySelector<HTMLInputElement>('[data-test="search-input"]')
    expect(input).not.toBeNull()
    if (!input) return

    input.value = '客户'
    input.dispatchEvent(new Event('input'))
    await flushPromises()
    expect(
      [...el.querySelectorAll('[data-test="search-row"]')].map((r) => r.textContent?.trim()),
      '无权菜单不该被搜出来',
    ).toEqual([])

    input.value = '项目'
    input.dispatchEvent(new Event('input'))
    await flushPromises()
    expect(el.querySelectorAll('[data-test="search-row"]').length).toBeGreaterThan(0)
  })
})
