// @vitest-environment jsdom
// 月度计薪单面板「月结事前预警两条」(刀A-2, 2026-11-12): 组×年月选中即拉 settle-warnings,
// ① 未点结任务清单条 (任务名链到 /base-fill/:taskId) ② 考勤组当月未封账名单条; 清单空 = 条不渲染。
import { describe, expect, it, vi, beforeAll, afterAll } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', ''))
vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { flushPromises } from './helpers/flushPromises'
import { pickOa, oaSelectedOf } from './helpers/oa-select'
import PayrollMonthlyPanel from '@/components/PayrollMonthlyPanel.vue'
import { previousMonthOf } from '@/data/payrollMonthly'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import { get } from '@/api/http'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

/** 筛选联动刀: 年/月候选改吃 periods 端点; 默认筛选 = 第一个启用组 + 上月 (2026-11-29),
 *  故给「今月 + 上月」两行, 免默认上月在收窄选项集外被换组逻辑清空 */
function periodsNow(): { rows: { groupId: string, year: number, month: number }[], hiddenColumns: Record<string, string[]> } {
  const now = new Date()
  const prev = previousMonthOf(now)
  return {
    rows: [
      { groupId: 'g1', year: prev.year, month: prev.month },
      { groupId: 'g1', year: now.getFullYear(), month: now.getMonth() + 1 },
    ],
    hiddenColumns: {},
  }
}

const SESSION = { user: 'caiwu', name: '财务', role: '薪酬管理员', can: [] }
beforeAll(() => {
  localStorage.setItem('oa-copy.session', JSON.stringify(SESSION))
})
afterAll(() => {
  localStorage.removeItem('oa-copy.session')
})

async function mountPanel(): Promise<{ app: App, el: HTMLDivElement }> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }],
  })
  router.push('/')
  await router.isReady()
  const app = createApp(PayrollMonthlyPanel as never)
  app.use(createPinia())
  app.use(router)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  return { app, el }
}
function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
  document.body.innerHTML = ''
}
async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

/** 预警条 = Banner 展示件 (§14 收编 2026-11-16: role=alert 根 + bg-warn-soft 软底; 计算缺数据提示同底色, 断言按条数收) */
function warnBars(el: HTMLDivElement): HTMLElement[] {
  return [...el.querySelectorAll<HTMLElement>('[role=alert]')].filter((s) => s.className.includes('bg-warn-soft'))
}

describe('月度计薪单面板 · 月结事前预警两条', () => {
  it('组×月选中即拉: 未点结任务条带 /base-fill 链接, 考勤组当月未封账条列名单', async () => {
    getMock.mockReset()
    getMock.mockImplementation(async (url: string) => {
      const u = String(url)
      if (u.startsWith('/payroll/settle-warnings')) {
        return ok({
          rows: [{ taskId: 9, title: '项目甲·基地甲 语音转写', projectName: '项目甲', baseName: '基地甲' }],
          attWarns: [{ empId: 101, empName: '张三', reason: '张三（考勤还没封账）' }],
        })
      }
      if (u.startsWith('/payroll/monthlies/periods')) {
        return ok(periodsNow())
      }
      if (u.startsWith('/payroll/groups/options')) {
        return ok({ rows: [{ id: 'g1', name: '毕节组', enabled: true }] })
      }
      return ok({ rows: [], hiddenColumns: {} })
    })
    const m = await mountPanel()
    await tick()

    // 默认落第一个启用组 + 上月, 首挂即按该组×上月拉一次预警 (D13)
    const prev = previousMonthOf(new Date())
    expect(oaSelectedOf({ element: m.el }, '.oas')).toBe('毕节组')
    const firstWarn = String(getMock.mock.calls.find((c) => String(c[0]).startsWith('/payroll/settle-warnings'))?.[0])
    expect(firstWarn).toContain('groupId=g1')
    expect(firstWarn).toContain(`year=${prev.year}`)
    expect(firstWarn).toContain(`month=${prev.month}`)

    await pickOa({ element: m.el }, '.oas', '毕节组')
    await tick()

    const warnUrl = String(getMock.mock.calls.find((c) => String(c[0]).startsWith('/payroll/settle-warnings'))?.[0])
    expect(warnUrl).toContain('groupId=g1')
    expect(warnUrl).toContain('year=')
    expect(warnUrl).toContain('month=')
    const bars = warnBars(m.el)
    expect(bars.length).toBe(2)
    expect(bars[0]?.textContent).toContain('1 个任务未点结')
    const link = bars[0]?.querySelector('a')
    expect(link?.getAttribute('href')).toBe('/base-fill/9')
    expect(link?.textContent?.trim()).toBe('项目甲·基地甲 语音转写')
    expect(bars[1]?.textContent).toContain('考勤组当月未封账 1 人')
    expect(bars[1]?.textContent).toContain('整批计算会被考勤封账闸拦下')
    expect(bars[1]?.textContent).toContain('张三（考勤还没封账）')
    teardown(m)
  })

  it('两清单皆空 = 预警条不渲染 (闸同判据不预警)', async () => {
    getMock.mockReset()
    getMock.mockImplementation(async (url: string) => {
      const u = String(url)
      if (u.startsWith('/payroll/monthlies/periods')) {
        return ok(periodsNow())
      }
      if (u.startsWith('/payroll/groups/options')) {
        return ok({ rows: [{ id: 'g1', name: '毕节组', enabled: true }] })
      }
      return ok({ rows: [], attWarns: [], hiddenColumns: {} })
    })
    const m = await mountPanel()
    await tick()

    await pickOa({ element: m.el }, '.oas', '毕节组')
    await tick()

    expect(warnBars(m.el).length).toBe(0)
    teardown(m)
  })
})
