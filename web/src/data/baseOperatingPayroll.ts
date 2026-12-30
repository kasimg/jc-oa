// 基地薪酬数据层 (V463 ticket 07):
//   全部端点走 /api/base-operating/payroll/**，所有调用强制携带 baseId（空 baseId 显式拒写/拒查），
//   数据与 HQ 管理区/保密区/其他基地三层隔离，绝不读取或回落总部定薪或 mock 种子。
import { reactive } from 'vue'
import { get, post, upload } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { assertApiOn, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { queryServerFacets } from '@/data/tableFilterApi'
import { domainOn } from '@/utils/apiDomains'
import { base64ToBlob, downloadBlob } from '@/utils/csv'
import { reqSeq } from '@/utils/reqSeq'
import { loadBasePayrollPerfSnapshot } from '@/data/baseOperatingPayrollPerf'

const API_ON = domainOn('baseOperating')
const PREFIX = '/base-operating/payroll'
const XLSX_MIME = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

export interface BasePayrollItem {
  id: string
  name: string
  category: number
  categoryText: string
  isSystem: boolean
  includeGross: boolean
  taxable: boolean
  includeNet: boolean
  includeCost: boolean
  sortOrder: number
  enabled: boolean
  defaultAmount: number | null
  valueKind: number
  valueKindText: string
  fixedValueMode: number
  fixedValueModeText: string
}

export interface BasePayrollTemplate {
  id: string
  name: string
  itemIds: string[]
  createdAt: string
}

export interface BasePayrollAttGroupOption {
  id: string
  name: string
  enabled: boolean
}

export interface BasePayrollGroupOption {
  id: string
  name: string
  enabled: boolean
}

export interface BasePayrollGroupConfig {
  id: string
  attendanceGroupId: string
  attendanceGroupName: string
  payDay: number
  periodStartDay: number
  periodEndDay: number
  templateId: string
  templateName: string
  customDays: number
  formalAdjustMode: number
}

export interface BaseRosterArchiveRow {
  employeeId: string
  empNo: string
  employeeName: string
  deptName: string
  currentTotal: number
  versionCount: number
  latestEnableDate: string
  items: { itemId: string; itemName: string; amount: number }[]
}

export interface BaseArchiveDetail {
  employeeId: string
  employeeName: string
  hireDate: string
  formalDate: string
  workStatus: number
  versions: {
    id: string
    enableDate: string
    source: number
    sourceText: string
    totalAmount: number
    reason: string
    remark: string
    items: { itemId: string; itemName: string; amount: number }[]
    createdAt: string
  }[]
}

export interface BasePayrollMonthlyRow {
  id: string
  employeeId: string
  employeeName: string
  statYear: number
  statMonth: number
  groupId: string
  groupName: string
  status: number
  statusText: string
  grossAmount: number
  taxAmount: number
  netAmount: number
  attUnconfirmed: boolean
}

export interface BasePayrollMonthlyColumn {
  itemId: string
  itemName: string
  valueKind: number
  valueKindText: string
  amount: number
  editable: boolean
  basis: string
  warning: string
}

export interface BasePayrollMonthlyDetail {
  id: string
  employeeId: string
  employeeName: string
  statYear: number
  statMonth: number
  groupId: string
  groupName: string
  status: number
  statusText: string
  grossAmount: number
  taxAmount: number
  netAmount: number
  attUnconfirmed: boolean
  columns: BasePayrollMonthlyColumn[]
  createdAt: string
}

export interface BasePayrollMonthlyGridRow {
  monthlyId: string
  employeeId: string
  employeeName: string
  status: number
  statusText: string
  grossAmount: number
  taxAmount: number
  netAmount: number
  columns: BasePayrollMonthlyColumn[]
}

export interface BasePayrollImportResult {
  importedCount: number
  updatedEmployeeNames: string[]
}

export const BASE_PAYROLL_ITEMS = reactive<BasePayrollItem[]>([])
export const BASE_PAYROLL_TEMPLATES = reactive<{ rows: BasePayrollTemplate[]; total: number }>({ rows: [], total: 0 })
export const BASE_PAYROLL_TEMPLATE_OPTS = reactive<BasePayrollTemplate[]>([])
export const BASE_PAYROLL_ATT_GROUP_OPTS = reactive<BasePayrollAttGroupOption[]>([])
export const BASE_PAYROLL_GROUP_OPTS = reactive<BasePayrollGroupOption[]>([])
export const BASE_PAYROLL_ARCHIVES = reactive<{ rows: BaseRosterArchiveRow[]; total: number }>({ rows: [], total: 0 })
export const BASE_PAYROLL_MONTHLIES = reactive<{ rows: BasePayrollMonthlyRow[]; total: number }>({ rows: [], total: 0 })
export const BASE_PAYROLL_MONTHLY_GRID = reactive<BasePayrollMonthlyGridRow[]>([])
export const BASE_PAYROLL_MONTHLY_STATS = reactive<{
  empCount: number
  slipSent: boolean
  templateName: string
}>({
  empCount: 0,
  slipSent: false,
  templateName: '',
})

const itemsSeq = reqSeq()
const tplsSeq = reqSeq()
const archivesSeq = reqSeq()
const monthliesSeq = reqSeq()
const gridSeq = reqSeq()

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown, fb = 0): number => {
  if (v == null || v === '') return fb
  const n = Number(v)
  return Number.isFinite(n) ? n : fb
}
const bool = (v: unknown, fb = false): boolean => (typeof v === 'boolean' ? v : fb)
const arr = <T>(v: unknown): T[] => (Array.isArray(v) ? (v as T[]) : [])

