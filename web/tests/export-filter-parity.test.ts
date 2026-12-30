// @vitest-environment jsdom
// 导出与表头筛选联动一致性测试 (Spec #1):
// 验证 6 路服务端导出封装透传 colFilters / sortKey / sortDir，且前端面板 CSV 导出跟随激活的表头筛选。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const { fetchBlobMock, postMock, downloadCsvMock, downloadBlobMock } = vi.hoisted(() => ({
  fetchBlobMock: vi.fn().mockResolvedValue(new Blob(['xlsx'], { type: 'application/octet-stream' })),
  postMock: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { url: '/dl?path=a.xlsx', xlsxBase64: 'QQ==' } }),
  downloadCsvMock: vi.fn(),
  downloadBlobMock: vi.fn(),
}))

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: postMock,
  fetchBlob: fetchBlobMock,
}))

vi.mock('@/utils/csv', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/utils/csv')>()
  return {
    ...actual,
    downloadCsv: downloadCsvMock,
    downloadBlob: downloadBlobMock,
  }
})

import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createPinia } from 'pinia'
import BankWriteoffPanel from '@/components/BankWriteoffPanel.vue'
import { RECON_STATES } from '@/biz/state-texts.gen'
import { tableFilterPayload } from '@/biz/tableFilter'
import { BANK_FLOWS, FLOW_DIRS } from '@/data/banks'
import { exportAttendanceMonthlyXlsx } from '@/data/attendanceMonthly'
import { exportOperatingXlsx } from '@/data/operating'
import { exportPayrollMonthlies } from '@/data/payrollMonthly'
import { exportPricingHistoryXlsx } from '@/data/pricingHistory'
import { exportReconcileXlsx } from '@/data/reconcile'
import { exportBillsXlsx } from '@/data/settleExport'
import { flushPromises } from './helpers/flushPromises'

describe('export filter parity', () => {
  beforeEach(() => {
    fetchBlobMock.mockClear()
    postMock.mockClear()
    downloadCsvMock.mockClear()
    downloadBlobMock.mockClear()
  })

  it('forwards colFilters, sortKey, and sortDir for reconcile, operating, pricingHistory, and settle bill exports', async () => {
    const tf = tableFilterPayload(
      { amount: { min: '0', minExcl: true }, month: { dateMode: 'range', min: '2026-03-01', max: '2026-03-31' } },
      { key: 'amount', dir: 'desc' },
    )

    await exportReconcileXlsx({ month: '2026-03', ...tf })
    expect(fetchBlobMock).toHaveBeenLastCalledWith(
      '/reconcile/export',
      expect.objectContaining({
        method: 'POST',
        body: expect.stringContaining('"colFilters"'),
      }),
    )
    const reconcileBody = JSON.parse(String((fetchBlobMock.mock.calls.at(-1)?.[1] as RequestInit).body))
    expect(reconcileBody.colFilters).toBe(tf.colFilters)
    expect(reconcileBody.sortKey).toBe('amount')
    expect(reconcileBody.sortDir).toBe('desc')

    await exportOperatingXlsx({}, 'projectPnl', 'project', 'projectBalance', tf)
    const opBody = JSON.parse(String((fetchBlobMock.mock.calls.at(-1)?.[1] as RequestInit).body))
    expect(opBody.colFilters).toBe(tf.colFilters)
    expect(opBody.sortKey).toBe('amount')
    expect(opBody.sortDir).toBe('desc')

    await exportPricingHistoryXlsx({ from: '2026-03-01', ...tf })
    const phBody = JSON.parse(String((fetchBlobMock.mock.calls.at(-1)?.[1] as RequestInit).body))
    expect(phBody.colFilters).toBe(tf.colFilters)
    expect(phBody.sortKey).toBe('amount')
    expect(phBody.sortDir).toBe('desc')

    await exportBillsXlsx({ kw: '', ...tf }, [])
    const billBody = JSON.parse(String((fetchBlobMock.mock.calls.at(-1)?.[1] as RequestInit).body))
    expect(billBody.colFilters).toBe(tf.colFilters)
    expect(billBody.sortKey).toBe('amount')
    expect(billBody.sortDir).toBe('desc')
  })

  it('forwards colFilters, sortKey, and sortDir for attendance and payroll monthly exports', async () => {
    const colFilters = { empName: { values: ['张三'] } }
    const sort = { key: 'empName', dir: 'asc' as const }

    await exportAttendanceMonthlyXlsx({
      year: '2026',
      month: '3',
      groupId: '10',
      departmentId: '',
      hasException: '',
      page: 1,
      size: 20,
      colFilters,
      sort,
    })
    expect(postMock).toHaveBeenCalledWith(
      '/attendance/monthly/export',
      expect.objectContaining({
        year: '2026',
        month: '3',
        groupId: '10',
        colFilters: JSON.stringify(colFilters),
        sortKey: 'empName',
        sortDir: 'asc',
      }),
    )

    await exportPayrollMonthlies('10', '2026', '3', '张', colFilters, sort)
    expect(postMock).toHaveBeenCalledWith(
      '/payroll/monthly/export',
      expect.objectContaining({
        groupId: '10',
        year: 2026,
        month: 3,
        keyword: '张',
        colFilters: JSON.stringify(colFilters),
        sortKey: 'empName',
        sortDir: 'asc',
      }),
    )
  })
})

