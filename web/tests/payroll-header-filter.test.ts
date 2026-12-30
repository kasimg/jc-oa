// @vitest-environment jsdom
// 薪酬管理与基地薪酬 · 表头合并排序筛选与交叉分面交互测试 (Ticket 12)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, nextTick, type Component } from 'vue'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { flushPromises } from './helpers/flushPromises'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'payroll'))
vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => ({ hasPoint: () => true }),
}))

vi.mock('@/data/org', async (orig) => {
  const actual = await orig<typeof import('@/data/org')>()
  return {
    ...actual,
    deptParentOptions: () => [{ id: '31', label: '技术部' }],
  }
})

import { get } from '@/api/http'
import PayrollArchivePanel from '@/components/PayrollArchivePanel.vue'
import PayrollMonthlyPanel from '@/components/PayrollMonthlyPanel.vue'
import PayrollPayPanel from '@/components/PayrollPayPanel.vue'
import BasePayrollMonthlyPanel from '@/views/base-operating/BasePayrollMonthlyPanel.vue'
import BasePayrollPayBatchPanel from '@/views/base-operating/BasePayrollPayBatchPanel.vue'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string; message: string; data: T } => ({ code: 'OK', message: 'ok', data })

async function settle(): Promise<void> {
  await flushPromises()
  await nextTick()
  await flushPromises()
  await nextTick()
}

async function mountComp(comp: Component, props: Record<string, unknown> = {}): Promise<{ host: HTMLElement; unmount: () => void }> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }],
  })
  await router.push('/')
  await router.isReady()
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(comp, props)
  app.use(createPinia())
  app.use(router)
  app.directive('oa-tip', () => {})
  app.mount(host)
  await settle()
  return {
    host,
    unmount: () => {
      app.unmount()
      host.remove()
    },
  }
}

async function openHeaderFilter(host: HTMLElement, headerText: string): Promise<void> {
  const ths = [...host.querySelectorAll<HTMLElement>('thead th')]
  const target = ths.find((th) => th.textContent?.includes(headerText))
  if (!target) throw new Error(`表头列「${headerText}」不存在`)
  const btn = target.querySelector<HTMLButtonElement>('button')
  if (!btn) throw new Error(`列「${headerText}」无表头触发器`)
  btn.click()
  await settle()
}

function getUrls(): string[] {
  return getMock.mock.calls.map((c) => String(c[0]))
}

