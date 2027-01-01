import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import {
  ADJUSTMENT_ALLOWED_CATEGORIES,
  APPROVAL_ALLOWED_CATEGORIES,
  FIXED_EXPENSE_CATEGORIES,
  SELF_OPERATED_PAYROLL_CATEGORY,
  buildExpenseGridColumns,
  buildOperatingLedgerGridColumns,
  filterExpenseRows,
  filterLedgerSummaryRows,
  isSelfOperatedPayrollCategory,
  summarizeExpenseDualLine,
  validateAdjustmentDraft,
  validateExpenseApprovalSubmit,
  type PortalAdjustmentItem,
  type PortalExpenseItem,
} from '../base-portal/src/views/expense/expenseModel'
import {
  createPortalOperatingAdjustment,
  submitPortalExpenseApproval,
} from '../base-portal/src/views/expense/expenseApi'
import { post } from '@/api/http'
import { BASE_PORTAL_NAV_GROUPS } from '../base-portal/src/nav'

const EXPECTED_TEN_CATEGORIES = [
  '自营工资支出',
  '常规工资支出',
  '社保费用',
  '人力服务费',
  '办公消耗品',
  '水电费',
  '房租',
  '其他',
  '税费',
  '技术服务费',
]

describe('09 固定 10 项支出分类约束与双线隔离校验', () => {
  it('支出分类严格固定为 10 项且顺序一致', () => {
    expect([...FIXED_EXPENSE_CATEGORIES]).toEqual(EXPECTED_TEN_CATEGORIES)
    expect(FIXED_EXPENSE_CATEGORIES).toHaveLength(10)
    expect(SELF_OPERATED_PAYROLL_CATEGORY).toBe('自营工资支出')
  })

  it('发起支出审批可选范围严格排除自营工资支出，保留其余 9 项（含常规工资支出）', () => {
    expect(APPROVAL_ALLOWED_CATEGORIES).toHaveLength(9)
    expect(APPROVAL_ALLOWED_CATEGORIES).not.toContain('自营工资支出')
    expect(APPROVAL_ALLOWED_CATEGORIES).toContain('常规工资支出')
    expect(isSelfOperatedPayrollCategory('自营工资支出')).toBe(true)
    expect(isSelfOperatedPayrollCategory('常规工资支出')).toBe(false)
  })

  it('第二条线微调可选范围覆盖全部 10 项分类（含自营工资支出）', () => {
    expect([...ADJUSTMENT_ALLOWED_CATEGORIES]).toEqual(EXPECTED_TEN_CATEGORIES)
    expect(ADJUSTMENT_ALLOWED_CATEGORIES).toHaveLength(10)
    expect(ADJUSTMENT_ALLOWED_CATEGORIES).toContain('自营工资支出')
  })

  it('发起支出审批校验拦截自营工资支出、非法分类、非正金额与缺失字段', () => {
    const blockedSelfPayroll = validateExpenseApprovalSubmit({
      baseId: '10',
      categoryName: '自营工资支出',
      amount: '12000',
      occurredOn: '2026-12-15',
      attributionMonth: '2026-12',
      reason: '尝试手动发起自营工资',
    })
    expect(blockedSelfPayroll.ok).toBe(false)
    expect(blockedSelfPayroll.errors.join(' ')).toContain('自营工资支出')

    const blockedCustom = validateExpenseApprovalSubmit({
      baseId: '10',
      categoryName: '自定义差旅费',
      amount: '500',
      occurredOn: '2026-12-15',
      attributionMonth: '2026-12',
      reason: '非法分类',
    })
    expect(blockedCustom.ok).toBe(false)
    expect(blockedCustom.errors.join(' ')).toContain('10 项')

    const blockedAmount = validateExpenseApprovalSubmit({
      baseId: '10',
      categoryName: '房租',
      amount: '0',
      occurredOn: '2026-12-15',
      attributionMonth: '2026-12',
      reason: '金额为 0',
    })
    expect(blockedAmount.ok).toBe(false)

    const validRegularPayroll = validateExpenseApprovalSubmit({
      baseId: '10',
      categoryName: '常规工资支出',
      amount: '8500.50',
      occurredOn: '2026-12-20',
      attributionMonth: '2026-12',
      reason: '驻场行政人员常规工资',
    })
    expect(validRegularPayroll.ok).toBe(true)
    expect(validRegularPayroll.errors).toEqual([])
  })

  it('第二条线微调校验允许正负金额并强制必填原因，支持自营工资支出', () => {
    const okNegative = validateAdjustmentDraft({
      baseId: '10',
      attributionMonth: '2026-12',
      categoryName: '自营工资支出',
      amount: '-320.50',
      reason: '跨月内部考核口径微调',
    })
    expect(okNegative.ok).toBe(true)

    const okPositive = validateAdjustmentDraft({
      baseId: '10',
      attributionMonth: '2026-12',
      categoryName: '水电费',
      amount: '180.00',
      reason: '补计电表分摊差额',
    })
    expect(okPositive.ok).toBe(true)

    const zeroAmount = validateAdjustmentDraft({
      baseId: '10',
      attributionMonth: '2026-12',
      categoryName: '房租',
      amount: '0',
      reason: '零值测试',
    })
    expect(zeroAmount.ok).toBe(false)

    const emptyReason = validateAdjustmentDraft({
      baseId: '10',
      attributionMonth: '2026-12',
      categoryName: '房租',
      amount: '100',
      reason: '   ',
    })
    expect(emptyReason.ok).toBe(false)
    expect(emptyReason.errors.join(' ')).toContain('原因')
  })

  it('API 层提交发起审批时在前端即硬拦截自营工资支出，不发出请求', async () => {
    const postMock = vi.mocked(post)
    postMock.mockClear()

    await expect(
      submitPortalExpenseApproval({
        baseId: '10',
        categoryName: '自营工资支出',
        amount: '5000',
        occurredOn: '2026-12-20',
        attributionMonth: '2026-12',
        reason: '禁手动提交',
      }),
    ).rejects.toThrow(/自营工资支出/)
    expect(postMock).not.toHaveBeenCalled()
  })

  it('API 层提交第二条线微调时拦截空原因或 0 金额', async () => {
    const postMock = vi.mocked(post)
    postMock.mockClear()

    await expect(
      createPortalOperatingAdjustment({
        baseId: '10',
        attributionMonth: '2026-12',
        categoryName: '社保费用',
        amount: '0',
        reason: '测试',
      }),
    ).rejects.toThrow(/0/)
    await expect(
      createPortalOperatingAdjustment({
        baseId: '10',
        attributionMonth: '2026-12',
        categoryName: '社保费用',
        amount: '120',
        reason: '',
      }),
    ).rejects.toThrow(/原因/)
    expect(postMock).not.toHaveBeenCalled()
  })
})

