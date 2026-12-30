// 工作汇报数据层 — GET /api/work-report (读键 report) + POST /api/work-report/submit|receiver-cfg (V203)
// + 白名单管理 (2026-12-24 工作汇报升个人中心一级菜单; 2026-12-25 部门汇报改为权限点+角色部门范围)
// 契约照后端实装 (com.jc.oa.report):
//   读: data = { rows, hiddenColumns, context?,
//               access?{canViewAll,canViewDept,canManageWhitelist,deptAll,deptIds} };
//       tab=mine(默认)/received 返回 rows[]; today 随行带 context; dept/all 返回分页壳 rows={total,page,size,rows[]}
//       (行带 departmentName 提交人当前档案部门); 旧 stats 全员统计随 D21 下线;
//       rows=null = 整键不发 (供应商基线), 前端保持现值不清空。
//   写: submit 回执 { row 形状 }; receiver-cfg / 白名单端点回 TRUE。
//       白名单管理面另有 GET /work-report/whitelist|whitelist-candidates。
//   周期/应交/提交率/可见范围全由服务端算好 —— 前端不比时间、不裁人 (部门范围在角色维护里配)。
// 轨口径照 task/approval 裁决 (红线 G): 只认真轨 —— mock 种子不做; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import type { AttachFile } from '@/biz/attach'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { queryServerFacets } from '@/data/tableFilterApi'
import { reqSeq } from '@/utils/reqSeq'
import { appParam, registerFallback } from '@/data/appParams'
import { BOOT_ERRORS, assertApiOn, bootErrorText, logHydrate, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓口径一致) */
export const REPORT_API_ON: boolean = domainOn('workreport')

const BOOT_TAG = 'workreport'

// ──── 视图码与页签 (红线 A3: 词面只住 data 层) ────

/** 视图码 (后端 ReportConstants.TAB_*, 即请求参数 tab; 旧 stats 随 D21 下线) */
export const REPORT_VIEWS = {
  mine: 'mine',
  received: 'received',
  today: 'today',
  dept: 'dept',
  all: 'all',
} as const

/** 工作汇报独立页二级签 key */
export type ReportSubKey = typeof REPORT_VIEWS.mine | typeof REPORT_VIEWS.received | typeof REPORT_VIEWS.dept | typeof REPORT_VIEWS.all

/** 二级签显示文案 (视图只消费, 词面住 data 层) */
export const REPORT_SUB_LABELS: Record<ReportSubKey, string> = {
  mine: '我的汇报',
  received: '我收到的汇报',
  dept: '部门汇报',
  all: '全员汇报',
}

/** 汇报对象上限 (后端 ReportProps oa.report.max-receivers 同值 = 代码默认; 配置覆盖经 /api/config 下发) */
export const REPORT_RECEIVER_MAX = 50
/** 附件个数上限 (后端 ReportProps oa.report.max-attachments 同值 = 代码默认) */
const REPORT_ATTACH_MAX = 10
registerFallback('report.maxReceivers', REPORT_RECEIVER_MAX)
registerFallback('report.maxAttachments', REPORT_ATTACH_MAX)

// ──── 行形状 (wire = 后端 WorkReportRowView; Long 键经全局 Jackson 序列化成字符串) ────

export interface ReceiverRef {
  id: string
  name: string
}

/** 附件元数据 (统一七键, at/by 服务端盖章, 行内快照展示; 后端行无 id 时读侧兜 path/name) */
export type WorkReportAttach = AttachFile

/** 工作汇报行 (列表/详情/写后回显同一形状) */
export interface WorkReportRow {
  id: string
  periodDate: string
  reporterName: string
  today: string
  plan: string
  others: string
  receivers: ReceiverRef[]
  attachments: WorkReportAttach[]
  updatedAt: string
  /** 提交人当前员工档案所属部门 (部门/全员视图部门列; 其余视图空串) */
  departmentName: string
}

