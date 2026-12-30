// 审批域·三列表读端点与展示派生数据层 (刀D1 自 approval.ts 拆出, 纯搬移零行为变化)
// 覆盖: 单据状态码与筛选词 + 三列表/候选人响应式台账 + 行归一化 (toRow/toStep/toHandledRow,
//   附件 JSON 原文折结构态) + 读端点 (todo/mine/handled/detail/candidates) +
//   换水单飞 boot + 展示派生 (徽标/状态词/半日档/日期区间/时长文案/抄送行判定)。
// 写动作与流程定义读留 hub approval.ts (APPROVAL_API_ON 下沉 approvalShared); 台账轨迹节点
//   种子码吃 approvalFlowShape.STEP_NODE_KINDS (单向)。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { makeBoot, stringsOf, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { queryServerFacets } from '@/data/tableFilterApi'
import {
  appendTableFilterParams,
  type ColumnFilterMap,
  type FacetResult,
  type TableSortState,
} from '@/biz/tableFilter'
import { APPROVAL_API_ON } from './approvalShared'
import { STEP_NODE_KINDS } from './approvalFlowShape'
import { loadCustomTypes } from './approvalCustom'
import type {
  ApprovalAttachFile, ApprovalDetail, ApprovalHandledRow, ApprovalPage,
  ApprovalRow, ApprovalStepRow, ApprovalUserOption,
} from './approval'

/** 单据状态码 (ApprovalStatusEnum: 1 审批中 2 已通过 3 已驳回 4 已撤销) */
export const APPROVAL_STATES = {
  running: 1,
  approved: 2,
  rejected: 3,
  cancelled: 4,
} as const

/** 状态筛选选项 (我发起的 tab 下拉; 文案与后端 statusText 同词) */
export const STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: APPROVAL_STATES.running, label: '审批中' },
  { code: APPROVAL_STATES.approved, label: '已通过' },
  { code: APPROVAL_STATES.rejected, label: '已驳回' },
  { code: APPROVAL_STATES.cancelled, label: '已撤销' },
]

/** 动作筛选选项 (已处理表头字典展示) */
export const ACTION_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 2, label: '已同意' },
  { code: 3, label: '已驳回' },
]

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

export const APPROVAL_TODO = reactive<ApprovalPage & { hiddenColumns: string[] }>({
  rows: [], total: 0, page: 1, size: 20, hiddenColumns: [],
})
export const APPROVAL_MINE = reactive<{
  rows: ApprovalRow[]; total: number; page: number; size: number; hiddenColumns: string[]
}>({
  rows: [], total: 0, page: 1, size: 20, hiddenColumns: [],
})
export const APPROVAL_HANDLED = reactive<{
  rows: ApprovalHandledRow[]; total: number; page: number; size: number; hiddenColumns: string[]
}>({
  rows: [], total: 0, page: 1, size: 20, hiddenColumns: [],
})
/** 审批人候选全集 (V162 端点登录即可读; 台账 = 启用子集。2026-11-08 行扩后兼作 biz 选人
 *  单源 —— approverPersons/supplierPersons 换源于此, SYS_ACCOUNTS 账号表借道退役:
 *  账号表水合走 /sysadmin/users admin 权限点, 非 admin 403 结构性断水, PM 助理断水同构病) */
export const APPROVAL_USERS = reactive<ApprovalUserOption[]>([])
export const APPROVAL_USERS_ERROR = reactive<{ text: string }>({ text: '' })

// 写成功后按「最近一次查询」重拉三列表 + 计数 —— 模块级记三笔, 视图不必把 query 穿透写函数
// (刀4 列表筛选: 三笔统一 { formType, status, kw, page, size } 形状, 空串 = 未筛)
let lastMine: ListQuery = { formType: '', status: '', kw: '', page: 1, size: 20 }
let lastTodo: ListQuery = { formType: '', status: '', kw: '', page: 1, size: 20 }
let lastHandled: ListQuery = { formType: '', status: '', kw: '', page: 1, size: 20 }

