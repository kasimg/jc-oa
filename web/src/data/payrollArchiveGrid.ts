// 薪资档案基准值表格数据层 — 薪酬管理「薪资档案」子签表格化单源
//   (契约照后端实装: GET /api/payroll/archive-grid 分页 + 动态列 + 锁定月 + 全量 CSV;
//    POST /api/payroll/archive/cell 单格保存, amount null = 清空该员工该项目回退统一金额)。
//   读壳 data = { rows: {rows,total,page,size}, hiddenColumns, columns, monthLocked, csvText } ——
//     rows 保持域读端点 {rows, hiddenColumns} 口径, 逐键落形状 (缺键默认 amount null / unified false /
//     columns [] / monthLocked false / csvText '')。
//   写口沿用现有单人档案闸 (SAL-1097/1059/1060/1125 后端原句), 本层只做必填薄预检;
//     HTTP 恒 200, 业务失败走信封 code, 本层把 code≠OK 折成 Error(服务端原句)。
//   导出用读壳回传的 csvText 落盘 (范围 = 数据范围内全量在册成员, 不受分页影响), 空文本也允许。
// 轨口径照薪酬既有裁决 (红线 G): 只认真轨; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { assertApiOn, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { PAYROLL_API_ON } from '@/data/payroll'
import { queryServerFacets } from '@/data/tableFilterApi'
import { downloadCsv } from '@/utils/csv'
import { payrollExportName } from '@/utils/payrollApi'
import { reqSeq } from '@/utils/reqSeq'

// ──── 行形状 (照后端 PayrollArchiveGridReadResult 的 camelCase 实键; Long 键序列化成字符串) ────

/** 一格: amount 空 = 无个人值也无统一金额 (算薪按 0); unified = 显示的是项目统一金额 (未落个人档案) */
export interface GridCell {
  itemId: string
  amount: number | null
  unified: boolean
}

/** 一行 = 一名组内员工 (cells 与 columns 同序; loadedPeriod = 读口本次加载的年月, 批量保存按行写回) */
export interface GridRow {
  employeeId: string
  employeeName: string
  cells: GridCell[]
  loadedPeriod?: { year: number, month: number }
}

/** 动态基准值列 (组模板内固定值 + 基准值启用项目, 列序照模板) */
export interface GridColumn {
  itemId: string
  itemName: string
}

/** 分页行容器 */
export interface GridPage {
  rows: GridRow[]
  total: number
  page: number
  size: number
}

/** 表格读壳状态 (分页 + 动态列 + 锁定月提示 + 全量导出文本) */
interface PayrollArchiveGridState extends GridPage {
  columns: GridColumn[]
  monthLocked: boolean
  csvText: string
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4) ────

export const SAL_ARCHIVE_GRID = reactive<PayrollArchiveGridState>({
  rows: [], total: 0, page: 1, size: 20,
  columns: [], monthLocked: false, csvText: '',
})

// ──── 行归一化 (照 payrollMonthly 口径: 后端行按 unknown 收, 逐键落形状, 缺键出默认) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
function boolOr(v: unknown, fallback: boolean): boolean {
  if (typeof v === 'boolean') return v
  if (v === 'true') return true
  if (v === 'false') return false
  return fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}
/** 金额空 → null (空 = 清空/无值; 数值含 0 原样保留) */
function amountOrNull(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}

function toGridCell(r: Record<string, unknown>): GridCell {
  return {
    itemId: text(r.itemId),
    amount: amountOrNull(r.amount),
    unified: boolOr(r.unified, false),
  }
}

function toGridRow(r: Record<string, unknown>, loadedPeriod: { year: number, month: number }): GridRow {
  return {
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    cells: (listOf<Record<string, unknown>>(r.cells) ?? []).map(toGridCell),
    loadedPeriod,
  }
}

function toGridColumn(r: Record<string, unknown>): GridColumn {
  return { itemId: text(r.itemId), itemName: text(r.itemName) }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(服务端原句)) ────

/** 拉基准值表格分页并落 SAL_ARCHIVE_GRID (组×年月必填; 页码 1 起, 服务端分页;
 *  人员筛选 keyword 按姓名模糊 / departmentId 等值, 空串不拼参 = 不过滤) */
const gridSeq = reqSeq()