/** 填报上下文卡 (tab=today 随行; 窗口三字段 = V287 日报结算口径, 服务端单源) */
interface ReportContext {
  periodText: string
  periodRange: string
  submitted: boolean
  /** 窗口当前开着的那一篇应交日 (yyyy-MM-dd; 非应交日为空) */
  dueDateText: string
  /** 截止时间 (「MM-dd 09:30」形; 非应交日为空) */
  deadlineText: string
  /** 进行中 / 补交中 / 已交 / 非应交日 */
  windowState: string
  receiverCfg: ReceiverRef[]
  /** 保存的默认名单中存在失效对象 (服务端已剔除, 两端提示重新选择) */
  receiverCfgStale: boolean
}

/** 会话在汇报域的能力旗标 (服务端单源; 全员/部门签与管理按钮据此显隐) */
export interface WorkReportAccess {
  canViewAll: boolean
  canViewDept: boolean
  canManageWhitelist: boolean
  /** admin 部门汇报视为全部部门 */
  deptAll: boolean
  /** 当前角色有效部门范围根节点 id (父继承 ∪ 自选; 未持点为 empty) */
  deptIds: string[]
}

export const REPORT_ACCESS = reactive<WorkReportAccess>({
  canViewAll: false,
  canViewDept: false,
  canManageWhitelist: false,
  deptAll: false,
  deptIds: [],
})

function syncAccess(raw: unknown): void {
  if (raw == null || typeof raw !== 'object') return
  const row = raw as Record<string, unknown>
  REPORT_ACCESS.canViewAll = row.canViewAll === true
  REPORT_ACCESS.canViewDept = row.canViewDept === true
  REPORT_ACCESS.canManageWhitelist = row.canManageWhitelist === true
  REPORT_ACCESS.deptAll = row.deptAll === true
  REPORT_ACCESS.deptIds = (Array.isArray(row.deptIds) ? row.deptIds : []).map((v) => String(v))
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

const receiversOf = (raw: unknown): ReceiverRef[] =>
  (Array.isArray(raw) ? raw : []).map((r) => ({
    id: text((r as Record<string, unknown>).id),
    name: text((r as Record<string, unknown>).name),
  })).filter((r) => r.id)

const attachOf = (raw: unknown): WorkReportAttach[] =>
  (Array.isArray(raw) ? raw : []).map((r) => {
    const row = r as Record<string, unknown>
    const name = text(row.name)
    const path = text(row.path)
    return {
      id: text(row.id) || path || name,
      name, size: num(row.size), type: text(row.type),
      path, at: text(row.at), by: text(row.by),
    }
  }).filter((a) => a.path)

/** 后端行 → 前端行 (逐键归一; 数组键非数组退化 []) */
export function reportRowOf(raw: Record<string, unknown>): WorkReportRow {
  return {
    id: text(raw.id),
    periodDate: text(raw.periodDate),
    reporterName: text(raw.reporterName),
    today: text(raw.today),
    plan: text(raw.plan),
    others: text(raw.others),
    receivers: receiversOf(raw.receivers),
    attachments: attachOf(raw.attachments),
    updatedAt: text(raw.updatedAt),
    departmentName: text(raw.departmentName),
  }
}

// ──── 读轨: 多视图各自一份台账 (页签间互不覆盖, 露面重拉) ────

/** 空行 (填报页无当期提交时的兜底形状) */
export function emptyReportRow(): WorkReportRow {
  return { id: '', periodDate: '', reporterName: '', today: '', plan: '', others: '', receivers: [], attachments: [], updatedAt: '', departmentName: '' }
}

/** reactive 包一层: 换水原地赋值不换引用 (task/kbfiles 同款惯例) */
export const TODAY = reactive<{ present: boolean, row: WorkReportRow }>({ present: false, row: emptyReportRow() })
export const REPORT_CONTEXT = reactive<ReportContext>({
  periodText: '', periodRange: '', submitted: false,
  dueDateText: '', deadlineText: '', windowState: '', receiverCfg: [], receiverCfgStale: false,
})
export const MY_REPORTS = reactive<WorkReportRow[]>([])
export const RECEIVED_REPORTS = reactive<WorkReportRow[]>([])

/** 全员/部门视图服务端分页台账 */
interface WorkReportPageState {
  total: number
  page: number
  size: number
  rows: WorkReportRow[]
  hiddenColumns: string[]
}

const emptyPage = (): WorkReportPageState => ({ total: 0, page: 1, size: 20, rows: [], hiddenColumns: [] })
export const DEPT_REPORTS = reactive<WorkReportPageState>(emptyPage())
export const ALL_REPORTS = reactive<WorkReportPageState>(emptyPage())

const listFor = (tab: string): WorkReportRow[] =>
  tab === REPORT_VIEWS.received ? RECEIVED_REPORTS : MY_REPORTS

function contextOf(raw: Record<string, unknown> | null | undefined): void {
  REPORT_CONTEXT.periodText = text(raw?.periodText)
  REPORT_CONTEXT.periodRange = text(raw?.periodRange)
  REPORT_CONTEXT.submitted = raw?.submitted === true
  REPORT_CONTEXT.dueDateText = text(raw?.dueDateText)
  REPORT_CONTEXT.deadlineText = text(raw?.deadlineText)
  REPORT_CONTEXT.windowState = text(raw?.windowState)
  REPORT_CONTEXT.receiverCfg = receiversOf(raw?.receiverCfg)
  REPORT_CONTEXT.receiverCfgStale = raw?.receiverCfgStale === true
}

/**
 * 拉列表 (mine/received; 失败挂 BOOT_ERRORS 由 DataLoadBanner 显式警示 + 重试, 不回落假数据 —— D2)。
 * rows=null (供应商基线) 保持现值不清空; [] 合法真空态照常清空。迟到响应丢弃 (切页签防旧盖新)。
 */
const listSeq = reqSeq()

export async function loadReportList(tab: string): Promise<void> {
  if (!REPORT_API_ON) return
  const seq = listSeq.next()
  try {
    const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null, access?: unknown }>>(
      `/work-report?tab=${encodeURIComponent(tab)}`), '读取工作汇报')
    if (!listSeq.isLatest(seq)) return
    syncAccess(shell.access)
    const rows = listFor(tab)
    if (!shell.rows) return
    rows.splice(0, rows.length, ...shell.rows.map(reportRowOf))
    delete BOOT_ERRORS[BOOT_TAG]
  } catch (e) {
    if (!listSeq.isLatest(seq)) return
    BOOT_ERRORS[BOOT_TAG] = bootErrorText(e)
    logHydrate(BOOT_TAG, e)
  }
}

