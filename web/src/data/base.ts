// 基地域数据层 — GET /api/bases|base/tasks|base/task-view|base/task-dailies|base/task-settles
// |base/fill-overview|base/settle-recon|base/task-daily-log
// (读键 baseInfo/baseTask/baseTaskView/baseTaskDaily/baseTaskSettle/baseFillOverview/
//  baseSettleRecon/baseTaskDailyLog, V233 开支报表退役; V238 后三支 = 刀A 填报总览线)
// + POST /api/base/save|status|task/save|task/close|task/leader|task/member|task/settle|
//   task/floor-qty 与 /api/base/task/daily (日报不挂点, 当事人闸)。
// 契约照后端实装 (com.jc.oa.base): 读壳 {rows, hiddenColumns}; 写回执 {id};
// 业务失败走信封 code (BASE-1xxx), 本层折成 Error(后端原句)。
// 轨口径照 task 域裁决 (红线 G): 只认真轨 —— mock 种子不做; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { BOOT_ERRORS, assertApiOn, bootErrorText, logHydrate, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ORG_DEPT_TREE, deptSubtreeIds, findDept } from '@/data/org'
import type { OrgDeptNode } from '@/data/org'
import { domainOn } from '@/utils/apiDomains'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API) */
const BASE_API_ON: boolean = domainOn('base')

const BOOT_TAG = 'base'

// ──── 枚举与视图常量 (红线 A3: 状态词面只住 data 层) ────

/** 基地状态码 (后端 BaseStatusEnum: 1 启用 / 2 停用) */
const BASE_STATES = { enabled: 1, disabled: 2 } as const

/** 任务状态码 (后端 BaseTaskStatusEnum: 1 进行中 / 2 已完成 / 3 已终止) */
export const BASE_TASK_STATES = { running: 1, done: 2, terminated: 3 } as const

/** 任务视图码 (后端 TAB_*) */
export const BASE_TASK_VIEWS = { byProject: 'byProject', byBase: 'byBase', mine: 'mine' } as const

/** 状态筛选项 (空串 = 不筛) */
export const BASE_TASK_STATUS_OPTIONS: readonly { code: number, label: string }[] = [
  { code: BASE_TASK_STATES.running, label: '进行中' },
  { code: BASE_TASK_STATES.done, label: '已完成' },
  { code: BASE_TASK_STATES.terminated, label: '已终止' },
]

// ──── 行形状 (wire = 后端 view record; Long 键经全局 Jackson 序列化成字符串) ────

export interface BaseRow {
  id: string
  deptId: string
  code: string
  baseName: string
  status: number
  statusText: string
  remark: string
  operatingEnabled?: boolean
  runningTasks: number
}

export interface BaseMemberRow {
  id: string
  empId: string
  empName: string
  joinDate: string
  quitDate: string
  active: boolean
}

/** 量结留痕快照单人行 (人×任务×单位×当月超量值) */
interface BaseSettleLogItem {
  empId: string
  empName: string
  overQty: string
}

export interface BaseSettleLogRow {
  id: string
  settledAt: string
  operatorName: string
  rows: BaseSettleLogItem[]
}

/** 量结人明细行 (overQty = 当月超量值, 点结冻结) */
interface BaseSettleRowDetail {
  id: string
  empId: string
  empName: string
  overQty: string
}

export interface BaseSettleRow {
  id: string
  ym: string
  settledAt: string
  settledName: string
  overTotal: string
  rows: BaseSettleRowDetail[]
}

export interface BaseTaskRow {
  id: string
  /** 项目编号 (项目对外 id, 与 Project.id 同值) */
  projectCode: string
  projectName: string
  baseId: string
  baseName: string
  title: string
  status: number
  statusText: string
  /** 计价组合词面「类型/单位/工序」(V233 一任务一计价配置; 空串 = 空组合) */
  comboText: string
  /** 单日每人保底量 */
  floorQty: string
  /** 预估量 (V238 定案 20①: 可空仅参考, 下发四要素之一; 不参与计算与闸) */
  estQty: string
  leaderName: string
  memberCount: number
  settledMonths: number
  remark: string
}

export interface BaseTaskDetail {
  task: BaseTaskRow
  members: BaseMemberRow[]
  settleLogs: BaseSettleLogRow[]
  settles: BaseSettleRow[]
}

