// 基地经营任务、考勤并排核对与按月独立量结数据层 (V457 ticket 04):
//   GET  /api/base-operating/tasks/list           -> 基地经营任务列表 (支持按基地或项目查询)
//   GET  /api/base-operating/tasks/options        -> 建任务执行计价明细与成员可选项 (含外部支援提示)
//   GET  /api/base-operating/tasks/detail         -> 任务详情、成员与历次量结版本及逐日快照
//   GET  /api/base-operating/tasks/reconciliation -> 考勤与日报并排核对矩阵 (无异常门禁)
//   GET  /api/base-operating/tasks/daily-logs     -> 单格日报修改留痕
//   POST /api/base-operating/tasks/save|close|leader|member|daily|settle|unlock
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { BOOT_ERRORS, assertApiOn, bootErrorText, logHydrate, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

const API_ON: boolean = domainOn('baseOperating')
export const BASE_OP_TASKS_BOOT_TAG = 'baseOperatingTasks'

export const OP_TASK_STATES = { running: 1, done: 2, terminated: 3 } as const

export const OP_TASK_STATUS_OPTIONS: readonly { v: string; t: string }[] = [
  { v: '1', t: '进行中' },
  { v: '2', t: '已完成' },
  { v: '3', t: '已终止' },
]

export interface OperatingTaskRow {
  id: string
  projectCode: string
  projectName: string
  baseId: string
  baseName: string
  pricingDetailId: string
  title: string
  status: number
  statusText: string
  dataType: string
  unit: string
  stage: string
  comboText: string
  estQty: string
  calcPerf: boolean
  calcPerfText: string
  leaderEmpId: string
  leaderName: string
  memberCount: number
  activeSettleMonths: number
  remark: string
}

export interface OpPricingDetailOption {
  detailId: string
  projectId: string
  projectCode: string
  projectName: string
  stage: string
  dataType: string
  unit: string
  queue: string
  comboText: string
  mountedToBase: boolean
  baseApPrice: string
}

export interface OpEmployeeOption {
  empId: string
  empNo: string
  empName: string
  deptName: string
  ownBaseId: string
  ownBaseName: string
  externalSupport: boolean
  supportWarning: string
}

export interface OpTaskOptions {
  pricingDetails: OpPricingDetailOption[]
  employees: OpEmployeeOption[]
  bases: { id: string; baseName: string; code: string }[]
}

export interface OpTaskMember {
  id: string
  empId: string
  empName: string
  empNo: string
  deptName: string
  ownBaseId: string
  ownBaseName: string
  externalSupport: boolean
  supportWarning: string
  joinDate: string
  quitDate: string
  active: boolean
}

export interface OpSettleDailySnapshot {
  empId: string
  empName: string
  reportDate: string
  qty: string
}

export interface OpSettleEmpSummary {
  empId: string
  empName: string
  totalQty: string
}

export interface OpSettleVersion {
  id: string
  taskId: string
  ym: string
  versionNo: number
  status: 'ACTIVE' | 'UNLOCKED'
  statusText: string
  totalQty: string
  settledName: string
  settledAt: string
  unlockedName: string
  unlockedAt: string
  unlockReason: string
  empTotals: OpSettleEmpSummary[]
  dailies: OpSettleDailySnapshot[]
}

export interface OperatingTaskDetail {
  task: OperatingTaskRow
  members: OpTaskMember[]
  settles: OpSettleVersion[]
  canManageTask: boolean
  canOperateTask: boolean
}

export interface OpReconDayCell {
  date: string
  qty: string | null
  dailyLocked: boolean
  editCount: number
  attStatus: number | null
  attStatusText: string
  adjustValue: number | null
  adjustValueText: string
  shiftId: string
  shiftName: string
  attCalcMissing: boolean
  discrepancyType: string
  discrepancyText: string
  highlight: boolean
}

export interface OpReconMember {
  empId: string
  empName: string
  deptName: string
  externalSupport: boolean
  supportWarning: string
  activeInTask: boolean
  attendanceGroupId: string
  attendanceGroupName: string
  attendanceType: number | null
  attendanceLocked: boolean
  filledDays: number
  totalQty: string
  attendDays: string | null
  hasDiscrepancy: boolean
  cells: OpReconDayCell[]
}

export interface OperatingTaskRecon {
  task: OperatingTaskRow
  ym: string
  settled: boolean
  activeVersionNo: number | null
  totalQty: string
  zeroQtyExempt: boolean
  canProxyEdit: boolean
  canEditSchedule: boolean
  canEditAdjust: boolean
  days: string[]
  members: OpReconMember[]
  monthVersions: OpSettleVersion[]
}

export interface OpDailyLogRow {
  id: string
  oldQty: string | null
  newQty: string
  selfFlag: boolean
  operatorName: string
  createdAt: string
}

export interface OpMemberSaveResult {
  taskId: string
  empId: string
  externalSupport: boolean
  supportWarning: string
}

export const OPERATING_TASKS = reactive<OperatingTaskRow[]>([])
let lastTaskQuery: {
  baseId?: string
  projectCode?: string
  status?: string
  kw?: string
} | null = null
const listSeq = reqSeq()

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}
const arr = (v: unknown): Record<string, unknown>[] => (Array.isArray(v) ? v as Record<string, unknown>[] : [])