/** 三列表分页查询形状 (formType/status/kw 可选筛 + 表头筛选/单列排序; all = admin 全局范围) */
interface ListQuery {
  formType?: string
  status?: string
  kw?: string
  page: number
  size: number
  /** true = /approval/mine 走管理员全局视角 (全部人员; 非 admin 后端拒 APR-1147) */
  all?: boolean
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

// ──── 行归一化 (照 org/personnel 先例: 后端行按 unknown 收, 逐键落形状, 缺键出空串/null) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function numOpt(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function intOr(v: unknown, fallback: number): number {
  return numOpt(v) ?? fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toRow(r: Record<string, unknown>): ApprovalRow {
  return {
    id: text(r.id),
    formType: intOr(r.formType, 0),
    formTypeText: text(r.formTypeText),
    status: intOr(r.status, APPROVAL_STATES.running),
    statusText: text(r.statusText),
    applicantUserId: text(r.applicantUserId),
    applicantName: text(r.applicantName),
    reason: text(r.reason),
    startDate: text(r.startDate),
    endDate: text(r.endDate),
    // 请假扩展三列 (V117; 重提预填消费, 非请假型为 null)
    leaveType: numOpt(r.leaveType),
    startSlot: numOpt(r.startSlot),
    endSlot: numOpt(r.endSlot),
    // 加班/公出 (及事假小时制) 单据 ext 时刻展平原样, 其余型 null → 空串 (工资考勤全链刀② C1)
    startTime: text(r.startTime),
    endTime: text(r.endTime),
    undoReason: text(r.undoReason),
    createdAt: text(r.createdAt),
    ccUserIds: (listOf<unknown>(r.ccUserIds) ?? []).map((v) => text(v)),
    ext: text(r.ext),
    durationHours: numOpt(r.durationHours),
    routeId: text(r.routeId) || null,
    amount: numOpt(r.amount),
    attachments: (listOf<Record<string, unknown>>(safeParse(r.attachments)) ?? []).map(toAttach),
  }
}

/** 附件 JSON 原文 → 结构态 (脏值/空串折空数组; 后端 JSONB 列以原文下发) */
function safeParse(raw: unknown): unknown {
  const s = text(raw)
  if (!s) return []
  try {
    return JSON.parse(s)
  } catch {
    return []
  }
}

function toAttach(r: Record<string, unknown>): ApprovalAttachFile {
  return {
    id: text(r.id),
    name: text(r.name),
    size: Number(r.size) || 0,
    type: text(r.type),
    at: text(r.at),
    by: text(r.by),
    path: text(r.path),
  }
}

function toStep(r: Record<string, unknown>): ApprovalStepRow {
  return {
    id: text(r.id),
    seq: intOr(r.seq, 0),
    approverUserId: text(r.approverUserId),
    approverName: text(r.approverName),
    action: numOpt(r.action),
    actionText: text(r.actionText),
    comment: text(r.comment),
    actedAt: text(r.actedAt),
    nodeKind: intOr(r.nodeKind, STEP_NODE_KINDS.approver),
    signModeText: text(r.signModeText),
  }
}

function toHandledRow(r: Record<string, unknown>): ApprovalHandledRow {
  const form = r.form as Record<string, unknown> | null | undefined
  return {
    form: form ? toRow(form) : toRow({}),
    action: numOpt(r.action),
    actionText: text(r.actionText),
    comment: text(r.comment),
    actedAt: text(r.actedAt),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 视图写反馈走 submitWithToast) ────

/** 筛选参拼 query 串 (空串槽不出参 = 未筛; 兼容既有 formType/status/kw + 表头筛选排序) */
function filterParams(q: ListQuery): string {
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.formType) params.set('formType', q.formType)
  if (q.status) params.set('status', q.status)
  if (q.kw?.trim()) params.set('kw', q.kw.trim())
  if (q.all) params.set('all', 'true')
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  return String(params)
}

/** 待我审批分页 (会话即当前处理人, 后端按指针谓词隔离; 支持表头筛选与三态排序) */
const todoPageSeq = reqSeq()

export async function loadTodoPage(q: ListQuery): Promise<void> {
  lastTodo = { ...q }
  const my = todoPageSeq.next()
  const shell = unwrap(await get<Envelope<{
    rows?: Record<string, unknown>; hiddenColumns?: Record<string, string[]>
  }>>(`/approval/todo?${filterParams(q)}`), '读取待我审批')
  if (!todoPageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  APPROVAL_TODO.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toRow)
  APPROVAL_TODO.total = intOr(pageShell.total, 0)
  APPROVAL_TODO.page = intOr(pageShell.page, q.page)
  APPROVAL_TODO.size = intOr(pageShell.size, q.size)
  APPROVAL_TODO.hiddenColumns = stringsOf((shell.hiddenColumns ?? {}).approvalTodo)
}

/** 我发起的分页 (支持表头筛选与三态排序; all=true 为管理员全局视角) */
const minePageSeq = reqSeq()

export async function loadMinePage(q: ListQuery): Promise<void> {
  lastMine = { ...q }
  const my = minePageSeq.next()
  const shell = unwrap(await get<Envelope<{
    rows?: Record<string, unknown>; hiddenColumns?: Record<string, string[]>
  }>>(`/approval/mine?${filterParams(q)}`), '读取我发起的审批')
  if (!minePageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  APPROVAL_MINE.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toRow)
  APPROVAL_MINE.total = intOr(pageShell.total, 0)
  APPROVAL_MINE.page = intOr(pageShell.page, q.page)
  APPROVAL_MINE.size = intOr(pageShell.size, q.size)
  APPROVAL_MINE.hiddenColumns = stringsOf((shell.hiddenColumns ?? {}).approvalMine)
}

/** 已处理分页 (我动作过的节点一节点一行, 支持表头筛选与三态排序) */
const handledPageSeq = reqSeq()

export async function loadHandledPage(q: ListQuery): Promise<void> {
  lastHandled = { ...q }
  const my = handledPageSeq.next()
  const shell = unwrap(await get<Envelope<{
    rows?: Record<string, unknown>; hiddenColumns?: Record<string, string[]>
  }>>(`/approval/handled?${filterParams(q)}`), '读取已处理')
  if (!handledPageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  APPROVAL_HANDLED.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toHandledRow)
  APPROVAL_HANDLED.total = intOr(pageShell.total, 0)
  APPROVAL_HANDLED.page = intOr(pageShell.page, q.page)
  APPROVAL_HANDLED.size = intOr(pageShell.size, q.size)
  APPROVAL_HANDLED.hiddenColumns = stringsOf((shell.hiddenColumns ?? {}).approvalHandled)
}

/** 懒加载「待我审批」列交叉分面候选项（严格按审批人隔离范围聚合） */
export async function queryApprovalTodoFacets(
  filter: { kw?: string }, colKey: string, keyword: string, activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/approval/todo/facets', colKey, keyword, activeFilters,
    { kw: filter.kw?.trim() }, { actionLabel: '读取待办列筛选项' })
}