export interface BaseDailyRow {
  id: string
  empId: string
  empName: string
  reportDate: string
  qty: string
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

// ──── 台账 (reactive 原地 splice, D4 三定律) ────

export const BASE_ROWS = reactive<BaseRow[]>([])
export const BASE_TASK_ROWS = reactive<BaseTaskRow[]>([])

/** 行归一 (后端 view record → 前端行) */
function baseRowOf(raw: Record<string, unknown>): BaseRow {
  return {
    id: text(raw.id),
    deptId: text(raw.deptId),
    code: text(raw.code),
    baseName: text(raw.baseName),
    status: num(raw.status),
    statusText: text(raw.statusText),
    remark: text(raw.remark),
    operatingEnabled: Boolean(raw.operatingEnabled),
    runningTasks: num(raw.runningTasks),
  }
}

function baseTaskRowOf(raw: Record<string, unknown>): BaseTaskRow {
  return {
    id: text(raw.id),
    projectCode: text(raw.projectCode),
    projectName: text(raw.projectName),
    baseId: text(raw.baseId),
    baseName: text(raw.baseName),
    title: text(raw.title),
    status: num(raw.status),
    statusText: text(raw.statusText),
    comboText: text(raw.comboText),
    floorQty: text(raw.floorQty),
    estQty: text(raw.estQty),
    leaderName: text(raw.leaderName),
    memberCount: num(raw.memberCount),
    settledMonths: num(raw.settledMonths),
    remark: text(raw.remark),
  }
}

/** 读端点通用: rows 归一进台账 (失败挂 BOOT_ERRORS 显式警示, 不回落假数据 —— D2) */
async function loadInto<T>(
  tag: string,
  url: string,
  action: string,
  rows: T[],
  rowOf: (raw: Record<string, unknown>) => T,
): Promise<void> {
  if (!BASE_API_ON) return
  try {
    const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(url), action)
    if (!shell.rows) return
    rows.splice(0, rows.length, ...shell.rows.map(rowOf))
    delete BOOT_ERRORS[tag]
  } catch (e) {
    BOOT_ERRORS[tag] = bootErrorText(e)
    logHydrate(tag, e)
  }
}

/** 基地行集 (kw 编码/节点名模糊) */
export async function loadBases(keyword = ''): Promise<void> {
  const qs = keyword.trim() ? `?kw=${encodeURIComponent(keyword.trim())}` : ''
  await loadInto(BOOT_TAG, `/bases${qs}`, '读取基地', BASE_ROWS, baseRowOf)
}

interface BaseTaskQuery {
  tab: string
  projectCode: string
  baseId: string
  status: string
}

let lastTaskQuery: BaseTaskQuery = { tab: BASE_TASK_VIEWS.byProject, projectCode: '', baseId: '', status: '' }

/** 任务行集 (tab: byProject/byBase/mine; 服务端筛) */
export async function loadBaseTasks(query: BaseTaskQuery): Promise<void> {
  lastTaskQuery = { ...query }
  const qs = new URLSearchParams({ tab: query.tab })
  if (query.projectCode) qs.set('projectCode', query.projectCode)
  if (query.baseId) qs.set('baseId', query.baseId)
  if (query.status) qs.set('status', query.status)
  await loadInto('baseTask', `/base/tasks?${qs.toString()}`, '读取基地任务',
    BASE_TASK_ROWS, baseTaskRowOf)
}

/** 最近查询态 (写后自闭环重拉, D4①) */
function lastTaskQueryOf(): BaseTaskQuery {
  return { ...lastTaskQuery }
}

/** 任务详情壳 (详情页用; 不进台账 —— 页面局部状态) */
export async function fetchBaseTaskDetail(id: string): Promise<BaseTaskDetail | null> {
  if (!BASE_API_ON) return null
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
    `/base/task-view?id=${encodeURIComponent(id)}`), '读取任务详情')
  const raw = shell.rows?.[0]
  if (!raw) return null
  const arr = <T>(v: unknown): T[] => (Array.isArray(v) ? v as T[] : [])
  const task = (raw.task ?? {}) as Record<string, unknown>
  return {
    task: baseTaskRowOf(task),
    members: arr(raw.members).map((m) => {
      const r = m as Record<string, unknown>
      return {
        id: text(r.id), empId: text(r.empId), empName: text(r.empName),
        joinDate: text(r.joinDate), quitDate: text(r.quitDate), active: r.active === true,
      }
    }),
    settleLogs: arr(raw.settleLogs).map((l) => {
      const r = l as Record<string, unknown>
      return {
        id: text(r.id), settledAt: text(r.settledAt), operatorName: text(r.operatorName),
        rows: arr(r.rows).map((it) => {
          const d = it as Record<string, unknown>
          return { empId: text(d.empId), empName: text(d.empName), overQty: text(d.overQty) }
        }),
      }
    }),
    settles: arr(raw.settles).map((st) => {
      const r = st as Record<string, unknown>
      return {
        id: text(r.id), ym: text(r.ym), settledAt: text(r.settledAt), settledName: text(r.settledName),
        overTotal: text(r.overTotal),
        rows: arr(r.rows).map((sr) => {
          const d = sr as Record<string, unknown>
          return {
            id: text(d.id), empId: text(d.empId), empName: text(d.empName),
            overQty: text(d.overQty),
          }
        }),
      }
    }),
  }
}