function taskRowOf(raw: Record<string, unknown>): OperatingTaskRow {
  return {
    id: text(raw.id),
    projectCode: text(raw.projectCode),
    projectName: text(raw.projectName),
    baseId: text(raw.baseId),
    baseName: text(raw.baseName),
    pricingDetailId: text(raw.pricingDetailId),
    title: text(raw.title),
    status: num(raw.status),
    statusText: text(raw.statusText),
    dataType: text(raw.dataType),
    unit: text(raw.unit),
    stage: text(raw.stage),
    comboText: text(raw.comboText),
    estQty: text(raw.estQty),
    calcPerf: raw.calcPerf !== false,
    calcPerfText: text(raw.calcPerfText || (raw.calcPerf !== false ? '计算绩效' : '不计绩效')),
    leaderEmpId: text(raw.leaderEmpId),
    leaderName: text(raw.leaderName),
    memberCount: num(raw.memberCount),
    activeSettleMonths: num(raw.activeSettleMonths),
    remark: text(raw.remark),
  }
}

function settleVersionOf(raw: Record<string, unknown>): OpSettleVersion {
  const status = raw.status === 'ACTIVE' ? 'ACTIVE' : 'UNLOCKED'
  return {
    id: text(raw.id),
    taskId: text(raw.taskId),
    ym: text(raw.ym),
    versionNo: num(raw.versionNo),
    status,
    statusText: text(raw.statusText || (status === 'ACTIVE' ? '生效中' : '已解锁')),
    totalQty: text(raw.totalQty),
    settledName: text(raw.settledName),
    settledAt: text(raw.settledAt),
    unlockedName: text(raw.unlockedName),
    unlockedAt: text(raw.unlockedAt),
    unlockReason: text(raw.unlockReason),
    empTotals: arr(raw.empTotals).map((e) => ({
      empId: text(e.empId),
      empName: text(e.empName),
      totalQty: text(e.totalQty),
    })),
    dailies: arr(raw.dailies).map((d) => ({
      empId: text(d.empId),
      empName: text(d.empName),
      reportDate: text(d.reportDate),
      qty: text(d.qty),
    })),
  }
}

interface ReadShell {
  rows?: Record<string, unknown>[] | null
}

/** 查询基地经营任务列表（传 baseId 或 projectCode） */
export async function loadOperatingTasks(params: {
  baseId?: string
  projectCode?: string
  status?: string
  kw?: string
}): Promise<OperatingTaskRow[]> {
  if (!params.baseId && !params.projectCode) {
    lastTaskQuery = null
    OPERATING_TASKS.splice(0, OPERATING_TASKS.length)
    return []
  }
  assertApiOn(API_ON, '基地经营', '加载基地经营任务')
  lastTaskQuery = { ...params }
  const seq = listSeq.next()
  try {
    const qs = new URLSearchParams()
    if (params.baseId) qs.set('baseId', params.baseId)
    if (params.projectCode) qs.set('projectCode', params.projectCode)
    if (params.status) qs.set('status', params.status)
    if (params.kw?.trim()) qs.set('kw', params.kw.trim())
    const env = await get<Envelope<ReadShell>>(`/base-operating/tasks/list?${qs.toString()}`)
    if (!listSeq.isLatest(seq)) return OPERATING_TASKS
    const data = unwrap(env, '加载基地经营任务')
    const rows = arr(data.rows).map(taskRowOf)
    OPERATING_TASKS.splice(0, OPERATING_TASKS.length, ...rows)
    delete BOOT_ERRORS[BASE_OP_TASKS_BOOT_TAG]
    return rows
  } catch (err) {
    if (!listSeq.isLatest(seq)) return OPERATING_TASKS
    OPERATING_TASKS.splice(0, OPERATING_TASKS.length)
    BOOT_ERRORS[BASE_OP_TASKS_BOOT_TAG] = bootErrorText(err)
    logHydrate(BASE_OP_TASKS_BOOT_TAG, err)
    throw err
  }
}

