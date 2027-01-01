import { describe, expect, it } from 'vitest'
import {
  applyBatchPerfRuleUpdates,
  buildPerfRulesColumns,
  calcPerfAmount,
  filterPerfRules,
  recalculateUnsealedMonthPerf,
  validatePerfRuleDraft,
  type PerfRuleItem,
} from '../base-portal/src/views/perf-rules/perfRulesModel'
import {
  assertMonthWritable,
  buildPayrollColumns,
  calculatePayrollRow,
  canEditManualBaseSalary,
  canSealPayroll,
  canUnsealPayroll,
  computePayrollSummary,
  filterPayrollRows,
  validateManualBaseSalary,
  validateUnsealPayrollReason,
  type PayrollEmployeeRow,
  type YieldMonthlyRecord,
} from '../base-portal/src/views/payroll/payrollModel'

const SAMPLE_RULES: PerfRuleItem[] = [
  {
    id: '1',
    pricingDetailId: 'pd-101',
    projectId: 'p-1',
    projectCode: 'PRJ-001',
    projectName: '自动驾驶标注一期',
    pricingDetailLabel: '2D 框标注',
    unit: '框',
    cycleType: 'MONTHLY',
    floorQty: 100,
    basePerf: 500,
    overUnitPrice: 2.5,
    configured: true,
    deferred: false,
    version: 1,
    updatedByName: '基地主管',
    updatedAt: '2026-12-01T09:00:00',
  },
  {
    id: '2',
    pricingDetailId: 'pd-102',
    projectId: 'p-2',
    projectCode: 'PRJ-002',
    projectName: '语音转写二期',
    pricingDetailLabel: '中文普通话转写',
    unit: '条',
    cycleType: 'MONTHLY',
    floorQty: 0,
    basePerf: 0,
    overUnitPrice: 0,
    configured: false,
    deferred: true,
    version: 1,
    updatedByName: '',
    updatedAt: '',
  },
]

describe('基地门户绩效规则批量维护模型（07 号工单）', () => {
  it('零产量不计绩效，有产量计基础绩效 + 超保底超额单价', () => {
    const rule = SAMPLE_RULES[0]!
    expect(calcPerfAmount(rule, 0)).toBe(0)
    expect(calcPerfAmount(rule, -5)).toBe(0)
    expect(calcPerfAmount(rule, 80)).toBe(500)
    expect(calcPerfAmount(rule, 100)).toBe(500)
    expect(calcPerfAmount(rule, 140)).toBe(600)
    // 推迟补入（未配置）计 0
    expect(calcPerfAmount(SAMPLE_RULES[1]!, 50)).toBe(0)
  })

  it('校验绩效规则参数非负与周期类型合法', () => {
    expect(
      validatePerfRuleDraft({
        pricingDetailId: 'pd-101',
        cycleType: 'MONTHLY',
        floorQty: -1,
        basePerf: 100,
        overUnitPrice: 1,
      }),
    ).toMatch(/保底/)
    expect(
      validatePerfRuleDraft({
        pricingDetailId: 'pd-101',
        cycleType: 'DAILY',
        floorQty: 10,
        basePerf: -10,
        overUnitPrice: 1,
      }),
    ).toMatch(/基础绩效/)
    expect(
      validatePerfRuleDraft({
        pricingDetailId: 'pd-101',
        cycleType: 'MONTHLY',
        floorQty: 10,
        basePerf: 100,
        overUnitPrice: -0.1,
      }),
    ).toMatch(/超额单价/)
    expect(
      validatePerfRuleDraft({
        pricingDetailId: 'pd-101',
        cycleType: 'MONTHLY',
        floorQty: 10,
        basePerf: 100,
        overUnitPrice: 1.5,
      }),
    ).toBe('')
  })

  it('支持推迟补入与批量保存，仅重算未封账月份，已封账历史月份只读保留', () => {
    const updated = applyBatchPerfRuleUpdates(SAMPLE_RULES, [
      {
        pricingDetailId: 'pd-102',
        cycleType: 'MONTHLY',
        floorQty: 50,
        basePerf: 300,
        overUnitPrice: 4,
      },
    ])
    const filled = updated.find((r) => r.pricingDetailId === 'pd-102')!
    expect(filled.configured).toBe(true)
    expect(filled.deferred).toBe(false)
    expect(filled.version).toBe(2)
    expect(calcPerfAmount(filled, 70)).toBe(380)

    const baseRows: PayrollEmployeeRow[] = [
      {
        id: 'pay-1',
        userId: '101',
        empName: '张三',
        empNo: 'E001',
        deptName: '标注一部',
        baseSalary: 3000,
        perfAmount: 100,
        attendanceDeduct: 0,
        subsidyOrPenalty: 0,
        grossPay: 3100,
        netPay: 3100,
        approvedYieldQty: 70,
        sealed: false,
        sealVersion: 0,
        slipBatchStatus: 'none',
        payBatchStatus: 'none',
        payBatchId: '',
        historicalReadOnly: false,
      },
    ]
    const yields: YieldMonthlyRecord[] = [
      { userId: '101', pricingDetailId: 'pd-102', approvedYieldQty: 70 },
    ]

    // 未封账月份：自动重算为 380
    const unsealedRecalc = recalculateUnsealedMonthPerf(baseRows, updated, yields, false)
    expect(unsealedRecalc[0]?.perfAmount).toBe(380)
    expect(unsealedRecalc[0]?.grossPay).toBe(3380)

    // 已封账历史月份：保持原快照 100 不重算
    const sealedRecalc = recalculateUnsealedMonthPerf(baseRows, updated, yields, true)
    expect(sealedRecalc[0]?.perfAmount).toBe(100)
    expect(sealedRecalc[0]?.grossPay).toBe(3100)
  })

  it('绩效规则公共网格与筛选正常工作且单元格使用纯底色无胶囊', () => {
    const cols = buildPerfRulesColumns()
    expect(cols[0]?.sticky).toBe('left')
    expect(cols[cols.length - 1]?.sticky).toBe('right')
    const statusCol = cols.find((c) => c.key === 'statusText')
    expect(statusCol?.cellTone?.(SAMPLE_RULES[0]!, '已配置')).toBe('ok')
    expect(statusCol?.cellTone?.(SAMPLE_RULES[1]!, '推迟补入')).toBe('warn')

    expect(filterPerfRules(SAMPLE_RULES, { status: 'deferred', kw: '' })).toHaveLength(1)
    expect(filterPerfRules(SAMPLE_RULES, { status: 'all', kw: 'PRJ-001' })).toHaveLength(1)
  })
})

