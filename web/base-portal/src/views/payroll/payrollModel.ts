// 基地门户「月度计薪单」纯逻辑模型（07 号工单 / ADR 0031）：
// - 自然月核算，复用 hros_sal_* 封账/反封账、电子工资条批与薪酬发放批状态联动；
// - 基本工资初期手填 + 项目绩效按审批通过完成量月报自动带入（零产量不计绩效）；
// - 当月考勤或计薪封账后硬冻结不可改删或补录；未入发薪批前反封账恢复；历史已封账月份只读保留。
import type { GridColumn, GridTone } from '../../components/gridModel'
import { calcPerfAmount, type PerfRuleItem } from '../perf-rules/perfRulesModel'

export type PayrollSealStatus = 'draft' | 'sealed' | 'slip_sent' | 'pay_batch_created' | 'paid'
export type SlipBatchStatus = 'none' | 'draft' | 'sent'
export type PayBatchStatus = 'none' | 'created' | 'paid'

export interface PayrollEmployeeRow {
  id: string
  userId: string
  empName: string
  empNo: string
  deptName: string
  baseSalary: number
  perfAmount: number
  attendanceDeduct: number
  subsidyOrPenalty: number
  grossPay: number
  netPay: number
  approvedYieldQty: number
  sealed: boolean
  sealVersion: number
  slipBatchStatus: SlipBatchStatus
  payBatchStatus: PayBatchStatus
  payBatchId: string
  historicalReadOnly: boolean
}

export interface YieldMonthlyRecord {
  userId: string
  pricingDetailId: string
  approvedYieldQty: number
}

export interface PayrollFilter {
  dept?: string
  status?: 'all' | 'draft' | 'sealed' | 'paid'
  kw?: string
}

export interface PayrollSummary {
  count: number
  totalBaseSalary: number
  totalPerfAmount: number
  totalAttendanceDeduct: number
  totalSubsidyOrPenalty: number
  totalGrossPay: number
  totalNetPay: number
}

function round2(n: number): number {
  return Math.round((n + Number.EPSILON) * 100) / 100
}

/** 统一封账硬冻结判定（前端镜像 BasePortalMonthFreezeGuard） */
export function assertMonthWritable(state: {
  attSealed: boolean
  payrollSealed: boolean
}): { writable: boolean; reason?: string } {
  if (state.attSealed && state.payrollSealed) {
    return {
      writable: false,
      reason: '当月考勤与计薪均已封账冻结，禁止录入、审批或改判；如需纠错请先反封账',
    }
  }
  if (state.attSealed) {
    return {
      writable: false,
      reason: '当月考勤已封账冻结，禁止录入、审批或改判；如需纠错请先反封账',
    }
  }
  if (state.payrollSealed) {
    return {
      writable: false,
      reason: '当月计薪已封账冻结，禁止录入、审批或改判；如需纠错请先在未入发薪批前反封账',
    }
  }
  return { writable: true }
}

/** 根据审批通过的完成量月报自动带入项目绩效并计算应发/实发 */
export function calculatePayrollRow(
  row: PayrollEmployeeRow,
  rules: readonly PerfRuleItem[],
  yieldRecords: readonly YieldMonthlyRecord[],
): PayrollEmployeeRow {
  const ruleMap = new Map<string, PerfRuleItem>()
  for (const r of rules) ruleMap.set(r.pricingDetailId, r)

  const mine = yieldRecords.filter((y) => y.userId === row.userId)
  let totalQty = 0
  let totalPerf = 0
  for (const y of mine) {
    if (y.approvedYieldQty > 0) totalQty += y.approvedYieldQty
    totalPerf += calcPerfAmount(ruleMap.get(y.pricingDetailId), y.approvedYieldQty)
  }
  const perfAmount = round2(totalPerf)
  const grossPay = round2(row.baseSalary + perfAmount + row.subsidyOrPenalty)
  const netPay = round2(Math.max(0, grossPay - row.attendanceDeduct))
  return {
    ...row,
    approvedYieldQty: round2(totalQty),
    perfAmount,
    grossPay,
    netPay,
  }
}

export function canSealPayroll(status: PayrollSealStatus, historicalReadOnly: boolean): boolean {
  return !historicalReadOnly && status === 'draft'
}

/** 仅已封账且未进入发薪批/未发薪时允许反封账；已发薪走次月补贴/扣款 */
export function canUnsealPayroll(status: PayrollSealStatus, payBatchId: string): boolean {
  if (payBatchId && payBatchId.trim().length > 0) return false
  return status === 'sealed' || status === 'slip_sent'
}

export function canEditManualBaseSalary(
  status: PayrollSealStatus,
  historicalReadOnly: boolean,
): boolean {
  return !historicalReadOnly && status === 'draft'
}

export function validateUnsealPayrollReason(reason: string): string {
  if (!reason || !reason.trim()) return '反封账必须填写原因'
  return ''
}

export function validateManualBaseSalary(amount: number): string {
  if (!Number.isFinite(amount) || amount < 0) return '基本工资须为大于等于 0 的数值'
  return ''
}