/** 任务日报月历行 */
export async function fetchBaseTaskDailies(taskId: string, ym: string): Promise<BaseDailyRow[]> {
  if (!BASE_API_ON) return []
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
    `/base/task-dailies?taskId=${encodeURIComponent(taskId)}&ym=${encodeURIComponent(ym)}`), '读取任务日报')
  return (shell.rows ?? []).map((raw) => ({
    id: text(raw.id),
    empId: text(raw.empId),
    empName: text(raw.empName),
    reportDate: text(raw.reportDate),
    qty: text(raw.qty),
  }))
}

/** 下发弹窗计价组合候选 (类型×单位×工序 + 词面; V233 单选一条) */
export interface BaseComboOption {
  dataType: string
  unit: string
  stage: string
  comboText: string
}

/** 项目计价配置自营组合 (GET /api/project/{id} 胖行, 壳 {rows:[项目]} → rows[0].pricing; 后端 pricing 段只出
 *  自营行, 不必再滤 supplierId; 计价行键名是 type —— 读 dataType 恒空 = 方案单位行带不出来根因, 2026-11-07 修);
 *  下发弹窗打开即拉 (D4②), 失败抛人话由弹窗落行内警示 + 空列表 (D2) */
export async function fetchBaseComboOptions(projectCode: string): Promise<BaseComboOption[]> {
  if (!BASE_API_ON) return []
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
    `/project/${encodeURIComponent(projectCode)}`), '读取项目计价配置')
  const raw = shell.rows?.[0]?.pricing
  const pricing = (Array.isArray(raw) ? raw : []) as Record<string, unknown>[]
  return pricing.map((r) => ({
    dataType: text(r.type),
    unit: text(r.unit),
    stage: text(r.stage),
    comboText: [r.type, r.unit, r.stage].filter(Boolean).join('/'),
  }))
}

// ──── 写轨 (A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

async function writeCall(path: string, body: unknown, action: string): Promise<void> {
  unwrapVoid(await post<Envelope<{ id?: number }>>(path, body), action)
}

/** 边界组织类型码 (与后端 OrgConstants.BOUNDARY_CATEGORIES 同值: 分支机构5/子公司6/分公司7;
 *  基地挂接只能落这三类节点 —— 基地优化 A 起挂接必填, 候选过滤器用它) */
export const BASE_DEPT_CATEGORIES: readonly number[] = [5, 6, 7]

/** 基地档案新建/编辑 (基地优化 A: 名称与挂接组织都必填; 编码服务端生成) */
export interface BaseSaveInput {
  id: string
  name: string
  deptId: string
  status: number
  remark: string
  operatingEnabled?: boolean
  confirmRebind?: boolean
}

export async function saveBase(input: BaseSaveInput): Promise<void> {
  assertApiOn(BASE_API_ON, '基地管理', '保存基地')
  const name = input.name.trim()
  if (!name) throw new Error('基地名称为必填')
  if (!input.deptId) throw new Error('请选择基地挂接的组织节点')
  await writeCall('/base/save', {
    id: input.id ? Number(input.id) : undefined,
    name,
    deptId: Number(input.deptId),
    status: input.status,
    remark: input.remark.trim() || undefined,
    operatingEnabled: input.operatingEnabled,
    confirmRebind: input.confirmRebind,
  }, '保存基地')
  await loadBases()
}

/** 切换「启用基地经营核算」独立开关 */
export async function toggleBaseOperating(id: string, operatingEnabled: boolean): Promise<void> {
  assertApiOn(BASE_API_ON, '基地管理', '切换基地经营核算开关')
  await writeCall('/base/operating/toggle', { id: Number(id), operatingEnabled }, '切换基地经营核算开关')
  await loadBases()
}

