// 基地薪酬·项目绩效规则与封账对账快照数据层 (V465 ticket 08):
// 全部端点走 /api/base-operating/payroll/**，强制携带 baseId（空 baseId fail-closed）。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { assertApiOn, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { queryServerFacets } from '@/data/tableFilterApi'
import { domainOn } from '@/utils/apiDomains'
import { base64ToBlob, downloadBlob } from '@/utils/csv'
import { reqSeq } from '@/utils/reqSeq'

const API_ON = domainOn('baseOperating')
const PREFIX = '/base-operating/payroll'
const XLSX_MIME = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

export type PerfCycleType = 'DAILY' | 'MONTHLY'

export interface BasePerfRuleRow {
  id: string
  pricingDetailId: string
  projectId: string
  projectCode: string
  projectName: string
  stage: string
  dataType: string
  unit: string
  queue: string
  detailDisabled: boolean
  mounted: boolean
  baseApPrice: number | null
  configured: boolean
  cycleType: PerfCycleType | ''
  cycleTypeText: string
  floorQty: number | null
  basePerf: number | null
  overUnitPrice: number | null
  version: number | null
  updatedByName: string
  updatedAt: string
}

export interface BasePerfRuleLogRow {
  id: string
  ruleId: string
  pricingDetailId: string
  projectCode: string
  projectName: string
  stage: string
  dataType: string
  unit: string
  action: string
  actionText: string
  versionBefore: number | null
  versionAfter: number | null
  beforeCycleType: string
  beforeFloorQty: number | null
  beforeBasePerf: number | null
  beforeOverUnitPrice: number | null
  afterCycleType: string
  afterFloorQty: number | null
  afterBasePerf: number | null
  afterOverUnitPrice: number | null
  reason: string
  operatorName: string
  createdAt: string
}

export interface BasePerfZeroReason {
  code: string
  pricingDetailId: string
  detailLabel: string
  taskId: string
  taskTitle: string
  unsettledQty: number | null
  message: string
}

export interface BasePerfDailyTaskItem {
  taskId: string
  taskTitle: string
  settleId: string
  versionNo: number | null
  qty: number
}

export interface BasePerfDailyRow {
  reportDate: string
  mergedQty: number
  dailyPerf: number | null
  taskItems: BasePerfDailyTaskItem[]
}

export interface BasePerfUnsettledTask {
  taskId: string
  taskTitle: string
  settleStatus: string
  qty: number
}

export interface BasePerfDetailBreakdown {
  pricingDetailId: string
  projectId: string
  projectCode: string
  projectName: string
  stage: string
  dataType: string
  unit: string
  ruleId: string
  ruleVersion: number | null
  cycleType: string
  floorQty: number | null
  basePerf: number | null
  overUnitPrice: number | null
  settledMonthlyQty: number
  unsettledMonthlyQty: number
  perfAmount: number
  zeroReasons: BasePerfZeroReason[]
  dailyRows: BasePerfDailyRow[]
  unsettledTasks: BasePerfUnsettledTask[]
}

export interface BasePerfAttStats {
  attendDays: number
  shouldDays: number
  lateCount: number
  earlyCount: number
  missCardCount: number
  absentDays: number
  leaveDays: number
  confirmStatus: number
}

export interface BasePerfEmpSnapshot {
  monthlyId: string
  employeeId: string
  empNo: string
  employeeName: string
  attStats: BasePerfAttStats
  perfAmount: number
  grossAmount: number
  taxAmount: number
  netAmount: number
  status: number
  hasWarning: boolean
  zeroReasons: BasePerfZeroReason[]
  details: BasePerfDetailBreakdown[]
}

export interface BasePerfTaskSnapshot {
  taskId: string
  title: string
  projectId: string
  projectCode: string
  projectName: string
  pricingDetailId: string
  stage: string
  dataType: string
  unit: string
  settleId: string
  versionNo: number | null
  settleStatus: string
  settledAt: string
  settledName: string
  totalQty: number
  hasPositiveDailyQty: boolean
  positiveDailyQtySum: number
}

export interface BasePayrollPerfSnapshot {
  snapshotExists: boolean
  status: 'NONE' | 'CALCULATED' | 'SEALED'
  statusText: string
  sealVersion: number
  calculatedAt: string
  sealedAt: string
  sealedByName: string
  basisChanged: boolean
  basisChangeReasons: string[]
  tasks: BasePerfTaskSnapshot[]
  employees: BasePerfEmpSnapshot[]
}

