// 任务中心数据层 — GET /api/tasks (读键 task) + POST /api/task/dispatch|edit|complete|retract (V188/V189)
// 契约照后端实装 (com.jc.oa.task):
//   读: data = { rows[], hiddenColumns, counts{pending,dueSoon,overdue} }; 三视图由 tab 一个参数表达
//       (recv 默认 / init / all), all 需功能点 act:task.manage (无点 TASK-1015); rows=null = 整键不发
//       (供应商基线), 此时 counts 也随 null, 前端保持现值不清空 (OPT-18 口径)。
//   写: 统一回执 { rows[] } = 写后受影响行 (下发=N 行 / 完成·编辑=1 行 / 整批撤回=该批全部行);
//       HTTP 恒 200, 业务失败走信封 code (TASK-1xxx), 本层折成 Error(后端原句), 文案单源在后端。
//   逾期/临期/self/批内进度/提醒文案全部由服务端算好随行下发 —— 前端不拿 dueAt 比时间 (时区与
//   「只填日期按 23:59」口径只在服务端一处), 只按布尔上色。
// 轨口径照 approval/org 裁决 (红线 G): 只认真轨 —— mock 种子不做; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { appParam, registerFallback } from '@/data/appParams'
import { BOOT_ERRORS, assertApiOn, bootErrorText, logHydrate, trimText, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { dateTimeLocalOf, dateTimeTextOf } from '@/utils/format'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓 C7 口径一致) */
const TASK_API_ON: boolean = domainOn('task')

const BOOT_TAG = 'task'

// ──── 枚举与视图常量 (红线 A3: 状态/紧急度/单位词面只住 data 层) ────

/** 三持久态码 (后端 TaskStatusEnum: 1 进行中 / 2 已完成 / 3 已撤回; 逾期不落库) */
export const TASK_STATES = {
  running: 1,
  done: 2,
  retracted: 3,
} as const

/** 三视图码 (后端 TaskConstants.TAB_*) */
export const TASK_VIEWS = {
  recv: 'recv',
  init: 'init',
  all: 'all',
} as const

/** 页内三个页签: key 即请求参数 tab (A3 收编; 视图只渲染 label) */
export const TASK_TABS: readonly { key: string, label: string }[] = [
  { key: TASK_VIEWS.recv, label: '我收到的' },
  { key: TASK_VIEWS.init, label: '我发起的' },
  { key: TASK_VIEWS.all, label: '全部任务' },
]

/** 状态筛选项 (码值照后端; 空串 = 不筛) */
export const TASK_STATUS_OPTIONS: readonly { code: number, label: string }[] = [
  { code: TASK_STATES.running, label: '进行中' },
  { code: TASK_STATES.done, label: '已完成' },
  { code: TASK_STATES.retracted, label: '已撤回' },
]

/** 紧急程度三档: 只管颜色与排序, 不参与提醒计算 (tone = 设计令牌类后缀) */
export const TASK_PRIORITY_OPTIONS: readonly { code: number, label: string, tone: string }[] = [
  { code: 1, label: '普通', tone: '' },
  { code: 2, label: '重要', tone: 'warn' },
  { code: 3, label: '紧急', tone: 'down' },
]

/** 提醒规则位置 (1 截止前 / 2 截止后) */
export const TASK_REMINDER_POSITIONS: readonly { code: number, label: string }[] = [
  { code: 1, label: '截止前' },
  { code: 2, label: '截止后' },
]

/** 提醒规则单位 (1 分钟 / 2 小时 / 3 天) */
export const TASK_REMINDER_UNITS: readonly { code: number, label: string }[] = [
  { code: 1, label: '分钟' },
  { code: 2, label: '小时' },
  { code: 3, label: '天' },
]

/**
 * 下发/编辑表单的一条提醒规则 (值域闸在后端 TASK-1014)。position/unit 来自 <select> 恒为串;
 * value 绑在 <input type="number"> 上 —— Vue 对 number 输入的 v-model 会把用户改过的值自动转成数字
 * (没改过的预填值仍是串), 所以是 string | number, 上传前经 reminderInputsOf 统一归成串。
 * (2026-10-31 槽 1 走查抓到: 改过数量再下发/保存, 对数字 .trim() 直接炸「r.value.trim is not a function」)
 */
export interface TaskReminderRuleInput {
  position: string
  value: string | number
  unit: string
}

/** 默认预填「截止前 1 天」(与后端 TaskConstants.DEFAULT_* 同值, 用户 2026-10-30 拍板) */
export const DEFAULT_REMINDER: TaskReminderRuleInput = { position: '1', value: '1', unit: '3' }

