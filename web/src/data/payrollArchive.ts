// 员工薪资数据层 — /payroll「员工薪资」页签单源 (刀2 V151; 契约照后端实装:
//   server com.jc.oa.hros.payroll 的 PayrollArchiveReadController / PayrollArchiveController + PayrollArchive*/PayrollSettlement* dto 现读现抄)
//   读 GET /api/payroll/archives (keyword + 分页壳, 一员工一行)、/archive?employeeId (版本历史倒序)、
//     /settlements (keyword + 分页壳)。
//   写 POST /api/payroll/archive/save (定薪/调薪同形状分 source, 落新版本)、/archive/delete、
//     /settlement/save|delete。
//   HTTP 恒 200, 业务失败走信封 code (SAL-1059~1069), 本层把 code≠OK 折成 Error(后端原句)。
// 轨口径照薪酬既有裁决 (红线 G): 只认真轨; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { queryServerFacets } from '@/data/tableFilterApi'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { PAYROLL_API_ON, SAL_ITEMS, itemNameById } from '@/data/payroll'

// ──── 枚举常量 (红线 A3: 状态/枚举标签映射只住 data 层; 码值照后端 PayrollArchiveSourceEnum) ────

/** 档案版本来源码 (1 定薪 / 2 调薪) */
export const ARCHIVE_SOURCES = { fix: 1, adjust: 2 } as const

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

/** 档案台账行 (一员工一行) */
interface PayrollArchiveRow {
  employeeId: string
  employeeName: string
  currentTotal: number
  versionCount: number
  latestEnableDate: string
}

/** 版本明细项 (itemName 后端现查; 已删项目折「已删除项目」占位) */
interface PayrollArchiveItemRow {
  itemId: string
  itemName: string
  amount: number
}

/** 版本行 (enableDate 倒序) */
export interface PayrollArchiveVersionRow {
  id: string
  enableDate: string
  source: number
  sourceText: string
  templateId: string
  total: number
  reason: string
  remark: string
  items: PayrollArchiveItemRow[]
  createdAt: string
}

/** 档案详情 (员工信息列 + 版本历史) */
export interface PayrollArchiveDetail {
  employeeId: string
  employeeName: string
  hireDate: string
  formalDate: string
  workStatus: number
  versions: PayrollArchiveVersionRow[]
}

/** 离职结算行 */
export interface PayrollSettlementRow {
  id: string
  employeeId: string
  employeeName: string
  hireDate: string
  formalDate: string
  leaveDate: string
  settlementDate: string
  totalAmount: number
  remark: string
}

/** 定薪/调薪表单 (照 PayrollArchiveSaveRequest; items = 逐项目固定月额) */
export interface PayrollArchiveForm {
  employeeId: string
  enableDate: string
  source: number
  items: { itemId: string; amount: number }[]
  reason: string
  remark: string
}

/** 结算表单 (id 空 = 新增; totalAmount 人工核定) */
export interface PayrollSettlementForm {
  id: string
  employeeId: string
  settlementDate: string
  leaveDate: string
  totalAmount: number
  remark: string
}

/** 台账查询参数 (keyword 员工名模糊; 页码 1 起) */
export interface PayrollArchiveQuery {
  keyword: string
  page: number
  size: number
}