export const BASE_PAYROLL_PERF_RULES = reactive<BasePerfRuleRow[]>([])
export const BASE_PAYROLL_PERF_RULE_LOGS = reactive<BasePerfRuleLogRow[]>([])
export const BASE_PAYROLL_PERF_SNAPSHOT = reactive<BasePayrollPerfSnapshot>({
  snapshotExists: false,
  status: 'NONE',
  statusText: '未算薪',
  sealVersion: 0,
  calculatedAt: '',
  sealedAt: '',
  sealedByName: '',
  basisChanged: false,
  basisChangeReasons: [],
  tasks: [],
  employees: [],
})

const rulesSeq = reqSeq()
const logsSeq = reqSeq()
const snapSeq = reqSeq()

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown, fb = 0): number => {
  if (v == null || v === '') return fb
  const n = Number(v)
  return Number.isFinite(n) ? n : fb
}
const optNum = (v: unknown): number | null => {
  if (v == null || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
const bool = (v: unknown, fb = false): boolean => (typeof v === 'boolean' ? v : fb)
const arr = <T>(v: unknown): T[] => (Array.isArray(v) ? (v as T[]) : [])

function requireBaseId(baseId: string): string {
  if (!baseId) throw new Error('请先选择基地')
  return baseId
}

export function resetBasePayrollPerfSnapshot(): void {
  Object.assign(BASE_PAYROLL_PERF_SNAPSHOT, {
    snapshotExists: false,
    status: 'NONE',
    statusText: '未算薪',
    sealVersion: 0,
    calculatedAt: '',
    sealedAt: '',
    sealedByName: '',
    basisChanged: false,
    basisChangeReasons: [],
    tasks: [],
    employees: [],
  })
}

export async function loadBasePayrollPerfRules(
  baseId: string, keyword = '', colFilters: ColumnFilterMap = {}, sort?: TableSortState,
): Promise<void> {
  const bid = requireBaseId(baseId)
  const seq = rulesSeq.next()
  const qs = new URLSearchParams({ baseId: bid })
  if (keyword.trim()) qs.set('keyword', keyword.trim())
  appendTableFilterParams(qs, colFilters, sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
    `${PREFIX}/perf-rules?${qs}`), '读取项目绩效规则')
  if (!rulesSeq.isLatest(seq)) return
  BASE_PAYROLL_PERF_RULES.splice(0, BASE_PAYROLL_PERF_RULES.length,
    ...arr<Record<string, unknown>>(shell.rows).map((r) => ({
      id: text(r.id),
      pricingDetailId: text(r.pricingDetailId),
      projectId: text(r.projectId),
      projectCode: text(r.projectCode),
      projectName: text(r.projectName),
      stage: text(r.stage),
      dataType: text(r.dataType),
      unit: text(r.unit),
      queue: text(r.queue),
      detailDisabled: bool(r.detailDisabled),
      mounted: bool(r.mounted),
      baseApPrice: optNum(r.baseApPrice),
      configured: bool(r.configured),
      cycleType: (text(r.cycleType) as PerfCycleType | ''),
      cycleTypeText: text(r.cycleTypeText),
      floorQty: optNum(r.floorQty),
      basePerf: optNum(r.basePerf),
      overUnitPrice: optNum(r.overUnitPrice),
      version: optNum(r.version),
      updatedByName: text(r.updatedByName),
      updatedAt: text(r.updatedAt),
    })))
}

export function queryBasePayrollPerfRulesFacets(
  baseId: string, colKey: string, keyword: string, activeFilters: ColumnFilterMap, topKeyword = '',
): Promise<FacetResult> {
  return queryServerFacets(`${PREFIX}/perf-rules/facets`, colKey, keyword, activeFilters,
    { baseId: requireBaseId(baseId), keyword: topKeyword.trim() || undefined },
    { actionLabel: '读取项目绩效规则筛选候选项' })
}

export async function saveBasePayrollPerfRule(baseId: string, payload: {
  id?: string
  pricingDetailId: string
  cycleType: PerfCycleType
  floorQty: number
  basePerf: number
  overUnitPrice: number
  reason?: string
}): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '保存项目绩效规则')
  const bid = requireBaseId(baseId)
  unwrap(await post<Envelope<Record<string, unknown>>>(
    `${PREFIX}/perf-rule/save?baseId=${encodeURIComponent(bid)}`, payload), '保存项目绩效规则')
  await loadBasePayrollPerfRules(bid)
}