/** 拉取建任务与成员可选项 */
export async function fetchOperatingTaskOptions(params: {
  baseId?: string
  projectCode?: string
}): Promise<OpTaskOptions> {
  assertApiOn(API_ON, '基地经营', '读取任务可选项')
  const qs = new URLSearchParams()
  if (params.baseId) qs.set('baseId', params.baseId)
  if (params.projectCode) qs.set('projectCode', params.projectCode)
  const env = await get<Envelope<ReadShell>>(`/base-operating/tasks/options?${qs.toString()}`)
  const data = unwrap(env, '读取任务可选项')
  const first = arr(data.rows)[0] ?? {}
  return {
    pricingDetails: arr(first.pricingDetails).map((d) => ({
      detailId: text(d.detailId),
      projectId: text(d.projectId),
      projectCode: text(d.projectCode),
      projectName: text(d.projectName),
      stage: text(d.stage),
      dataType: text(d.dataType),
      unit: text(d.unit),
      queue: text(d.queue),
      comboText: text(d.comboText),
      mountedToBase: Boolean(d.mountedToBase),
      baseApPrice: text(d.baseApPrice),
    })),
    employees: arr(first.employees).map((e) => ({
      empId: text(e.empId),
      empNo: text(e.empNo),
      empName: text(e.empName),
      deptName: text(e.deptName),
      ownBaseId: text(e.ownBaseId),
      ownBaseName: text(e.ownBaseName),
      externalSupport: Boolean(e.externalSupport),
      supportWarning: text(e.supportWarning),
    })),
    bases: arr(first.bases).map((b) => ({
      id: text(b.id),
      baseName: text(b.baseName),
      code: text(b.code),
    })),
  }
}

/** 拉取基地经营任务详情（含成员、外部支援提示与版本化量结历史） */
export async function fetchOperatingTaskDetail(taskId: string): Promise<OperatingTaskDetail> {
  assertApiOn(API_ON, '基地经营', '读取任务详情')
  const env = await get<Envelope<ReadShell>>(`/base-operating/tasks/detail?taskId=${encodeURIComponent(taskId)}`)
  const data = unwrap(env, '读取任务详情')
  const raw = arr(data.rows)[0]
  if (!raw) throw new Error('任务不存在或无权查看')
  return {
    task: taskRowOf((raw.task ?? {}) as Record<string, unknown>),
    members: arr(raw.members).map((m) => ({
      id: text(m.id),
      empId: text(m.empId),
      empName: text(m.empName),
      empNo: text(m.empNo),
      deptName: text(m.deptName),
      ownBaseId: text(m.ownBaseId),
      ownBaseName: text(m.ownBaseName),
      externalSupport: Boolean(m.externalSupport),
      supportWarning: text(m.supportWarning),
      joinDate: text(m.joinDate),
      quitDate: text(m.quitDate),
      active: Boolean(m.active),
    })),
    settles: arr(raw.settles).map(settleVersionOf),
    canManageTask: Boolean(raw.canManageTask),
    canOperateTask: Boolean(raw.canOperateTask),
  }
}

