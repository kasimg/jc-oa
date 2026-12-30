// 人事异动台账数据层 /personneltransfer — 入职/转正/调动/离职四页签
// 契约照后端实装 (server com.jc.oa.hros.personnel PersonnelLedgerReadResult):
//   GET /api/personnel/transfer/ledger?tab=entry|formal|change|leave (keyword 模糊姓名/工号, 服务端分页,
//   行形状随页签); 导出 POST /api/personnel/transfer/ledger/export 同参, 下载复用 roster 的受控下载链。
// 「直属上级」由部门负责人派生 (空折空串, 视图显「—」); 「数据资产」为行政资产在用计数文案。
// 写动作不在这里: 本页纯台账只读 + 导出。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { makeBoot, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { downloadRosterFile } from '@/data/personnelRoster'
import { queryServerFacets } from '@/data/tableFilterApi'
import {
  appendTableFilterParams,
  type ColumnFilterMap,
  type FacetResult,
  type TableSortState,
} from '@/biz/tableFilter'

/** 域开关 */
const PERSONNEL_LEDGER_API_ON: boolean = domainOn('personnel')

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

/** 入职记录行 (emp_career 入职段: 时点快照 + 操作者) */
export interface LedgerEntryRow {
  id: string
  employeeId: string
  employeeName: string
  entryDate: string
  departmentName: string
  positionName: string
  jobLevelName: string
  leaderName: string
  operatorName: string
}

/** 转正记录行 (转正单已确认: 确认时快照 + 操作者) */
export interface LedgerFormalRow {
  id: string
  employeeId: string
  employeeName: string
  formalDate: string
  probationMonths: number | null
  departmentName: string
  positionName: string
  jobLevelName: string
  leaderName: string
  note: string
  operatorName: string
}

/** 调动记录行 (异动单已生效: old/new 成对快照 + 调动后上级) */
export interface LedgerChangeRow {
  id: string
  employeeId: string
  employeeName: string
  taskTypeText: string
  effectiveDate: string
  newDepartmentName: string
  oldDepartmentName: string
  newPositionName: string
  oldPositionName: string
  newJobLevelName: string
  oldJobLevelName: string
  newLeaderName: string
}

/** 离职记录行 (离职单已确认: 离职时点维名 + 数据资产计数文案) */
export interface LedgerLeaveRow {
  id: string
  employeeId: string
  employeeName: string
  leaveDate: string
  leaveTypeText: string
  leaveReasonText: string
  remark: string
  departmentName: string
  positionName: string
  jobLevelName: string
  leaderName: string
  assetText: string
}

/** 页签行联合 (rows 形状随 tab 变化, 视图按页签收窄) */
export type LedgerRow = LedgerEntryRow | LedgerFormalRow | LedgerChangeRow | LedgerLeaveRow

/** 台账页签 (文案照目标形态 p22) */
export const LEDGER_TABS = [
  { key: 'entry', label: '入职记录' },
  { key: 'formal', label: '转正记录' },
  { key: 'change', label: '调动记录' },
  { key: 'leave', label: '离职记录' },
] as const
export type LedgerTabKey = typeof LEDGER_TABS[number]['key']