export async function deleteBasePayrollPerfRule(baseId: string, id: string, reason = ''): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '删除项目绩效规则')
  const bid = requireBaseId(baseId)
  unwrapVoid(await post<Envelope<unknown>>(
    `${PREFIX}/perf-rule/delete?baseId=${encodeURIComponent(bid)}`, { id, reason }), '删除项目绩效规则')
  await loadBasePayrollPerfRules(bid)
}

export async function loadBasePayrollPerfRuleLogs(baseId: string, pricingDetailId = ''): Promise<void> {
  const bid = requireBaseId(baseId)
  const seq = logsSeq.next()
  const qs = new URLSearchParams({ baseId: bid })
  if (pricingDetailId) qs.set('pricingDetailId', pricingDetailId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
    `${PREFIX}/perf-rule-logs?${qs}`), '读取绩效规则变更日志')
  if (!logsSeq.isLatest(seq)) return
  BASE_PAYROLL_PERF_RULE_LOGS.splice(0, BASE_PAYROLL_PERF_RULE_LOGS.length,
    ...arr<Record<string, unknown>>(shell.rows).map((r) => ({
      id: text(r.id),
      ruleId: text(r.ruleId),
      pricingDetailId: text(r.pricingDetailId),
      projectCode: text(r.projectCode),
      projectName: text(r.projectName),
      stage: text(r.stage),
      dataType: text(r.dataType),
      unit: text(r.unit),
      action: text(r.action),
      actionText: text(r.actionText),
      versionBefore: optNum(r.versionBefore),
      versionAfter: optNum(r.versionAfter),
      beforeCycleType: text(r.beforeCycleType),
      beforeFloorQty: optNum(r.beforeFloorQty),
      beforeBasePerf: optNum(r.beforeBasePerf),
      beforeOverUnitPrice: optNum(r.beforeOverUnitPrice),
      afterCycleType: text(r.afterCycleType),
      afterFloorQty: optNum(r.afterFloorQty),
      afterBasePerf: optNum(r.afterBasePerf),
      afterOverUnitPrice: optNum(r.afterOverUnitPrice),
      reason: text(r.reason),
      operatorName: text(r.operatorName),
      createdAt: text(r.createdAt),
    })))
}

function toZeroReason(r: Record<string, unknown>): BasePerfZeroReason {
  return {
    code: text(r.code),
    pricingDetailId: text(r.pricingDetailId),
    detailLabel: text(r.detailLabel),
    taskId: text(r.taskId),
    taskTitle: text(r.taskTitle),
    unsettledQty: optNum(r.unsettledQty),
    message: text(r.message),
  }
}

function toDetailBreakdown(r: Record<string, unknown>): BasePerfDetailBreakdown {
  return {
    pricingDetailId: text(r.pricingDetailId),
    projectId: text(r.projectId),
    projectCode: text(r.projectCode),
    projectName: text(r.projectName),
    stage: text(r.stage),
    dataType: text(r.dataType),
    unit: text(r.unit),
    ruleId: text(r.ruleId),
    ruleVersion: optNum(r.ruleVersion),
    cycleType: text(r.cycleType),
    floorQty: optNum(r.floorQty),
    basePerf: optNum(r.basePerf),
    overUnitPrice: optNum(r.overUnitPrice),
    settledMonthlyQty: num(r.settledMonthlyQty),
    unsettledMonthlyQty: num(r.unsettledMonthlyQty),
    perfAmount: num(r.perfAmount),
    zeroReasons: arr<Record<string, unknown>>(r.zeroReasons).map(toZeroReason),
    dailyRows: arr<Record<string, unknown>>(r.dailyRows).map((d) => ({
      reportDate: text(d.reportDate),
      mergedQty: num(d.mergedQty),
      dailyPerf: optNum(d.dailyPerf),
      taskItems: arr<Record<string, unknown>>(d.taskItems).map((it) => ({
        taskId: text(it.taskId),
        taskTitle: text(it.taskTitle),
        settleId: text(it.settleId),
        versionNo: optNum(it.versionNo),
        qty: num(it.qty),
      })),
    })),
    unsettledTasks: arr<Record<string, unknown>>(r.unsettledTasks).map((u) => ({
      taskId: text(u.taskId),
      taskTitle: text(u.taskTitle),
      settleStatus: text(u.settleStatus),
      qty: num(u.qty),
    })),
  }
}

