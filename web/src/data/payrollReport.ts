// 薪酬报表数据层 — /payroll「报表分析」页签单源 (刀10; 契约照后端实装:
//   server com.jc.oa.hros.payroll 的 PayrollReportReadController / PayrollReportController +
//   PayrollReport*ReadResult/PayrollReportExportView 现读现抄)
//   读 GET /api/payroll/report/monthly-summary|tax-year|dept-cost|stats (四读键 ReadGate)。
//   写 POST /api/payroll/report/export-monthly|export-tax|export-dept (受控导出, 文本落盘)。
//   HTTP 恒 200, 业务失败走信封 code, 本层把 code≠OK 折成 Error(后端原句)。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { downloadCsv } from '@/utils/csv'
import { payrollExportName } from '@/utils/payrollApi'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { PAYROLL_API_ON } from '@/data/payroll'

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

/** 组汇总行 (月度工资汇总; 人数 + 三金额合计) */
interface PayrollMonthlySummaryRow {
  id: string
  groupName: string
  headcount: number
  grossTotal: number
  taxTotal: number
  netTotal: number
}

/** 员工年度行 (年度个税) */
interface PayrollTaxYearRow {
  id: string
  employeeName: string
  monthCount: number
  grossTotal: number
  taxTotal: number
  netTotal: number
}

/** 部门成本行 */
interface PayrollDeptCostRow {
  id: string
  departmentName: string
  headcount: number
  grossTotal: number
  /** 社保单位成本 (V227 台账 hros_soc_record 单位部分按部门聚合; 联动+手录都算事实) */
  socialCompanyTotal: number
}

/** 月统计行 (三图数据源) */
interface PayrollStatsRow {
  statMonth: number
  headcount: number
  grossTotal: number
  netTotal: number
  adjustCount: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4) ────

export const SAL_REPORT_MONTHLY = reactive<PayrollMonthlySummaryRow[]>([])
export const SAL_REPORT_TAX = reactive<PayrollTaxYearRow[]>([])
export const SAL_REPORT_DEPT = reactive<PayrollDeptCostRow[]>([])
export const SAL_REPORT_STATS = reactive<PayrollStatsRow[]>([])

// ──── 行归一化 (照 payroll.ts 先例: 后端行按 unknown 收, 逐键落形状) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toMonthlyRow(r: Record<string, unknown>): PayrollMonthlySummaryRow {
  return {
    id: text(r.id), groupName: text(r.groupName), headcount: intOr(r.headcount, 0),
    grossTotal: intOr(r.grossTotal, 0), taxTotal: intOr(r.taxTotal, 0), netTotal: intOr(r.netTotal, 0),
  }
}
function toTaxRow(r: Record<string, unknown>): PayrollTaxYearRow {
  return {
    id: text(r.id), employeeName: text(r.employeeName), monthCount: intOr(r.monthCount, 0),
    grossTotal: intOr(r.grossTotal, 0), taxTotal: intOr(r.taxTotal, 0), netTotal: intOr(r.netTotal, 0),
  }
}
function toDeptRow(r: Record<string, unknown>): PayrollDeptCostRow {
  return {
    id: text(r.id), departmentName: text(r.departmentName), headcount: intOr(r.headcount, 0),
    grossTotal: intOr(r.grossTotal, 0),
    socialCompanyTotal: Number(r.socialCompanyTotal ?? 0),
  }
}
function toStatRow(r: Record<string, unknown>): PayrollStatsRow {
  return {
    statMonth: intOr(r.statMonth, 0), headcount: intOr(r.headcount, 0),
    grossTotal: intOr(r.grossTotal, 0), netTotal: intOr(r.netTotal, 0),
    adjustCount: intOr(r.adjustCount, 0),
  }
}

// ──── 读 ────

/** 月度工资汇总 (month '' = 全年逐组合计) */
const reportMonthlySeq = reqSeq()

async function loadPayrollMonthlySummary(year: number, month = 0): Promise<void> {
  const my = reportMonthlySeq.next()
  const qs = `?year=${encodeURIComponent(String(year))}${month > 0 ? `&month=${month}` : ''}`
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(`/payroll/report/monthly-summary${qs}`),
    '读取月度工资汇总')
  if (!reportMonthlySeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  SAL_REPORT_MONTHLY.splice(0, SAL_REPORT_MONTHLY.length,
    ...(listOf<Record<string, unknown>>(shell.rows) ?? []).map(toMonthlyRow))
}

/** 年度个税 (员工×年累计) */
const reportTaxSeq = reqSeq()

async function loadPayrollTaxYearReport(year: number): Promise<void> {
  const my = reportTaxSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(
    `/payroll/report/tax-year?year=${encodeURIComponent(String(year))}`), '读取年度个税报表')
  if (!reportTaxSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  SAL_REPORT_TAX.splice(0, SAL_REPORT_TAX.length,
    ...(listOf<Record<string, unknown>>(shell.rows) ?? []).map(toTaxRow))
}

/** 部门人力成本 (month '' = 全年) */
const reportDeptSeq = reqSeq()

async function loadPayrollDeptCost(year: number, month = 0): Promise<void> {
  const my = reportDeptSeq.next()
  const qs = `?year=${encodeURIComponent(String(year))}${month > 0 ? `&month=${month}` : ''}`
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(`/payroll/report/dept-cost${qs}`),
    '读取部门人力成本')
  if (!reportDeptSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  SAL_REPORT_DEPT.splice(0, SAL_REPORT_DEPT.length,
    ...(listOf<Record<string, unknown>>(shell.rows) ?? []).map(toDeptRow))
}

/** 年度逐月统计 (三图数据源; 恒 12 行) */
const reportStatsSeq = reqSeq()

async function loadPayrollStats(year: number): Promise<void> {
  const my = reportStatsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(
    `/payroll/report/stats?year=${encodeURIComponent(String(year))}`), '读取年度统计')
  if (!reportStatsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  SAL_REPORT_STATS.splice(0, SAL_REPORT_STATS.length,
    ...(listOf<Record<string, unknown>>(shell.rows) ?? []).map(toStatRow))
}

/** 报表页一拉全 (year; 视图 onMounted/年份切换共用) */
export async function loadPayrollReports(year: number): Promise<void> {
  await Promise.all([
    loadPayrollStats(year),
    loadPayrollMonthlySummary(year),
    loadPayrollTaxYearReport(year),
    loadPayrollDeptCost(year),
  ])
}

// ──── 导出 (受控导出, 后端拼 CSV 回文本落盘) ────

async function exportReport(action: string, path: string, year: number, month: number,
  filename: string): Promise<number> {
  assertApiOn(PAYROLL_API_ON, '薪酬报表', action)
  const view = unwrap(await post<Envelope<{ csvText?: string; rowCount?: number }>>(
    `/payroll/report/${path}`, { year, month }), action)
  downloadCsv(payrollExportName(filename), view.csvText ?? '')
  return Number(view.rowCount ?? 0)
}

export function exportMonthlyReport(year: number, month: number): Promise<number> {
  return exportReport('导出月度工资汇总', 'export-monthly', year, month,
    `月度工资汇总_${year}${month > 0 ? `_${month}` : ''}.csv`)
}

export function exportTaxReport(year: number): Promise<number> {
  return exportReport('导出年度个税', 'export-tax', year, 0, `年度个税_${year}.csv`)
}

export function exportDeptReport(year: number, month: number): Promise<number> {
  return exportReport('导出部门人力成本', 'export-dept', year, month,
    `部门人力成本_${year}${month > 0 ? `_${month}` : ''}.csv`)
}
