// @vitest-environment jsdom
// 员工中心页壳 (2026-11-15 员工中心优化 刀1 切片1; 2026-12-24 工作汇报迁出升个人中心一级菜单):
// 一级 5 签 / 审批签 2 个二级签 / KeepAlive 不重拉 / 两级签进地址栏。createApp + 真内存路由
// (payroll-settle-warn-bar.test.ts 同款 jsdom 模式) —— 「切签再切回不重复请求」只有真挂 keep-alive 才测得出, 纯函数测不到。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { createPinia } from 'pinia'
import Mine from '@/views/mine/index.vue'
import { get } from '@/api/http'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

interface Host { el: HTMLDivElement, app: App, router: Router }

async function mountMine(path = '/mine'): Promise<Host> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/mine', name: 'mine', component: Mine }],
  })
  await router.push(path)
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  // 直挂页组件 (不挂 RouterView): useRoute/useRouter 由 app.use(router) 提供, 页内 KeepAlive 自足
  const app = createApp(Mine as never)
  app.use(createPinia())
  app.use(router)
  app.mount(el)
  return { el, app, router }
}

function teardown(h: Host): void {
  h.app.unmount()
  h.el.remove()
  document.body.innerHTML = ''
}

/** 签行按钮 (按词面找; 两级签都渲染时按文案唯一命中) */
function tabButton(el: HTMLElement, label: string): HTMLButtonElement {
  const hit = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === label)
  if (!hit) throw new Error(`找不到签按钮「${label}」`)
  return hit
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

const urls = (): string[] => getMock.mock.calls.map((c) => String(c[0]))

beforeEach(() => {
  getMock.mockReset()
  getMock.mockResolvedValue(ok({ rows: { total: 0, page: 1, size: 50, rows: [] } }) as never)
})

afterEach(() => {
  document.body.innerHTML = ''
})

describe('员工中心页壳 · 一级 5 签', () => {
  it('签行 = 审批/考勤/工资条/我的资产/接入密钥 (工作汇报 2026-12-24 迁出升个人中心一级菜单)', async () => {
    const host = await mountMine()
    await tick()
    const labels = [...host.el.querySelectorAll('button')].map((b) => b.textContent?.trim())
    for (const want of ['审批', '考勤', '工资条', '我的资产', '接入密钥']) expect(labels).toContain(want)
    expect(labels).not.toContain('工作汇报')
    for (const gone of ['我的信息', '我的成长', '开具证明', '通讯录', '我要办', '我的单据', '我的待办']) {
      expect(labels, `旧签「${gone}」应已删除`).not.toContain(gone)
    }
    teardown(host)
  })

  it('默认落审批签 · 待我审批 (拉 todo), 发起审批钮在本页', async () => {
    const host = await mountMine()
    await tick()
    expect(urls()).toContain('/approval/todo?page=1&size=50')
    expect([...host.el.querySelectorAll('button')].some((b) => b.textContent?.trim() === '发起审批')).toBe(true)
    teardown(host)
  })

  it('我的资产已接真面板 (空态=事实陈述, 不指引操作)', async () => {
    const host = await mountMine('/mine?tab=asset')
    await tick()
    expect(host.el.textContent).not.toContain('资产数据接入中')
    expect(host.el.textContent).toContain('你名下暂无在册资产')
    teardown(host)
  })
  it('接入密钥签直达: 页头动作位出「新建密钥」钮, 其他签不出现', async () => {
    const host = await mountMine('/mine?tab=aikey')
    await tick()
    expect(host.router.currentRoute.value.query.tab).toBe('aikey')
    expect(host.el.textContent).toContain('暂无接入密钥')
    expect(host.el.querySelector('[data-test="ai-key-create"]')).not.toBeNull()
    teardown(host)

    const other = await mountMine('/mine?tab=attendance')
    await tick()
    expect(other.el.querySelector('[data-test="ai-key-create"]')).toBeNull()
    teardown(other)
  })
})

describe('员工中心页壳 · KeepAlive 缓存 (切签不重挂不重拉)', () => {
  it('审批 → 考勤 → 审批 → 考勤: 考勤面板只拉一次', async () => {
    const host = await mountMine()
    await tick()
    tabButton(host.el, '考勤').click()
    await tick()
    const first = urls().filter((u) => u === '/attendance/self').length
    expect(first).toBe(1)

    tabButton(host.el, '审批').click()
    await tick()
    tabButton(host.el, '考勤').click()
    await tick()
    expect(urls().filter((u) => u === '/attendance/self').length, '切回考勤不该重拉').toBe(first)
    teardown(host)
  })

  it('审批两个二级签各缓存一格: 待我审批 → 我发起的 → 待我审批 不重拉 todo', async () => {
    const host = await mountMine()
    await tick()
    expect(urls().filter((u) => u === '/approval/todo?page=1&size=50').length).toBe(1)

    tabButton(host.el, '我发起的').click()
    await tick()
    expect(urls().some((u) => u.startsWith('/approval/mine?'))).toBe(true)

    tabButton(host.el, '待我审批').click()
    await tick()
    expect(urls().filter((u) => u === '/approval/todo?page=1&size=50').length, '切回待我审批不该重拉').toBe(1)
    teardown(host)
  })
})

describe('员工中心页壳 · ?tab=&sub= 地址化', () => {
  it('切一级签写回地址栏; 非审批签不带 sub', async () => {
    const host = await mountMine()
    await tick()
    tabButton(host.el, '工资条').click()
    await tick()
    expect(host.router.currentRoute.value.query).toEqual({ tab: 'payslip' })
    teardown(host)
  })

  it('审批签二级签切写回 sub; 首屏不把地址抹平', async () => {
    const host = await mountMine('/mine')
    await tick()
    expect(host.router.currentRoute.value.query).toEqual({})
    tabButton(host.el, '我发起的').click()
    await tick()
    expect(host.router.currentRoute.value.query).toEqual({ tab: 'approval', sub: 'mine' })
    teardown(host)
  })

  it('站内再跳进 /mine?tab=… 时跟随地址换签 (KeepAlive 不重建本页实例)', async () => {
    const host = await mountMine()
    await tick()
    await host.router.replace({ query: { tab: 'attendance' } })
    await tick()
    expect(urls().some((u) => u === '/attendance/self')).toBe(true)
    teardown(host)
  })
})