export interface LedgerQuery {
  tab: LedgerTabKey
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

/** 台账当前页 (单页签换水: rows 形状随 tab) */
export const LEDGER_LIST = reactive<{ rows: LedgerRow[]; total: number; page: number; size: number }>({
  rows: [], total: 0, page: 1, size: 20,
})

let lastLedgerQuery: LedgerQuery = { tab: 'entry', keyword: '', page: 1, size: 20 }

// ──── 行归一化 (照 personnelFlows 先例: 后端行按 unknown 收, 逐键落形状) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function intOr(v: unknown, fallback: number): number {
  return num(v) ?? fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toEntry(r: Record<string, unknown>): LedgerEntryRow {
  return {
    id: text(r.id), employeeId: text(r.employeeId), employeeName: text(r.employeeName),
    entryDate: text(r.entryDate), departmentName: text(r.departmentName),
    positionName: text(r.positionName), jobLevelName: text(r.jobLevelName),
    leaderName: text(r.leaderName), operatorName: text(r.operatorName),
  }
}

function toFormal(r: Record<string, unknown>): LedgerFormalRow {
  return {
    id: text(r.id), employeeId: text(r.employeeId), employeeName: text(r.employeeName),
    formalDate: text(r.formalDate), probationMonths: num(r.probationMonths),
    departmentName: text(r.departmentName), positionName: text(r.positionName),
    jobLevelName: text(r.jobLevelName), leaderName: text(r.leaderName),
    note: text(r.note), operatorName: text(r.operatorName),
  }
}

function toChange(r: Record<string, unknown>): LedgerChangeRow {
  return {
    id: text(r.id), employeeId: text(r.employeeId), employeeName: text(r.employeeName),
    taskTypeText: text(r.taskTypeText), effectiveDate: text(r.effectiveDate),
    newDepartmentName: text(r.newDepartmentName), oldDepartmentName: text(r.oldDepartmentName),
    newPositionName: text(r.newPositionName), oldPositionName: text(r.oldPositionName),
    newJobLevelName: text(r.newJobLevelName), oldJobLevelName: text(r.oldJobLevelName),
    newLeaderName: text(r.newLeaderName),
  }
}

function toLeave(r: Record<string, unknown>): LedgerLeaveRow {
  return {
    id: text(r.id), employeeId: text(r.employeeId), employeeName: text(r.employeeName),
    leaveDate: text(r.leaveDate), leaveTypeText: text(r.leaveTypeText),
    leaveReasonText: text(r.leaveReasonText), remark: text(r.remark),
    departmentName: text(r.departmentName), positionName: text(r.positionName),
    jobLevelName: text(r.jobLevelName), leaderName: text(r.leaderName),
    assetText: text(r.assetText),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 视图经 readWithToast 收口) ────

/** 台账分页 (tab 决定行形状; keyword 空 = 全量) */
const ledgerPageSeq = reqSeq()

export async function loadLedgerPage(q: LedgerQuery): Promise<void> {
  lastLedgerQuery = { ...q }
  const my = ledgerPageSeq.next()
  const params = new URLSearchParams({ tab: q.tab, page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/personnel/transfer/ledger?${params}`), '读取异动台账')
  if (!ledgerPageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  const raw = listOf<Record<string, unknown>>(pageShell.rows) ?? []
  const rows: LedgerRow[] = q.tab === 'entry' ? raw.map(toEntry)
    : q.tab === 'formal' ? raw.map(toFormal)
    : q.tab === 'change' ? raw.map(toChange)
    : raw.map(toLeave)
  LEDGER_LIST.rows = rows
  LEDGER_LIST.total = intOr(pageShell.total, 0)
  LEDGER_LIST.page = intOr(pageShell.page, q.page)
  LEDGER_LIST.size = intOr(pageShell.size, q.size)
}

/** 异动台账列交叉分面 */
export async function queryLedgerFacets(
  q: { tab: LedgerTabKey; keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/personnel/transfer/ledger/facets', colKey, kw, activeFilters, {
    tab: q.tab,
    keyword: q.keyword?.trim() || undefined,
  }, { actionLabel: '读取异动台账筛选项' })
}

/** 导出台账当前页签 (同构表头 xlsx, 复用花名册受控下载链) */
export async function exportLedgerWorkbook(
  tab: LedgerTabKey,
  keyword: string,
  colFilters?: ColumnFilterMap,
  sort?: TableSortState,
): Promise<void> {
  if (!PERSONNEL_LEDGER_API_ON) throw new Error('人事异动台账未开启真实接口轨，无法导出')
  const params = new URLSearchParams({ tab })
  if (keyword.trim()) params.set('keyword', keyword.trim())
  appendTableFilterParams(params, colFilters ?? {}, sort)
  const env = await post<Envelope<{ url: string }>>(`/personnel/transfer/ledger/export?${params}`, {})
  const data = unwrap(env, '导出异动台账')
  if (!data.url) throw new Error('导出失败：服务端没有返回下载地址')
  await downloadRosterFile(data.url)
}

// ──── 换水单飞 (失败挂 BOOT_ERRORS 由 DataLoadBanner 显式警示) ────

const ledgerBoot = makeBoot(PERSONNEL_LEDGER_API_ON, async () => {
  await loadLedgerPage(lastLedgerQuery)
}, 'personnelTransfer')
export const ensureLedgerBoot = ledgerBoot.boot