function requireBaseId(baseId: string): string {
  if (!baseId) throw new Error('请先选择基地')
  return baseId
}

function toItem(r: Record<string, unknown>): BasePayrollItem {
  return {
    id: text(r.id),
    name: text(r.name),
    category: num(r.category, 1),
    categoryText: text(r.categoryText),
    isSystem: bool(r.isSystem),
    includeGross: bool(r.includeGross, true),
    taxable: bool(r.taxable),
    includeNet: bool(r.includeNet, true),
    includeCost: bool(r.includeCost),
    sortOrder: num(r.sortOrder, 0),
    enabled: bool(r.enabled, true),
    defaultAmount: r.defaultAmount == null ? null : num(r.defaultAmount),
    valueKind: num(r.valueKind, 1),
    valueKindText: text(r.valueKindText),
    fixedValueMode: num(r.fixedValueMode, 1),
    fixedValueModeText: text(r.fixedValueModeText),
  }
}

function toTemplate(r: Record<string, unknown>): BasePayrollTemplate {
  return {
    id: text(r.id),
    name: text(r.name),
    itemIds: arr<unknown>(r.itemIds).map(text),
    createdAt: text(r.createdAt),
  }
}

function toCol(r: Record<string, unknown>): BasePayrollMonthlyColumn {
  return {
    itemId: text(r.itemId),
    itemName: text(r.itemName),
    valueKind: num(r.valueKind, 1),
    valueKindText: text(r.valueKindText),
    amount: num(r.amount),
    editable: bool(r.editable),
    basis: text(r.basis),
    warning: text(r.warning),
  }
}

export async function loadBasePayrollItems(baseId: string): Promise<void> {
  const bid = requireBaseId(baseId)
  const seq = itemsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
    `${PREFIX}/items?baseId=${encodeURIComponent(bid)}`), '读取基地薪资项目')
  if (!itemsSeq.isLatest(seq)) return
  BASE_PAYROLL_ITEMS.splice(0, BASE_PAYROLL_ITEMS.length, ...arr<Record<string, unknown>>(shell.rows).map(toItem))
}