export function payrollStatusText(row: PayrollEmployeeRow): string {
  if (row.payBatchStatus === 'paid') return '已发薪'
  if (row.payBatchStatus === 'created' || row.payBatchId) return '已入发薪批'
  if (row.slipBatchStatus === 'sent') return '已发工资条'
  if (row.sealed) return '已封账'
  return '待封账'
}

export function payrollStatusTone(row: PayrollEmployeeRow): GridTone {
  if (row.payBatchStatus === 'paid') return 'ok'
  if (row.payBatchStatus === 'created' || row.payBatchId) return 'accent'
  if (row.slipBatchStatus === 'sent') return 'info'
  if (row.sealed) return 'warn'
  return 'muted'
}

export function resolvePayrollSealStatus(row: PayrollEmployeeRow): PayrollSealStatus {
  if (row.payBatchStatus === 'paid') return 'paid'
  if (row.payBatchStatus === 'created' || row.payBatchId) return 'pay_batch_created'
  if (row.slipBatchStatus === 'sent') return 'slip_sent'
  if (row.sealed) return 'sealed'
  return 'draft'
}

export function computePayrollSummary(rows: readonly PayrollEmployeeRow[]): PayrollSummary {
  const sum = (pick: (r: PayrollEmployeeRow) => number): number =>
    round2(rows.reduce((acc, r) => acc + (Number.isFinite(pick(r)) ? pick(r) : 0), 0))
  return {
    count: rows.length,
    totalBaseSalary: sum((r) => r.baseSalary),
    totalPerfAmount: sum((r) => r.perfAmount),
    totalAttendanceDeduct: sum((r) => r.attendanceDeduct),
    totalSubsidyOrPenalty: sum((r) => r.subsidyOrPenalty),
    totalGrossPay: sum((r) => r.grossPay),
    totalNetPay: sum((r) => r.netPay),
  }
}

export function filterPayrollRows(
  rows: readonly PayrollEmployeeRow[],
  filter: PayrollFilter,
): PayrollEmployeeRow[] {
  const kw = (filter.kw ?? '').trim().toLowerCase()
  return rows.filter((r) => {
    if (filter.dept && filter.dept !== 'all' && r.deptName !== filter.dept) return false
    if (filter.status && filter.status !== 'all') {
      const st = resolvePayrollSealStatus(r)
      if (filter.status === 'draft' && st !== 'draft') return false
      if (filter.status === 'sealed' && st !== 'sealed' && st !== 'slip_sent') return false
      if (filter.status === 'paid' && st !== 'paid' && st !== 'pay_batch_created') return false
    }
    if (kw) {
      const hay = `${r.empName} ${r.empNo} ${r.deptName}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
}

export function buildPayrollColumns(): GridColumn<PayrollEmployeeRow>[] {
  return [
    {
      key: 'empName',
      label: '姓名',
      width: 112,
      sticky: 'left',
      stickyOffset: 0,
      totalLabel: '合计',
      titleGetter: (r) => `${r.empNo} · ${r.deptName}`,
    },
    {
      key: 'empNo',
      label: '工号',
      width: 90,
      mono: true,
    },
    {
      key: 'deptName',
      label: '所属部门',
      width: 110,
    },
    {
      key: 'approvedYieldQty',
      label: '已审完成量',
      width: 105,
      align: 'right',
      mono: true,
      sumTotal: true,
    },
    {
      key: 'baseSalary',
      label: '基本工资 (手填)',
      width: 130,
      align: 'right',
      mono: true,
      sumTotal: true,
      valueGetter: (r) => r.baseSalary.toFixed(2),
    },
    {
      key: 'perfAmount',
      label: '项目绩效 (自动)',
      width: 130,
      align: 'right',
      mono: true,
      sumTotal: true,
      valueGetter: (r) => r.perfAmount.toFixed(2),
    },
    {
      key: 'subsidyOrPenalty',
      label: '次月补扣',
      width: 105,
      align: 'right',
      mono: true,
      sumTotal: true,
      valueGetter: (r) => r.subsidyOrPenalty.toFixed(2),
    },
    {
      key: 'attendanceDeduct',
      label: '考勤扣款',
      width: 105,
      align: 'right',
      mono: true,
      sumTotal: true,
      valueGetter: (r) => r.attendanceDeduct.toFixed(2),
    },
    {
      key: 'grossPay',
      label: '应发合计',
      width: 115,
      align: 'right',
      mono: true,
      sumTotal: true,
      valueGetter: (r) => r.grossPay.toFixed(2),
    },
    {
      key: 'netPay',
      label: '实发金额',
      width: 115,
      align: 'right',
      mono: true,
      sumTotal: true,
      valueGetter: (r) => r.netPay.toFixed(2),
    },
    {
      key: 'statusText',
      label: '计薪状态',
      width: 104,
      align: 'center',
      sticky: 'right',
      stickyOffset: 0,
      valueGetter: (r) => payrollStatusText(r),
      cellTone: (r) => payrollStatusTone(r),
    },
  ]
}