export async function loadPayrollArchiveGrid(
  groupId: string, year: number, month: number, page: number, size: number,
  keyword = '', departmentId = '', colFilters: ColumnFilterMap = {}, sort?: TableSortState,
): Promise<void> {
  if (!groupId) throw new Error('请先选择薪资组')
  const my = gridSeq.next()
  const params = new URLSearchParams({
    groupId, year: String(year), month: String(month), page: String(page), size: String(size),
  })
  const kw = keyword.trim()
  if (kw) params.set('keyword', kw)
  if (departmentId) params.set('departmentId', departmentId)
  appendTableFilterParams(params, colFilters, sort)
  const shell = unwrap(await get<Envelope<Record<string, unknown>>>(
    `/payroll/archive-grid?${params}`), '读取薪资基准值')
  if (!gridSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = (shell.rows && typeof shell.rows === 'object' ? shell.rows : {}) as Record<string, unknown>
  SAL_ARCHIVE_GRID.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map((r) => toGridRow(r, { year, month }))
  SAL_ARCHIVE_GRID.total = intOr(pageShell.total, 0)
  SAL_ARCHIVE_GRID.page = intOr(pageShell.page, page)
  SAL_ARCHIVE_GRID.size = intOr(pageShell.size, size)
  SAL_ARCHIVE_GRID.columns = (listOf<Record<string, unknown>>(shell.columns) ?? []).map(toGridColumn)
  SAL_ARCHIVE_GRID.monthLocked = boolOr(shell.monthLocked, false)
  SAL_ARCHIVE_GRID.csvText = text(shell.csvText)
}

/** 查询薪资基准值网格列交叉分面 */
export function queryPayrollArchiveGridFacets(
  colKey: string, keyword: string, activeFilters: ColumnFilterMap,
  extra: { groupId: string; year: number; month: number; keyword?: string; departmentId?: string },
): Promise<FacetResult> {
  return queryServerFacets('/payroll/archive-grid/facets', colKey, keyword, activeFilters, {
    groupId: extra.groupId,
    year: extra.year,
    month: extra.month,
    keyword: extra.keyword?.trim() || undefined,
    departmentId: extra.departmentId || undefined,
  }, { actionLabel: '读取薪资基准值筛选候选项' })
}

// ──── 跨页选中缓存 (编辑形态刀; 纯函数): 只随 selected 增删, gridRows 只补当前页新勾选的行 ────

/**
 * 已选行缓存: 翻页保留 (不因行不在当前页而剔除), 取消勾选剔除, selected 清空即空;
 * 输出按 selected 顺序 (供 batchRows 直接使用)。
 */
export function syncPickedRows<T>(
  prev: Map<string, T>, selected: (string | number)[], rows: T[], keyOf: (row: T) => string,
): Map<string, T> {
  const next = new Map<string, T>()
  for (const k of selected) {
    const key = String(k)
    const hit = prev.get(key) ?? rows.find((r) => keyOf(r) === key)
    if (hit !== undefined) next.set(key, hit)
  }
  return next
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(服务端原句); 视图只经格红标/提交出口收口) ────

/**
 * 单格保存 (生效日 = year-month 的 1 号; 同人同日 = 覆盖语义, 服务端 advisory lock 串行)。
 * amount = null 清空该员工该项目; 必填/金额薄预检, 其余闸 (数据范围/在册/上限/项目归属) 吃后端原句。
 */
export async function savePayrollArchiveCell(
  employeeId: string, year: number, month: number, itemId: string, amount: number | null,
): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '员工薪资', '保存薪资基准值')
  if (!employeeId) throw new Error('缺少员工 id')
  if (!itemId) throw new Error('缺少工资项目 id')
  if (amount !== null && (!Number.isFinite(amount) || amount < 0)) throw new Error('金额须为非负数字')
  const env = await post<Envelope<unknown>>('/payroll/archive/cell', { employeeId, year, month, itemId, amount })
  unwrapVoid(env, '保存薪资基准值')
}

// ──── 导出 (读壳已带全量 CSV; 前端落盘, 空文本 = 无行) ────

/** 导出当前组×月基准值表 (文件名带生效月; 不受分页影响, 范围由读口数据范围决定) */
export function exportPayrollArchiveGrid(filePeriod: string): void {
  downloadCsv(payrollExportName(`薪资档案_${filePeriod}.csv`), SAL_ARCHIVE_GRID.csvText)
}