/** 单次下发人数上限 (后端 TaskProps oa.task.max-assignees 同值 = 代码默认; 后端配置覆盖经 /api/config 下发) */
export const TASK_ASSIGNEE_MAX = 200
registerFallback('task.maxAssignees', TASK_ASSIGNEE_MAX)

// ──── 行形状 (wire = 后端 TaskRowView; Long 键经全局 Jackson 序列化成字符串) ────

/** 提醒计划行 (后端 TaskReminderView: 文案服务端合成, 前端只渲染) */
interface TaskReminderRow {
  position: number
  positionText: string
  offsetValue: number
  offsetUnit: number
  offsetUnitText: string
  /** 合成文案, 如「截止前 1 天」 */
  text: string
  fireAt: string
  /** 已发出/已作废 (已发过的计划行留痕展示) */
  sent: boolean
}

/** 任务行 (列表/详情/写后回显同一形状) */
export interface TaskRow {
  id: string
  title: string
  description: string
  priority: number
  priorityText: string
  initiatorId: string
  initiatorName: string
  assigneeId: string
  assigneeName: string
  assigneeDept: string
  dueAt: string
  status: number
  statusText: string
  completedAt: string
  completeNote: string
  retractedAt: string
  retractReason: string
  createdAt: string
  /** 服务端现算态: 进行中且已过期 / 24 小时内到期 (两者互斥, 逾期优先) */
  overdue: boolean
  dueSoon: boolean
  /** 自记任务 (发起人 = 目标人) */
  self: boolean
  batchNo: string
  /** 整批条数 / 其中已完成 (单人任务 total=1) */
  batchTotal: number
  batchDone: number
  reminders: TaskReminderRow[]
}

