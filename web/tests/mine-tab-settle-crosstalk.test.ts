// @vitest-environment jsdom
// 员工中心点签被弹回结算管理 (2026-11-16 串扰修复回归): MainLayout 的 KeepAlive 全缓存下,
// 失活页面实例常驻且 watch 照常触发 —— settle 页的 query watch 读到别页的 ?tab= 就 replace 回 /settle。
// 这里挂真 settle + 真 mine 组件 + 真 KeepAlive 壳跑完整跨页路径: 只钉「用户看到的最终地址」,
// 不 dock 内部函数调用 (I2 测行为不测实现)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, defineComponent, h, KeepAlive, nextTick, type Component } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter, RouterView, type Router } from 'vue-router'
import { createPinia } from 'pinia'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import Settle from '@/views/settle/index.vue'
import Mine from '@/views/mine/index.vue'
import { get } from '@/api/http'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

/** KeepAlive 壳 (照 MainLayout 形态: 缓存路由组件实例) */
const Shell = defineComponent({
  render() {
    return h(RouterView, null, {
      default: ({ Component: page }: { Component: Component | null }) =>
        h(KeepAlive, null, [page ? h(page) : null]),
    })
  },
})

interface Host { el: HTMLDivElement, app: App, router: Router }

async function mount(path: string): Promise<Host> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/settle', name: 'settle', component: Settle },
      { path: '/mine', name: 'mine', component: Mine },
    ],
  })
  await router.push(path)
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(Shell as never)
  app.use(createPinia())
  app.use(router)
  app.mount(el)
  return { el, app, router }
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function tabButton(el: HTMLElement, label: string): HTMLButtonElement {
  const hit = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === label)
  if (!hit) throw new Error(`找不到签按钮「${label}」`)
  return hit
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockResolvedValue(ok({ rows: { total: 0, page: 1, size: 50, rows: [] } }) as never)
  localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'e1', name: '员工甲', role: '员工', can: [] }))
})

afterEach(() => {
  document.body.innerHTML = ''
  localStorage.removeItem('oa-copy.session')
})

describe('员工中心点签不被结算管理抢路由', () => {
  it('先访问 /settle 再进 /mine, 点一级签最终仍停在 /mine (失活实例不响应别页 query)', async () => {
    const host = await mount('/settle')
    await tick()
    await host.router.push('/mine')
    await tick()
    expect(host.router.currentRoute.value.path).toBe('/mine')

    tabButton(host.el, '考勤').click()
    await tick()

    expect(host.router.currentRoute.value.path).toBe('/mine')
    expect(host.router.currentRoute.value.query.tab).toBe('attendance')
    host.app.unmount()
    host.el.remove()
  })

  it('先访问 /settle 再进 /mine, 点二级签最终仍停在 /mine', async () => {
    const host = await mount('/settle')
    await tick()
    await host.router.push('/mine')
    await tick()

    tabButton(host.el, '我发起的').click()
    await tick()

    expect(host.router.currentRoute.value.path).toBe('/mine')
    expect(host.router.currentRoute.value.query.sub).toBe('mine')
    host.app.unmount()
    host.el.remove()
  })

  it('settle 自己的深链语义不变: /settle?billId=SB-1 仍进结算单签并清 query', async () => {
    const host = await mount('/settle?billId=SB-1')
    await tick()
    expect(host.router.currentRoute.value.path).toBe('/settle')
    expect(host.router.currentRoute.value.query.billId).toBeUndefined()
    host.app.unmount()
    host.el.remove()
  })
})

// task 页同型 (失活 watch + ?focus= 与 kbfiles 撞键): 挂整页成本高 (三台账 boot + 权限钩子),
// 按 settle-deeplink-wiring 同例钉源码形状 —— 根因行为已由上面 settle 两条实证。
describe('任务中心同型守卫', () => {
  it('landFocus 首行判 route.name (别页 ?focus= 不当自家深链)', () => {
    const src = readFileSync(resolve(__dirname, '../src/views/task/index.vue'), 'utf8')
    expect(src).toMatch(/async function landFocus\(\): Promise<void> \{[\s\S]*?if \(route\.name !== 'task'\) return/)
  })
})