/**
 * 拉填报上下文 (当前周期行 + 记住的默认汇报对象; 页签露面即拉 —— D4③)。
 * 独立序号池: 进页与列表 Promise.all 并发两支 (2026-11-04 抽屉化), 共 listSeq 会把
 * 先返回的 today 回灌当「迟到响应」丢弃 (周期文案恒「—」) —— today 是正交数据面, 不吃
 * 「切页签防旧盖新」的互斥语义。
 */
const todaySeq = reqSeq()

export async function loadReportToday(): Promise<void> {
  if (!REPORT_API_ON) return
  const seq = todaySeq.next()
  try {
    const shell = unwrap(await get<Envelope<{
      rows?: Record<string, unknown>[] | null
      context?: Record<string, unknown> | null
      access?: unknown
    }>>('/work-report?tab=today'), '读取填报上下文')
    if (!todaySeq.isLatest(seq)) return
    syncAccess(shell.access)
    if (!shell.rows) return
    contextOf(shell.context)
    const row = shell.rows.length ? reportRowOf(shell.rows[0] as Record<string, unknown>) : null
    TODAY.present = row != null
    TODAY.row = row ?? emptyReportRow()
    delete BOOT_ERRORS[BOOT_TAG]
  } catch (e) {
    if (!todaySeq.isLatest(seq)) return
    BOOT_ERRORS[BOOT_TAG] = bootErrorText(e)
    logHydrate(BOOT_TAG, e)
  }
}