export async function loadBasePayrollPerfSnapshot(
  baseId: string, groupId: string, year: number, month: number,
): Promise<void> {
  const bid = requireBaseId(baseId)
  if (!groupId) {
    resetBasePayrollPerfSnapshot()
    return
  }
  const seq = snapSeq.next()
  const qs = new URLSearchParams({ baseId: bid, groupId, year: String(year), month: String(month) })
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/perf-snapshot?${qs}`), '读取项目绩效核对快照')
  if (!snapSeq.isLatest(seq)) return
  const d = shell.rows ?? {}
  Object.assign(BASE_PAYROLL_PERF_SNAPSHOT, {
    snapshotExists: bool(d.snapshotExists),
    status: (text(d.status) || 'NONE') as BasePayrollPerfSnapshot['status'],
    statusText: text(d.statusText) || '未算薪',
    sealVersion: num(d.sealVersion),
    calculatedAt: text(d.calculatedAt),
    sealedAt: text(d.sealedAt),
    sealedByName: text(d.sealedByName),
    basisChanged: bool(d.basisChanged),
    basisChangeReasons: arr<unknown>(d.basisChangeReasons).map(text),
    tasks: arr<Record<string, unknown>>(d.tasks).map((t) => ({
      taskId: text(t.taskId),
      title: text(t.title),
      projectId: text(t.projectId),
      projectCode: text(t.projectCode),
      projectName: text(t.projectName),
      pricingDetailId: text(t.pricingDetailId),
      stage: text(t.stage),
      dataType: text(t.dataType),
      unit: text(t.unit),
      settleId: text(t.settleId),
      versionNo: optNum(t.versionNo),
      settleStatus: text(t.settleStatus),
      settledAt: text(t.settledAt),
      settledName: text(t.settledName),
      totalQty: num(t.totalQty),
      hasPositiveDailyQty: bool(t.hasPositiveDailyQty),
      positiveDailyQtySum: num(t.positiveDailyQtySum),
    })),
    employees: arr<Record<string, unknown>>(d.employees).map((e) => {
      const att = (e.attStats ?? {}) as Record<string, unknown>
      return {
        monthlyId: text(e.monthlyId),
        employeeId: text(e.employeeId),
        empNo: text(e.empNo),
        employeeName: text(e.employeeName),
        attStats: {
          attendDays: num(att.attendDays),
          shouldDays: num(att.shouldDays),
          lateCount: num(att.lateCount),
          earlyCount: num(att.earlyCount),
          missCardCount: num(att.missCardCount),
          absentDays: num(att.absentDays),
          leaveDays: num(att.leaveDays),
          confirmStatus: num(att.confirmStatus),
        },
        perfAmount: num(e.perfAmount),
        grossAmount: num(e.grossAmount),
        taxAmount: num(e.taxAmount),
        netAmount: num(e.netAmount),
        status: num(e.status, 1),
        hasWarning: bool(e.hasWarning),
        zeroReasons: arr<Record<string, unknown>>(e.zeroReasons).map(toZeroReason),
        details: arr<Record<string, unknown>>(e.details).map(toDetailBreakdown),
      }
    }),
  })
}

export async function exportBasePayrollPerfReconcile(
  baseId: string, groupId: string, year: number, month: number,
): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '导出绩效核对表')
  const bid = requireBaseId(baseId)
  const view = unwrap(await post<Envelope<{ xlsxBase64?: string }>>(
    `${PREFIX}/perf-reconcile/export?baseId=${encodeURIComponent(bid)}`,
    { groupId, year, month }), '导出绩效核对表')
  if (!view.xlsxBase64) throw new Error('导出失败：服务端未返回文件')
  downloadBlob(`基地项目绩效核对_${year}_${String(month).padStart(2, '0')}.xlsx`,
    base64ToBlob(view.xlsxBase64, XLSX_MIME))
}
