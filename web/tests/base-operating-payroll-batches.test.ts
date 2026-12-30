// @vitest-environment jsdom
// 基地薪酬·反封账、灵活选人电子工资条批、工资发放批与出纳拆权前端测试 (V467 ticket 09)
import { describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating'))
vi.mock('vue-router', () => ({
  useRoute: () => ({ name: 'base-operating', path: '/base-operating', fullPath: '/base-operating', params: {}, query: {} }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
  onBeforeRouteLeave: vi.fn(),
}))

import {
  BASE_PAYROLL_GROUP_OPTS,
  BASE_PAYROLL_MONTHLY_GRID,
  cancelConfirmBasePayrollMonthlies,
  loadBasePayrollMonthlyStats,
} from '@/data/baseOperatingPayroll'
import {
  BASE_PAY_BATCHES,
  BASE_PAY_CANDIDATES,
  BASE_SLIP_BATCHES,
  BASE_SLIP_CANDIDATES,
  confirmBasePayBatch,
  createBasePayBatch,
  createBaseSlipBatch,
  deleteBasePayBatch,
  exportBasePayBatchBankCsv,
  loadBasePayBatches,
  loadBasePayCandidates,
  loadBaseSlipBatches,
  loadBaseSlipCandidates,
  sendBaseSlipBatch,
} from '@/data/baseOperatingPayrollBatches'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import BasePayrollMonthlyPanel from '@/views/base-operating/BasePayrollMonthlyPanel.vue'
import BasePayrollPayBatchPanel from '@/views/base-operating/BasePayrollPayBatchPanel.vue'
import BasePayrollSlipBatchPanel from '@/views/base-operating/BasePayrollSlipBatchPanel.vue'
import BasePayrollTab from '@/views/base-operating/BasePayrollTab.vue'

describe('基地反封账、工资条与发薪批 · 数据层 fail-closed 与契约', () => {
  it('空 baseId 调用反封账与批次接口立即抛错且不发请求', async () => {
    const spy = vi.fn()
    vi.stubGlobal('fetch', spy)
    await expect(loadBasePayrollMonthlyStats('', '1', 2026, 11)).rejects.toThrow('请先选择基地')
    await expect(cancelConfirmBasePayrollMonthlies('', '1', 2026, 11, '理由', true)).rejects.toThrow('请先选择基地')
    await expect(loadBaseSlipBatches('')).rejects.toThrow('请先选择基地')
    await expect(loadBaseSlipCandidates('', 2026, 11)).rejects.toThrow('请先选择基地')
    await expect(createBaseSlipBatch('', { statYear: 2026, statMonth: 11, employeeIds: ['1'] }))
      .rejects.toThrow('请先选择基地')
    await expect(loadBasePayBatches('')).rejects.toThrow('请先选择基地')
    await expect(loadBasePayCandidates('', 2026, 11)).rejects.toThrow('请先选择基地')
    await expect(createBasePayBatch('', { statYear: 2026, statMonth: 11, employeeIds: ['1'] }))
      .rejects.toThrow('请先选择基地')
    await expect(confirmBasePayBatch('', '1', '2026-11-28')).rejects.toThrow('请先选择基地')
    expect(spy).not.toHaveBeenCalled()
  })

  it('读写反封账、工资条批、发放批、导出 CSV 与确认发放契约正常', async () => {
    const createObjectURL = vi.fn(() => 'blob:mock')
    const revokeObjectURL = vi.fn()
    vi.stubGlobal('URL', { createObjectURL, revokeObjectURL })

    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      expect(url).toContain('/base-operating/payroll/')
      expect(url).toContain('baseId=10')
      if (url.includes('/slip-batches')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: {
              total: 1,
              rows: [{
                id: '501', name: '2026年11月工资条', statYear: 2026, statMonth: 11,
                status: 1, statusText: '未发送', sentAt: '', slipCount: 2, confirmedCount: 0, disputedCount: 0,
              }],
            },
          },
        }))
      }
      if (url.includes('/slip-batch/candidates')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              monthlyId: '301', employeeId: '101', empNo: 'E001', employeeName: '张三',
              groupId: '20', groupName: '常州一组', sealVersion: 2, grossAmount: 6000, taxAmount: 100,
              netAmount: 5900, eligible: true, ineligibleReason: '',
            }],
          },
        }))
      }
      if (url.includes('/slip-batch/create')) {
        return new Response(JSON.stringify({ code: 'OK', data: '501' }))
      }
      if (url.includes('/slip-batch/send')) {
        return new Response(JSON.stringify({ code: 'OK', data: 2 }))
      }
      if (url.includes('/pay-batches')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: {
              total: 1,
              rows: [{
                id: '601', name: '2026年11月工资发放', statYear: 2026, statMonth: 11,
                status: 1, statusText: '待发放', employeeCount: 1, totalNet: 5900, payDate: '',
              }],
            },
          },
        }))
      }
      if (url.includes('/pay-batch/candidates')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              monthlyId: '301', employeeId: '101', empNo: 'E001', employeeName: '张三',
              groupId: '20', groupName: '常州一组', sealVersion: 2, grossAmount: 6000, taxAmount: 100,
              netAmount: 5900, eligible: true, ineligibleReason: '',
            }],
          },
        }))
      }
      if (url.includes('/pay-batch/create')) {
        return new Response(JSON.stringify({ code: 'OK', data: '601' }))
      }
      if (url.includes('/pay-batch/export-bank')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: { csvText: '员工,银行,卡号,实发合计,开户行\n张三,工行,6222,5900.00,', totalCount: 1, missingCardCount: 0 },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: {} }))
    })
    vi.stubGlobal('fetch', fetchMock)

    await loadBaseSlipCandidates('10', 2026, 11)
    expect(BASE_SLIP_CANDIDATES).toHaveLength(1)
    expect(BASE_SLIP_CANDIDATES[0]?.sealVersion).toBe(2)

    expect(await createBaseSlipBatch('10', { statYear: 2026, statMonth: 11, employeeIds: ['101'] })).toBe('501')
    expect(BASE_SLIP_BATCHES.rows[0]?.name).toBe('2026年11月工资条')
    expect(await sendBaseSlipBatch('10', '501')).toBe(2)

    await loadBasePayCandidates('10', 2026, 11)
    expect(BASE_PAY_CANDIDATES).toHaveLength(1)
    expect(await createBasePayBatch('10', { statYear: 2026, statMonth: 11, employeeIds: ['101'] })).toBe('601')
    expect(BASE_PAY_BATCHES.rows[0]?.totalNet).toBe(5900)

    const csvRes = await exportBasePayBatchBankCsv('10', '601', '2026年11月工资发放')
    expect(csvRes.totalCount).toBe(1)
    expect(createObjectURL).toHaveBeenCalled()

    await confirmBasePayBatch('10', '601', '2026-11-28')
    await deleteBasePayBatch('10', '601')
  })
})