/** 全员/部门视图查询入参 */
interface ReportPageQuery {
  tab: typeof REPORT_VIEWS.dept | typeof REPORT_VIEWS.all
  startDate?: string
  endDate?: string
  keyword: string
  /** 按部门筛选所选部门节点 id (空 = 全部部门; 选中即含下级子树) */
  departmentId?: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

const pageSeq = reqSeq()

function pageTarget(tab: string): WorkReportPageState {
  return tab === REPORT_VIEWS.all ? ALL_REPORTS : DEPT_REPORTS
}

function fillPage(target: WorkReportPageState, shell: Record<string, unknown>, q: ReportPageQuery): void {
  const raw = (shell.rows ?? {}) as Record<string, unknown>
  const rawRows = Array.isArray(raw.rows) ? raw.rows as Record<string, unknown>[] : []
  const hc = (shell.hiddenColumns ?? {}) as Record<string, unknown>
  target.rows.splice(0, target.rows.length, ...rawRows.map(reportRowOf))
  target.total = num(raw.total)
  target.page = num(raw.page) || q.page
  target.size = num(raw.size) || q.size
  target.hiddenColumns = Array.isArray(hc.report) ? hc.report.map(String) : []
}

/**
 * 拉全员/部门分页视图 (服务端筛选 + 分页): 失败挂 BOOT_ERRORS 显式警示, 迟到响应丢弃;
 * 成功同时回灌 access (管理点/授权变化需刷新页面快照时随请求更新)。
 */
export async function loadReportPage(q: ReportPageQuery): Promise<void> {
  if (!REPORT_API_ON) return
  const seq = pageSeq.next()
  const params = new URLSearchParams({ tab: q.tab, page: String(q.page), size: String(q.size) })
  if (q.startDate?.trim()) params.set('startDate', q.startDate.trim())
  if (q.endDate?.trim()) params.set('endDate', q.endDate.trim())
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  if (q.departmentId?.trim()) params.set('departmentId', q.departmentId.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  try {
    const shell = unwrap(await get<Envelope<Record<string, unknown>>>(
      `/work-report?${params.toString()}`), '读取工作汇报')
    if (!pageSeq.isLatest(seq)) return
    syncAccess(shell.access)
    if (!shell.rows) return
    fillPage(pageTarget(q.tab), shell, q)
    delete BOOT_ERRORS[BOOT_TAG]
  } catch (e) {
    if (!pageSeq.isLatest(seq)) return
    BOOT_ERRORS[BOOT_TAG] = bootErrorText(e)
    logHydrate(BOOT_TAG, e)
  }
}

/** 工作汇报部门/全员列表列交叉分面查询 (GET /api/work-report/facets) */
export function queryReportFacets(
  extra: { tab: typeof REPORT_VIEWS.dept | typeof REPORT_VIEWS.all, keyword?: string },
  colKey: string,
  keyword: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets(
    '/work-report/facets',
    colKey,
    keyword,
    activeFilters,
    { tab: extra.tab, keyword: extra.keyword?.trim() || undefined },
    { actionLabel: '读取工作汇报列筛选项' },
  )
}

// ──── 管理面 (白名单; 2026-12-24) ────

/** 白名单行 (服务端 WorkReportWhitelistRowView) */
interface WhitelistRow {
  employeeId: string
  employeeName: string
  reason: string
  operatorName: string
  createdAt: string
}

/** 白名单候选员工行 */
export interface WhitelistCandidate {
  employeeId: string
  empNo: string
  empName: string
  deptName: string
}

export const WHITELIST_ROWS = reactive<WhitelistRow[]>([])
export const WHITELIST_CANDIDATES = reactive<WhitelistCandidate[]>([])

const whitelistRowOf = (r: Record<string, unknown>): WhitelistRow => ({
  employeeId: text(r.employeeId),
  employeeName: text(r.employeeName),
  reason: text(r.reason),
  operatorName: text(r.operatorName),
  createdAt: text(r.createdAt),
})

const whitelistCandidateOf = (r: Record<string, unknown>): WhitelistCandidate => ({
  employeeId: text(r.employeeId),
  empNo: text(r.empNo),
  empName: text(r.empName),
  deptName: text(r.deptName),
})

const whitelistRowsSeq = reqSeq()
const whitelistCandSeq = reqSeq()

export async function loadWhitelistRows(): Promise<void> {
  if (!REPORT_API_ON) return
  const seq = whitelistRowsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
    '/work-report/whitelist'), '读取白名单')
  if (!whitelistRowsSeq.isLatest(seq)) return
  const rows = Array.isArray(shell.rows) ? shell.rows : []
  WHITELIST_ROWS.splice(0, WHITELIST_ROWS.length, ...rows.map(whitelistRowOf))
}