describe('总部与基地薪酬表头合并排序筛选交互', () => {
  beforeEach(() => {
    getMock.mockReset()
  })
  afterEach(() => {
    document.body.innerHTML = ''
    vi.clearAllMocks()
  })

  it('PayrollMonthlyPanel: 数值列区间筛选与排序透传 colFilters/sortKey/sortDir，且点击列头拉交叉分面', async () => {
    getMock.mockImplementation(async (url: string) => {
      if (url.startsWith('/payroll/monthlies/periods')) return ok({ rows: [], hiddenColumns: {} })
      if (url.startsWith('/payroll/groups/options')) return ok({ rows: [{ id: 'g1', name: '技术组', enabled: true }] })
      if (url.startsWith('/payroll/monthly-statistics')) return ok({ rows: { empCount: 2, templateName: '标准模板', hints: [] } })
      if (url.startsWith('/payroll/settle-warnings')) return ok({ rows: [], attWarns: [] })
      if (url.startsWith('/payroll/monthlies/facets')) {
        return ok({ rows: { items: [{ value: '5000', label: '5000', count: 1 }], totalDistinct: 1, truncated: false } })
      }
      if (url.startsWith('/payroll/monthlies?')) {
        return ok({
          rows: {
            total: 1,
            page: 1,
            size: 20,
            rows: [{
              id: 'm1', employeeId: 'e1', employeeName: '张三', statYear: 2026, statMonth: 4,
              groupId: 'g1', groupName: '技术组', status: 2, statusText: '已计算',
              grossAmount: 5000, taxAmount: 100, netAmount: 4900, attUnconfirmed: false,
            }],
          },
          hiddenColumns: {},
        })
      }
      return ok({ rows: [], hiddenColumns: {} })
    })

    const m = await mountComp(PayrollMonthlyPanel as Component)
    await openHeaderFilter(m.host, '状态')
    expect(getUrls().some((u) => u.startsWith('/payroll/monthlies/facets?') && u.includes('facetCol=status'))).toBe(true)

    await openHeaderFilter(m.host, '应发合计')
    const numInputs = [...document.body.querySelectorAll<HTMLInputElement>('[data-testid="oa-hf-popover"] input[type="number"]')]
    expect(numInputs).toHaveLength(2)
    numInputs[0]!.value = '4000'
    numInputs[0]!.dispatchEvent(new Event('input', { bubbles: true }))
    numInputs[1]!.value = '8000'
    numInputs[1]!.dispatchEvent(new Event('input', { bubbles: true }))
    const confirmBtn = [...document.body.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
    confirmBtn!.click()
    await settle()

    const filteredReq = getUrls().reverse().find((u) => u.startsWith('/payroll/monthlies?'))!
    const params = new URLSearchParams(filteredReq.split('?')[1])
    expect(JSON.parse(params.get('colFilters')!)).toEqual({ grossAmount: { min: '4000', max: '8000' } })
    expect(m.host.textContent).toContain('应发合计')
    m.unmount()
  })

  it('PayrollArchivePanel: 筛选变更自动清空勾选防误操作，排序保留勾选并透传 sortKey/sortDir', async () => {
    getMock.mockImplementation(async (url: string) => {
      if (url.startsWith('/payroll/groups/options')) return ok({ rows: [{ id: 'g1', name: '技术组', enabled: true }] })
      if (url.startsWith('/payroll/archive-grid/facets')) {
        return ok({ rows: { items: [{ value: '张三', label: '张三', count: 1 }], totalDistinct: 1, truncated: false } })
      }
      if (url.startsWith('/payroll/archive-grid?')) {
        return ok({
          rows: {
            total: 2,
            page: 1,
            size: 20,
            rows: [
              { employeeId: 'e1', employeeName: '张三', cells: [{ itemId: '11', amount: 6000, unified: false }] },
              { employeeId: 'e2', employeeName: '李四', cells: [{ itemId: '11', amount: 8000, unified: false }] },
            ],
          },
          hiddenColumns: {},
          columns: [{ itemId: '11', itemName: '基本工资' }],
          monthLocked: false,
          csvText: '',
        })
      }
      return ok({ rows: [], hiddenColumns: {} })
    })

    const m = await mountComp(PayrollArchivePanel as Component)
    const editBtn = [...m.host.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '编辑')
    editBtn!.click()
    await settle()

    const box = m.host.querySelector<HTMLInputElement>('tbody input[type="checkbox"]')!
    box.click()
    await settle()
    expect(box.checked).toBe(true)

    await openHeaderFilter(m.host, '员工')
    expect(getUrls().some((u) => u.startsWith('/payroll/archive-grid/facets?') && u.includes('facetCol=employeeName'))).toBe(true)

    await openHeaderFilter(m.host, '基本工资')
    const ascBtn = [...document.body.querySelectorAll<HTMLButtonElement>('[data-testid="oa-hf-popover"] button')]
      .find((b) => b.textContent?.includes('从小到大') || b.textContent?.includes('升序'))
    ascBtn!.click()
    await settle()

    const sortedReq = getUrls().reverse().find((u) => u.startsWith('/payroll/archive-grid?'))!
    const sortParams = new URLSearchParams(sortedReq.split('?')[1])
    expect(sortParams.get('sortKey')).toBe('11')
    expect(sortParams.get('sortDir')).toBe('asc')
    expect(m.host.querySelector<HTMLInputElement>('tbody input[type="checkbox"]')!.checked).toBe(true)

    const searchInp = m.host.querySelector<HTMLInputElement>('input[type="search"]')!
    searchInp.value = '张'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    searchInp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', isComposing: false, bubbles: true }))
    await settle()
    expect(m.host.querySelector<HTMLInputElement>('tbody input[type="checkbox"]')!.checked).toBe(false)
    m.unmount()
  })

  it('BasePayrollMonthlyPanel & BasePayrollPayBatchPanel: 保留封账状态且请求对应基地 /facets 端点', async () => {
    getMock.mockImplementation(async (url: string) => {
      if (url.includes('/groups/options')) return ok({ rows: [{ id: 'bg1', name: '常州考勤组', enabled: true }] })
      if (url.includes('/monthlies?')) return ok({ rows: { total: 1, rows: [{ id: 'bm1', employeeId: 'e1', employeeName: '常州甲', status: 3, attUnconfirmed: false }] } })
      if (url.includes('/monthly-grid/facets')) return ok({ rows: { items: [{ value: '3', label: '已确认锁定', count: 1 }], totalDistinct: 1, truncated: false } })
      if (url.includes('/monthly-grid?')) {
        return ok({
          rows: [{
            monthlyId: 'bm1', employeeId: 'e1', employeeName: '常州甲',
            status: 3, statusText: '已确认锁定', grossAmount: 7000, taxAmount: 100, netAmount: 6900,
            columns: [{ itemId: '1', itemName: '基本工资', valueKind: 1, valueKindText: '固定值', amount: 7000, editable: false, basis: '', warning: '' }],
          }],
        })
      }
      if (url.includes('/perf-snapshot')) return ok({ rows: { snapshotExists: true, sealVersion: 2, employees: [], tasks: [] } })
      if (url.includes('/monthly-statistics')) return ok({ rows: { empCount: 1, slipSent: false, templateName: '基地模板' } })
      if (url.includes('/pay-batches/facets')) return ok({ rows: { items: [{ value: '1', label: '待发放', count: 1 }], totalDistinct: 1, truncated: false } })
      if (url.includes('/pay-batches?')) return ok({ rows: { total: 1, rows: [{ id: 'pb1', name: '常州4月发薪', statYear: 2026, statMonth: 4, status: 1, statusText: '待发放', employeeCount: 1, totalNet: 6900, payDate: '' }] } })
      return ok({ rows: [] })
    })

    const mBase = await mountComp(BasePayrollMonthlyPanel as Component, { baseId: '10' })
    expect(mBase.host.textContent).toContain('本期已封账锁定')
    await openHeaderFilter(mBase.host, '状态')
    expect(getUrls().some((u) => u.includes('/base-operating/payroll/monthly-grid/facets?') && u.includes('baseId=10') && u.includes('facetCol=status'))).toBe(true)
    mBase.unmount()

    const mPay = await mountComp(BasePayrollPayBatchPanel as Component, { baseId: '10', canCreateDelete: true, canConfirmPay: true })
    await openHeaderFilter(mPay.host, '状态')
    expect(getUrls().some((u) => u.includes('/base-operating/payroll/pay-batches/facets?') && u.includes('baseId=10') && u.includes('facetCol=status'))).toBe(true)
    mPay.unmount()

    const mHqPay = await mountComp(PayrollPayPanel as Component)
    await openHeaderFilter(mHqPay.host, '状态')
    expect(getUrls().some((u) => u.startsWith('/payroll/pay-batches/facets?') && u.includes('facetCol=status'))).toBe(true)
    mHqPay.unmount()
  })
})