/** 基地启停 (列表行内开关) */
export async function toggleBase(id: string, status: number): Promise<void> {
  assertApiOn(BASE_API_ON, '基地管理', '切换基地状态')
  await writeCall('/base/status', { id: Number(id), status }, '切换基地状态')
  await loadBases()
}

/** 边界节点候选 (基地挂接下拉): 组织树内 BASE_DEPT_CATEGORIES 类型; 已挂其他基地的节点剔除
 *  (后端 BASE-1004 一对一闸的前端预筛), keepId = 本行现挂节点编辑时保留 */
export function baseDeptOptions(keepId = ''): { v: string, t: string }[] {
  const taken = new Set(BASE_ROWS.map((r) => r.deptId).filter((id) => id && id !== keepId))
  const out: { v: string, t: string }[] = []
  const walk = (nodes: OrgDeptNode[], depth: number): void => {
    for (const n of nodes) {
      if (BASE_DEPT_CATEGORIES.includes(n.category) && !taken.has(n.id)) {
        out.push({ v: n.id, t: `${'\u3000'.repeat(depth)}${n.name}` })
      }
      walk(n.children, depth + 1)
    }
  }
  walk(ORG_DEPT_TREE, 0)
  return out
}

/** 基地挂接部门的组织子树 id 集 (成员候选收窄用; 传基地 id); 基地未挂接/部门查无 = null (= 不筛) */
export function baseDeptSubtree(baseId: string): Set<string> | null {
  const deptId = BASE_ROWS.find((r) => r.id === baseId)?.deptId ?? ''
  const node = deptId ? findDept(deptId) : null
  return node ? deptSubtreeIds(node) : null
}

/** 任务新建/编辑入参 (V238 定案 20①: 下发四要素 = 项目×基地×组合×预估量, 保底量不随下发
 *  —— 负责人经 floor-qty 口后设; estQty 可空仅参考, 编辑传空 = 不改) */
interface BaseTaskSaveInput {
  id: string
  projectCode: string
  baseId: string
  title: string
  dataType: string
  unit: string
  stage: string
  estQty?: number
  leaderEmpId: string
  remark: string
}

export async function saveBaseTask(input: BaseTaskSaveInput): Promise<void> {
  assertApiOn(BASE_API_ON, '基地管理', '保存基地任务')
  if (!input.projectCode) throw new Error('请选择所属项目')
  if (!input.baseId) throw new Error('请选择执行基地')
  const estQty = input.estQty != null && Number.isFinite(input.estQty) ? input.estQty : undefined
  if (input.id) {
    await writeCall('/base/task/save', {
      id: Number(input.id),
      projectCode: input.projectCode,
      baseId: Number(input.baseId),
      title: input.title.trim() || undefined,
      remark: input.remark.trim() || undefined,
      estQty,
    }, '保存基地任务')
  } else {
    if (!input.dataType && !input.unit && !input.stage) throw new Error('请选择计价组合')
    await writeCall('/base/task/save', {
      projectCode: input.projectCode,
      baseId: Number(input.baseId),
      title: input.title.trim() || undefined,
      dataType: input.dataType || undefined,
      unit: input.unit || undefined,
      stage: input.stage || undefined,
      estQty,
      leaderEmpId: input.leaderEmpId ? Number(input.leaderEmpId) : undefined,
      remark: input.remark.trim() || undefined,
    }, '保存基地任务')
  }
  await loadBaseTasks(lastTaskQueryOf())
}

/** 任务完成/终止 (status 2/3; 终态停填) */
export async function closeBaseTask(id: string, status: number): Promise<void> {
  assertApiOn(BASE_API_ON, '基地管理', '结束基地任务')
  await writeCall('/base/task/close', { id: Number(id), status }, '结束基地任务')
  await loadBaseTasks(lastTaskQueryOf())
}

/** 任务换负责人 */
export async function reassignBaseTaskLeader(id: string, leaderEmpId: string): Promise<void> {
  assertApiOn(BASE_API_ON, '基地管理', '更换任务负责人')
  if (!leaderEmpId) throw new Error('请选择新负责人')
  await writeCall('/base/task/leader', { id: Number(id), leaderEmpId: Number(leaderEmpId) }, '更换任务负责人')
  await loadBaseTasks(lastTaskQueryOf())
}

