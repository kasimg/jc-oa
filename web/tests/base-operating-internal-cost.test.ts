// @vitest-environment jsdom
// Ticket 06: 内部基地成本在对账台账、统一口径、收支看板、项目经营核算与经营总览中的展示与汇总回归测试
import { describe, expect, it } from 'vitest'
import { RECONCILE_MONEY_COLS, reconcileTrendRows } from '@/biz/reconcile'
import { reconcileRowOf } from '@/data/reconcile'
import { SETTLE_UNIFIED_ROWS, projectUnifiedStats } from '@/data/settleUnified'
import { PROJECTS, type Project } from '@/data/projects'
import { emptySel, finProfitTableRows, finStats } from '@/data/boards'
import { forecastRowOf } from '@/data/projectForecast'
import { buildForecastKv } from '@/biz/projectForecast'
import { KPI_GROUPS, OPERATING_METRICS, summaryFieldValue } from '@/biz/operating'
import { operatingSummaryOf } from '@/data/operating'

describe('Ticket 06 内部基地成本跨页口径', () => {
  it('项目对账列、趋势汇总与统一口径 (100w/60w/5w/15w -> 应付65w/差额40w/结余20w)', () => {
    expect(RECONCILE_MONEY_COLS.map((c) => c.key)).toContain('internalBaseCost')
    const row = reconcileRowOf({
      month: '2026-11',
      proj: 'PRJ-INT-06',
      customerSettled: true,
      customerSettlementState: '已结算',
      projectReceivable: '1000000.00',
      supplierPayable: '600000.00',
      pendingTotal: '0.00',
      otherPayable: '50000.00',
      projectPayable: '650000.00',
      internalBaseCost: '150000.00',
      dualDiff: '400000.00',
      projectBalance: '200000.00',
      projectUnsettled: '600000.00',
    })
    expect(row.internalBaseCost).toBe('150000.00')
    expect(reconcileTrendRows([row])[0]).toMatchObject({
      internalBaseCost: '150000.00',
      projectPayable: '650000.00',
      projectBalance: '200000.00',
    })

    SETTLE_UNIFIED_ROWS.splice(0, SETTLE_UNIFIED_ROWS.length, row)
    const p = {
      id: 'PRJ-INT-06', name: '内部测试项目', pm: '测试PM', state: '执行中',
      customer: 'C1', customerShort: '客甲', started: '2026-11-01', deadline: '',
      accuracy: '', insiders: 0, createdAt: '2026-11-01', parties: [], pricing: [],
      pricingRows: [], lines: [], stages: [], tags: [], logs: [],
    } as unknown as Project
    PROJECTS.push(p)
    try {
      expect(projectUnifiedStats('PRJ-INT-06', '2026-11')).toEqual({
        receivable: 1000000,
        customerEntered: true,
        supplierPayable: 600000,
        pendingTotal: 0,
        otherPayable: 50000,
        payable: 650000,
        internalBaseCost: 150000,
        dualDiff: 400000,
        balance: 200000,
      })
      const fin = finStats('2026-11-01', '2026-11-30', { ...emptySel(), proj: ['内部测试项目'] })
      expect(fin).toMatchObject({
        income: 1000000,
        supplierPayable: 600000,
        otherPayable: 50000,
        payable: 650000,
        internalBaseCost: 150000,
        dualDiff: 400000,
        balance: 200000,
        profit: 200000,
      })
      const table = finProfitTableRows('2026-11-01', '2026-11-30', { ...emptySel(), proj: ['内部测试项目'] })
      expect(table[0]).toMatchObject({
        payable: 650000,
        internalBaseCost: 150000,
        dualDiff: 400000,
        balance: 200000,
        profit: 200000,
      })
    } finally {
      SETTLE_UNIFIED_ROWS.splice(0)
      const i = PROJECTS.indexOf(p)
      if (i >= 0) PROJECTS.splice(i, 1)
    }
  })

  it('项目经营核算与经营总览单列内部基地成本', () => {
    const fc = forecastRowOf({
      project: 'PRJ-INT-06',
      accountingState: 'running',
      accountingStateText: '执行中',
      expenseConfirmedAmount: '800000.00',
      supplierCostAmount: '600000.00',
      otherExpenseAmount: '50000.00',
      internalBaseCostAmount: '150000.00',
    })
    const kv = buildForecastKv(fc, new Set())
    expect(kv.find((x) => x.k === '内部基地成本')?.v).toBe('150,000.00')
    expect(kv.find((x) => x.k === '支出合计')?.hint).toContain('150,000.00')

    expect(OPERATING_METRICS.map((m) => m.key)).toContain('internalBaseCost')
    expect(KPI_GROUPS[1]?.cards.map((c) => c.key)).toContain('internalBaseCost')
    const sum = operatingSummaryOf({
      period: { projectPayable: '650000.00', internalBaseCost: '150000.00', projectBalance: '200000.00' },
      forecast: { expenseConfirmedAmount: '800000.00', internalBaseCostAmount: '150000.00' },
    })
    expect(summaryFieldValue(sum, 'internalBaseCost')).toBe('150000.00')
    expect(summaryFieldValue(sum, 'internalBaseCostAmount')).toBe('150000.00')
  })
})
