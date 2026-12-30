// @vitest-environment jsdom
// 基地经营 Ticket 12 前端单元测试与接线验证：
// ① data/baseOperatingLedger.ts 经营台账加载/筛选/CSV 导出、append-only 微调读取与追加自闭环刷新
// ② BaseOperatingLedgerPanel / BaseOperatingAdjustmentDrawer / BaseOperatingLedgerTraceDrawer / views/base-operating/index.vue 接线与红线检查
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating,approval,system,settle,reim'))

import {
  LEDGER_RECORDS,
  LEDGER_SUMMARY,
  OPERATING_ADJUSTMENTS,
  OPERATING_ADJUSTMENT_TOTAL,
  createOperatingAdjustment,
  exportOperatingLedger,
  loadOperatingAdjustments,
  loadOperatingLedger,
} from '@/data/baseOperatingLedger'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

describe('基地经营 Ticket 12 · 经营台账与微调层数据层', () => {
  it('加载台账分列汇总与明细、筛选差额、追加正负微调并自闭环刷新、导出 CSV', async () => {
    const ledgerRows = [
      {
        recordKey: 'IS-11',
        recordType: 'INTERNAL_SETTLE',
        recordTypeText: '内部结算',
        sourceId: '11',
        baseId: '10',
        baseName: '常州基地',
        attributionMonth: '2026-12',
        categoryId: null,
        categoryName: '',
        code: 'P-100',
        title: '语音转写项目',
        amount: '5000.00',
        netPaid: null,
        diffAmount: null,
        status: 'SETTLED',
        statusText: '已结算',
        headcount: null,
        grossTotal: null,
        taxTotal: null,
        sealVersion: null,
        payDate: '',
        projectCode: 'P-100',
        needPayment: null,
        voided: false,
        followUpStopped: null,
        operatorName: '',
        occurredAt: '2026-12-20 10:00:00',
        remark: '',
      },
      {
        recordKey: 'PR-PAY-21',
        recordType: 'PAYROLL_PAY_BATCH',
        recordTypeText: '工资发放批',
        sourceId: '21',
        baseId: '10',
        baseName: '常州基地',
        attributionMonth: '2026-12',
        categoryId: null,
        categoryName: '',
        code: 'PB-21',
        title: '2026-12 基地发放批',
        amount: '18000.00',
        netPaid: '18000.00',
        diffAmount: null,
        status: '3',
        statusText: '已发放',
        headcount: 3,
        grossTotal: '19500.00',
        taxTotal: '1500.00',
        sealVersion: null,
        payDate: '2026-12-25',
        projectCode: '',
        needPayment: null,
        voided: false,
        followUpStopped: null,
        operatorName: '',
        occurredAt: '2026-12-25',
        remark: '工行代发',
      },
      {
        recordKey: 'EXP-31',
        recordType: 'EXPENSE_PAYABLE',
        recordTypeText: '需付款支出',
        sourceId: '31',
        baseId: '10',
        baseName: '常州基地',
        attributionMonth: '2026-12',
        categoryId: '1',
        categoryName: '社保费用',
        code: 'BEX1201',
        title: '12月社保',
        amount: '30000.00',
        netPaid: '28000.00',
        diffAmount: '-2000.00',
        status: '少付',
        statusText: '少付',
        headcount: null,
        grossTotal: null,
        taxTotal: null,
        sealVersion: null,
        payDate: '',
        projectCode: '',
        needPayment: true,
        voided: false,
        followUpStopped: false,
        operatorName: '张三',
        occurredAt: '2026-12-10 09:00:00',
        remark: '社保局',
      },
    ]

    const calls: string[] = []
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      calls.push(url)
      if (url.includes('/base-operating/ledger/export')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: { csvText: '\uFEFF来源类型,基地,归属月\n内部结算,常州基地,2026-12\n', rowCount: 3 },
        }), { status: 200, headers: { 'Content-Type': 'application/json' } })
      }
      if (url.includes('/base-operating/ledger')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: ledgerRows,
            hiddenColumns: {},
            summary: {
              internalSettlementTotal: '5000.00',
              payrollSealedTotal: '24000.00',
              payrollPaidBatchTotal: '18000.00',
              payableApprovedTotal: '30000.00',
              netPaidTotal: '28000.00',
              filingTotal: '3000.00',
              adjustmentTotal: '-1500.00',
              recordCount: 3,
            },
          },
        }), { status: 200, headers: { 'Content-Type': 'application/json' } })
      }
      if (url.includes('/base-operating/adjustment/list')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                id: '51',
                baseId: '10',
                baseName: '常州基地',
                attributionMonth: '2026-12',
                categoryId: '1',
                categoryName: '社保费用',
                amount: '-1500.00',
                reason: '剔除挂靠人员社保',
                operatorId: '9',
                operatorName: '核算甲',
                createdAt: '2026-12-26 14:00:00',
              },
            ],
            hiddenColumns: {},
            adjustmentTotal: '-1500.00',
          },
        }), { status: 200, headers: { 'Content-Type': 'application/json' } })
      }
      if (url.includes('/base-operating/adjustment/create')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            id: '52',
            baseId: '10',
            baseName: '常州基地',
            attributionMonth: '2026-12',
            categoryId: '1',
            categoryName: '社保费用',
            amount: '-1500.00',
            reason: '剔除挂靠人员社保',
            operatorId: '9',
            operatorName: '核算甲',
            createdAt: '2026-12-26 14:00:00',
          },
        }), { status: 200, headers: { 'Content-Type': 'application/json' } })
      }
      return new Response(JSON.stringify({ code: 'NOT_FOUND' }), { status: 404 })
    })

    vi.stubGlobal('fetch', fetchMock)
    if (!URL.createObjectURL) {
      Object.defineProperty(URL, 'createObjectURL', { value: vi.fn(() => 'blob:mock'), configurable: true })
    }
    if (!URL.revokeObjectURL) {
      Object.defineProperty(URL, 'revokeObjectURL', { value: vi.fn(), configurable: true })
    }

    try {
      await loadOperatingLedger({ baseId: '10', month: '2026-12', hasDiff: 'true' })
      expect(calls[0]).toContain('baseId=10')
      expect(calls[0]).toContain('month=2026-12')
      expect(calls[0]).toContain('hasDiff=true')
      expect(LEDGER_RECORDS).toHaveLength(3)
      expect(LEDGER_SUMMARY.internalSettlementTotal).toBe('5000.00')
      expect(LEDGER_SUMMARY.payrollSealedTotal).toBe('24000.00')
      expect(LEDGER_SUMMARY.payrollPaidBatchTotal).toBe('18000.00')
      expect(LEDGER_SUMMARY.payableApprovedTotal).toBe('30000.00')
      expect(LEDGER_SUMMARY.netPaidTotal).toBe('28000.00')
      expect(LEDGER_SUMMARY.filingTotal).toBe('3000.00')
      expect(LEDGER_SUMMARY.adjustmentTotal).toBe('-1500.00')

      await loadOperatingAdjustments({ baseId: '10', month: '2026-12' })
      expect(OPERATING_ADJUSTMENTS).toHaveLength(1)
      expect(OPERATING_ADJUSTMENT_TOTAL.total).toBe('-1500.00')

      const created = await createOperatingAdjustment({
        baseId: '10',
        attributionMonth: '2026-12',
        categoryId: '1',
        amount: '-1500.00',
        reason: '剔除挂靠人员社保',
      })
      expect(created.id).toBe('52')
      // data 层写后自闭环刷新调整列表与台账
      expect(calls.filter((u) => u.includes('/base-operating/adjustment/list')).length).toBeGreaterThanOrEqual(2)
      expect(calls.filter((u) => u.includes('/base-operating/ledger?')).length).toBeGreaterThanOrEqual(2)

      const rowCount = await exportOperatingLedger({ baseId: '10', month: '2026-12' })
      expect(rowCount).toBe(3)
    } finally {
      vi.unstubAllGlobals()
    }
  })
})

