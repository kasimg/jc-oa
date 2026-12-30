// @vitest-environment jsdom
// 月度计薪单员工查询框 (2026-12-22): 筛选行搜索员工姓名 → 输入即查 (OaSearch 回车立即落值),
// 请求带 keyword (trim) 且保留组/年/月/状态、回第 1 页; 清空一键归空恢复无 keyword 查询。
import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', ''))
vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import { flushPromises } from './helpers/flushPromises'
import PayrollMonthlyPanel from '@/components/PayrollMonthlyPanel.vue'
import { previousMonthOf } from '@/data/payrollMonthly'
import { get } from '@/api/http'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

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

function monthlyRow(id: string, employeeName: string): Record<string, unknown> {
  return {
    id,
    employeeId: `e${id}`,
    employeeName,
    statYear: previousMonthOf(new Date()).year,
    statMonth: previousMonthOf(new Date()).month,
    groupId: 'g1',
    groupName: '毕节组',
    status: 2,
    statusText: '已计算',
    grossAmount: 1000,
    taxAmount: 0,
    netAmount: 1000,
    attUnconfirmed: false,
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

function monthliesUrls(): URL[] {
  return getMock.mock.calls
    .map((c) => String(c[0]))
    .filter((u) => u.startsWith('/payroll/monthlies?'))
    .map((u) => new URL(`http://local${u}`))
}

function lastMonthliesUrl(): URL {
  const all = monthliesUrls()
  if (!all.length) throw new Error('未发出 /payroll/monthlies 请求')
  return all[all.length - 1]!
}

function searchInput(el: HTMLElement): HTMLInputElement {
  const inp = el.querySelector<HTMLInputElement>('input[placeholder="搜索员工姓名…"]')
  if (!inp) throw new Error('员工查询框不存在')
  return inp
}

async function searchEmployee(el: HTMLElement, text: string): Promise<void> {
  const inp = searchInput(el)
  inp.value = text
  inp.dispatchEvent(new Event('input', { bubbles: true }))
  inp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', isComposing: false, bubbles: true }))
  await tick()
}

function clearButton(el: HTMLElement): HTMLButtonElement {
  const btn = [...el.querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => b.textContent?.trim() === '清空全部' || b.textContent?.trim() === '清空')
  if (!btn) throw new Error('清空按钮不存在')
  return btn
}

describe('PayrollMonthlyPanel 员工查询框', () => {
  it('输入姓名即查: 请求带 keyword(trim)+原筛选条件+page=1, 列表只剩命中行', async () => {
    getMock.mockReset()
    getMock.mockImplementation(async (url: string) => {
      const u = String(url)
      const parsed = new URL(`http://local${u}`)
      if (u.startsWith('/payroll/settle-warnings')) return ok({ rows: [], attWarns: [] })
      if (u.startsWith('/payroll/monthlies/periods')) return ok(periodsNow())
      if (u.startsWith('/payroll/groups/options')) {
        return ok({ rows: [{ id: 'g1', name: '毕节组', enabled: true }] })
      }
      if (u.startsWith('/payroll/monthly-statistics')) return ok({ rows: {} })
      if (u.startsWith('/payroll/monthlies?')) {
        const kw = parsed.searchParams.get('keyword')
        const list = kw === '张' ? [monthlyRow('1', '张三')] : [monthlyRow('1', '张三'), monthlyRow('2', '李四')]
        return ok({ rows: { rows: list, total: list.length, page: 1, size: 20 } })
      }
      return ok({ rows: [], hiddenColumns: {} })
    })
    const m = await mountPanel()
    await tick()

    const first = lastMonthliesUrl()
    expect(first.searchParams.has('keyword')).toBe(false)
    expect(m.el.querySelectorAll('tbody tr')).toHaveLength(2)

    await searchEmployee(m.el, ' 张 ')
    const hit = lastMonthliesUrl()
    expect(hit.searchParams.get('keyword')).toBe('张')
    expect(hit.searchParams.get('page')).toBe('1')
    expect(hit.searchParams.get('groupId')).toBe('g1')
    expect(hit.searchParams.get('year')).toBe(String(previousMonthOf(new Date()).year))
    expect(hit.searchParams.get('month')).toBe(String(previousMonthOf(new Date()).month))
    expect(m.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(m.el.querySelector('tbody')?.textContent).toContain('张三')
    expect(m.el.querySelector('tbody')?.textContent).not.toContain('李四')
    teardown(m)
  })

  it('清空: keyword 一并归空, 请求不再带 keyword 且输入框回显空串', async () => {
    getMock.mockReset()
    getMock.mockImplementation(async (url: string) => {
      const u = String(url)
      if (u.startsWith('/payroll/settle-warnings')) return ok({ rows: [], attWarns: [] })
      if (u.startsWith('/payroll/monthlies/periods')) return ok(periodsNow())
      if (u.startsWith('/payroll/groups/options')) {
        return ok({ rows: [{ id: 'g1', name: '毕节组', enabled: true }] })
      }
      if (u.startsWith('/payroll/monthly-statistics')) return ok({ rows: {} })
      if (u.startsWith('/payroll/monthlies?')) {
        return ok({ rows: { rows: [monthlyRow('1', '张三')], total: 1, page: 1, size: 20 } })
      }
      return ok({ rows: [], hiddenColumns: {} })
    })
    const m = await mountPanel()
    await tick()

    await searchEmployee(m.el, '张')
    expect(lastMonthliesUrl().searchParams.get('keyword')).toBe('张')
    expect(searchInput(m.el).value).toBe('张')

    clearButton(m.el).click()
    await tick()
    expect(lastMonthliesUrl().searchParams.has('keyword')).toBe(false)
    expect(searchInput(m.el).value).toBe('')
    teardown(m)
  })
})