describe('基地门户月度计薪单与封账硬冻结规则（07 号工单）', () => {
  const sampleRow: PayrollEmployeeRow = {
    id: 'pay-1',
    userId: '101',
    empName: '张三',
    empNo: 'E001',
    deptName: '标注一部',
    baseSalary: 3200,
    perfAmount: 0,
    attendanceDeduct: 100,
    subsidyOrPenalty: 50,
    grossPay: 3250,
    netPay: 3150,
    approvedYieldQty: 0,
    sealed: false,
    sealVersion: 0,
    slipBatchStatus: 'none',
    payBatchStatus: 'none',
    payBatchId: '',
    historicalReadOnly: false,
  }

  it('基本工资手填 + 项目绩效按审批通过完成量月报自动带入并计算实发', () => {
    const yields: YieldMonthlyRecord[] = [
      { userId: '101', pricingDetailId: 'pd-101', approvedYieldQty: 120 },
    ]
    const computed = calculatePayrollRow(sampleRow, SAMPLE_RULES, yields)
    // 120 > 100: 500 + (120 - 100) * 2.5 = 550
    expect(computed.perfAmount).toBe(550)
    expect(computed.approvedYieldQty).toBe(120)
    // 应发 = 3200 + 550 + 50 = 3800
    expect(computed.grossPay).toBe(3800)
    // 实发 = 3800 - 100 = 3700
    expect(computed.netPay).toBe(3700)
  })

  it('封账硬冻结规则：考勤或计薪任一封账即拒绝写操作；未入发薪批可反封账恢复', () => {
    expect(assertMonthWritable({ attSealed: false, payrollSealed: false }).writable).toBe(true)
    expect(assertMonthWritable({ attSealed: true, payrollSealed: false }).writable).toBe(false)
    expect(assertMonthWritable({ attSealed: false, payrollSealed: true }).writable).toBe(false)
    expect(assertMonthWritable({ attSealed: true, payrollSealed: true }).reason).toMatch(/封账/)

    expect(canSealPayroll('draft', false)).toBe(true)
    expect(canSealPayroll('sealed', false)).toBe(false)
    expect(canSealPayroll('draft', true)).toBe(false)

    // 未入发薪批允许反封账；已入发薪批或已发薪拒绝反封账
    expect(canUnsealPayroll('sealed', '')).toBe(true)
    expect(canUnsealPayroll('slip_sent', '')).toBe(true)
    expect(canUnsealPayroll('pay_batch_created', 'pb-1')).toBe(false)
    expect(canUnsealPayroll('paid', 'pb-1')).toBe(false)
    expect(canUnsealPayroll('draft', '')).toBe(false)

    expect(canEditManualBaseSalary('draft', false)).toBe(true)
    expect(canEditManualBaseSalary('sealed', false)).toBe(false)
    expect(canEditManualBaseSalary('draft', true)).toBe(false)

    expect(validateUnsealPayrollReason('  ')).toMatch(/原因/)
    expect(validateUnsealPayrollReason('核对产量差异需修正')).toBe('')
    expect(validateManualBaseSalary(-1)).toMatch(/基本工资/)
    expect(validateManualBaseSalary(3500)).toBe('')
  })

  it('月度计薪单公共网格支持底部合计行、状态纯底色与汇总统计', () => {
    const cols = buildPayrollColumns()
    expect(cols[0]?.sticky).toBe('left')
    expect(cols[0]?.totalLabel).toBe('合计')
    expect(cols.some((c) => c.key === 'baseSalary' && c.sumTotal)).toBe(true)
    expect(cols.some((c) => c.key === 'perfAmount' && c.sumTotal)).toBe(true)
    expect(cols.some((c) => c.key === 'netPay' && c.sumTotal)).toBe(true)
    expect(cols[cols.length - 1]?.sticky).toBe('right')

    const rows = [
      calculatePayrollRow(sampleRow, SAMPLE_RULES, [
        { userId: '101', pricingDetailId: 'pd-101', approvedYieldQty: 120 },
      ]),
    ]
    const summary = computePayrollSummary(rows)
    expect(summary.count).toBe(1)
    expect(summary.totalBaseSalary).toBe(3200)
    expect(summary.totalPerfAmount).toBe(550)
    expect(summary.totalNetPay).toBe(3700)
    expect(filterPayrollRows(rows, { dept: '标注一部', kw: '张三' })).toHaveLength(1)
    expect(filterPayrollRows(rows, { dept: '标注二部', kw: '' })).toHaveLength(0)
  })
})