/** 成员绑定 (action 1) / 退出 (action 2) */
export async function saveBaseTaskMember(taskId: string, empId: string, action: 1 | 2,
  joinDate = ''): Promise<void> {
  assertApiOn(BASE_API_ON, '基地管理', action === 1 ? '绑定任务成员' : '移除任务成员')
  await writeCall('/base/task/member', {
    taskId: Number(taskId),
    empId: Number(empId),
    action,
    joinDate: joinDate || undefined,
  }, action === 1 ? '绑定任务成员' : '移除任务成员')
}

/** 日报提交 (成员自填 empId 空 = 自己; 负责人代改传 empId; 同天覆盖; V233 单量一条) */
interface BaseDailyInput {
  taskId: string
  empId: string
  reportDate: string
  qty: number
}

export async function saveBaseDaily(input: BaseDailyInput): Promise<void> {
  assertApiOn(BASE_API_ON, '基地管理', '提交任务日报')
  await writeCall('/base/task/daily', {
    taskId: Number(input.taskId),
    empId: input.empId ? Number(input.empId) : undefined,
    reportDate: input.reportDate || undefined,
    qty: input.qty,
  }, '提交任务日报')
}

/** 月度量结 (点结 = 当月量定稿锁定; 同月重结 = 覆盖重算) */
export async function settleBaseTask(taskId: string, ym: string): Promise<void> {
  assertApiOn(BASE_API_ON, '基地管理', '点结当月量')
  if (!/^\d{4}-\d{2}$/.test(ym)) throw new Error('结算月份格式应为 yyyy-MM')
  await writeCall('/base/task/settle', { taskId: Number(taskId), ym }, '点结当月量')
}

/** 保底量后设 (V238 定案 20②: leader 闸, 点结前随时可改; 0 = 无保底全量计件) */
export async function saveBaseTaskFloorQty(taskId: string, floorQty: number): Promise<void> {
  assertApiOn(BASE_API_ON, '基地管理', '设置保底量')
  if (!(floorQty >= 0)) throw new Error('保底量须为不小于 0 的数字')
  await writeCall('/base/task/floor-qty', { taskId: Number(taskId), floorQty }, '设置保底量')
  await loadBaseTasks(lastTaskQueryOf())
}

// ──── 填报总览线读面 (V238 刀A; 权限 = 任务 leader 闸在服务端; 页面局部状态不进台账) ────

/** 人×日格 (展开行迷你矩阵 / 对账矩阵数据源; qty null = 无报量, locked = 该日所在月已点结) */
export interface BaseFillDayCell {
  date: string
  qty: string | null
  locked: boolean
}

/** 人×任务汇总行 (填报天数/缺填天数/合计量/修改次数 + 人×日明细; 量字段经全局序列化为字符串) */
export interface BaseFillMemberRow {
  empId: string
  empName: string
  filledDays: number
  missingDays: number
  totalQty: string
  editCount: number
  dailies: BaseFillDayCell[]
}

/** 总览组 = 任务组头 (态/floorQty/estQty 随行) + 区间已报合计 + 人×任务行集 */
export interface BaseFillGroup {
  task: BaseTaskRow
  totalQty: string
  members: BaseFillMemberRow[]
}

interface BaseFillQuery {
  /** 空 = leader 名下全部任务 (admin 全部) */
  taskId?: string
  kw?: string
  from?: string
  to?: string
}

/** 填报总览 (区间空 = 服务端折当月; 失败上抛由页面行内警示, 不进 BOOT_ERRORS 台账) */
export async function fetchBaseFillOverview(query: BaseFillQuery): Promise<BaseFillGroup[]> {
  assertApiOn(BASE_API_ON, '基地管理', '读取填报总览')
  const qs = new URLSearchParams()
  if (query.taskId) qs.set('taskId', query.taskId)
  if (query.kw) qs.set('kw', query.kw.trim())
  if (query.from) qs.set('from', query.from)
  if (query.to) qs.set('to', query.to)
  const suffix = qs.toString() ? `?${qs.toString()}` : ''
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
    `/base/fill-overview${suffix}`), '读取填报总览')
  return (shell.rows ?? []).map(groupOf)
}

function groupOf(raw: Record<string, unknown>): BaseFillGroup {
  return {
    task: baseTaskRowOf((raw.task ?? {}) as Record<string, unknown>),
    totalQty: text(raw.totalQty),
    members: arrOf(raw.members).map(memberOf),
  }
}

