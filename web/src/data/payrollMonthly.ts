// 月度计薪单数据层 — /payroll 页「月度计薪单」页签单源
//   (契约照后端实装: server com.jc.oa.hros.payroll 的 PayrollMonthlyController / PayrollReadController monthlies·monthly·periods 三口 + PayrollMonthly* dto 现读现抄)
//   读 GET /api/payroll/monthlies (groupId/year/month/status 等值过滤 + keyword 员工姓名模糊 + 分页壳, 行含三项合计与 attUnconfirmed 考勤标注)、
//     GET /api/payroll/monthlies/periods (有单期间窄投影 [groupId,year,month] 去重集合, 筛选联动年/月候选唯一数据源; 无入参)、
//     GET /api/payroll/monthly?id (单人详情: item_values 快照逐列 + gross/tax/net 合计; 查无/非数字 SAL-1044 原句)。
//   写 POST /api/payroll/monthly/calculate|confirm|cancel-confirm (组×年月整批状态机
//     1 待计算 → 2 已计算 → 3 已确认锁定; 锁定后改/算全拒 SAL-1043, 非法转移 SAL-1042/1051;
//     V292 起「生成」端点下线, 计算按考勤封账快照补建; 取消确认在工资条已发送时须理由+通知确认)
//     + /edit-value (固定列人工改值, 派生列拒 SAL-1045、非本单列拒 SAL-1046、负额拒 SAL-1047; 改完单据回「待计算」)。
//   HTTP 恒 200, 业务失败走信封 code (SAL-104x), 本层把 code≠OK 折成 Error(服务端原句) ——
//     拒因文案单源在后端 PayrollErrorCode, 不在这层复写。
//   计算口径由后端计算引擎算 (项目计算类型 = 组件类型), 前端只展示; 列可改与否吃后端 editable (固定值改金额 /
//   引擎列人工覆盖贴片), 服务端同口径拦 SAL-1045; 手填位已随类型 7 收口退役 (V287), manual 只留旧快照读取容忍;
//   计算依据/缺数据警告随列回显。
// 轨口径照薪酬第一刀与 org/personnel/approval/attendance 裁决 (红线 G): 只认真轨; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, tableFilterPayload, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { assertApiOn, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { queryServerFacets } from '@/data/tableFilterApi'
import { base64ToBlob, downloadBlob } from '@/utils/csv'
import { payrollExportName } from '@/utils/payrollApi'
import { reqSeq } from '@/utils/reqSeq'
import { PAYROLL_API_ON } from '@/data/payroll'

// ──── 枚举与值域常量 (红线 A3: 状态机标签映射只住 data 层; 码值照后端 PayrollMonthlyStatusEnum / PayrollItemValueKindEnum) ────

/** 计薪单状态码 (1 待计算 / 2 已计算 / 3 已确认锁定; 状态机 1→2→3, 取消确认与人工改值回 1) */
export const MONTHLY_STATUSES = { pending: 1, calculated: 2, locked: 3 } as const

/** 状态下拉选项 (筛选与表单用; 列表展示吃后端 statusText 单源) */
export const MONTHLY_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: MONTHLY_STATUSES.pending, label: '待计算' },
  { code: MONTHLY_STATUSES.calculated, label: '已计算' },
  { code: MONTHLY_STATUSES.locked, label: '已确认锁定' },
]

/** 状态 → 彩色标签色档 (待计算警示 / 已计算信息 / 已锁定完成绿; 脏码退 mute) */
export function monthlyStatusTone(status: number): string {
  if (status === MONTHLY_STATUSES.pending) return 'warn'
  if (status === MONTHLY_STATUSES.calculated) return 'info'
  if (status === MONTHLY_STATUSES.locked) return 'up'
  return 'mute'
}

/** 固定值计算类型码 (其余码 = 引擎计算列; 可改与否以后端列 editable 为准) */
export const VALUE_KIND_FIXED = 1

/** 计薪年值域 (后端 SAL 闸同口径 STAT_YEAR_MIN~MAX) */
const MONTHLY_YEAR_MIN = 1970
const MONTHLY_YEAR_MAX = 2100

/** 月表统计头行 (照后端 PayrollMonthlyStatsView; hints = 考勤未确认等警示位;
 *  slipSent = 当月该组已有发给本组员工的工资条 → 取消确认须填理由并勾选已通知) */
