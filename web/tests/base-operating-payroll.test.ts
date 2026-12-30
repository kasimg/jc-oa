// @vitest-environment jsdom
// 基地薪酬 Ticket 07 前端回归与红绿测试：
// ① data/baseOperatingPayroll.ts fail-closed（空 baseId 显式拒查/拒写）与 /base-operating/payroll/* 契约
// ② payroll-calc-kinds.ts 注册 kind 17「基地项目绩效」
// ③ views/base-operating/index.vue 与 BasePayrollTab / BasePayrollMonthlyPanel / BasePayrollArchivePanel 权限与界面契约
import { describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating'))
vi.mock('vue-router', () => ({
  useRoute: () => ({ name: 'base-operating', path: '/base-operating', fullPath: '/base-operating', params: {}, query: {} }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
  onBeforeRouteLeave: vi.fn(),
}))

import {
  OPERATING_BASES,
} from '@/data/baseOperating'
import {
  BASE_PAYROLL_ARCHIVES,
  BASE_PAYROLL_GROUP_OPTS,
  BASE_PAYROLL_ITEMS,
  BASE_PAYROLL_MONTHLY_GRID,
  calculateBasePayrollMonthlies,
  editBasePayrollMonthlyValue,
  loadBasePayrollArchives,
  loadBasePayrollGroupOptions,
  loadBasePayrollItems,
  loadBasePayrollMonthlyGrid,
} from '@/data/baseOperatingPayroll'
import { CALC_KINDS } from '@/data/payroll-calc-kinds'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import BasePayrollMonthlyPanel from '@/views/base-operating/BasePayrollMonthlyPanel.vue'
import BaseOperatingPage from '@/views/base-operating/index.vue'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

describe('基地薪酬 · 数据层 fail-closed 与契约', () => {
  it('payroll-calc-kinds 已登记 kind=17 基地项目绩效', () => {
    const perf = CALC_KINDS.find((k) => k.code === 17)
    expect(perf).toBeTruthy()
    expect(perf?.label).toBe('基地项目绩效')
  })

  it('空 baseId 调用基地薪酬接口立即抛错且不发请求', async () => {
    const spy = vi.fn()
    vi.stubGlobal('fetch', spy)
    await expect(loadBasePayrollItems('')).rejects.toThrow('请先选择基地')
    await expect(loadBasePayrollArchives('')).rejects.toThrow('请先选择基地')
    await expect(calculateBasePayrollMonthlies('', '1', 2026, 4)).rejects.toThrow('请先选择基地')
    expect(spy).not.toHaveBeenCalled()
  })

  it('data/baseOperatingPayroll.ts 请求 /base-operating/payroll/* 并解包隔离数据', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      expect(url).toContain('/base-operating/payroll/')
      expect(url).toContain('baseId=10')
      if (url.includes('/items')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              { id: '1', name: '基本工资', category: 1, valueKind: 10, enabled: true, sortOrder: 10 },
              { id: '2', name: '基地项目绩效', category: 1, valueKind: 17, enabled: true, sortOrder: 20 },
              { id: '3', name: '个人所得税', category: 2, valueKind: 1, enabled: true, sortOrder: 80 },
            ],
          },
        }))
      }
      if (url.includes('/groups/options')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: { rows: [{ id: '20', name: '常州早班组', enabled: true }] },
        }))
      }
      if (url.includes('/archives')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: {
              total: 1,
              rows: [{
                employeeId: '101',
                empNo: 'E001',
                employeeName: '李四',
                deptName: '常州基地',
                currentTotal: 5200,
                versionCount: 1,
                latestEnableDate: '2026-04-01',
                items: [{ itemId: '1', itemName: '基本工资', amount: 5200 }],
              }],
            },
          },
        }))
      }
      if (url.includes('/monthly-grid')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              monthlyId: '301',
              employeeId: '101',
              employeeName: '李四',
              status: 1,
              statusText: '待确认',
              grossAmount: 5200,
              taxAmount: 100,
              netAmount: 5100,
              columns: [
                { itemId: '1', itemName: '基本工资', valueKind: 10, amount: 5200, editable: false, basis: '定薪', warning: '' },
                { itemId: '2', itemName: '基地项目绩效', valueKind: 17, amount: 0, editable: false, basis: '待配置项目绩效规则', warning: '' },
                { itemId: '3', itemName: '个人所得税', valueKind: 1, amount: 100, editable: true, basis: '手工填报', warning: '' },
              ],
            }],
          },
        }))
      }
      if (url.includes('/monthly/edit-value')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            id: '301',
            employeeId: '101',
            employeeName: '李四',
            statYear: 2026,
            statMonth: 4,
            groupId: '20',
            groupName: '常州早班组',
            status: 1,
            statusText: '待确认',
            grossAmount: 5200,
            taxAmount: 150,
            netAmount: 5050,
            attUnconfirmed: false,
            columns: [],
            createdAt: '2026-04-28 10:00:00',
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: [] } }))
    })
    vi.stubGlobal('fetch', fetchMock)

    await loadBasePayrollItems('10')
    expect(BASE_PAYROLL_ITEMS).toHaveLength(3)
    expect(BASE_PAYROLL_ITEMS.find((i) => i.valueKind === 17)?.name).toBe('基地项目绩效')

    await loadBasePayrollGroupOptions('10')
    expect(BASE_PAYROLL_GROUP_OPTS).toHaveLength(1)

    await loadBasePayrollArchives('10')
    expect(BASE_PAYROLL_ARCHIVES.rows[0]?.employeeName).toBe('李四')

    await loadBasePayrollMonthlyGrid('10', '20', 2026, 4)
    expect(BASE_PAYROLL_MONTHLY_GRID[0]?.netAmount).toBe(5100)

    const updated = await editBasePayrollMonthlyValue('10', '301', '3', 150)
    expect(updated.taxAmount).toBe(150)
    expect(updated.netAmount).toBe(5050)
  })
})