function memberOf(raw: Record<string, unknown>): BaseFillMemberRow {
  return {
    empId: text(raw.empId),
    empName: text(raw.empName),
    filledDays: num(raw.filledDays),
    missingDays: num(raw.missingDays),
    totalQty: text(raw.totalQty),
    editCount: num(raw.editCount),
    dailies: arrOf(raw.dailies).map(cellOf),
  }
}

function cellOf(raw: Record<string, unknown>): BaseFillDayCell {
  return {
    date: text(raw.date),
    qty: raw.qty == null ? null : text(raw.qty),
    locked: raw.locked === true,
  }
}

function arrOf(v: unknown): Record<string, unknown>[] {
  return Array.isArray(v) ? v as Record<string, unknown>[] : []
}

/** 对账人行 (人×日矩阵 + Σ量/超量现算 + 考勤对照; attendDays null = 考勤月报未落档) */
export interface BaseReconRow {
  empId: string
  empName: string
  filledDays: number
  missingDays: number
  totalQty: string
  editCount: number
  dailies: BaseFillDayCell[]
  overQty: string
  attendDays: number | null
}

/** 点结对账壳 (组级头 task/ym/settled/floorQty 随壳带出; rows = 人行集) */
export interface BaseReconShell {
  task: BaseTaskRow
  ym: string
  settled: boolean
  floorQty: string
  rows: BaseReconRow[]
}

/** 点结对账 (taskId 必填; ym 空 = 服务端折当月; 超量按当前保底现算 = 点结时刻语义) */
export async function fetchBaseSettleRecon(taskId: string, ym = ''): Promise<BaseReconShell> {
  assertApiOn(BASE_API_ON, '基地管理', '读取点结对账')
  const qs = new URLSearchParams({ taskId })
  if (ym) qs.set('ym', ym)
  const view = unwrap(await get<Envelope<Record<string, unknown>>>(
    `/base/settle-recon?${qs.toString()}`), '读取点结对账')
  return {
    task: baseTaskRowOf((view.task ?? {}) as Record<string, unknown>),
    ym: text(view.ym),
    settled: view.settled === true,
    floorQty: text(view.floorQty),
    rows: arrOf(view.rows).map((raw) => ({
      empId: text(raw.empId),
      empName: text(raw.empName),
      filledDays: num(raw.filledDays),
      missingDays: num(raw.missingDays),
      totalQty: text(raw.totalQty),
      editCount: num(raw.editCount),
      dailies: arrOf(raw.dailies).map(cellOf),
      overQty: text(raw.overQty),
      attendDays: raw.attendDays == null ? null : num(raw.attendDays),
    })),
  }
}

/** 单格修改历史 (▲浮层懒加载, 时刻升序; 首报 oldQty 为空) */
export interface BaseDailyLogRow {
  oldQty: string | null
  newQty: string
  selfFlag: boolean
  operatorName: string
  createdAt: string
}

export async function fetchBaseDailyLogs(taskId: string, empId: string,
  date: string): Promise<BaseDailyLogRow[]> {
  assertApiOn(BASE_API_ON, '基地管理', '读取修改历史')
  const qs = new URLSearchParams({ taskId, empId, date })
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
    `/base/task-daily-log?${qs.toString()}`), '读取修改历史')
  return (shell.rows ?? []).map((raw) => ({
    oldQty: raw.oldQty == null ? null : text(raw.oldQty),
    newQty: text(raw.newQty),
    selfFlag: raw.selfFlag === true,
    operatorName: text(raw.operatorName),
    createdAt: text(raw.createdAt),
  }))
}

// ──── 纯展示函数 (状态牌色档, 红线 A8 比较引码常量键) ────

/** 基地状态牌色档 (启用绿 / 停用灰) */
export function baseStatusBadge(code: number): string {
  return code === BASE_STATES.enabled ? 'up' : 'mute'
}

/** 任务状态牌色档 (进行中橙 / 已完成绿 / 已终止灰) */
export function baseTaskStatusBadge(code: number): string {
  if (code === BASE_TASK_STATES.running) return 'warn'
  if (code === BASE_TASK_STATES.done) return 'up'
  return 'mute'
}

/** 任务是否进行中 (红线 A8) */
export function isBaseTaskRunning(row: BaseTaskRow): boolean {
  return row.status === BASE_TASK_STATES.running
}