describe('09 双线隔离与经营台账汇总计算', () => {
  const sampleExpenses: PortalExpenseItem[] = [
    {
      id: '1',
      code: 'EXP-001',
      baseId: '10',
      baseName: '镇江基地',
      categoryName: '房租',
      needPayment: true,
      modeText: '需付款审批',
      amount: 10000,
      netPaid: 6000,
      diffAmount: 4000,
      attributionMonth: '2026-12',
      occurredOn: '2026-12-01',
      reason: '12月场地租金',
      statusText: '少付',
      voided: false,
      adjustmentSum: 0,
      operatingFinalAmount: 10000,
    },
    {
      id: '2',
      code: 'EXP-002',
      baseId: '10',
      baseName: '镇江基地',
      categoryName: '常规工资支出',
      needPayment: true,
      modeText: '需付款审批',
      amount: 8000,
      netPaid: 8000,
      diffAmount: 0,
      attributionMonth: '2026-12',
      occurredOn: '2026-12-10',
      reason: '驻场行政工资',
      statusText: '已对平',
      voided: false,
      adjustmentSum: 0,
      operatingFinalAmount: 8000,
    },
    {
      id: '3',
      code: 'EXP-VOID',
      baseId: '10',
      baseName: '镇江基地',
      categoryName: '房租',
      needPayment: true,
      modeText: '需付款审批',
      amount: 9999,
      netPaid: 0,
      diffAmount: 0,
      attributionMonth: '2026-12',
      occurredOn: '2026-12-02',
      reason: '作废单不计入汇总',
      statusText: '已作废',
      voided: true,
      adjustmentSum: 0,
      operatingFinalAmount: 0,
    },
  ]

  const sampleAdjustments: PortalAdjustmentItem[] = [
    {
      id: 'a1',
      baseId: '10',
      baseName: '镇江基地',
      attributionMonth: '2026-12',
      categoryName: '房租',
      amount: -500,
      reason: '经营口径房租分摊扣减',
      operatorName: '李财务',
      createdAt: '2026-12-28 10:00:00',
    },
    {
      id: 'a2',
      baseId: '10',
      baseName: '镇江基地',
      attributionMonth: '2026-12',
      categoryName: '自营工资支出',
      amount: 1200,
      reason: '补计内部经营考核津贴',
      operatorName: '王总监',
      createdAt: '2026-12-28 11:00:00',
    },
  ]

  it('按原值/归集值 + 微调层合计实时计算经营最终统计口径，且绝不改写原单', () => {
    const beforeRentAmount = sampleExpenses[0]!.amount
    const beforeRentPaid = sampleExpenses[0]!.netPaid

    const result = summarizeExpenseDualLine(sampleExpenses, sampleAdjustments, 50000)
    expect(result.rows).toHaveLength(10)

    const selfPayroll = result.rows.find((r) => r.categoryName === '自营工资支出')!
    expect(selfPayroll.sourceLine).toBe('PAYROLL_AUTO')
    expect(selfPayroll.financialTotal).toBe(50000)
    expect(selfPayroll.adjustmentTotal).toBe(1200)
    expect(selfPayroll.operatingFinalTotal).toBe(51200)
    expect(selfPayroll.adjustmentCount).toBe(1)

    const rent = result.rows.find((r) => r.categoryName === '房租')!
    expect(rent.financialTotal).toBe(10000)
    expect(rent.actualPaidTotal).toBe(6000)
    expect(rent.adjustmentTotal).toBe(-500)
    expect(rent.operatingFinalTotal).toBe(9500)

    // 总体汇总：50000 + 10000 + 8000 = 68000; 实付：50000 + 6000 + 8000 = 64000; 微调 -500 + 1200 = +700; 经营最终 = 68700
    expect(result.totals.financialTotal).toBe(68000)
    expect(result.totals.actualPaidTotal).toBe(64000)
    expect(result.totals.adjustmentTotal).toBe(700)
    expect(result.totals.operatingFinalTotal).toBe(68700)

    // 原始审批单字段与实付流水严禁被微调改写
    expect(sampleExpenses[0]!.amount).toBe(beforeRentAmount)
    expect(sampleExpenses[0]!.netPaid).toBe(beforeRentPaid)
  })

  it('筛选逻辑支持按分类、关键词与仅看有微调过滤', () => {
    const filteredExp = filterExpenseRows(sampleExpenses, {
      categoryName: '常规工资支出',
      kw: '',
      onlyActive: true,
    })
    expect(filteredExp).toHaveLength(1)
    expect(filteredExp[0]!.code).toBe('EXP-002')

    const summary = summarizeExpenseDualLine(sampleExpenses, sampleAdjustments, 50000)
    const filteredLedger = filterLedgerSummaryRows(summary.rows, {
      categoryName: 'all',
      kw: '',
      onlyAdjusted: true,
    })
    expect(filteredLedger.map((r) => r.categoryName)).toEqual(['自营工资支出', '房租'])
  })

  it('公共网格列定义包含底部合计与纯底色无胶囊口径', () => {
    const expCols = buildExpenseGridColumns()
    const ledgerCols = buildOperatingLedgerGridColumns()
    expect(expCols.some((c) => c.totalLabel === '合计')).toBe(true)
    expect(ledgerCols.some((c) => c.totalLabel === '合计')).toBe(true)
    const ledgerLeafKeys = ledgerCols.flatMap((c) => (c.children ? c.children.map((ch) => ch.key) : [c.key]))
    expect(ledgerLeafKeys).toContain('financialTotal')
    expect(ledgerLeafKeys).toContain('adjustmentTotal')
    expect(ledgerLeafKeys).toContain('operatingFinalTotal')
  })
})

describe('09 菜单与路由接入守卫（14 项菜单全部脱离 PlaceholderView）', () => {
  it('nav.ts 中 expense 与 ledger 已清除 ticketHint 且 14 项菜单数量不变', () => {
    const items = BASE_PORTAL_NAV_GROUPS.flatMap((g) => g.items)
    expect(items).toHaveLength(14)
    const expense = items.find((i) => i.key === 'expense')!
    const ledger = items.find((i) => i.key === 'ledger')!
    expect(expense.ticketHint).toBeUndefined()
    expect(ledger.ticketHint).toBeUndefined()
  })

  it('router.ts 已将 expense 和 ledger 切换为真实视图组件且不再使用 PlaceholderView', () => {
    const routerSrc = readFileSync(
      resolve(__dirname, '../base-portal/src/router.ts'),
      'utf-8',
    )
    expect(routerSrc).toContain('ExpenseView')
    expect(routerSrc).toContain('OperatingLedgerView')
    expect(routerSrc).not.toContain('? PlaceholderView')
    expect(routerSrc).not.toContain(': PlaceholderView')
  })
})