interface PayrollMonthlyStats {
  empCount: number
  newNum: number
  formalNum: number
  leavedNum: number
  salaryChangeNum: number
  templateName: string
  hints: { label: string; count: number }[]
  slipSent: boolean
}

/** 统计头容器 (reactive 包一层防整对象替换丢响应; row null = 未拉/未选组) */
export const SAL_MONTHLY_STATS = reactive<{ row: PayrollMonthlyStats | null }>({ row: null })

/** 拉月表统计头 (组×年月; groupId 空清空) */
export async function loadPayrollMonthlyStats(groupId: string, year: string, month: string): Promise<void> {
  if (!groupId) {
    SAL_MONTHLY_STATS.row = null
    return
  }
  const params = new URLSearchParams({ groupId, year, month })
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/payroll/monthly-statistics?${params}`), '读取月表统计')
  const view = shell.rows ?? {}
  SAL_MONTHLY_STATS.row = {
    empCount: intOr(view.empCount, 0),
    newNum: intOr(view.newNum, 0),
    formalNum: intOr(view.formalNum, 0),
    leavedNum: intOr(view.leavedNum, 0),
    salaryChangeNum: intOr(view.salaryChangeNum, 0),
    templateName: text(view.templateName),
    hints: (listOf<Record<string, unknown>>(view.hints) ?? []).map((h) => ({
      label: text(h.label), count: intOr(h.count, 0),
    })),
    slipSent: boolOr(view.slipSent, false),
  }
}

/** 导出文件名 (月份补足两位) */
export function payrollMonthlyExportFilename(year: string, month: string): string {
  return payrollExportName(`月度计薪单_${year}_${String(month).padStart(2, '0')}.xlsx`)
}

/** 月度计薪单 Excel 导出 (POST 受控导出, 服务端回 xlsx Base64 内联包, 前端落盘) */
export async function exportPayrollMonthlies(
  groupId: string,
  year: string,
  month: string,
  keyword?: string,
  colFilters?: ColumnFilterMap,
  sort?: TableSortState,
): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '薪酬月度计薪', '导出月表')
  if (!groupId) throw new Error('导出须先选择薪资组')
  const tfPayload = colFilters || sort ? tableFilterPayload(colFilters ?? {}, sort) : {}
  const body: Record<string, unknown> = {
    groupId,
    year: Number(year),
    month: Number(month),
    ...(keyword?.trim() ? { keyword: keyword.trim() } : {}),
    ...tfPayload,
  }
  const view = unwrap(await post<Envelope<{ xlsxBase64?: string; rowCount?: number }>>(
    '/payroll/monthly/export', body), '导出月表')
  if (!view.xlsxBase64) throw new Error('导出失败：服务端未返回文件')
  downloadBlob(payrollMonthlyExportFilename(year, month),
    base64ToBlob(view.xlsxBase64, 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'))
}

/** 上月 (日历归一; 1 月返回上一年 12 月) — 月度计薪默认筛选 (D13) */
export function previousMonthOf(now: Date): { year: number, month: number } {
  const d = new Date(now.getFullYear(), now.getMonth() - 1, 1)
  return { year: d.getFullYear(), month: d.getMonth() + 1 }
}

// ──── 有单期间台账与收窄纯函数 (筛选联动刀: 年/月候选 = 数据事实, 组→年→月单向下行) ────

/** 有单期间行 (GET /payroll/monthlies/periods 窄投影; Long 键序列化成字符串) */
export interface PayrollMonthlyPeriod {
  groupId: string
  year: number
  month: number
}

/** 年候选 (去重降序, 新在前; groupId 空串 = 不限组 / 全库并集) */
export function periodYearOptions(periods: PayrollMonthlyPeriod[], groupId: string): string[] {
  const years = periods.filter((p) => !groupId || p.groupId === groupId).map((p) => p.year)
  return [...new Set(years)].sort((a, b) => b - a).map(String)
}

/** 月候选 (去重升序; groupId/year 空串 = 不限) */
export function periodMonthOptions(periods: PayrollMonthlyPeriod[], groupId: string, year: string): string[] {
  const months = periods
    .filter((p) => (!groupId || p.groupId === groupId) && (!year || String(p.year) === year))
    .map((p) => p.month)
  return [...new Set(months)].sort((a, b) => a - b).map(String)
}

/** 有单期间台账 (GET /api/payroll/monthlies/periods = 月度筛选年/月候选唯一数据源) */
export const SAL_MONTHLY_PERIODS = reactive<PayrollMonthlyPeriod[]>([])

/** 有单期间换水 (筛选联动刀): 面板打开即拉 (D4②), 无分页无截断 */
const periodsSeq = reqSeq()

export async function loadPayrollMonthlyPeriods(): Promise<void> {
  const my = periodsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/payroll/monthlies/periods'), '读取计薪期间')
  if (!periodsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃
  const rows = (Array.isArray(shell.rows) ? shell.rows : []) as Record<string, unknown>[]
  SAL_MONTHLY_PERIODS.splice(0, SAL_MONTHLY_PERIODS.length, ...rows.map((r) => ({
    groupId: text(r.groupId),
    year: intOr(r.year, 0),
    month: intOr(r.month, 0),
  })))
}

// ──── 行形状 (照 PayrollMonthlyRowView / DetailView / ColumnView / BatchView 的 camelCase 实键; Long 键序列化成字符串) ────

/** 计薪单行 (分页列表; attUnconfirmed = 该员工当月考勤月报未确认, 扣款按现值算且可能被后续重算翻动) */
interface PayrollMonthlyRow {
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

/** 详情列值 (item_values 快照逐列; 列名/取值方式是生成时点快照, 不受后续改名影响) */
/** 结构化依据明细行 (D 刀 §2.8 依据留痕的展示形式; 金额类经全局序列化成字符串) */
export interface PayrollMonthlyBreakdown {
  refType: string
  refId: string
  refName: string
  /** 计价单位 */
  dim: string
  /** kind 9: 超量值 / 单价 / 超量额 = 列贡献; prjFixed: 固定额; amount = 本行金额 */
  overQty: string | null
  price: string | null
  overAmount: string | null
  fixedAmount: string | null
  amount: string | null
}

export interface PayrollMonthlyColumn {
  itemId: string
  itemName: string
  valueKind: number
  valueKindText: string
  amount: number
  /** 月度单可改 (固定值改金额 / 引擎列人工覆盖贴片; 后端能力表单源) */
  editable: boolean
  /** 手填部分 (只历史快照容忍; 新单恒 null, V287 手填位退役) */
  manual: number | null
  /** 计算依据 / 缺数据没算的原因 (引擎写; 固定值列空) */
  basis: string
  warning: string
  /** 结构化依据明细 (D 刀: kind 9 超量绩效 / prjFixed 带出必填, 其余列恒空) */
  breakdown: PayrollMonthlyBreakdown[] | null
  /** 覆盖贴片在位 (C-2 引擎列人工覆盖; 后端列契约字段, 详情读入留档) */
  overridden: boolean
  /** 原计算值留档 (C-2 覆盖时点快照; 后端列契约字段, 无贴片恒 null) */
  origAmount: number | null
}

/** 单人计薪单详情 (合计三项 + 逐列明细; 计算前合计恒 0) */
export interface PayrollMonthlyDetail {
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
  columns: PayrollMonthlyColumn[]
  createdAt: string
}

/** 批操作回显 (calculate/confirm/cancel-confirm 三写端点共用; 批语义保证同批同态) */
interface PayrollMonthlyBatch {
  groupId: string
  groupName: string
  statYear: number
  statMonth: number
  affectedCount: number
  status: number
  statusText: string
  /** 计算结果缺数据警告清单 (只 calculate 有值; 「员工 · 项目：原因」) */
  warnings: string[]
}

/** 分页查询参数 (groupId/year/month/status/keyword 传空串 = 未筛选; 页码 1 起) */
export interface PayrollMonthlyQuery {
  groupId: string
  year: string
  month: string
  status?: string
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 组下拉候选 (批操作与筛选共用; enabled=false 的组生成会被 SAL-1048 拦, 原句上屏不预判) */
/** 分页列表容器 */
interface PayrollMonthlyPage {
  rows: PayrollMonthlyRow[]
  total: number
  page: number
  size: number
  hiddenColumns: Record<string, string[]>
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4) ────

export const SAL_MONTHLIES = reactive<PayrollMonthlyPage>({ rows: [], total: 0, page: 1, size: 20, hiddenColumns: {} })

let lastQuery: PayrollMonthlyQuery = { groupId: '', year: '', month: '', status: '', keyword: '', page: 1, size: 20 }

// ──── 行归一化 (照第一刀口径: 后端行按 unknown 收, 逐键落形状, 缺键出默认) ────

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

function toMonthlyRow(r: Record<string, unknown>): PayrollMonthlyRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    statYear: intOr(r.statYear, 0),
    statMonth: intOr(r.statMonth, 0),
    groupId: text(r.groupId),
    groupName: text(r.groupName),
    status: intOr(r.status, MONTHLY_STATUSES.pending),
    statusText: text(r.statusText),
    grossAmount: intOr(r.grossAmount, 0),
    taxAmount: intOr(r.taxAmount, 0),
    netAmount: intOr(r.netAmount, 0),
    attUnconfirmed: boolOr(r.attUnconfirmed, false),
  }
}

function toBreakdown(r: Record<string, unknown>): PayrollMonthlyBreakdown {
  return {
    refType: text(r.refType),
    refId: text(r.refId),
    refName: text(r.refName),
    dim: text(r.dim),
    overQty: textOrNull(r.overQty),
    price: textOrNull(r.price),
    overAmount: textOrNull(r.overAmount),
    fixedAmount: textOrNull(r.fixedAmount),
    amount: textOrNull(r.amount),
  }
}

function textOrNull(v: unknown): string | null {
  return v === null || v === undefined ? null : String(v)
}

function toColumn(r: Record<string, unknown>): PayrollMonthlyColumn {
  return {
    itemId: text(r.itemId),
    itemName: text(r.itemName),
    valueKind: intOr(r.valueKind, VALUE_KIND_FIXED),
    valueKindText: text(r.valueKindText),
    amount: intOr(r.amount, 0),
    editable: boolOr(r.editable, true),
    manual: r.manual === null || r.manual === undefined ? null : intOr(r.manual, 0),
    basis: text(r.basis),
    warning: text(r.warning),
    breakdown: (listOf<Record<string, unknown>>(r.breakdown) ?? []).map(toBreakdown),
    overridden: boolOr(r.overridden, false),
    origAmount: r.origAmount === null || r.origAmount === undefined ? null : intOr(r.origAmount, 0),
  }
}

function toDetail(r: Record<string, unknown>): PayrollMonthlyDetail {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    statYear: intOr(r.statYear, 0),
    statMonth: intOr(r.statMonth, 0),
    groupId: text(r.groupId),
    groupName: text(r.groupName),
    status: intOr(r.status, MONTHLY_STATUSES.pending),
    statusText: text(r.statusText),
    grossAmount: intOr(r.grossAmount, 0),
    taxAmount: intOr(r.taxAmount, 0),
    netAmount: intOr(r.netAmount, 0),
    attUnconfirmed: boolOr(r.attUnconfirmed, false),
    columns: (listOf<Record<string, unknown>>(r.columns) ?? []).map(toColumn),
    createdAt: text(r.createdAt),
  }
}

function toBatch(r: Record<string, unknown>): PayrollMonthlyBatch {
  return {
    groupId: text(r.groupId),
    groupName: text(r.groupName),
    statYear: intOr(r.statYear, 0),
    statMonth: intOr(r.statMonth, 0),
    affectedCount: intOr(r.affectedCount, 0),
    status: intOr(r.status, 0),
    statusText: text(r.statusText),
    warnings: (listOf<unknown>(r.warnings) ?? []).map((w) => text(w)).filter(Boolean),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(服务端原句); 视图写反馈走 submitWithToast) ────

/** 拉计薪单分页并落 SAL_MONTHLIES (groupId/year/month/status/keyword 空串 = 未筛选; id 倒序; 记住 query 供写后重拉) */
const monthliesSeq = reqSeq()

export async function loadPayrollMonthlies(q: PayrollMonthlyQuery): Promise<void> {
  lastQuery = { ...q }
  const my = monthliesSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.groupId) params.set('groupId', q.groupId)
  if (q.year) params.set('year', q.year)
  if (q.month) params.set('month', q.month)
  if (q.status) params.set('status', q.status)
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>; hiddenColumns?: Record<string, string[]> }>>(
    `/payroll/monthlies?${params}`), '读取月度计薪单')
  if (!monthliesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  SAL_MONTHLIES.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toMonthlyRow)
  SAL_MONTHLIES.total = intOr(pageShell.total, 0)
  SAL_MONTHLIES.page = intOr(pageShell.page, q.page)
  SAL_MONTHLIES.size = intOr(pageShell.size, q.size)
  SAL_MONTHLIES.hiddenColumns = shell.hiddenColumns ?? {}
}

/** 查询月度计薪单列交叉分面 */
export function queryPayrollMonthliesFacets(
  colKey: string, keyword: string, activeFilters: ColumnFilterMap,
  extra: { groupId?: string; year?: string; month?: string; status?: string; keyword?: string } = {},
): Promise<FacetResult> {
  return queryServerFacets('/payroll/monthlies/facets', colKey, keyword, activeFilters, {
    groupId: extra.groupId,
    year: extra.year,
    month: extra.month,
    status: extra.status,
    keyword: extra.keyword?.trim() || undefined,
  }, { actionLabel: '读取月度计薪单筛选候选项' })
}

/** 按「最近一次查询」重拉 (写动作成功后回列表用, 视图不必穿透 query) */
async function reloadPayrollMonthlies(): Promise<void> {
  await loadPayrollMonthlies(lastQuery)
}

// ──── 月结事前预警 (V239 刀A-2; 定稿闸的事前版, SAL-1120/SAL-1113 同款查询) ────

/** 未点结任务行 (taskId 供跳填报总览预选; title = 任务展示名回落「项目名·基地名」) */
interface PayrollSettleWarnTask {
  taskId: string
  title: string
  projectName: string
  baseName: string
}

/** 考勤未落档名单行 (reason 服务端拼好三态词面, 已带人名) */
interface PayrollAttWarn {
  empId: string
  empName: string
  reason: string
}

/** 预警容器 (组×月选中即拉; 两清单空/结算已确认 = 该闸不预警, 横幅不渲染) */
export const SAL_SETTLE_WARNS = reactive<{
  tasks: PayrollSettleWarnTask[], attWarns: PayrollAttWarn[], settleWarn: string
}>({
  tasks: [],
  attWarns: [],
  settleWarn: '',
})

/** 拉月结事前预警 (groupId 必填, 面板组×年月齐了才调; 失败上抛由面板 toast) */
const warnSeq = reqSeq()

export async function loadPayrollSettleWarns(groupId: string, year: string, month: string): Promise<void> {
  if (!groupId || !year || !month) {
    SAL_SETTLE_WARNS.tasks = []
    SAL_SETTLE_WARNS.attWarns = []
    SAL_SETTLE_WARNS.settleWarn = ''
    return
  }
  const my = warnSeq.next()
  const params = new URLSearchParams({ groupId, year, month })
  const shell = unwrap(await get<Envelope<{
    rows?: Record<string, unknown>[] | null, attWarns?: unknown, settleWarn?: unknown,
  }>>(`/payroll/settle-warnings?${params}`), '读取月结预警')
  if (!warnSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃
  SAL_SETTLE_WARNS.tasks = (shell.rows ?? []).map((r) => ({
    taskId: text(r.taskId),
    title: text(r.title),
    projectName: text(r.projectName),
    baseName: text(r.baseName),
  }))
  SAL_SETTLE_WARNS.attWarns = (listOf<Record<string, unknown>>(shell.attWarns) ?? []).map((r) => ({
    empId: text(r.empId),
    empName: text(r.empName),
    reason: text(r.reason),
  }))
  SAL_SETTLE_WARNS.settleWarn = text(shell.settleWarn)
}

/** 单人详情 (抽屉打开时拉; 查无/非数字 SAL-1044 原句折 Error) */
export async function fetchPayrollMonthlyDetail(id: string): Promise<PayrollMonthlyDetail> {
  if (!id) throw new Error('缺少计薪单 id')
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/payroll/monthly?id=${encodeURIComponent(id)}`), '读取计薪单详情')
  return toDetail(shell.rows ?? {})
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(服务端原句); 视图只经 submitWithToast 收口) ────