/** 拉取考勤与日报并排核对矩阵 */
export async function fetchOperatingTaskRecon(taskId: string, ym = ''): Promise<OperatingTaskRecon> {
  assertApiOn(API_ON, '基地经营', '读取考勤日报核对')
  const qs = new URLSearchParams({ taskId })
  if (ym) qs.set('ym', ym)
  const env = await get<Envelope<ReadShell>>(`/base-operating/tasks/reconciliation?${qs.toString()}`)
  const data = unwrap(env, '读取考勤日报核对')
  const raw = arr(data.rows)[0]
  if (!raw) throw new Error('核对数据不存在')
  return {
    task: taskRowOf((raw.task ?? {}) as Record<string, unknown>),
    ym: text(raw.ym),
    settled: Boolean(raw.settled),
    activeVersionNo: raw.activeVersionNo == null ? null : num(raw.activeVersionNo),
    totalQty: text(raw.totalQty),
    zeroQtyExempt: Boolean(raw.zeroQtyExempt),
    canProxyEdit: Boolean(raw.canProxyEdit),
    canEditSchedule: Boolean(raw.canEditSchedule),
    canEditAdjust: Boolean(raw.canEditAdjust),
    days: Array.isArray(raw.days) ? raw.days.map(text) : [],
    members: arr(raw.members).map((m) => ({
      empId: text(m.empId),
      empName: text(m.empName),
      deptName: text(m.deptName),
      externalSupport: Boolean(m.externalSupport),
      supportWarning: text(m.supportWarning),
      activeInTask: Boolean(m.activeInTask),
      attendanceGroupId: text(m.attendanceGroupId),
      attendanceGroupName: text(m.attendanceGroupName),
      attendanceType: m.attendanceType == null ? null : num(m.attendanceType),
      attendanceLocked: Boolean(m.attendanceLocked),
      filledDays: num(m.filledDays),
      totalQty: text(m.totalQty),
      attendDays: m.attendDays == null ? null : text(m.attendDays),
      hasDiscrepancy: Boolean(m.hasDiscrepancy),
      cells: arr(m.cells).map((c) => ({
        date: text(c.date),
        qty: c.qty == null ? null : text(c.qty),
        dailyLocked: Boolean(c.dailyLocked),
        editCount: num(c.editCount),
        attStatus: c.attStatus == null ? null : num(c.attStatus),
        attStatusText: text(c.attStatusText),
        adjustValue: c.adjustValue == null ? null : num(c.adjustValue),
        adjustValueText: text(c.adjustValueText),
        shiftId: text(c.shiftId),
        shiftName: text(c.shiftName),
        attCalcMissing: Boolean(c.attCalcMissing),
        discrepancyType: text(c.discrepancyType),
        discrepancyText: text(c.discrepancyText),
        highlight: Boolean(c.highlight),
      })),
    })),
    monthVersions: arr(raw.monthVersions).map(settleVersionOf),
  }
}

/** 拉取单格日报修改历史 */
export async function fetchOperatingTaskDailyLogs(
  taskId: string,
  empId: string,
  date: string,
): Promise<OpDailyLogRow[]> {
  assertApiOn(API_ON, '基地经营', '读取日报修改留痕')
  const qs = new URLSearchParams({ taskId, empId, date })
  const env = await get<Envelope<ReadShell>>(`/base-operating/tasks/daily-logs?${qs.toString()}`)
  const data = unwrap(env, '读取日报修改留痕')
  return arr(data.rows).map((r) => ({
    id: text(r.id),
    oldQty: r.oldQty == null ? null : text(r.oldQty),
    newQty: text(r.newQty),
    selfFlag: Boolean(r.selfFlag),
    operatorName: text(r.operatorName),
    createdAt: text(r.createdAt),
  }))
}

export interface OpTaskSaveInput {
  id?: string
  projectCode: string
  baseId: string
  pricingDetailId?: string
  title: string
  estQty?: number
  calcPerf: boolean
  leaderEmpId?: string
  remark: string
}

async function reloadLastTasks(): Promise<void> {
  if (lastTaskQuery && (lastTaskQuery.baseId || lastTaskQuery.projectCode)) {
    await loadOperatingTasks(lastTaskQuery).catch(() => {})
  }
}