/** 懒加载「我发起的」列交叉分面候选项（all=true 时校验 admin 并按全局范围聚合） */
export async function queryApprovalMineFacets(
  filter: { kw?: string; all?: boolean }, colKey: string, keyword: string, activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/approval/mine/facets', colKey, keyword, activeFilters,
    { kw: filter.kw?.trim(), all: filter.all ? 'true' : undefined },
    { actionLabel: '读取我发起列筛选项' })
}

/** 懒加载「已处理」列交叉分面候选项（严格按已动作审批人隔离范围聚合） */
export async function queryApprovalHandledFacets(
  filter: { kw?: string }, colKey: string, keyword: string, activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/approval/handled/facets', colKey, keyword, activeFilters,
    { kw: filter.kw?.trim() }, { actionLabel: '读取已处理列筛选项' })
}

/** 单据详情 (单据 + 审批链轨迹 seq 升序); 非相关人被拒 APR-1060 原句折 Error 上屏 */
export async function fetchApprovalDetail(id: string): Promise<ApprovalDetail> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/approval/detail?id=${encodeURIComponent(id)}`), '读取审批详情')
  const view = shell.rows ?? {}
  return {
    form: toRow((view.form ?? {}) as Record<string, unknown>),
    steps: (listOf<Record<string, unknown>>(view.steps) ?? []).map(toStep),
  }
}

/**
 * 审批人候选下拉 (V162: GET /api/approval/candidates, 登录即可读)。
 * 旧轨「借 /sysadmin/users (admin 权限点), 非 admin 403 后按用户 id 手动添加」随候选
 * 读键上线退役; 现在只剩网络级失败, 信号落 APPROVAL_USERS_ERROR, 旧名单留原地兜底。
 */
const usersSeq = reqSeq()

export async function loadApprovalUsers(): Promise<void> {
  const my = usersSeq.next()
  try {
    const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
      '/approval/candidates'), '读取审批人候选')
    if (!usersSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
    APPROVAL_USERS.splice(0, APPROVAL_USERS.length, ...(shell.rows ?? [])
      .filter((u) => u.enabled !== false)
      .map((u) => ({
        id: text(u.id),
        name: text(u.displayName),
        username: text(u.username),
        role: text(u.role),
        roleName: text(u.roleName),
        type: text(u.type) || 'internal',
        supplierId: u.supplierId == null ? null : text(u.supplierId),
      })))
    APPROVAL_USERS_ERROR.text = ''
  } catch (e) {
    if (!usersSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    APPROVAL_USERS_ERROR.text = e instanceof Error ? e.message : '读取审批人候选失败'
  }
}

// ──── 换水与写后重拉 ────

async function loadAllLists(): Promise<void> {
  await Promise.all([
    loadTodoPage(lastTodo),
    loadMinePage(lastMine),
    loadHandledPage(lastHandled),
    loadCustomTypes(),
  ])
}

/** 换水单飞 (helpers.makeBoot): 三列表一起灌; 失败显式挂 BOOT_ERRORS, 不回落种子 */
const approvalBoot = makeBoot(APPROVAL_API_ON, loadAllLists, 'approval')
export const ensureApprovalBoot = approvalBoot.boot

/** 写成功后统一重拉 (三列表按最近 query) */
export async function refreshAfterWrite(): Promise<void> {
  await loadAllLists()
}

// ──── 展示派生辅助 (标签/单源判定留 data 层, 视图不重复造) ────

/** 动作码 → 徽标色档 (内嵌 badge 可用 *-soft, 红线 E4 只禁浮层); 文案一律吃后端 actionText */
export function actionBadge(action: number | null): string {
  if (action === null) return 'mute'
  return action === 2 ? 'up' : action === 3 ? 'down' : 'mute'
}

/** 动作码 → 文案 (表头筛选字典标签单源) */
export function approvalActionLabel(value: string): string {
  const code = Number(value)
  return ACTION_OPTIONS.find((o) => o.code === code)?.label ?? value
}

/** 审批状态码 → 文案 (人事单据审批状态列共用; 未知码折空串) */
export function approvalStatusText(code: number | null): string {
  if (code === null) return ''
  return STATUS_OPTIONS.find((o) => o.code === code)?.label ?? ''
}

/** 状态码 → 表头筛选字典标签 */
export function approvalStatusLabel(value: string): string {
  const code = Number(value)
  return STATUS_OPTIONS.find((o) => o.code === code)?.label ?? value
}

/** 状态码 → 徽标色档 (1 审批中 warn / 2 通过 up / 3 驳回 down / 4 撤销 mute) */
export function statusBadge(code: number): string {
  if (code === APPROVAL_STATES.approved) return 'up'
  if (code === APPROVAL_STATES.rejected) return 'down'
  if (code === APPROVAL_STATES.running) return 'warn'
  return 'mute'
}

/** 半日档词面 (V117 请假扩展; 1 上午 / 2 下午 / null = 全天) */
export function slotText(v: number | null): string {
  return v === 1 ? '上午' : v === 2 ? '下午' : '全天'
}

/** 日期区间摘要 (公出止日空 = 单日, 列表/详情共用一份拼法; 请假半日档有归因时同步缀词面,
 * 单日同档只出一次 —— 2026-11-07 起止时段同步刀, 审批详情「没有起始时间」即此处) */
export function dateRangeText(
  row: Pick<ApprovalRow, 'startDate' | 'endDate' | 'startSlot' | 'endSlot'>,
): string {
  if (!row.startDate) return '—'
  const span = row.endDate && row.endDate !== row.startDate ? `${row.startDate} ~ ${row.endDate}` : row.startDate
  if (row.startSlot === null && row.endSlot === null) return span
  if (row.startSlot === row.endSlot) return `${span} (${slotText(row.startSlot)})`
  return `${span} (${slotText(row.startSlot)}~${slotText(row.endSlot)})`
}

/** 时长 → 「X 小时」文案 (V145 durationHours 一位小数; 补卡/调班 null 折空串 = 不出该栏) */
export function durationHoursText(hours: number | null): string {
  return hours === null ? '' : `${hours} 小时`
}

/** 外出时长 → 「X.X 小时」/ 两端时刻不齐「—」(公出只读展示行; 计算单源 outingDurationHours) */
export function outingDurationText(hours: number | null): string {
  return hours === null ? '—' : `${hours.toFixed(1)} 小时`
}

/** 轨迹节点是否抄送行 (nodeKind 2; 灰显、不出动作徽标) */
export function isCcStep(step: Pick<ApprovalStepRow, 'nodeKind'>): boolean {
  return step.nodeKind === STEP_NODE_KINDS.cc
}