/** 批操作请求体薄预检 (组/年/月必填与值域以后端闸为准, 这里只挡空提交) */
function periodArgs(groupId: string, year: number, month: number): Record<string, unknown> {
  if (!groupId) throw new Error('请先选择薪资组')
  if (!(year >= MONTHLY_YEAR_MIN && year <= MONTHLY_YEAR_MAX)) throw new Error(`计薪年须在 ${MONTHLY_YEAR_MIN}~${MONTHLY_YEAR_MAX}`)
  if (!(month >= 1 && month <= 12)) throw new Error('计薪月须为 1~12')
  return { groupId, year, month }
}

/**
 * 整批计算 (引擎列由后端按计算类型算; 状态 1→2; 锁定单 SAL-1043 / 无单 SAL-1049 /
 * 考勤组当月未封账 SAL-1113; V292 起按封账快照补建, 顺序与前置全在服务端)
 */
export async function calculatePayrollMonthlies(groupId: string, year: number, month: number): Promise<PayrollMonthlyBatch> {
  assertApiOn(PAYROLL_API_ON, '薪酬月度计薪', '计算计薪单')
  const body = periodArgs(groupId, year, month)
  const view = unwrap(await post<Envelope<Record<string, unknown>>>('/payroll/monthly/calculate', body), '计算计薪单')
  await reloadPayrollMonthlies()
  return toBatch(view)
}