/** 新建或编辑基地经营任务 */
export async function saveOperatingTask(input: OpTaskSaveInput): Promise<string> {
  assertApiOn(API_ON, '基地经营', '保存基地经营任务')
  if (!input.projectCode) throw new Error('请选择所属项目')
  if (!input.baseId) throw new Error('请选择执行基地')
  if (!input.id && !input.pricingDetailId) throw new Error('请选择项目执行计价明细')
  const env = await post<Envelope<{ id?: number | string }>>('/base-operating/tasks/save', {
    id: input.id ? Number(input.id) : undefined,
    projectCode: input.projectCode,
    baseId: Number(input.baseId),
    pricingDetailId: input.pricingDetailId ? Number(input.pricingDetailId) : undefined,
    title: input.title.trim() || undefined,
    estQty: input.estQty != null && Number.isFinite(input.estQty) ? input.estQty : undefined,
    calcPerf: input.calcPerf,
    leaderEmpId: input.leaderEmpId ? Number(input.leaderEmpId) : undefined,
    remark: input.remark.trim() || undefined,
  })
  const data = unwrap(env, '保存基地经营任务')
  await reloadLastTasks()
  return text(data.id)
}

/** 结束基地经营任务 */
export async function closeOperatingTask(taskId: string, status: 2 | 3): Promise<void> {
  assertApiOn(API_ON, '基地经营', '结束任务')
  unwrapVoid(await post<Envelope<unknown>>('/base-operating/tasks/close', {
    taskId: Number(taskId),
    status,
  }), '结束任务')
  await reloadLastTasks()
}

/** 更换基地经营任务负责人 */
export async function reassignOperatingTaskLeader(taskId: string, leaderEmpId: string): Promise<void> {
  assertApiOn(API_ON, '基地经营', '更换负责人')
  if (!leaderEmpId) throw new Error('请选择新负责人')
  unwrapVoid(await post<Envelope<unknown>>('/base-operating/tasks/leader', {
    taskId: Number(taskId),
    leaderEmpId: Number(leaderEmpId),
  }), '更换负责人')
  await reloadLastTasks()
}

/** 绑定或移除任务成员 */
export async function saveOperatingTaskMember(
  taskId: string,
  empId: string,
  action: 1 | 2,
  joinDate = '',
): Promise<OpMemberSaveResult> {
  assertApiOn(API_ON, '基地经营', action === 1 ? '加入成员' : '移除成员')
  const env = await post<Envelope<Record<string, unknown>>>('/base-operating/tasks/member', {
    taskId: Number(taskId),
    empId: Number(empId),
    action,
    joinDate: joinDate || undefined,
  })
  const data = unwrap(env, action === 1 ? '加入成员' : '移除成员')
  await reloadLastTasks()
  return {
    taskId: text(data.taskId),
    empId: text(data.empId),
    externalSupport: Boolean(data.externalSupport),
    supportWarning: text(data.supportWarning),
  }
}

/** 组长/基地负责人代录或修正日报 */
export async function saveOperatingTaskDaily(input: {
  taskId: string
  empId: string
  reportDate: string
  qty: number
}): Promise<void> {
  assertApiOn(API_ON, '基地经营', '保存日报')
  unwrapVoid(await post<Envelope<unknown>>('/base-operating/tasks/daily', {
    taskId: Number(input.taskId),
    empId: Number(input.empId),
    reportDate: input.reportDate,
    qty: input.qty,
  }), '保存日报')
  await reloadLastTasks()
}

/** 按月独立量结（追加新版本并保留历史快照） */
export async function settleOperatingTask(taskId: string, ym: string): Promise<void> {
  assertApiOn(API_ON, '基地经营', '月度量结')
  if (!/^\d{4}-\d{2}$/.test(ym)) throw new Error('月份格式须为 yyyy-MM')
  unwrapVoid(await post<Envelope<unknown>>('/base-operating/tasks/settle', {
    taskId: Number(taskId),
    ym,
  }), '月度量结')
  await reloadLastTasks()
}

/** 解锁指定月份量结（允许修改日报后重结，后月已结不阻断） */
export async function unlockOperatingTask(taskId: string, ym: string, reason = ''): Promise<void> {
  assertApiOn(API_ON, '基地经营', '解锁量结')
  if (!/^\d{4}-\d{2}$/.test(ym)) throw new Error('月份格式须为 yyyy-MM')
  unwrapVoid(await post<Envelope<unknown>>('/base-operating/tasks/unlock', {
    taskId: Number(taskId),
    ym,
    reason: reason.trim() || undefined,
  }), '解锁量结')
  await reloadLastTasks()
}

export function opTaskStatusBadge(status: number): 'warn' | 'up' | 'mute' {
  if (status === OP_TASK_STATES.running) return 'warn'
  if (status === OP_TASK_STATES.done) return 'up'
  return 'mute'
}