describe('基地薪酬 · 权限门禁与月度算薪界面渲染', () => {
  it('仅持有 view 权限点时，基地经营页不渲染「基地薪酬」标签；仅持有 payconfirm 时渲染出纳发薪视图', async () => {
    OPERATING_BASES.splice(0, OPERATING_BASES.length, {
      id: '10', deptId: '9001', code: 'BASE-001', baseName: '常州基地', status: 1, operatingEnabled: true,
    })
    vi.stubGlobal('fetch', vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/base-operating/bases')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: { rows: [{ id: '10', deptId: '9001', code: 'BASE-001', baseName: '常州基地', status: 1, operatingEnabled: true }] },
        }))
      }
      if (url.includes('/pay-batches')) {
        return new Response(JSON.stringify({ code: 'OK', data: { rows: { total: 0, rows: [] } } }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: [] } }))
    }))

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.account = {
      user: 'viewer',
      name: '只读查看',
      role: 'VIEWER',
      id: '1',
      can: [PT['baseoperating.view']],
    }

    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({ render: () => h(BaseOperatingPage) })
    app.use(pinia)
    app.mount(host)
    await nextTick()
    await new Promise((r) => setTimeout(r, 20))
    expect(host.textContent).not.toContain('基地薪酬')
    app.unmount()
    host.remove()

    auth.account = {
      user: 'cashier',
      name: '出纳',
      role: 'CASHIER',
      id: '2',
      can: [PT['baseoperating.payconfirm']],
    }
    const host2 = document.createElement('div')
    document.body.appendChild(host2)
    const app2 = createApp({ render: () => h(BaseOperatingPage) })
    app2.use(pinia)
    app2.mount(host2)
    await nextTick()
    const refreshBtn = Array.from(host2.querySelectorAll('button')).find((b) => b.textContent?.includes('刷新'))
    refreshBtn?.click()
    await nextTick()
    await new Promise((r) => setTimeout(r, 30))
    expect(host2.textContent).toContain('基地薪酬')
    expect(host2.textContent).toContain('工资发放批')
    expect(host2.textContent).not.toContain('月度算薪')
    app2.unmount()
    host2.remove()

    const indexSrc = src('views/base-operating/index.vue')
    expect(indexSrc).toContain("PT['baseoperating.payroll']")
    expect(indexSrc).toContain("PT['baseoperating.payconfirm']")
    expect(indexSrc).toContain('BasePayrollTab')
  })

  it('BasePayrollMonthlyPanel 展示只读「基地项目绩效」与算薪明细', async () => {
    BASE_PAYROLL_GROUP_OPTS.splice(0, BASE_PAYROLL_GROUP_OPTS.length, { id: '20', name: '常州早班组', enabled: true })
    BASE_PAYROLL_MONTHLY_GRID.splice(0, BASE_PAYROLL_MONTHLY_GRID.length, {
      monthlyId: '301',
      employeeId: '101',
      employeeName: '李四',
      status: 1,
      statusText: '待确认',
      grossAmount: 5200,
      taxAmount: 100,
      netAmount: 5100,
      columns: [
        { itemId: '1', itemName: '基本工资', valueKind: 10, valueKindText: '定薪档案', amount: 5200, editable: false, basis: '', warning: '' },
        { itemId: '2', itemName: '基地项目绩效', valueKind: 17, valueKindText: '基地项目绩效', amount: 0, editable: false, basis: '待配置', warning: '' },
        { itemId: '3', itemName: '个人所得税', valueKind: 1, valueKindText: '手动录入', amount: 100, editable: true, basis: '手填', warning: '' },
      ],
    })
    vi.stubGlobal('fetch', vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/groups/options')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: { rows: [{ id: '20', name: '常州早班组', enabled: true }] },
        }))
      }
      if (url.includes('/monthly-grid')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              monthlyId: '301',
              employeeId: '101',
              employeeName: '李四',
              status: 1,
              statusText: '待确认',
              grossAmount: 5200,
              taxAmount: 100,
              netAmount: 5100,
              columns: [
                { itemId: '1', itemName: '基本工资', valueKind: 10, valueKindText: '定薪档案', amount: 5200, editable: false, basis: '', warning: '' },
                { itemId: '2', itemName: '基地项目绩效', valueKind: 17, valueKindText: '基地项目绩效', amount: 0, editable: false, basis: '待配置', warning: '' },
                { itemId: '3', itemName: '个人所得税', valueKind: 1, valueKindText: '手动录入', amount: 100, editable: true, basis: '手填', warning: '' },
              ],
            }],
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: [] } }))
    }))

    const pinia = createPinia()
    setActivePinia(pinia)
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({ render: () => h(BasePayrollMonthlyPanel, { baseId: '10' }) })
    app.use(pinia)
    app.mount(host)
    await nextTick()
    await new Promise((r) => setTimeout(r, 20))
    expect(host.textContent).toContain('基地项目绩效')
    expect(host.textContent).toContain('只读')
    expect(host.textContent).toContain('李四')
    app.unmount()
    host.remove()
  })
})