/** 整批确认锁定 (「已计算」→「已确认锁定」; 存在待计算单拒 SAL-1042 须先算齐、已含锁定单拒 SAL-1043) */
export async function confirmPayrollMonthlies(groupId: string, year: number, month: number): Promise<PayrollMonthlyBatch> {
  assertApiOn(PAYROLL_API_ON, '薪酬月度计薪', '确认锁定计薪单')
  const body = periodArgs(groupId, year, month)
  const view = unwrap(await post<Envelope<Record<string, unknown>>>('/payroll/monthly/confirm', body), '确认锁定计薪单')
  await reloadPayrollMonthlies()
  return toBatch(view)
}

/** 取消确认附加确认位 (工资条已发送月份: reason 必填 + notifyAck 必勾, 服务端同判) */
interface PayrollCancelConfirmInput {
  reason?: string
  notifyAck?: boolean
}

/**
 * 取消确认 (整批「已确认锁定」→「待计算」, 解锁后须重算再确认; 批内存在非锁定单拒 SAL-1051)。
 * V292: 当月已有发给本组员工的工资条时, 服务端要求 reason + notifyAck, 成功后通知相关员工。
 */
export async function cancelConfirmPayrollMonthlies(
  groupId: string, year: number, month: number, input: PayrollCancelConfirmInput = {},
): Promise<PayrollMonthlyBatch> {
  assertApiOn(PAYROLL_API_ON, '薪酬月度计薪', '取消确认计薪单')
  const body = {
    ...periodArgs(groupId, year, month),
    reason: input.reason?.trim() || undefined,
    notifyAck: input.notifyAck || undefined,
  }
  const view = unwrap(await post<Envelope<Record<string, unknown>>>('/payroll/monthly/cancel-confirm', body), '取消确认计薪单')
  await reloadPayrollMonthlies()
  return toBatch(view)
}

/**
 * 固定列人工改值 (仅待计算/已计算单可改; 锁定拒 SAL-1043、派生列拒 SAL-1045、非本单列拒 SAL-1046、
 * 负额/超限拒 SAL-1047 一律原句上屏); 改后单据回「待计算」强制重算。回显改后的单张详情。
 */
export async function editPayrollMonthlyValue(monthlyId: string, itemId: string, amount: number): Promise<PayrollMonthlyDetail> {
  assertApiOn(PAYROLL_API_ON, '薪酬月度计薪', '改计薪单列值')
  if (!monthlyId) throw new Error('缺少计薪单 id')
  if (!itemId) throw new Error('缺少工资项目 id')
  if (!Number.isFinite(amount) || amount < 0) throw new Error('金额须为非负数字')
  const view = unwrap(await post<Envelope<Record<string, unknown>>>('/payroll/monthly/edit-value', {
    monthlyId, itemId, amount,
  }), '改计薪单列值')
  await reloadPayrollMonthlies()
  return toDetail(view)
}