describe('基地反封账、工资条与发薪批 · 界面渲染与出纳拆权', () => {
  it('出纳仅持有 baseoperating.payconfirm 时，BasePayrollTab 仅展示「工资发放批」且不展示算薪/新建/删除', async () => {
    vi.stubGlobal('fetch', vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/pay-batches')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: {
              total: 1,
              rows: [{
                id: '601', name: '2026年11月工资发放', statYear: 2026, statMonth: 11,
                status: 1, statusText: '待发放', employeeCount: 2, totalNet: 11000, payDate: '',
              }],
            },
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: [] } }))
    }))

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.account = {
      user: 'cashier',
      name: '出纳',
      role: 'CASHIER',
      id: '9',
      can: [PT['baseoperating.payconfirm']],
    }

    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({ render: () => h(BasePayrollTab, { baseId: '10' }) })
    app.use(pinia)
    app.mount(host)
    await nextTick()
    await new Promise((r) => setTimeout(r, 30))

    expect(host.textContent).toContain('工资发放批')
    expect(host.textContent).toContain('出纳发薪确认视图')
    expect(host.textContent).not.toContain('月度算薪')
    expect(host.textContent).not.toContain('电子工资条')
    expect(host.textContent).not.toContain('新建工资发放批')
    expect(host.textContent).toContain('2026年11月工资发放')
    expect(host.textContent).toContain('确认发放')
    expect(host.textContent).toContain('导出打款清单')
    const buttonTexts = Array.from(host.querySelectorAll('button')).map((b) => b.textContent ?? '')
    expect(buttonTexts.some((t) => t.includes('删除'))).toBe(false)

    app.unmount()
    host.remove()
  })

  it('核算角色封账后显示「反封账」按钮；电子工资条批支持按组快选与版本展示', async () => {
    BASE_PAYROLL_GROUP_OPTS.splice(0, BASE_PAYROLL_GROUP_OPTS.length, { id: '20', name: '常州一组', enabled: true })
    BASE_PAYROLL_MONTHLY_GRID.splice(0, BASE_PAYROLL_MONTHLY_GRID.length, {
      monthlyId: '301',
      employeeId: '101',
      employeeName: '张三',
      status: 3,
      statusText: '已确认锁定',
      grossAmount: 6000,
      taxAmount: 100,
      netAmount: 5900,
      columns: [],
    })
    vi.stubGlobal('fetch', vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/groups/options')) {
        return new Response(JSON.stringify({ code: 'OK', data: { rows: [{ id: '20', name: '常州一组', enabled: true }] } }))
      }
      if (url.includes('/monthly-grid')) {
        return new Response(JSON.stringify({ code: 'OK', data: { rows: BASE_PAYROLL_MONTHLY_GRID } }))
      }
      if (url.includes('/monthly-statistics')) {
        return new Response(JSON.stringify({ code: 'OK', data: { rows: { empCount: 1, slipSent: true } } }))
      }
      if (url.includes('/slip-batch/candidates')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                monthlyId: '301', employeeId: '101', empNo: 'E001', employeeName: '张三',
                groupId: '20', groupName: '常州一组', sealVersion: 2, grossAmount: 6000, taxAmount: 100,
                netAmount: 5900, eligible: true, ineligibleReason: '',
              },
              {
                monthlyId: '302', employeeId: '102', empNo: 'E002', employeeName: '李四',
                groupId: '21', groupName: '常州二组', sealVersion: 1, grossAmount: 5000, taxAmount: 0,
                netAmount: 5000, eligible: false, ineligibleReason: '当前封账版本(v1)已生成工资条',
              },
            ],
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: { total: 0, rows: [] } } }))
    }))

    const pinia = createPinia()
    setActivePinia(pinia)
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({ render: () => h(BasePayrollMonthlyPanel, { baseId: '10' }) })
    app.use(pinia)
    app.mount(host)
    await nextTick()
    await new Promise((r) => setTimeout(r, 30))

    expect(host.textContent).toContain('反封账')
    const unsealBtn = Array.from(host.querySelectorAll('button')).find((b) => b.textContent?.includes('反封账'))
    unsealBtn?.click()
    await nextTick()
    expect(document.body.textContent).toContain('当月该组已有发送给员工的电子工资条')
    expect(document.body.textContent).toContain('已在内部群通知员工')
    app.unmount()
    host.remove()

    const slipHost = document.createElement('div')
    document.body.appendChild(slipHost)
    const slipApp = createApp({ render: () => h(BasePayrollSlipBatchPanel, { baseId: '10' }) })
    slipApp.use(pinia)
    slipApp.mount(slipHost)
    await nextTick()
    const newSlipBtn = Array.from(slipHost.querySelectorAll('button')).find((b) => b.textContent?.includes('新建工资条批'))
    newSlipBtn?.click()
    await nextTick()
    await new Promise((r) => setTimeout(r, 30))
    expect(document.body.textContent).toContain('快选：常州一组 (1)')
    expect(document.body.textContent).toContain('当前封账版本(v1)已生成工资条')
    slipApp.unmount()
    slipHost.remove()

    const payHost = document.createElement('div')
    document.body.appendChild(payHost)
    const payApp = createApp({
      render: () => h(BasePayrollPayBatchPanel, { baseId: '10', canCreateDelete: true, canConfirmPay: false }),
    })
    payApp.use(pinia)
    payApp.mount(payHost)
    await nextTick()
    expect(payHost.textContent).toContain('新建工资发放批')
    payApp.unmount()
    payHost.remove()
  })
})