export async function saveBasePayrollItem(baseId: string, payload: Record<string, unknown>): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '保存薪资项目')
  const bid = requireBaseId(baseId)
  unwrap(await post<Envelope<Record<string, unknown>>>(
    `${PREFIX}/item/save?baseId=${encodeURIComponent(bid)}`, payload), '保存薪资项目')
  await loadBasePayrollItems(bid)
}

export async function toggleBasePayrollItem(baseId: string, id: string): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '启停薪资项目')
  const bid = requireBaseId(baseId)
  unwrap(await post<Envelope<Record<string, unknown>>>(
    `${PREFIX}/item/toggle?baseId=${encodeURIComponent(bid)}`, { id }), '启停薪资项目')
  await loadBasePayrollItems(bid)
}

export async function deleteBasePayrollItem(baseId: string, id: string): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '删除薪资项目')
  const bid = requireBaseId(baseId)
  unwrapVoid(await post<Envelope<unknown>>(
    `${PREFIX}/item/delete?baseId=${encodeURIComponent(bid)}`, { id }), '删除薪资项目')
  await loadBasePayrollItems(bid)
}

export async function loadBasePayrollTemplates(
  baseId: string, keyword = '', page = 1, size = 20, colFilters: ColumnFilterMap = {}, sort?: TableSortState,
): Promise<void> {
  const bid = requireBaseId(baseId)
  const seq = tplsSeq.next()
  const qs = new URLSearchParams({ baseId: bid, page: String(page), size: String(size) })
  if (keyword.trim()) qs.set('keyword', keyword.trim())
  appendTableFilterParams(qs, colFilters, sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/templates?${qs}`), '读取基地计薪模板')
  if (!tplsSeq.isLatest(seq)) return
  const p = shell.rows ?? {}
  BASE_PAYROLL_TEMPLATES.rows = arr<Record<string, unknown>>(p.rows).map(toTemplate)
  BASE_PAYROLL_TEMPLATES.total = num(p.total)
}

export function queryBasePayrollTemplatesFacets(
  baseId: string, colKey: string, keyword: string, activeFilters: ColumnFilterMap, topKeyword = '',
): Promise<FacetResult> {
  return queryServerFacets(`${PREFIX}/templates/facets`, colKey, keyword, activeFilters,
    { baseId: requireBaseId(baseId), keyword: topKeyword.trim() || undefined },
    { actionLabel: '读取计薪模板筛选候选项' })
}

export async function loadBasePayrollTemplateOptions(baseId: string): Promise<void> {
  const bid = requireBaseId(baseId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
    `${PREFIX}/templates/options?baseId=${encodeURIComponent(bid)}`), '读取计薪模板选项')
  BASE_PAYROLL_TEMPLATE_OPTS.splice(0, BASE_PAYROLL_TEMPLATE_OPTS.length,
    ...arr<Record<string, unknown>>(shell.rows).map(toTemplate))
}

export async function saveBasePayrollTemplate(baseId: string, payload: { id?: string; name: string; itemIds: string[] }): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '保存计薪模板')
  const bid = requireBaseId(baseId)
  unwrap(await post<Envelope<Record<string, unknown>>>(
    `${PREFIX}/template/save?baseId=${encodeURIComponent(bid)}`, payload), '保存计薪模板')
  await Promise.all([loadBasePayrollTemplates(bid), loadBasePayrollTemplateOptions(bid)])
}

export async function deleteBasePayrollTemplate(baseId: string, id: string): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '删除计薪模板')
  const bid = requireBaseId(baseId)
  unwrapVoid(await post<Envelope<unknown>>(
    `${PREFIX}/template/delete?baseId=${encodeURIComponent(bid)}`, { id }), '删除计薪模板')
  await Promise.all([loadBasePayrollTemplates(bid), loadBasePayrollTemplateOptions(bid)])
}

export async function loadBasePayrollAttGroupOptions(baseId: string): Promise<void> {
  const bid = requireBaseId(baseId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
    `${PREFIX}/att-groups/options?baseId=${encodeURIComponent(bid)}`), '读取基地考勤组')
  BASE_PAYROLL_ATT_GROUP_OPTS.splice(0, BASE_PAYROLL_ATT_GROUP_OPTS.length,
    ...arr<Record<string, unknown>>(shell.rows).map((r) => ({
      id: text(r.id), name: text(r.name), enabled: bool(r.enabled, true),
    })))
}

export async function loadBasePayrollGroupOptions(baseId: string): Promise<void> {
  const bid = requireBaseId(baseId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
    `${PREFIX}/groups/options?baseId=${encodeURIComponent(bid)}`), '读取已配置薪资组')
  BASE_PAYROLL_GROUP_OPTS.splice(0, BASE_PAYROLL_GROUP_OPTS.length,
    ...arr<Record<string, unknown>>(shell.rows).map((r) => ({
      id: text(r.id), name: text(r.name), enabled: bool(r.enabled, true),
    })))
}

export async function fetchBasePayrollGroupConfig(baseId: string, attGroupId: string): Promise<BasePayrollGroupConfig | null> {
  const bid = requireBaseId(baseId)
  try {
    const shell = unwrap(await get<Envelope<{ rows?: { group?: Record<string, unknown> } }>>(
      `${PREFIX}/group?baseId=${encodeURIComponent(bid)}&attendanceGroupId=${encodeURIComponent(attGroupId)}`),
    '读取薪资设置')
    const g = shell.rows?.group
    if (!g) return null
    return {
      id: text(g.id),
      attendanceGroupId: text(g.attendanceGroupId),
      attendanceGroupName: text(g.attendanceGroupName),
      payDay: num(g.payDay, 15),
      periodStartDay: num(g.periodStartDay, 1),
      periodEndDay: num(g.periodEndDay, 31),
      templateId: text(g.templateId),
      templateName: text(g.templateName),
      customDays: num(g.customDays, 21.75),
      formalAdjustMode: num(g.formalAdjustMode, 1),
    }
  } catch (e) {
    if (e instanceof Error && e.message.includes('不存在')) return null
    throw e
  }
}

export async function saveBasePayrollGroup(baseId: string, payload: Record<string, unknown>): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '保存薪资设置')
  const bid = requireBaseId(baseId)
  unwrap(await post<Envelope<Record<string, unknown>>>(
    `${PREFIX}/group/save?baseId=${encodeURIComponent(bid)}`, payload), '保存薪资设置')
  await loadBasePayrollGroupOptions(bid)
}

export async function loadBasePayrollArchives(
  baseId: string, keyword = '', page = 1, size = 20, colFilters: ColumnFilterMap = {}, sort?: TableSortState,
): Promise<void> {
  const bid = requireBaseId(baseId)
  const seq = archivesSeq.next()
  const qs = new URLSearchParams({ baseId: bid, page: String(page), size: String(size) })
  if (keyword.trim()) qs.set('keyword', keyword.trim())
  appendTableFilterParams(qs, colFilters, sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/archives?${qs}`), '读取基地个人定薪')
  if (!archivesSeq.isLatest(seq)) return
  const p = shell.rows ?? {}
  BASE_PAYROLL_ARCHIVES.rows = arr<Record<string, unknown>>(p.rows).map((r) => ({
    employeeId: text(r.employeeId),
    empNo: text(r.empNo),
    employeeName: text(r.employeeName),
    deptName: text(r.deptName),
    currentTotal: num(r.currentTotal),
    versionCount: num(r.versionCount),
    latestEnableDate: text(r.latestEnableDate),
    items: arr<Record<string, unknown>>(r.items).map((it) => ({
      itemId: text(it.itemId), itemName: text(it.itemName), amount: num(it.amount),
    })),
  }))
  BASE_PAYROLL_ARCHIVES.total = num(p.total)
}