describe('BankWriteoffPanel CSV export filter parity', () => {
  const apps: App[] = []
  const savedFlows = [...BANK_FLOWS]

  afterEach(() => {
    while (apps.length) apps.pop()!.unmount()
    document.body.innerHTML = ''
    BANK_FLOWS.splice(0, BANK_FLOWS.length, ...savedFlows)
  })

  it('exports only rows matching active column filter and sort', async () => {
    BANK_FLOWS.splice(0, BANK_FLOWS.length, {
      id: 'BF-1',
      dir: FLOW_DIRS.expense,
      date: '2026-03-10',
      amount: 1000,
      payer: '供应商甲',
      summary: '付款一',
      state: RECON_STATES.toWrite,
      account: '农行',
      writeOffTo: '',
      proj: '',
      projName: '',
      detailNode: '',
      source: '',
      matchNote: '',
    }, {
      id: 'BF-2',
      dir: FLOW_DIRS.expense,
      date: '2026-03-11',
      amount: 2000,
      payer: '供应商乙',
      summary: '付款二',
      state: RECON_STATES.toWrite,
      account: '农行',
      writeOffTo: '',
      proj: '',
      projName: '',
      detailNode: '',
      source: '',
      matchNote: '',
    })

    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp(BankWriteoffPanel)
    app.use(createPinia())
    apps.push(app)
    app.mount(host)
    await flushPromises()
    await nextTick()

    // 打开「未归类池」表的「对方户名」列筛选仅选「供应商乙」
    const triggers = host.querySelectorAll<HTMLElement>('[data-col-key="payer"]')
    expect(triggers.length).toBeGreaterThan(0)
    triggers[triggers.length - 1]!.click()
    await flushPromises()
    await nextTick()

    const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
    expect(pop).toBeTruthy()
    const checkbox = [...pop!.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('供应商乙'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    expect(checkbox).toBeTruthy()
    checkbox!.click()
    await nextTick()
    const confirmBtn = [...pop!.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
    confirmBtn?.click()
    await flushPromises()
    await nextTick()

    const exportBtn = [...host.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('导出核销台账'))
    exportBtn?.click()
    await nextTick()

    expect(downloadCsvMock).toHaveBeenCalled()
    const csvPayload = String(downloadCsvMock.mock.calls.at(-1)?.[1] ?? '')
    expect(csvPayload).toContain('供应商乙')
    expect(csvPayload).not.toContain('供应商甲')
  })
})