/** 分页容器 */
export interface PayrollPage<T> {
  rows: T[]
  total: number
  page: number
  size: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

const SAL_ARCHIVES = reactive<PayrollPage<PayrollArchiveRow>>({ rows: [], total: 0, page: 1, size: 20 })
export const SAL_SETTLEMENTS = reactive<PayrollPage<PayrollSettlementRow>>({ rows: [], total: 0, page: 1, size: 20 })

// 记住「最近一次查询」供写后重拉 (数据链路刷新定律①)
let lastArchiveQuery: PayrollArchiveQuery = { keyword: '', page: 1, size: 20 }
let lastSettlementQuery: PayrollArchiveQuery = { keyword: '', page: 1, size: 20 }

// ──── 行归一化 (照 payroll.ts 先例: 后端行按 unknown 收, 逐键落形状, 缺键出空串/默认) ────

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
function numOrNull(v: unknown): number {
  return intOr(v, 0)
}

function toArchiveRow(r: Record<string, unknown>): PayrollArchiveRow {
  return {
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    currentTotal: numOrNull(r.currentTotal),
    versionCount: intOr(r.versionCount, 0),
    latestEnableDate: text(r.latestEnableDate),
  }
}

function toVersionRow(r: Record<string, unknown>): PayrollArchiveVersionRow {
  return {
    id: text(r.id),
    enableDate: text(r.enableDate),
    source: intOr(r.source, 0),
    sourceText: text(r.sourceText),
    templateId: text(r.templateId),
    total: numOrNull(r.total),
    reason: text(r.reason),
    remark: text(r.remark),
    items: (listOf<Record<string, unknown>>(r.items) ?? []).map((i) => ({
      itemId: text(i.itemId),
      itemName: text(i.itemName),
      amount: numOrNull(i.amount),
    })),
    createdAt: text(r.createdAt),
  }
}

function toSettlementRow(r: Record<string, unknown>): PayrollSettlementRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    hireDate: text(r.hireDate),
    formalDate: text(r.formalDate),
    leaveDate: text(r.leaveDate),
    settlementDate: text(r.settlementDate),
    totalAmount: numOrNull(r.totalAmount),
    remark: text(r.remark),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句)) ────

/** 拉档案台账分页并落 SAL_ARCHIVES (keyword 员工名模糊; 记住 query 供写后重拉) */
const archivesSeq = reqSeq()

async function loadPayrollArchives(q: PayrollArchiveQuery): Promise<void> {
  lastArchiveQuery = { ...q }
  const my = archivesSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/payroll/archives?${params}`), '读取薪资档案')
  if (!archivesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  SAL_ARCHIVES.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toArchiveRow)
  SAL_ARCHIVES.total = intOr(pageShell.total, 0)
  SAL_ARCHIVES.page = intOr(pageShell.page, q.page)
  SAL_ARCHIVES.size = intOr(pageShell.size, q.size)
}

/** 单员工档案详情 (版本历史倒序; 查无/非数字 SAL-1030 原句折 Error) */
export async function fetchPayrollArchiveDetail(employeeId: string): Promise<PayrollArchiveDetail> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/payroll/archive?employeeId=${encodeURIComponent(employeeId)}`), '读取薪资档案详情')
  const view = shell.rows ?? {}
  return {
    employeeId: text(view.employeeId),
    employeeName: text(view.employeeName),
    hireDate: text(view.hireDate),
    formalDate: text(view.formalDate),
    workStatus: intOr(view.workStatus, 0),
    versions: (listOf<Record<string, unknown>>(view.versions) ?? []).map(toVersionRow),
  }
}

/** 拉离职结算分页并落 SAL_SETTLEMENTS (keyword 员工名模糊) */
const settlementsSeq = reqSeq()

