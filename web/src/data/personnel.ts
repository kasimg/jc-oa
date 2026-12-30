// 人事花名册数据层 — /personnel 页单源
// 契约照后端实装 (server com.jc.oa.hros.personnel, 实拿报文核对):
//   读 GET /api/personnel/employees (data.rows = {total,page,size,rows[]} 嵌套一层分页壳;
//     keyword 模糊姓名/工号/手机, departmentId/workStatus 精确, 非法筛选值同「未筛选」)、
//     GET /api/personnel/employee (rows = {employee, latestLeave, transferPending})、
//     GET /api/personnel/employee-stats (rows = work_status 统计五档计数数组, 剔除放弃入职, 0 也出行;
//     统计分析页报表口径 = 全公司, 本层只出取数函数不落共享态 —— 花名册页头七卡另走 personnelRoster 的 roster/stats);
//     Long 键 (id/total/count) 经全局 Jackson 序列化成字符串, 本层统一 Number 收敛。
//   写 POST /api/personnel/employee/save|confirm-entry|formalize|delete、leave/apply|confirm、
//     transfer/apply|confirm; HTTP 恒 200, 业务失败走信封 code (PER-1xxx),
//     本层把 code≠OK 折成 Error(后端原句人话) —— 拒因文案单源在后端 PersonnelErrorCode, 不在这层复写。
// 状态机口径 (UI 动作可用性, 单源本文件 personnelActions, 视图不重复造判定):
//   -1 未填写 →(确认入职, probation>0 →1 / =0 →2)→ 1 试用 →(转正)→ 2 正式
//   →(离职单)→ 3 待离职 →(离职日到达后确认)→ 4 已离职; 删除任意状态均入回收站 (可还原, 30 天清理)。
// 轨口径照 org 裁决 (红线 G): 只认真轨 —— mock 种子不做; 降轨页面显式空, 写动作抛「未开启真轨」人话。
import { get, post } from '@/api/http'
import { assertApiOn, stringsOf, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { queryServerFacets } from '@/data/tableFilterApi'
import {
  appendTableFilterParams,
  type ColumnFilterMap,
  type FacetResult,
  type TableSortState,
} from '@/biz/tableFilter'
import { domainOn } from '@/utils/apiDomains'
import { ensurePersonBoot, PERSON_ARCHIVE } from '@/data/personSource'
import { todayText } from '@/utils/format'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓 C7 口径一致) */
export const PERSONNEL_API_ON: boolean = domainOn('personnel')

// ──── 枚举与值域常量 (红线 A3: 状态/枚举标签映射只住 data 层; 码值照后端 enums 实装) ────

/** 在职状态码 (WorkStatusEnum) */
const WORK_STATES = {
  notFilled: -1,
  probation: 1,
  formal: 2,
  preLeave: 3,
  left: 4,
} as const

/** 性别选项 (SexEnum: 0=女 1=男, 其余值后端 PER-1003 直接拒) */
export const SEX_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 0, label: '女' },
  { code: 1, label: '男' },
]

/** 离职类型选项 (LeaveTypeEnum 全 6 档) */
export const LEAVE_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '主动离职' },
  { code: 2, label: '合同到期' },
  { code: 3, label: '辞退' },
  { code: 4, label: '裁员' },
  { code: 5, label: '开除' },
  { code: 6, label: '自动离职' },
]

/** 人事发起入口只给被动五类 (刀⑤ D30/D37; 主动离职须由本人从审批中心发起) */
export const PASSIVE_LEAVE_TYPE_OPTIONS: readonly { code: number; label: string }[] =
  LEAVE_TYPE_OPTIONS.filter((t) => t.code !== 1)