export function queryBasePayrollArchivesFacets(
  baseId: string, colKey: string, keyword: string, activeFilters: ColumnFilterMap, topKeyword = '',
): Promise<FacetResult> {
  return queryServerFacets(`${PREFIX}/archives/facets`, colKey, keyword, activeFilters,
    { baseId: requireBaseId(baseId), keyword: topKeyword.trim() || undefined },
    { actionLabel: '读取个人定薪筛选候选项' })
}

export async function fetchBasePayrollArchiveDetail(baseId: string, employeeId: string): Promise<BaseArchiveDetail> {
  const bid = requireBaseId(baseId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/archive?baseId=${encodeURIComponent(bid)}&employeeId=${encodeURIComponent(employeeId)}`),
  '读取个人定薪历史')
  const d = shell.rows ?? {}
  return {
    employeeId: text(d.employeeId),
    employeeName: text(d.employeeName),
    hireDate: text(d.hireDate),
    formalDate: text(d.formalDate),
    workStatus: num(d.workStatus),
    versions: arr<Record<string, unknown>>(d.versions).map((v) => ({
      id: text(v.id),
      enableDate: text(v.enableDate),
      source: num(v.source, 1),
      sourceText: text(v.sourceText),
      totalAmount: num(v.totalAmount),
      reason: text(v.reason),
      remark: text(v.remark),
      createdAt: text(v.createdAt),
      items: arr<Record<string, unknown>>(v.items).map((it) => ({
        itemId: text(it.itemId), itemName: text(it.itemName), amount: num(it.amount),
      })),
    })),
  }
}

export async function saveBasePayrollArchive(baseId: string, payload: Record<string, unknown>): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '保存个人定薪')
  const bid = requireBaseId(baseId)
  unwrap(await post<Envelope<unknown>>(
    `${PREFIX}/archive/save?baseId=${encodeURIComponent(bid)}`, payload), '保存个人定薪')
  await loadBasePayrollArchives(bid)
}

export async function deleteBasePayrollArchive(baseId: string, id: string): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '删除定薪版本')
  const bid = requireBaseId(baseId)
  unwrapVoid(await post<Envelope<unknown>>(
    `${PREFIX}/archive/delete?baseId=${encodeURIComponent(bid)}`, { id }), '删除定薪版本')
  await loadBasePayrollArchives(bid)
}

export async function downloadBaseArchiveTemplate(baseId: string): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '下载定薪导入模板')
  const bid = requireBaseId(baseId)
  const view = unwrap(await post<Envelope<{ fileName?: string; xlsxBase64?: string }>>(
    `${PREFIX}/archive/import-template?baseId=${encodeURIComponent(bid)}`, {}), '下载定薪模板')
  if (!view.xlsxBase64) throw new Error('模板生成失败')
  downloadBlob(view.fileName || '基地个人定薪导入模板.xlsx', base64ToBlob(view.xlsxBase64, XLSX_MIME))
}

export async function importBasePayrollArchives(
  baseId: string, enableDate: string, file: File,
): Promise<BasePayrollImportResult> {
  assertApiOn(API_ON, '基地薪酬', '导入个人定薪')
  const bid = requireBaseId(baseId)
  const form = new FormData()
  form.append('file', file)
  const qs = new URLSearchParams({ baseId: bid })
  if (enableDate.trim()) qs.set('enableDate', enableDate.trim())
  const res = unwrap(await upload<Envelope<Record<string, unknown>>>(
    `${PREFIX}/archive/import?${qs}`, form), '导入个人定薪')
  await loadBasePayrollArchives(bid)
  return {
    importedCount: num(res.importedCount),
    updatedEmployeeNames: arr<unknown>(res.updatedEmployeeNames).map(text),
  }
}

export async function loadBasePayrollMonthlies(baseId: string, q: {
  groupId?: string; year?: string; month?: string; status?: string; keyword?: string; page?: number; size?: number
  colFilters?: ColumnFilterMap; sort?: TableSortState
}): Promise<void> {
  const bid = requireBaseId(baseId)
  const seq = monthliesSeq.next()
  const qs = new URLSearchParams({ baseId: bid, page: String(q.page ?? 1), size: String(q.size ?? 20) })
  if (q.groupId) qs.set('groupId', q.groupId)
  if (q.year) qs.set('year', q.year)
  if (q.month) qs.set('month', q.month)
  if (q.status) qs.set('status', q.status)
  if (q.keyword?.trim()) qs.set('keyword', q.keyword.trim())
  appendTableFilterParams(qs, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/monthlies?${qs}`), '读取月度算薪')
  if (!monthliesSeq.isLatest(seq)) return
  const p = shell.rows ?? {}
  BASE_PAYROLL_MONTHLIES.rows = arr<Record<string, unknown>>(p.rows).map((r) => ({
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    statYear: num(r.statYear),
    statMonth: num(r.statMonth),
    groupId: text(r.groupId),
    groupName: text(r.groupName),
    status: num(r.status, 1),
    statusText: text(r.statusText),
    grossAmount: num(r.grossAmount),
    taxAmount: num(r.taxAmount),
    netAmount: num(r.netAmount),
    attUnconfirmed: bool(r.attUnconfirmed),
  }))
  BASE_PAYROLL_MONTHLIES.total = num(p.total)
}

