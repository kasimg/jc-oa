// @vitest-environment jsdom
// 消息中心菜单红点 (2026-11-09): 有未读时挂在「消息中心」菜单行; 所在分组收起时上移到分组标题 (分组默认收起, 只挂菜单行看不见)。
import { createPinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import App from '@/App.vue'
import { router } from '@/router'
import { MSGS } from '@/data/messages'
import { flushPromises } from './helpers/flushPromises'

let mounted: { app: VueApp, host: HTMLElement } | null = null

function teardown(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

async function mountShell(): Promise<HTMLElement> {
  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  const host = document.createElement('div')
  document.body.appendChild(host)
  await router.replace('/')
  await router.isReady()
  app.mount(host)
  mounted = { app, host }
  // 壳子的消息数据层延迟 import, 轮询到种子落进 MSGS 才算挂好 (messages-f101 同款)
  await vi.waitFor(() => {
    expect(MSGS.length).toBeGreaterThan(0)
  }, { timeout: 5000, interval: 20 })
  await flushPromises()
  return host
}

const dot = (el: HTMLElement, name: string): Element | null => el.querySelector(`[data-test="${name}"]`)

function groupToggle(el: HTMLElement, title: string): HTMLElement | undefined {
  return [...el.querySelectorAll<HTMLElement>('[data-test="rail-group-toggle"]')]
    .find((b) => b.textContent?.includes(title))
}

beforeEach(() => {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'rail_smoke', name: '侧栏冒烟账号' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
  MSGS.splice(0, MSGS.length)
})

afterEach(() => {
  teardown()
  vi.unstubAllGlobals()
})

describe('消息中心菜单红点', () => {
  it('分组收起时红点在分组标题上, 展开后回到菜单行', async () => {
    const el = await mountShell()
    expect(MSGS.some((m) => !m.read)).toBe(true)
    expect(dot(el, 'msg-dot')).toBeNull()
    expect(groupToggle(el, '个人中心')?.querySelector('[data-test="group-dot"]')).not.toBeNull()

    groupToggle(el, '个人中心')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()

    expect(dot(el, 'group-dot')).toBeNull()
    expect(dot(el, 'msg-dot')?.closest('a')?.getAttribute('href')).toBe('/messages')
  })

  it('全部已读后两处红点都消失', async () => {
    const el = await mountShell()
    groupToggle(el, '个人中心')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()
    expect(dot(el, 'msg-dot')).not.toBeNull()

    MSGS.forEach((m) => { m.read = true })
    await flushPromises()
    expect(dot(el, 'msg-dot')).toBeNull()

    groupToggle(el, '个人中心')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()
    expect(dot(el, 'group-dot')).toBeNull()
  })
})