export async function loadPayrollSettlements(
  q: PayrollArchiveQuery & { colFilters?: ColumnFilterMap; sort?: TableSortState },
): Promise<void> {
  lastSettlementQuery = { keyword: q.keyword, page: q.page, size: q.size }
  const my = settlementsSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/payroll/settlements?${params}`), '读取离职结算')
  if (!settlementsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  SAL_SETTLEMENTS.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toSettlementRow)
  SAL_SETTLEMENTS.total = intOr(pageShell.total, 0)
  SAL_SETTLEMENTS.page = intOr(pageShell.page, q.page)
  SAL_SETTLEMENTS.size = intOr(pageShell.size, q.size)
}

/** 查询离职结算列交叉分面 */
export function queryPayrollSettlementsFacets(
  colKey: string, keyword: string, activeFilters: ColumnFilterMap, topKeyword = '',
): Promise<FacetResult> {
  return queryServerFacets('/payroll/settlements/facets', colKey, keyword, activeFilters,
    { keyword: topKeyword.trim() || undefined }, { actionLabel: '读取离职结算筛选候选项' })
}

/**
 * 定薪列取数: 员工所属薪资组 → 组挂模板 → 模板列项目 (原站「定薪模板」列口径);
 * 未挂组/组无模板回落全部启用项目。列名吃 SAL_ITEMS 快照, 已删项目折占位词。
 */
export async function fetchArchiveColumns(employeeId: string): Promise<{ itemId: string; itemName: string }[]> {
  let itemIds: string[] = []
  try {
    const groupShell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
      `/payroll/group-of-employee?employeeId=${encodeURIComponent(employeeId)}`), '读取所属薪资组')
    const found = (groupShell.rows ?? {}) as { found?: boolean; group?: Record<string, unknown> }
    const groupId = found.found ? text(found.group?.id) : ''
    if (groupId) {
      const detailShell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
        `/payroll/group?id=${encodeURIComponent(groupId)}`), '读取薪资组详情')
      const templateId = text(((detailShell.rows ?? {}) as { group?: Record<string, unknown> }).group?.templateId)
      if (templateId) {
        const tplShell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
          `/payroll/template?id=${encodeURIComponent(templateId)}`), '读取计薪模板')
        itemIds = (listOf<unknown>((tplShell.rows ?? {}).itemIds) ?? []).map((x) => text(x)).filter(Boolean)
      }
    }
  } catch {
    itemIds = []
  }
  const all = SAL_ITEMS.filter((i) => i.enabled || itemIds.includes(i.id))
  const columns = itemIds.length
    ? itemIds.map((id) => ({ itemId: id, itemName: itemNameById(id) }))
    : all.map((i) => ({ itemId: i.id, itemName: i.name }))
  return columns
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/** 定薪/调薪 (落新版本; 回传版本 id 供刷新详情); 前端薄预检员工与日期必填, 闸以后端原句为准 */
export async function savePayrollArchive(form: PayrollArchiveForm): Promise<string> {
  assertApiOn(PAYROLL_API_ON, '员工薪资', form.source === ARCHIVE_SOURCES.adjust ? '调薪' : '定薪')
  if (!form.employeeId) throw new Error('请先选择员工')
  if (!form.enableDate) throw new Error('生效日期为必填')
  if (!form.items.length) throw new Error('定薪明细至少一项')
  const id = unwrap(await post<Envelope<string>>('/payroll/archive/save', {
    employeeId: form.employeeId,
    enableDate: form.enableDate,
    source: form.source,
    reason: form.reason,
    remark: form.remark,
    items: form.items.map((i) => ({ itemId: i.itemId, amount: String(i.amount) })),
  }), '保存薪资版本')
  await loadPayrollArchives(lastArchiveQuery)
  return id
}

/** 删除档案版本 (逻辑删; 已生成计薪单快照不受影响) */
export async function deletePayrollArchiveVersion(id: string): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '员工薪资', '删除薪资版本')
  if (!id) throw new Error('缺少版本 id')
  const env = await post<Envelope<unknown>>('/payroll/archive/delete', { id })
  unwrapVoid(env, '删除薪资版本')
  await loadPayrollArchives(lastArchiveQuery)
}

/** 离职结算登记/编辑 (员工唯一; 结算日 ≥ 入职日闸在后端 SAL-1064/1065) */
export async function savePayrollSettlement(form: PayrollSettlementForm): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '员工薪资', '保存离职结算')
  if (!form.employeeId) throw new Error('请先选择员工')
  if (!form.settlementDate) throw new Error('薪资结算日为必填')
  const env = await post<Envelope<unknown>>('/payroll/settlement/save', {
    id: form.id || undefined,
    employeeId: form.employeeId,
    settlementDate: form.settlementDate,
    leaveDate: form.leaveDate || undefined,
    totalAmount: String(form.totalAmount),
    remark: form.remark,
  })
  unwrapVoid(env, '保存离职结算')
  await loadPayrollSettlements(lastSettlementQuery)
}

/** 删除结算单 (逻辑删) */
export async function deletePayrollSettlement(id: string): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '员工薪资', '删除离职结算')
  if (!id) throw new Error('缺少结算单 id')
  const env = await post<Envelope<unknown>>('/payroll/settlement/delete', { id })
  unwrapVoid(env, '删除离职结算')
  await loadPayrollSettlements(lastSettlementQuery)
}