/** 离职原因选项 (LeaveReasonEnum 全 7 档, 码值不连续是后端探测原站枚举的实值) */
/** 离职原因码表 = 后端 LeaveReasonEnum 全集 (P2 修正: 旧表 {1,2,3,41..44} 与枚举脱节, PER-1021 必拒) */
export const LEAVE_REASON_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 19, label: '自动离职' },
  { code: 20, label: '不能胜任工作' },
  { code: 21, label: '回家照顾家人' },
  { code: 22, label: '个人创业' },
  { code: 23, label: '回家乡发展' },
  { code: 24, label: '不认同企业文化' },
  { code: 25, label: '学习深造' },
  { code: 26, label: '回家生小孩' },
  { code: 27, label: '试用期劝退' },
  { code: 28, label: '体检不合格' },
  { code: 29, label: '入职资料有问题' },
  { code: 30, label: '背景调查不通过' },
  { code: 38, label: '自离（不计薪资）' },
  { code: 31, label: '严重违规违纪' },
  { code: 32, label: '造成重大损害' },
  { code: 33, label: '实习期结束' },
  { code: 34, label: '兼职期结束' },
  { code: 35, label: '提供虚假材料' },
  { code: 36, label: '工作能力不胜任' },
  { code: 37, label: '内部调动' },
  { code: 15, label: '法定退休' },
  { code: 39, label: '死亡' },
  { code: 40, label: '坐牢' },
  { code: 41, label: '连续旷工' },
  { code: 42, label: '失联' },
  { code: 43, label: '停薪留职期满不归' },
]

/** 异动类型选项 (TransferTaskTypeEnum: 一期只做任职信息变更三型) */
export const TRANSFER_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '调岗' },
  { code: 2, label: '晋升' },
  { code: 3, label: '降级' },
]

/** 试用期月数选项 (0~6, 0 = 无试用期确认入职直接转正式; 12 月档后端未立) */
export const PROBATION_OPTIONS: readonly number[] = [0, 1, 2, 3, 4, 5, 6]

/** 实习用工性质码 (WorkTypeEnum 实习; 统计总览「实习」计数取档用) */
export const INTERN_WORK_TYPE = 1

/** 用工性质选项 (WorkTypeEnum 全 5 档; 实习生 = 用工性质 1, 花名册内以筛选项呈现) */
export const WORK_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 0, label: '全职' },
  { code: 1, label: '实习' },
  { code: 2, label: '兼职' },
  { code: 3, label: '劳务' },
  { code: 4, label: '其他' },
]

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

/** 花名册行 (EmployeeView) */
export interface PersonnelRow {
  id: string
  empNo: string
  empName: string
  sex: number | null
  sexText: string
  mobile: string
  email: string
  departmentId: string
  departmentName: string
  positionId: string
  positionName: string
  workType: number | null
  workTypeText: string
  workStatus: number
  workStatusText: string
  hireDate: string
  probationMonths: number | null
  formalDate: string
  birthday: string
  /** 最近一张离职单的离职日/类型 (未办过离职 = 空串; 已离职页签展示用) */
  leaveDate: string
  leaveTypeText: string
  remark: string
}

/** 统计行 (EmployeeStatusCountView; count 是字符串化数字, 收 Number) */
export interface PersonnelStatusCount {
  workStatus: number
  workStatusText: string
  count: number
}

/** 岗位下拉行 (org 域 PositionView 的 personnel 消费侧投影, 只留选择要用的键) */
/** 花名册分页查询参数 (workStatus 支持 "1" 或 "1,2,3" 多值, 空串 = 未筛选;
 *  workType 传字符串码或空串; 页码 1 起) */