export function queryBasePayrollMonthliesFacets(
  baseId: string, colKey: string, keyword: string, activeFilters: ColumnFilterMap,
  extra: { groupId?: string; year?: string; month?: string; status?: string; keyword?: string } = {},
): Promise<FacetResult> {
  return queryServerFacets(`${PREFIX}/monthlies/facets`, colKey, keyword, activeFilters, {
    baseId: requireBaseId(baseId),
    groupId: extra.groupId || undefined,
    year: extra.year || undefined,
    month: extra.month || undefined,
    status: extra.status || undefined,
    keyword: extra.keyword?.trim() || undefined,
  }, { actionLabel: '读取月度算薪筛选候选项' })
}

export async function loadBasePayrollMonthlyGrid(
  baseId: string, groupId: string, year: number, month: number,
  colFilters: ColumnFilterMap = {}, sort?: TableSortState,
): Promise<void> {
  const bid = requireBaseId(baseId)
  if (!groupId) {
    BASE_PAYROLL_MONTHLY_GRID.splice(0, BASE_PAYROLL_MONTHLY_GRID.length)
    return
  }
  const seq = gridSeq.next()
  const qs = new URLSearchParams({ baseId: bid, groupId, year: String(year), month: String(month) })
  appendTableFilterParams(qs, colFilters, sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
    `${PREFIX}/monthly-grid?${qs}`), '读取月度算薪明细')
  if (!gridSeq.isLatest(seq)) return
  BASE_PAYROLL_MONTHLY_GRID.splice(0, BASE_PAYROLL_MONTHLY_GRID.length,
    ...arr<Record<string, unknown>>(shell.rows).map((r) => ({
      monthlyId: text(r.monthlyId),
      employeeId: text(r.employeeId),
      employeeName: text(r.employeeName),
      status: num(r.status, 1),
      statusText: text(r.statusText),
      grossAmount: num(r.grossAmount),
      taxAmount: num(r.taxAmount),
      netAmount: num(r.netAmount),
      columns: arr<Record<string, unknown>>(r.columns).map(toCol),
    })))
}