export async function searchWhitelistCandidates(keyword: string): Promise<void> {
  if (!REPORT_API_ON) return
  const seq = whitelistCandSeq.next()
  const kw = keyword.trim()
  const qs = kw ? `?keyword=${encodeURIComponent(kw)}` : ''
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
    `/work-report/whitelist-candidates${qs}`), '搜索候选员工')
  if (!whitelistCandSeq.isLatest(seq)) return
  const rows = Array.isArray(shell.rows) ? shell.rows : []
  WHITELIST_CANDIDATES.splice(0, WHITELIST_CANDIDATES.length, ...rows.map(whitelistCandidateOf))
}

export async function addWhitelistEmployee(employeeId: string, reason: string): Promise<void> {
  assertApiOn(REPORT_API_ON, '工作汇报', '加入白名单')
  await writeCall('/work-report/whitelist/add', { employeeId, reason }, '加入白名单')
}

export async function removeWhitelistEmployee(employeeId: string): Promise<void> {
  assertApiOn(REPORT_API_ON, '工作汇报', '移出白名单')
  await writeCall('/work-report/whitelist/remove', { employeeId }, '移出白名单')
}

// ──── 写轨 (A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

async function writeCall<T>(path: string, body: unknown, action: string): Promise<T> {
  const env = await post<Envelope<T>>(path, body)
  unwrapVoid(env, action)
  return env.data as T
}

/** 提交表单 (receivers = sys_user.id 串列表; attachments = 已传元数据, at/by 服务端盖) */
export interface WorkReportSubmitInput {
  today: string
  plan: string
  others: string
  attachments: { name: string, size: number, type: string, path: string }[]
  receiverIds: string[]
}

/**
 * 提交: 前端只拦「今日工作必填 / 汇报对象空与超上限」三句人话 (与后端 REPORT-1001/1003/1004
 * 同口径), 其余值域 (长度 2000/附件 10/对象停用) 吃后端原句。没有日期参数 —— 只能交当前周期。
 */
export async function submitWorkReport(input: WorkReportSubmitInput): Promise<void> {
  assertApiOn(REPORT_API_ON, '工作汇报', '提交工作汇报')
  const today = input.today.trim()
  if (!today) throw new Error('今日工作不能为空')
  const receiverIds = [...new Set(input.receiverIds.map((s) => s.trim()).filter(Boolean))]
  if (!receiverIds.length) throw new Error('请至少选择一个汇报对象')
  if (receiverIds.length > appParam('report.maxReceivers')) {
    throw new Error(`汇报对象最多 ${appParam('report.maxReceivers')} 人`)
  }
  await writeCall('/work-report/submit', {
    today,
    plan: input.plan.trim(),
    others: input.others.trim(),
    attachments: input.attachments,
    receiverIds,
  }, '提交工作汇报')
}

/** 保存默认汇报对象 (提交时记住, 下次默认带出) */
export async function saveReportReceiverCfg(receiverIds: string[]): Promise<void> {
  assertApiOn(REPORT_API_ON, '工作汇报', '保存汇报对象配置')
  const ids = [...new Set(receiverIds.map((s) => s.trim()).filter(Boolean))]
  if (!ids.length) throw new Error('请至少选择一个汇报对象')
  await writeCall('/work-report/receiver-cfg', { receiverIds: ids }, '保存汇报对象配置')
}

// ──── 纯展示函数 (可测面) ────

/** 窗口状态徽标色档 (E5/A3b: 取色单源 data 层; 组件只注入函数) */
export function windowStateBadgeClass(state: string): string {
  if (state === '已交') return 'badge up ml-1'
  if (state === '补交中') return 'badge warn ml-1'
  return 'badge mute ml-1'
}

/** 附件展示名 (名称 + 可读大小) */
export function attachSizeText(size: number): string {
  if (size >= 1024 * 1024) return `${(size / 1024 / 1024).toFixed(1)}MB`
  if (size >= 1024) return `${Math.round(size / 1024)}KB`
  return `${size}B`
}