export interface PersonnelQuery {
  keyword: string
  departmentId: string
  workStatus: string
  workType: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 员工新增/编辑表单 (照 EmployeeSaveRequest 实有键; 状态列不随 save 变, 表单里没有) */
export interface PersonnelEmployeeForm {
  id: string // 空串 = 新增 (落 -1 未填写)
  empNo: string
  empName: string
  sex: number | null
  mobile: string
  email: string
  departmentId: string
  positionId: string
  hireDate: string
  probationMonths: number | null
  remark: string
  /** 企微人事添加员工表单单值键 (V142): 帐号 / 座位号 / 用工性质 */
  account: string
  seatNo: string
  workType: number | null
}

/** 离职申请表单 (照 LeaveApplyRequest; 申请日期 = 服务端当天, 禁前端传) */
interface PersonnelLeaveForm {
  employeeId: string
  leaveType: number | null
  leaveReason: number | null
  leaveReasonDesc: string
  leaveDate: string
  remark: string
  /** P2 审批发起 (可空 = 直办): true 时同事务建离职审批单 */
  submitApproval?: boolean
  approverUserIds?: string[]
}

/** 异动申请表单 (照 TransferApplyRequest; 新部门/新岗位至少给一个 = PER-1041) */
interface PersonnelTransferForm {
  employeeId: string
  taskType: number | null
  newDepartmentId: string
  newPositionId: string
  effectiveDate: string
  changeReason: string
  /** P2 审批发起 (可空 = 直办): true 时同事务建调岗审批单 (单据挂待生效) */
  submitApproval?: boolean
  approverUserIds?: string[]
}

/** 最近一张离职单 (照 LeaveView 的详情消费侧投影; 码值文案后端已折好) */
export interface PersonnelLeaveSlip {
  id: string
  leaveTypeText: string
  leaveReasonText: string
  leaveReasonDesc: string
  applyDate: string
  leaveDate: string
  confirmStatus: number | null // 0 待确认 / 1 已确认 (PersonnelConstants 口径)
  confirmStatusText: string
  remark: string
}

/** 员工详情 (照 EmployeeDetailView: 主档 + 最近离职单 + 在途异动标记与待生效单 id) */
export interface PersonnelDetail {
  employee: PersonnelRow | null
  leave: PersonnelLeaveSlip | null
  leaveSlipId: string
  leavePending: boolean
  transferPending: boolean
  /** 待生效异动单 id (后端补齐字段); 无在途单 = 空串 —— 抽屉「确认调岗生效」入口的挂载点 */
  pendingTransferId: string
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

/** 岗位下拉全集 (员工表单与异动表单共用; 拉 org 域 positions 端点的只读投影) */

// ──── 行归一化 (照 org 先例: 后端行按 unknown 收, 逐键落形状, 缺键出空串/null) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function intOr(v: unknown, fallback: number): number {
  return num(v) ?? fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

export function toPersonnelRow(r: Record<string, unknown>): PersonnelRow {
  return {
    id: text(r.id),
    empNo: text(r.empNo),
    empName: text(r.empName),
    sex: num(r.sex),
    sexText: text(r.sexText),
    mobile: text(r.mobile),
    email: text(r.email),
    departmentId: text(r.departmentId),
    departmentName: text(r.departmentName),
    positionId: text(r.positionId),
    positionName: text(r.positionName),
    workType: num(r.workType),
    workTypeText: text(r.workTypeText),
    workStatus: intOr(r.workStatus, WORK_STATES.notFilled),
    workStatusText: text(r.workStatusText),
    hireDate: text(r.hireDate),
    probationMonths: num(r.probationMonths),
    formalDate: text(r.formalDate),
    birthday: text(r.birthday),
    leaveDate: text(r.leaveDate),
    leaveTypeText: text(r.leaveTypeText),
    remark: text(r.remark),
  }
}

function toStatusCount(r: Record<string, unknown>): PersonnelStatusCount {
  return {
    workStatus: intOr(r.workStatus, WORK_STATES.notFilled),
    workStatusText: text(r.workStatusText),
    count: intOr(r.count, 0),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 视图写反馈走 submitWithToast, 读面失败走 DataLoadBanner/toast) ────

/** 分页结果 (不落共享态的只读拉取; 转正/离职/入职/关怀等散页共用) */
export interface PersonnelPageResult {
  rows: PersonnelRow[]
  total: number
  page: number
  size: number
  hiddenColumns?: string[]
}

/** 拉一页员工 (不写共享态; 查询参数同花名册端点) */
export async function fetchPersonnelPage(q: PersonnelQuery): Promise<PersonnelPageResult> {
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  if (q.departmentId) params.set('departmentId', q.departmentId)
  if (q.workStatus) params.set('workStatus', q.workStatus)
  if (q.workType) params.set('workType', q.workType)
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(
    await get<Envelope<{ rows?: Record<string, unknown>; hiddenColumns?: Record<string, string[]> }>>(
      `/personnel/employees?${params}`,
    ),
    '读取花名册',
  )
  const pageShell = shell.rows ?? {}
  return {
    rows: (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toPersonnelRow),
    total: intOr(pageShell.total, 0),
    page: intOr(pageShell.page, q.page),
    size: intOr(pageShell.size, q.size),
    hiddenColumns: stringsOf((shell.hiddenColumns ?? {}).personnelEmployees),
  }
}

/** 员工分页列交叉分面（转正/离职/已入职等共享端点） */
export async function queryEmployeesFacets(
  q: { keyword?: string; departmentId?: string; workStatus?: string; workType?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/personnel/employees/facets', colKey, kw, activeFilters, {
    keyword: q.keyword?.trim() || undefined,
    departmentId: q.departmentId || undefined,
    workStatus: q.workStatus || undefined,
    workType: q.workType || undefined,
  }, { actionLabel: '读取员工筛选项' })
}

/** 在职员工全集 (状态 1/2/3, 单页顶到 200; 关怀页生日/周年名单的计算底座) */
export async function fetchOnJobEmployees(): Promise<PersonnelRow[]> {
  const result = await fetchPersonnelPage({
    keyword: '', departmentId: '', workStatus: '1,2,3', workType: '', page: 1, size: 200,
  })
  return result.rows
}

/** 拉人员状态五档计数 (不写共享态; 统计分析页专用, 全公司报表口径) */
export async function fetchPersonnelStatusCounts(): Promise<PersonnelStatusCount[]> {
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/personnel/employee-stats'), '读取人员状态统计')
  return (listOf<Record<string, unknown>>(shell.rows) ?? []).map(toStatusCount)
}

/** 员工下拉候选 (电子合同/社保公积金/行政资产三本台账页共用; 吃 personSource 档案域, 不写本模块状态) */
export interface EmployeeOption {
  id: string
  name: string
}

/** 员工下拉 (2026-11-07 人员入口统一刀: 改道 personSource 档案域, 不再借分页端点) */
export async function fetchEmployeeOptions(): Promise<EmployeeOption[]> {
  await ensurePersonBoot()
  return PERSON_ARCHIVE.map((r) => ({ id: r.employeeId, name: r.empName }))
}

/** 在职员工下拉 (发起离职选人用: workStatus=1,2; 同走 personSource) */
export async function fetchActiveEmployeeOptions(): Promise<EmployeeOption[]> {
  await ensurePersonBoot()
  return PERSON_ARCHIVE.filter((r) => r.workStatus === 1 || r.workStatus === 2)
    .map((r) => ({ id: r.employeeId, name: r.empName }))
}

/** 离职单行归一化 (LeaveView 消费侧投影; 导出给 personnelDetail 复用 —— full-detail 的 latestLeave 与旧详情同一形状) */
export function toLeaveSlip(r: Record<string, unknown>): PersonnelLeaveSlip {
  return {
    id: text(r.id),
    leaveTypeText: text(r.leaveTypeText),
    leaveReasonText: text(r.leaveReasonText),
    leaveReasonDesc: text(r.leaveReasonDesc),
    applyDate: text(r.applyDate),
    leaveDate: text(r.leaveDate),
    confirmStatus: num(r.confirmStatus),
    confirmStatusText: text(r.confirmStatusText),
    remark: text(r.remark),
  }
}

/** 员工详情 (rows = {employee, latestLeave, transferPending, pendingTransferId}); 确认离职/确认调岗都先按它拿单 id */
export async function fetchPersonnelDetail(id: string): Promise<PersonnelDetail> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/personnel/employee?id=${encodeURIComponent(id)}`), '读取员工详情')
  const view = shell.rows ?? {}
  const employee = view.employee ? toPersonnelRow(view.employee as Record<string, unknown>) : null
  const leave = view.latestLeave ? toLeaveSlip(view.latestLeave as Record<string, unknown>) : null
  // confirm_status: 0 待确认 / 1 已确认 (PersonnelConstants 口径)
  const leavePending = !!leave && leave.confirmStatus === 0
  return {
    employee,
    leave,
    leaveSlipId: leave ? leave.id : '',
    leavePending,
    transferPending: view.transferPending === true,
    pendingTransferId: text(view.pendingTransferId),
  }
}

// ──── 动作可用性 (状态机口径单源; 后端仍是最终闸, 这里只决定行内按钮显不显示) ────

interface PersonnelActions {
  edit: boolean
  confirmEntry: boolean
  formalize: boolean
  leave: boolean
  confirmLeave: boolean
  transfer: boolean
  del: boolean
}

export function personnelActions(row: PersonnelRow): PersonnelActions {
  const s = row.workStatus
  const onDuty = s === WORK_STATES.probation || s === WORK_STATES.formal
  return {
    // 已离职行不再编辑 (档案定格; 后端 save 其实不拦状态, 一期 UI 收口)
    edit: s !== WORK_STATES.left,
    confirmEntry: s === WORK_STATES.notFilled,
    formalize: s === WORK_STATES.probation,
    leave: onDuty,
    confirmLeave: s === WORK_STATES.preLeave,
    transfer: onDuty,
    del: s === WORK_STATES.notFilled || s === WORK_STATES.left,
  }
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(人话/后端原句); 视图只经 submitWithToast 收口;
//      写后重拉由各页自管 —— 花名册/转正/离职/入职页各有自己的列表数据层, 本模块不落列表共享态) ────

/**
 * 新增/编辑员工 (id 空 = 新增落 -1 未填写)。
 * 前端只做必填/类型的薄预检 (姓名格式/工号占用/枚举值一律以后端闸为准 —— PER-1002~1005 原句经信封回,
 * 本层 code≠OK 折 Error 上屏, 不复写拒因文案)。
 * ageOverrides: 工龄/司龄手改 (undefined = 不改; 空串 = 恢复自动; 非空 = 覆写值)。
 */
export interface EmployeeAgeOverrides {
  workAge?: string
  serviceAge?: string
}

export async function saveEmployee(
  form: PersonnelEmployeeForm,
  ageOverrides: EmployeeAgeOverrides = {},
): Promise<string> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '保存员工')
  const empName = form.empName.trim()
  if (!empName) throw new Error('姓名为必填')
  if (form.sex === null) throw new Error('性别为必填')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    empNo: form.empNo.trim(),
    empName,
    sex: form.sex,
    mobile: form.mobile.trim(),
    email: form.email.trim(),
    departmentId: form.departmentId || undefined,
    positionId: form.positionId || undefined,
    hireDate: form.hireDate || undefined,
    probationMonths: form.probationMonths,
    remark: form.remark.trim(),
    account: form.account.trim(),
    seatNo: form.seatNo.trim(),
    workType: form.workType,
  }
  if (ageOverrides.workAge !== undefined) body.workAge = ageOverrides.workAge
  if (ageOverrides.serviceAge !== undefined) body.serviceAge = ageOverrides.serviceAge
  const view = unwrap(await post<Envelope<{ id?: string }>>('/personnel/employee/save', body), '保存员工')
  return text(view.id)
}

/**
 * 确认入职 (-1 → 1/2)。
 * 未来入职日不在前端拦 —— 放行给后端 PER-1006 出原句 (有意偏离原站静默 no-op 的显式报错, 文案单源后端)。
 * P2 办理入职岗位信息段 (全部可空 = 保持建档值): 部门/岗位/职级/工作地点/用工性质传了才写回主档。
 */
interface EntryJobFields {
  departmentId?: string
  positionId?: string
  jobLevelId?: string
  workPlaceId?: string
  workType?: number | null
}

export async function confirmEntry(
  id: string, hireDate: string, probationMonths: number, job: EntryJobFields = {},
): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '确认入职')
  if (!hireDate) throw new Error('入职日期为必填')
  unwrap(await post<Envelope<unknown>>('/personnel/employee/confirm-entry', {
    id,
    hireDate,
    probationMonths,
    departmentId: job.departmentId || undefined,
    positionId: job.positionId || undefined,
    jobLevelId: job.jobLevelId || undefined,
    workPlaceId: job.workPlaceId || undefined,
    workType: job.workType ?? undefined,
  }), '确认入职')
}

/** 转正 (1 → 2); formalDate 空串 = 当天 (后端支持提前/延后转正); note = 转正备注 (落转正单, 可空) */
export async function formalizeEmployee(id: string, formalDate: string, note = ''): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '办理转正')
  unwrap(await post<Envelope<unknown>>('/personnel/employee/formalize', {
    id, formalDate: formalDate || undefined, note: note.trim() || undefined,
  }), '办理转正')
}

/** 发起转正审批 (建待确认转正单 + 审批单; 员工保持试用, HR 稍后确认转正收口) */
export async function formalApplyForEmployee(
  id: string, formalDate: string, note: string, approverUserIds: string[],
): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '发起转正审批')
  if (!approverUserIds.length) throw new Error('提交审批须至少选择一名审批人')
  unwrap(await post<Envelope<unknown>>('/personnel/employee/formal-apply', {
    id, formalDate: formalDate || todayText(), note: note.trim() || undefined, approverUserIds,
  }), '发起转正审批')
}

/** 调整转正日期 (改试用期月数重算应转正日; 仅试用期员工, 服务端闸状态) */
export async function adjustProbation(id: string, probationMonths: number): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '调整转正日期')
  unwrap(await post<Envelope<unknown>>('/personnel/employee/probation-adjust', { id, probationMonths }), '调整转正日期')
}

/** 删除员工 (任意状态可删: 落回收站快照, 30 天内可还原) */
export async function removeEmployee(id: string): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '删除员工')
  // 删除端点 data 恒 null (ApiResult<Void>), 只判信封 code (unwrapVoid), 不走 unwrap 的非空闸
  const env = await post<Envelope<null>>('/personnel/employee/delete', { id })
  unwrapVoid(env, '删除员工')
}

/** 发起离职 (1/2 → 3 挂「待离职」; 未来离职日放行, 到点后另行确认) */
export async function applyLeave(form: PersonnelLeaveForm): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '发起离职')
  if (form.leaveType === null) throw new Error('离职类型为必填')
  if (!PASSIVE_LEAVE_TYPE_OPTIONS.some((t) => t.code === form.leaveType)) {
    throw new Error('人事入口只支持被动离职，主动离职须由本人从审批中心发起')
  }
  if (form.leaveReason === null) throw new Error('离职原因为必填')
  if (!form.leaveDate) throw new Error('离职日期为必填')
  if (form.submitApproval && !(form.approverUserIds ?? []).length) {
    throw new Error('提交审批须至少选择一名审批人')
  }
  const body: Record<string, unknown> = {
    employeeId: form.employeeId,
    leaveType: form.leaveType,
    leaveReason: form.leaveReason,
    leaveReasonDesc: form.leaveReasonDesc.trim(),
    leaveDate: form.leaveDate,
    remark: form.remark.trim(),
    submitApproval: form.submitApproval || undefined,
    approverUserIds: form.submitApproval ? form.approverUserIds : undefined,
  }
  unwrap(await post<Envelope<unknown>>('/personnel/leave/apply', body), '发起离职')
}

/** 调整离职信息 (待确认单改类型/原因/日期/备注, id = 离职单 id; 不触状态机) */
export async function updateLeaveSlip(form: {
  slipId: string
  leaveType: number
  /** 刀⑤ D36: 原因类别选填 (null = 清空类别, 文字走 leaveReasonDesc) */
  leaveReason: number | null
  leaveReasonDesc: string
  leaveDate: string
  remark: string
}): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '调整离职信息')
  unwrap(await post<Envelope<unknown>>('/personnel/leave/update', {
    id: form.slipId,
    leaveType: form.leaveType,
    leaveReason: form.leaveReason ?? undefined,
    leaveReasonDesc: form.leaveReasonDesc.trim(),
    leaveDate: form.leaveDate,
    remark: form.remark.trim(),
  }), '调整离职信息')
}

/** 取消离职 (原站 cancel_leave 口径: 回发起前状态, 待确认单置已撤销) */
export async function cancelLeaveForEmployee(employeeId: string): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '取消离职')
  unwrap(await post<Envelope<unknown>>('/personnel/leave/cancel', { empId: employeeId }), '取消离职')
}

/**
 * 确认离职 (3 → 4)。离职确认吃的是离职单 id, 列表行上没有 —— 先按员工详情拿最近一张待确认单,
 * 再走 /leave/confirm; 未到离职日被拒 PER-1026 原句上屏 (前端不预拦, 口径单源后端)。
 */
export async function confirmLeaveForEmployee(employeeId: string): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '确认离职')
  const detail = await fetchPersonnelDetail(employeeId)
  if (!detail.employee) throw new Error('员工不存在或已删除')
  if (!detail.leavePending || !detail.leaveSlipId) throw new Error('该员工没有待确认的离职单，可能已被处理')
  unwrap(await post<Envelope<unknown>>('/personnel/leave/confirm', { id: detail.leaveSlipId }), '确认离职')
}

/**
 * 发起异动 (在职 1/2 可用; 在途单唯一 PER-1042)。
 * confirmNow = 提交后立即调 /transfer/confirm 写回主档; 不勾则单据挂起 ——
 * 详情端点已回 pendingTransferId, 花名册详情抽屉里有「确认调岗生效」再确认入口。
 */
export async function applyTransfer(form: PersonnelTransferForm, confirmNow: boolean): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '发起异动')
  if (form.taskType === null) throw new Error('异动类型为必填')
  if (!form.effectiveDate) throw new Error('生效日期为必填')
  if (!form.newDepartmentId && !form.newPositionId) throw new Error('异动至少需指定新部门或新岗位之一')
  if (form.submitApproval && !(form.approverUserIds ?? []).length) {
    throw new Error('提交审批须至少选择一名审批人')
  }
  const body: Record<string, unknown> = {
    employeeId: form.employeeId,
    taskType: form.taskType,
    newDepartmentId: form.newDepartmentId || undefined,
    newPositionId: form.newPositionId || undefined,
    effectiveDate: form.effectiveDate,
    changeReason: form.changeReason.trim(),
    submitApproval: form.submitApproval || undefined,
    approverUserIds: form.submitApproval ? form.approverUserIds : undefined,
  }
  const slip = unwrap(await post<Envelope<Record<string, unknown>>>('/personnel/transfer/apply', body), '发起异动')
  if (confirmNow && !form.submitApproval) {
    const slipId = text(slip.id)
    if (!slipId) throw new Error('发起异动失败：服务端没有返回异动单号')
    unwrap(await post<Envelope<unknown>>('/personnel/transfer/confirm', { id: slipId }), '确认异动')
  }
}

/**
 * 按员工确认待生效调岗 (详情抽屉入口): 先拉员工详情拿 pendingTransferId (后端补齐字段),
 * 无在途单抛人话; 再走 /transfer/confirm, 新部门/岗位写回主档。
 * 单据已被处理 (PER-1044 已生效不可重复确认) 的拒因由后端原句经信封上屏, 本层不复写。
 */
export async function confirmTransferForEmployee(employeeId: string): Promise<void> {
  assertApiOn(PERSONNEL_API_ON, '人事花名册', '确认调岗生效')
  const detail = await fetchPersonnelDetail(employeeId)
  if (!detail.employee) throw new Error('员工不存在或已删除')
  if (!detail.pendingTransferId) throw new Error('该员工没有待生效的异动单，可能已被处理')
  unwrap(await post<Envelope<unknown>>('/personnel/transfer/confirm', { id: detail.pendingTransferId }), '确认调岗生效')
}
