// 薪酬操作记录数据层 — /payroll「操作记录」签单源 (V150 刀; 设置精简刀B 从 payrollSettings.ts 拆出,
//   薪酬设置面板退役后本模块只留操作记录一面: 读 GET /api/payroll/op-logs
//   (rows = {total,page,size,rows[]} 分页壳, module 筛选)。
//   HTTP 恒 200, 业务失败走信封 code, 本层把 code≠OK 折成 Error(后端原句)。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { queryServerFacets } from '@/data/tableFilterApi'
import { reqSeq } from '@/utils/reqSeq'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'

// ──── 枚举与值域常量 (红线 A3: 状态/枚举标签映射只住 data 层; 码值照后端 PayrollOpModuleEnum) ────

/** 操作记录模块下拉 (码值照 PayrollOpModuleEnum; 后续刀新增模块在此补行;
 *  6/7 企业设置/最低工资自设置精简刀B 起不再产生新行, 码位保留供存量日志筛选) */
export const OP_MODULE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '工资项目' },
  { code: 2, label: '计薪模板' },
  { code: 3, label: '薪资组' },
  { code: 4, label: '薪资组成员' },
  { code: 5, label: '月度计薪单' },
  { code: 6, label: '企业设置' },
  { code: 7, label: '最低工资' },
]

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

/** 操作记录行 */
interface PayrollOpLogRow {
  id: string
  module: number
  moduleText: string
  action: number
  actionText: string
  target: string
  detail: string
  operatorName: string
  createdAt: string
}

/** 操作记录查询参数 (module '' = 全部; 页码 1 起) */
export interface PayrollOpLogQuery {
  module?: string
  keyword?: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

export const SAL_OP_LOGS = reactive<{ rows: PayrollOpLogRow[]; total: number; page: number; size: number }>({
  rows: [], total: 0, page: 1, size: 20,
})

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

function toOpLogRow(r: Record<string, unknown>): PayrollOpLogRow {
  return {
    id: text(r.id),
    module: intOr(r.module, 0),
    moduleText: text(r.moduleText),
    action: intOr(r.action, 0),
    actionText: text(r.actionText),
    target: text(r.target),
    detail: text(r.detail),
    operatorName: text(r.operatorName),
    createdAt: text(r.createdAt),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句)) ────

/** 拉操作记录分页并落 SAL_OP_LOGS (module 筛选, 非法值后端折未筛选; 面板 v-if 切换露面即拉, 无需记 query) */
const opLogsSeq = reqSeq()

export async function loadPayrollOpLogs(q: PayrollOpLogQuery): Promise<void> {
  const my = opLogsSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.module) params.set('module', q.module)
  if (q.keyword?.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/payroll/op-logs?${params}`), '读取操作记录')
  if (!opLogsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  SAL_OP_LOGS.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toOpLogRow)
  SAL_OP_LOGS.total = intOr(pageShell.total, 0)
  SAL_OP_LOGS.page = intOr(pageShell.page, q.page)
  SAL_OP_LOGS.size = intOr(pageShell.size, q.size)
}

/** 查询操作记录列交叉分面 */
export function queryPayrollOpLogFacets(
  colKey: string, keyword: string, activeFilters: ColumnFilterMap,
  extra: { module?: string; keyword?: string } = {},
): Promise<FacetResult> {
  return queryServerFacets('/payroll/op-logs/facets', colKey, keyword, activeFilters, {
    module: extra.module || undefined,
    keyword: extra.keyword?.trim() || undefined,
  }, { actionLabel: '读取操作记录筛选候选项' })
}