/** 三张统计卡 (随当前视图 + 关键字, 不随状态筛选) */
interface TaskCounts {
  pending: number
  dueSoon: number
  overdue: number
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

/** 后端行 → 前端行 (逐键归一; 数组键非数组退化 [], 与 helpers.withArrayKeys 同口径) */
export function rowOf(raw: Record<string, unknown>): TaskRow {
  const reminders = Array.isArray(raw.reminders) ? raw.reminders : []
  return {
    id: text(raw.id),
    title: text(raw.title),
    description: text(raw.description),
    priority: num(raw.priority),
    priorityText: text(raw.priorityText),
    initiatorId: text(raw.initiatorId),
    initiatorName: text(raw.initiatorName),
    assigneeId: text(raw.assigneeId),
    assigneeName: text(raw.assigneeName),
    assigneeDept: text(raw.assigneeDept),
    dueAt: text(raw.dueAt),
    status: num(raw.status),
    statusText: text(raw.statusText),
    completedAt: text(raw.completedAt),
    completeNote: text(raw.completeNote),
    retractedAt: text(raw.retractedAt),
    retractReason: text(raw.retractReason),
    createdAt: text(raw.createdAt),
    overdue: raw.overdue === true,
    dueSoon: raw.dueSoon === true,
    self: raw.self === true,
    batchNo: text(raw.batchNo),
    batchTotal: num(raw.batchTotal) || 1,
    batchDone: num(raw.batchDone),
    reminders: (reminders as Record<string, unknown>[]).map((r) => ({
      position: num(r.position),
      positionText: text(r.positionText),
      offsetValue: num(r.offsetValue),
      offsetUnit: num(r.offsetUnit),
      offsetUnitText: text(r.offsetUnitText),
      text: text(r.text),
      fireAt: text(r.fireAt),
      sent: r.sent === true,
    })),
  }
}

// ──── 读轨: 视图 × 状态 × 关键字 (服务端筛, 统计卡与行集同一请求) ────

/** reactive 包一层: 换水原地 splice 不换引用, 视图 computed 自然重算 (kbfiles 同款惯例) */
export const TASK_ROWS = reactive<TaskRow[]>([])
/** 三张统计数 (待处理/临期/逾期): 视图侧零消费 (页面模板统一后计数唯一出口 = TablePager), 留待看板签复用, 勿删 */
export const TASK_COUNTS = reactive<TaskCounts>({ pending: 0, dueSoon: 0, overdue: 0 })

/** 查询态 (写后自闭环重拉用; 视图不手动补拉 —— D4①) */
interface TaskQuery {
  view: string
  status: string
  keyword: string
}

let lastQuery: TaskQuery = { view: TASK_VIEWS.recv, status: '', keyword: '' }

/** 最近一次查询态 (焦点定位失败时的兜底视图判断用) */
export function currentQuery(): TaskQuery {
  return { ...lastQuery }
}

/**
 * 拉一次列表 (失败挂 BOOT_ERRORS 由 DataLoadBanner 显式警示 + 重试, 不回落假数据 —— D2)。
 * rows=null (供应商基线整键不发) 保持现值不清空; [] 合法真空态照常清空 (OPT-18)。
 * 迟到响应丢弃: 切页签/聚焦深链可能前后脚发两次, 旧响应回来不许盖新结果。
 */
const loadSeq = reqSeq()

export async function loadTasks(query: TaskQuery): Promise<void> {
  if (!TASK_API_ON) return
  lastQuery = { ...query }
  const seq = loadSeq.next()
  const qs = new URLSearchParams({ tab: query.view })
  if (query.status) qs.set('status', query.status)
  if (query.keyword.trim()) qs.set('keyword', query.keyword.trim())
  try {
    const shell = unwrap(await get<Envelope<{
      rows?: Record<string, unknown>[] | null
      counts?: Record<string, unknown> | null
    }>>(`/tasks?${qs.toString()}`), '读取任务')
    if (!loadSeq.isLatest(seq)) return
    if (!shell.rows) return
    TASK_ROWS.splice(0, TASK_ROWS.length, ...shell.rows.map(rowOf))
    TASK_COUNTS.pending = num(shell.counts?.pending)
    TASK_COUNTS.dueSoon = num(shell.counts?.dueSoon)
    TASK_COUNTS.overdue = num(shell.counts?.overdue)
    delete BOOT_ERRORS[BOOT_TAG]
  } catch (e) {
    if (!loadSeq.isLatest(seq)) return
    BOOT_ERRORS[BOOT_TAG] = bootErrorText(e)
    logHydrate(BOOT_TAG, e)
  }
}

/** 写成功后按最近查询态重拉 (D4① 页内写后自闭环) */
async function refreshAfterWrite(): Promise<void> {
  await loadTasks(lastQuery)
}

// ──── 写轨 (A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

async function writeCall<T>(path: string, body: unknown, action: string): Promise<T> {
  const env = await post<Envelope<T>>(path, body)
  unwrapVoid(env, action)
  return env.data as T
}

/** 下发表单 (目标人 = sys_user.id 字符串列表; 一次下发 = 每人一行, 共用批号) */
export interface TaskDispatchInput {
  title: string
  description: string
  priority: string
  dueAt: string
  assigneeIds: string[]
  reminders: TaskReminderRuleInput[]
}

/** 编辑表单 (id 必填; 目标人不在内 —— 发错人 = 撤回重发, 后端 TASK-1008 家族) */
export interface TaskEditInput extends Omit<TaskDispatchInput, 'assigneeIds'> {
  id: string
}

/** 提醒规则归一: 三格都归成 trim 过的串 (数量框经 Vue number 转型可能是数字, helpers.trimText 兜底), 全空的空行丢掉 (表单「添加一条」留下的空槽不上传) */
export function reminderInputsOf(rules: TaskReminderRuleInput[]): { position: string, value: string, unit: string }[] {
  return rules
    .map((r) => ({ position: trimText(r.position), value: trimText(r.value), unit: trimText(r.unit) }))
    .filter((r) => r.position || r.value || r.unit)
}

/**
 * 下发: 一人一行。前端只拦「必填空 / 人数超上限」两句人话 (与后端 TASK-1001/1004/1016 同口径),
 * 其余值域 (标题长度/时间格式/提醒越界/目标人停用/提醒无锚点 TASK-1020) 吃后端原句 ——
 * 提醒无锚点在表单上结构性发不出 (没时间加不了规则、清时间清规则), 后端闸只兜别的调用方。
 */
export async function dispatchTask(input: TaskDispatchInput): Promise<void> {
  assertApiOn(TASK_API_ON, '任务中心', '下发任务')
  const title = input.title.trim()
  if (!title) throw new Error('任务标题不能为空')
  const assigneeIds = [...new Set(input.assigneeIds.map((s) => s.trim()).filter(Boolean))]
  if (!assigneeIds.length) throw new Error('请至少选择一个任务目标人')
  if (assigneeIds.length > appParam('task.maxAssignees')) {
    throw new Error(`单次下发最多 ${appParam('task.maxAssignees')} 人`)
  }
  await writeCall('/task/dispatch', {
    title,
    description: input.description.trim() || undefined,
    priority: input.priority,
    dueAt: input.dueAt.trim() || undefined,
    assigneeIds,
    reminders: reminderInputsOf(input.reminders),
  }, '下发任务')
  await refreshAfterWrite()
}

/** 编辑 (只有发起人、只有进行中; 改期望完成时间会重算提醒并给对方发改期信) */
export async function editTask(input: TaskEditInput): Promise<void> {
  assertApiOn(TASK_API_ON, '任务中心', '修改任务')
  const title = input.title.trim()
  if (!title) throw new Error('任务标题不能为空')
  await writeCall('/task/edit', {
    id: input.id,
    title,
    description: input.description.trim() || undefined,
    priority: input.priority,
    dueAt: input.dueAt.trim() || undefined,
    reminders: reminderInputsOf(input.reminders),
  }, '修改任务')
  await refreshAfterWrite()
}

/** 完成 (只有目标人; 备注一次性写入, 之后不可改) */
export async function completeTask(id: string, note: string): Promise<void> {
  assertApiOn(TASK_API_ON, '任务中心', '完成任务')
  await writeCall('/task/complete', { id, note: note.trim() || undefined }, '完成任务')
  await refreshAfterWrite()
}

/** 撤回 (单条 id 或整批 batchNo 二选一; 只能撤进行中的) */
export async function retractTask(
  target: { id?: string, batchNo?: string },
  reason: string,
): Promise<void> {
  assertApiOn(TASK_API_ON, '任务中心', '撤回任务')
  await writeCall('/task/retract', {
    id: target.id || undefined,
    batchNo: target.batchNo || undefined,
    reason: reason.trim() || undefined,
  }, '撤回任务')
  await refreshAfterWrite()
}

// ──── 纯展示函数 (可测面: 上色/批内进度/规则回填/焦点判定) ────

/** 紧急程度 → 设计令牌类后缀 ('' 普通 / 'warn' 重要 / 'down' 紧急) */
export function priorityTone(code: number): string {
  return TASK_PRIORITY_OPTIONS.find((p) => p.code === code)?.tone ?? ''
}

/** 是否进行中 (比较引码常量键, 红线 A8) */
export function isRunning(row: TaskRow): boolean {
  return row.status === TASK_STATES.running
}

/** 状态牌色档 (badge 修饰类; 进行中橙 / 已完成绿 / 已撤回灰) */
export function statusBadge(code: number): string {
  if (code === TASK_STATES.done) return 'up'
  if (code === TASK_STATES.running) return 'warn'
  return 'mute'
}

/** 批内进度文案 (单人任务返回空串, 不显示折叠头) */
export function batchText(row: TaskRow): string {
  return row.batchTotal > 1 ? `这批 ${row.batchDone}/${row.batchTotal} 已完成` : ''
}

/** 到期标记文案 ('' / '临期' / '逾期'; 服务端布尔现算, 前端不比时间) */
export function dueMark(row: TaskRow): string {
  if (row.overdue) return '逾期'
  if (row.dueSoon) return '临期'
  return ''
}

/** 草稿零拷贝的空表单 (父层 open 时重置); 提醒不预填 —— 没有期望完成时间就没有锚点, 选好时间再自动补一条 */
export function emptyDraft(): TaskDispatchInput {
  return {
    title: '',
    description: '',
    priority: '1',
    dueAt: '',
    assigneeIds: [],
    reminders: [],
  }
}

/**
 * 编辑预填的期望完成时间: 行视图下发的是分钟级展示文案 (有值「yyyy-MM-dd HH:mm」/ 无值空串),
 * 走一趟 format 单源互转归一成带秒线上形或空串 —— 认不出的串 (兜底文案之类) 一律当没设, 不拿字面量比。
 */
export function dueAtInputFrom(row: TaskRow): string {
  return dateTimeTextOf(dateTimeLocalOf(row.dueAt))
}

/**
 * 期望完成时间改动后提醒规则怎么跟 (2026-10-31 拍板, 只在用户动控件时调, 预填不调):
 * 清空时间 → 规则一并清掉 (没有锚点的提醒不留在表单里装样子);
 * 从空到有且还没加过规则 → 自动补一条默认「截止前 1 天」(不想要点 × 删);
 * 其余 (改时间、已有规则) → 原样不动。
 */
export function remindersOnDueChange(
  prev: string,
  next: string,
  rules: TaskReminderRuleInput[],
): TaskReminderRuleInput[] {
  if (!next) return []
  if (!prev && !rules.length) return [{ ...DEFAULT_REMINDER }]
  return rules
}

/** 编辑预填: 只回填未发出的规则 (已发/已作废留作历史, 再存不该重算出一条新提醒) */
export function reminderInputsFrom(row: TaskRow): TaskReminderRuleInput[] {
  return row.reminders
    .filter((r) => !r.sent)
    .map((r) => ({ position: String(r.position), value: String(r.offsetValue), unit: String(r.offsetUnit) }))
}

/** 深链聚焦参数 (?focus=<id>): '' = 无聚焦意图, 不炸不提示 */
export function focusIdOf(query: Record<string, unknown>): string {
  return String(query.focus ?? '').trim()
}