describe('基地经营 Ticket 12 · 组件接线与红线检查', () => {
  it('基地经营主视图接入「经营台账」页签并受 baseoperating.view 权限控制，严禁基地经营结余', () => {
    const indexVue = src('views/base-operating/index.vue')
    expect(indexVue).toContain("key: 'ledger', label: '经营台账'")
    expect(indexVue).toContain('BaseOperatingLedgerPanel')
    expect(indexVue).toContain("PT['baseoperating.view']")
    expect(indexVue).not.toContain('基地经营结余')

    const panel = src('components/BaseOperatingLedgerPanel.vue')
    expect(panel).toContain('仅看存在差额')
    expect(panel).toContain('导出 CSV')
    expect(panel).toContain('追加经营微调')
    expect(panel).toContain("PT['baseoperating.expense']")
    expect(panel).toContain('BaseInternalSettleDrawer')
    expect(panel).toContain('BaseExpenseDetailDrawer')
    expect(panel).toContain('BaseOperatingLedgerTraceDrawer')
    expect(panel).not.toContain('基地经营结余')

    const adjDrawer = src('components/BaseOperatingAdjustmentDrawer.vue')
    expect(adjDrawer).toContain('useFormDirty')
    expect(adjDrawer).toContain(':dirty="isDirty"')
    expect(adjDrawer).toContain('useResetOnOpen')
    expect(adjDrawer).toContain("submitWithToast(")
    expect(adjDrawer).toContain('loadExpenseCategories(false)')
    expect(adjDrawer).not.toContain('if (!EXPENSE_CATEGORIES.length)')
  })
})