export function queryBasePayrollMonthlyGridFacets(
  baseId: string, colKey: string, keyword: string, activeFilters: ColumnFilterMap,
  extra: { groupId: string; year: number; month: number },
): Promise<FacetResult> {
  return queryServerFacets(`${PREFIX}/monthly-grid/facets`, colKey, keyword, activeFilters, {
    baseId: requireBaseId(baseId),
    groupId: extra.groupId,
    year: extra.year,
    month: extra.month,
  }, { actionLabel: '读取算薪明细筛选候选项' })
}

export async function fetchBasePayrollMonthlyDetail(baseId: string, id: string): Promise<BasePayrollMonthlyDetail> {
  const bid = requireBaseId(baseId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/monthly?baseId=${encodeURIComponent(bid)}&id=${encodeURIComponent(id)}`), '读取计薪单详情')
  const d = shell.rows ?? {}
  return {
    id: text(d.id),
    employeeId: text(d.employeeId),
    employeeName: text(d.employeeName),
    statYear: num(d.statYear),
    statMonth: num(d.statMonth),
    groupId: text(d.groupId),
    groupName: text(d.groupName),
    status: num(d.status, 1),
    statusText: text(d.statusText),
    grossAmount: num(d.grossAmount),
    taxAmount: num(d.taxAmount),
    netAmount: num(d.netAmount),
    attUnconfirmed: bool(d.attUnconfirmed),
    columns: arr<Record<string, unknown>>(d.columns).map(toCol),
    createdAt: text(d.createdAt),
  }
}

export async function calculateBasePayrollMonthlies(
  baseId: string, groupId: string, year: number, month: number,
): Promise<{ affectedCount: number; warnings: string[] }> {
  assertApiOn(API_ON, '基地薪酬', '执行算薪')
  const bid = requireBaseId(baseId)
  const view = unwrap(await post<Envelope<Record<string, unknown>>>(
    `${PREFIX}/monthly/calculate?baseId=${encodeURIComponent(bid)}`, { groupId, year, month }), '执行算薪')
  await Promise.all([
    loadBasePayrollMonthlies(bid, { groupId, year: String(year), month: String(month) }),
    loadBasePayrollMonthlyGrid(bid, groupId, year, month),
    loadBasePayrollPerfSnapshot(bid, groupId, year, month),
  ])
  return { affectedCount: num(view.affectedCount), warnings: arr<unknown>(view.warnings).map(text) }
}

export async function confirmBasePayrollMonthlies(
  baseId: string, groupId: string, year: number, month: number,
): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '封账锁定')
  const bid = requireBaseId(baseId)
  unwrap(await post<Envelope<Record<string, unknown>>>(
    `${PREFIX}/monthly/confirm?baseId=${encodeURIComponent(bid)}`, { groupId, year, month }), '封账锁定')
  await Promise.all([
    loadBasePayrollMonthlies(bid, { groupId, year: String(year), month: String(month) }),
    loadBasePayrollMonthlyGrid(bid, groupId, year, month),
    loadBasePayrollPerfSnapshot(bid, groupId, year, month),
    loadBasePayrollMonthlyStats(bid, groupId, year, month),
  ])
}

export async function loadBasePayrollMonthlyStats(
  baseId: string, groupId: string, year: number, month: number,
): Promise<void> {
  const bid = requireBaseId(baseId)
  if (!groupId) {
    BASE_PAYROLL_MONTHLY_STATS.empCount = 0
    BASE_PAYROLL_MONTHLY_STATS.slipSent = false
    BASE_PAYROLL_MONTHLY_STATS.templateName = ''
    return
  }
  const qs = new URLSearchParams({ baseId: bid, groupId, year: String(year), month: String(month) })
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `${PREFIX}/monthly-statistics?${qs}`), '读取月表统计')
  const r = shell.rows ?? {}
  BASE_PAYROLL_MONTHLY_STATS.empCount = num(r.empCount)
  BASE_PAYROLL_MONTHLY_STATS.slipSent = bool(r.slipSent)
  BASE_PAYROLL_MONTHLY_STATS.templateName = text(r.templateName)
}

export async function cancelConfirmBasePayrollMonthlies(
  baseId: string, groupId: string, year: number, month: number, reason: string, notifyAck: boolean,
): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '反封账')
  const bid = requireBaseId(baseId)
  unwrap(await post<Envelope<Record<string, unknown>>>(
    `${PREFIX}/monthly/cancel-confirm?baseId=${encodeURIComponent(bid)}`,
    { groupId, year, month, reason, notifyAck }), '反封账')
  await Promise.all([
    loadBasePayrollMonthlies(bid, { groupId, year: String(year), month: String(month) }),
    loadBasePayrollMonthlyGrid(bid, groupId, year, month),
    loadBasePayrollPerfSnapshot(bid, groupId, year, month),
    loadBasePayrollMonthlyStats(bid, groupId, year, month),
  ])
}

export async function editBasePayrollMonthlyValue(
  baseId: string, monthlyId: string, itemId: string, amount: number,
): Promise<BasePayrollMonthlyDetail> {
  assertApiOn(API_ON, '基地薪酬', '修改手填项')
  const bid = requireBaseId(baseId)
  const view = unwrap(await post<Envelope<Record<string, unknown>>>(
    `${PREFIX}/monthly/edit-value?baseId=${encodeURIComponent(bid)}`,
    { monthlyId, itemId, amount }), '修改手填项')
  return {
    id: text(view.id),
    employeeId: text(view.employeeId),
    employeeName: text(view.employeeName),
    statYear: num(view.statYear),
    statMonth: num(view.statMonth),
    groupId: text(view.groupId),
    groupName: text(view.groupName),
    status: num(view.status, 1),
    statusText: text(view.statusText),
    grossAmount: num(view.grossAmount),
    taxAmount: num(view.taxAmount),
    netAmount: num(view.netAmount),
    attUnconfirmed: bool(view.attUnconfirmed),
    columns: arr<Record<string, unknown>>(view.columns).map(toCol),
    createdAt: text(view.createdAt),
  }
}

export async function downloadBaseMonthlyTemplate(
  baseId: string, groupId: string, year: number, month: number,
): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '下载月度手填模板')
  const bid = requireBaseId(baseId)
  const view = unwrap(await post<Envelope<{ fileName?: string; xlsxBase64?: string }>>(
    `${PREFIX}/monthly/import-template?baseId=${encodeURIComponent(bid)}`,
    { groupId, year, month }), '下载月度手填模板')
  if (!view.xlsxBase64) throw new Error('模板生成失败')
  downloadBlob(view.fileName || `基地月度手填项导入模板_${year}-${String(month).padStart(2, '0')}.xlsx`,
    base64ToBlob(view.xlsxBase64, XLSX_MIME))
}

export async function importBasePayrollMonthlyValues(
  baseId: string, groupId: string, year: number, month: number, file: File,
): Promise<BasePayrollImportResult> {
  assertApiOn(API_ON, '基地薪酬', '导入个税/补贴/扣款')
  const bid = requireBaseId(baseId)
  const form = new FormData()
  form.append('file', file)
  const qs = new URLSearchParams({ baseId: bid, groupId, year: String(year), month: String(month) })
  const res = unwrap(await upload<Envelope<Record<string, unknown>>>(
    `${PREFIX}/monthly/import?${qs}`, form), '导入个税/补贴/扣款')
  await Promise.all([
    loadBasePayrollMonthlies(bid, { groupId, year: String(year), month: String(month) }),
    loadBasePayrollMonthlyGrid(bid, groupId, year, month),
  ])
  return {
    importedCount: num(res.importedCount),
    updatedEmployeeNames: arr<unknown>(res.updatedEmployeeNames).map(text),
  }
}

export async function exportBasePayrollMonthlies(
  baseId: string, groupId: string, year: number, month: number,
): Promise<void> {
  assertApiOn(API_ON, '基地薪酬', '导出月度计薪单')
  const bid = requireBaseId(baseId)
  const view = unwrap(await post<Envelope<{ xlsxBase64?: string }>>(
    `${PREFIX}/monthly/export?baseId=${encodeURIComponent(bid)}`, { groupId, year, month }), '导出月度计薪单')
  if (!view.xlsxBase64) throw new Error('导出失败：服务端未返回文件')
  downloadBlob(`基地月度计薪单_${year}_${String(month).padStart(2, '0')}.xlsx`,
    base64ToBlob(view.xlsxBase64, XLSX_MIME))
}
