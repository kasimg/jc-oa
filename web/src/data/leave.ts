// 假期管理数据层 — /attendanceleave 页单源 (V146 刀3: 假种字典/假期方案/余额调整/余额流水)
// 从 attendance.ts 同域拆分 (该文件已 725 行贴红线 G 软线 800, 新刀不再往里塞); 考勤组/打卡/月报仍在 attendance.ts。
// 契约照后端实装 (server com.jc.oa.hros.attendance, 真轨 8113 报文核对):
//   读 GET /api/attendance/leave-types (data.rows = {rows[]} 假种字典, 无分页)、
//     GET /api/attendance/leave-schemas (data.rows = {rows[]}; seniorityTiers[].days BigDecimal 序列化成字符串)、
//     GET /api/attendance/leave-balance-logs (data.rows = {rows[]}; year/employeeId/leaveType 可选筛选);
//     Long/BigDecimal 经 Jackson 序列化成字符串, 本层统一 Number 收敛 (小数天数保真)。
//   写 POST /api/attendance/leave-type/save (按 code upsert) | delete (2026-12-23: 仅 9/10/11/12/14 可删,
//     有引用拒删/名称唯一等闸在后端 AttendanceLeaveTypeValidator, 前端只出白名单码位删除钮);
//     leave-schema/save (seniorityTiers 传 JSON 字符串) | delete、leave-balance/adjust
//     (action 1发放/2扣减/3清零; 扣减传正数后端折负, 超余拒 ATT-1071 原句)。
//     HTTP 恒 200, 业务失败走信封 code (ATT-1xxx), 本层把 code≠OK 折成 Error(后端原句人话) ——
//     拒因文案单源在后端 AttendanceErrorCode (年资档升序闸 ATT-1068 / 余额不足 ATT-1071 一律原句上屏)。
// 假种码位 V146 换轨、词面 V149 对齐原站两源证据 (bundle holiday_type 枚举 + vacation_type_list
// 实捕): 1事假/2病假(V282 改; V149 原站词面「短期病假」)/3婚假/4丧假/5年假/6调休假/7产假/
// 8陪产假/9路途假/10探亲假/11看护假/12非出勤假/13产检假/14哺乳假; 5/6 是额度假种 (hasBalance)。
// 轨口径照 org/personnel/social 裁决 (红线 G): 只认真轨; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, trimText, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { moneyMax } from '@/utils/format'
import {
  EXPIRY_MODES, isAnnualLeaveCode, LEAVE_ANNUAL_CODE, schemaAssignError, tiersError,
} from './leaveSchema'

/** 域开关 (与 attendance.ts 同一 attendance 域; 缺省未设置 VITE_API_DOMAINS = 真 API) */
const LEAVE_API_ON: boolean = domainOn('attendance')

// ──── 枚举与值域常量 (红线 A3: 状态/枚举标签映射只住 data 层; 码值照后端 enums 实装) ────

/** 假种码锚点 (V146 换轨; 完整 14 码清单见 LEAVE_TYPE_FALLBACKS) */
export const LEAVE_CODES = {
  personal: 1,
  sickShort: 2,
  marriage: 3,
  bereavement: 4,
  annual: LEAVE_ANNUAL_CODE,
  compensatory: 6,
  maternity: 7,
  paternity: 8,
  journey: 9,
  homeLeave: 10,
  careLeave: 11,
  nonAttend: 12,
  prenatal: 13,
  nursing: 14,
} as const

/** 假种码上限 (后端 save 闸同口径 1~14) */
export const LEAVE_CODE_MAX = 14

/** 允许删除的假种码位 (与后端 AttendanceConstants.LEAVE_TYPE_DELETABLE_CODES 双源同值: 9/10/11/12/14) */
export const LEAVE_TYPE_DELETABLE_CODES: readonly number[] = [9, 10, 11, 12, 14]

/** 该假种码是否允许删除 (前端行钮显隐判据; 后端 delete 白名单兜底) */
export function isLeaveTypeDeletable(code: number): boolean {
  return LEAVE_TYPE_DELETABLE_CODES.includes(code)
}

/** 最小申请单位按分钟制编辑的假种码 (事假 1: V207 改 60 = 最小 1 小时; 调休假 6: 拍板 18 半小时起/递增)。
 * 其余按天假种走上午/下午半天档 (0.5 天粒度), min_minutes 不参与校验 (V200 文件头) ——
 * 假种编辑弹窗按此分层显示 (分钟输入框 vs 「按半天（0.5 天）」), 库值一律不动 (2026-11-05 拍板)。 */
export const MINUTE_BASED_LEAVE_CODES: readonly number[] = [1, 6]

/** 假种下拉兜底 (码位 V146、2 号 V282 改名「病假」; 字典读口失败/未拉到时启用 — 与后端 leave-types 种子同词, 发起审批弹窗等消费) */
export const LEAVE_TYPE_FALLBACKS: readonly { code: number; label: string }[] = [
  { code: 1, label: '事假' },
  { code: 2, label: '病假' },
  { code: 3, label: '婚假' },
  { code: 4, label: '丧假' },
  { code: 5, label: '年假' },
  { code: 6, label: '调休假' },
  { code: 7, label: '产假' },
  { code: 8, label: '陪产假' },
  { code: 9, label: '路途假' },
  { code: 10, label: '探亲假' },
  { code: 11, label: '看护假' },
  { code: 12, label: '非出勤假' },
  { code: 13, label: '产检假' },
  { code: 14, label: '哺乳假' },
]

/** 假种单位码 (1 天 / 2 小时) */
export const LEAVE_UNITS = { day: 1, hour: 2 } as const

/** 假种单位下拉 */
export const LEAVE_UNIT_OPTIONS: readonly { code: number; label: string }[] = [
  { code: LEAVE_UNITS.day, label: '天' },
  { code: LEAVE_UNITS.hour, label: '小时' },
]

/** 余额调整动作 (1 发放 / 2 扣减 / 3 清零; 扣减传正数后端折负) */
export const ADJUST_ACTIONS = { grant: 1, deduct: 2, set: 3, clear: 4 } as const

/** 余额调整动作下拉 (3 设为指定值 = 配给刀②; 4 清零对齐后端 BALANCE_CLEAR — 旧值 3 一直错发被后端拒, 活缺陷顺手修) */
export const ADJUST_ACTION_OPTIONS: readonly { code: number; label: string }[] = [
  { code: ADJUST_ACTIONS.grant, label: '发放' },
  { code: ADJUST_ACTIONS.deduct, label: '扣减' },
  { code: ADJUST_ACTIONS.set, label: '设为指定值' },
  { code: ADJUST_ACTIONS.clear, label: '清零' },
]

// ──── 假种规则参数 (V208 hros_leave_type.ext; 形状照后端 ApprovalLeaveRuleTexts/V210 种子头注) ────

/** 假种规则参数编辑形状 (键缺省 = 不启用; entitlement 资格标记由种子管理, 本表单只编辑可调项) */
export interface LeaveRuleFields {
  /** 必填附件名 (空 = 不强制; 发起时无附件拒 APR-1122, 如「医院证明」「结婚证」) */
  attachLabel: string
  /** 附件触发阈值天 (本单折天 ≥ 阈值才必填, 如病假 1; 空 = 有附件名即恒必填) */
  attachMinDays: number | null
  /** 自然月上限天 (产检假每月 1 天; 空 = 不启用) */
  monthlyCapDays: number | null
  /** 单笔天数上限 (丧假 6; 空 = 不启用) */
  maxDays: number | null
}

/** 规则参数空形状 */
export function emptyLeaveRuleFields(): LeaveRuleFields {
  return { attachLabel: '', attachMinDays: null, monthlyCapDays: null, maxDays: null }
}

/** ext JSON → 编辑形状 (脏 JSON/缺键折空 — 读侧容错同后端 ApprovalLeaveRuleUtils) */
export function parseLeaveRuleExt(raw: string): LeaveRuleFields {
  const out = emptyLeaveRuleFields()
  if (!raw.trim()) return out
  try {
    const o = JSON.parse(raw) as Record<string, unknown>
    out.attachLabel = typeof o.attachLabel === 'string' ? o.attachLabel : ''
    out.attachMinDays = ruleNum(o.attachMinDays)
    out.monthlyCapDays = ruleNum(o.monthlyCapDays)
    out.maxDays = ruleNum(o.maxDays)
    return out
  } catch {
    return out
  }
}

/** 编辑形状 → ext JSON (全空折空串 = 请求不带, 后端保持原值) */
export function buildLeaveRuleExt(f: LeaveRuleFields): string {
  const label = f.attachLabel.trim()
  if (!label && f.attachMinDays == null && f.monthlyCapDays == null && f.maxDays == null) return ''
  return JSON.stringify({
    attachLabel: label || undefined,
    attachMinDays: f.attachMinDays ?? undefined,
    monthlyCapDays: f.monthlyCapDays ?? undefined,
    maxDays: f.maxDays ?? undefined,
  })
}

function ruleNum(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}

/** 产假子类型选项 (ext.maternityKind; 天数由后端按子类型+多胞胎自动核算, 文案随政策) */
export const MATERNITY_KIND_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '正常产（128 天）' },
  { code: 2, label: '难产（128+15 天）' },
  { code: 3, label: '流产·未满4月（15 天）' },
  { code: 4, label: '流产·满4月（42 天）' },
  { code: 5, label: '流产·满7月（72 天）' },
]

/** 丧假亲属关系选项 (ext.relativeType; 政策仅限直系四类) */
export const RELATIVE_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '父母' },
  { code: 2, label: '配偶' },
  { code: 3, label: '子女' },
  { code: 4, label: '配偶父母' },
]

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long/BigDecimal 序列化成字符串) ────

/** 假种字典行 (LeaveTypeView; code 即主键, save 按 code upsert) */
export interface LeaveTypeRow {
  code: number
  name: string
  hasSalary: boolean
  hasBalance: boolean
  unit: number
  color: string
  sortOrder: number
  isDefault: boolean
  enabled: boolean
  /** 最小申请单位分钟 (V200: 下限兼步长, 0 = 不限; 发起请假按此校验, unit=天 的额度种走半天档不受此校验) */
  minMinutes: number
  /** 假种规则参数 JSON 原文 (V208 直出; 形状见 parseLeaveRuleExt) */
  ruleExt: string
}

/** 假种新增/编辑表单 (照 LeaveTypeSaveRequest; code 空 = 未填由校验拦) */
export interface LeaveTypeForm {
  code: number
  name: string
  hasSalary: boolean
  hasBalance: boolean
  unit: number
  color: string
  sortOrder: number
  isDefault: boolean
  enabled: boolean
  minMinutes: number
  /** 规则参数 JSON 串 (buildLeaveRuleExt 折出; 空串 = 请求不带, 后端保持原值) */
  ruleExt: string
}

/** 最小申请单位上限分钟 (后端 V200 CHECK 0~1440 同口径) */
export const LEAVE_MIN_MINUTES_MAX = 1440

/** 年资档 (minYears 满 X 年 → days Y 天; 后端 ATT-1068 闸: 按 minYears 升序且 days 为正) */
export interface LeaveSchemaTier {
  minYears: number
  days: number
}

/** 年度天数 (非年假方案按自然年拆分: year 归属年度, days 该年度分配天数) */
export interface LeaveSchemaYearDay {
  year: number
  days: number
}

/** 年假方案适用范围 (hros_leave_schema.assign JSONB; 仅年假方案生效, 三维全空 = 全员适用) */
interface LeaveSchemaAssign {
  /** 适用部门 id (hros_department, 字符串化 Long; 含子树语义在服务端) */
  deptIds: string[]
  /** 适用员工 id (sys_user, 字符串化 Long) */
  userIds: string[]
  /** 适用角色 id (sys_role, 字符串化 Long; 动态判定直接启用角色) */
  roleIds: string[]
}

/** 假期方案行 (LeaveSchemaView; 年资档/非年假分配字段/年假适用范围三维) */
export interface LeaveSchemaRow {
  id: string
  leaveType: number
  leaveTypeText: string
  name: string
  expiryMode: number
  expiryModeText: string
  autoGrant: boolean
  seniorityTiers: LeaveSchemaTier[]
  /** 非年假: 分配员工 id 列表 */
  employeeIds?: string[]
  /** 非年假: 分配员工姓名列表 */
  employeeNames?: string[]
  /** 非年假: 假期开始日期 YYYY-MM-DD */
  startDate?: string
  /** 非年假: 假期结束日期 YYYY-MM-DD */
  endDate?: string
  /** 非年假: 按自然年年度天数 */
  yearDays?: LeaveSchemaYearDay[]
  /** 非年假: 总天数 */
  daysTotal?: number
  priority: number
  enabled: boolean
  /** 年假方案适用范围 (非年假/未配置 = 三维全空) */
  assign?: LeaveSchemaAssign
}

/** 假期方案新增/编辑表单 (tiers/yearDays 前端持数组, save 时折 JSON 字符串传后端) */
export interface LeaveSchemaForm {
  id: string
  /** null = 下拉被 ❌ 清空 (未选, 保存时薄预检拦) */
  leaveType: number | null
  name: string
  /** null = 下拉被 ❌ 清空 (未选, 保存时薄预检拦) */
  expiryMode: number | null
  autoGrant: boolean
  tiers: LeaveSchemaTier[]
  /** 非年假: 分配员工多选 */
  employeeIds?: string[]
  /** 非年假: 假期开始日期 */
  startDate?: string
  /** 非年假: 假期结束日期 */
  endDate?: string
  /** 非年假: 按自然年年度天数 */
  yearDays?: LeaveSchemaYearDay[]
  priority: number
  enabled: boolean
  /** 年假方案适用范围三维 (全空 = 全员适用) */
  deptIds?: string[]
  userIds?: string[]
  roleIds?: string[]
}
/** 余额流水行 (LeaveBalanceLogView; days 带符号, 负 = 扣减/超休回冲) */
export interface LeaveBalanceLogRow {
  id: string
  employeeId: string
  employeeName: string
  leaveType: number
  leaveTypeText: string
  statYear: number
  changeType: number
  changeTypeText: string
  days: number
  balanceAfter: number
  sourceFormId: string
  remark: string
  createdAt: string
  /** 佐证附件 (F-D9: 手动调整附件留痕此前只进不出; 其余变动恒空) */
  attachments?: BalanceAttachmentRef[]
}

/** 附件引用三元组 (id/name/path, 与 BalanceAdjustInput.attachments 同形状) */
interface BalanceAttachmentRef {
  id: string
  name: string
  path: string
}

/** 余额流水的查询参数 (year/employeeId/leaveType 空串 = 未筛选) */
interface LeaveLogQuery {
  year: string
  employeeId: string
  leaveType: string
}

/** 余额手动调整入参 (照 LeaveBalanceAdjustRequest; statYear 收字符串由本层折数; 配给刀②起原因必填) */
export interface BalanceAdjustInput {
  employeeId: string
  /** null = 下拉被 ❌ 清空 (未选, 保存时薄预检拦) */
  leaveType: number | null
  statYear: string
  /** null = 下拉被 ❌ 清空 (未选, 保存时薄预检拦) */
  action: number | null
  days: number
  remark: string
  /** 佐证附件 (后端能力 V209 就位; 本期调整弹窗不出上传件 — 划界: 待通用上传组件, 台账页可后补) */
  attachments?: { id: string; name: string; path: string }[]
}

/** 余额批量手动调整入参 (多选员工共用动作/假种/年度/天数/原因) */
export interface BalanceAdjustBatchInput extends Omit<BalanceAdjustInput, 'employeeId' | 'attachments'> {
  employeeIds: string[]
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

/** 假种字典缓存 (全 14 行含停用; 下拉类消费走 leaveTypeOptions 过滤 enabled) */
export const ATT_LEAVE_TYPES = reactive<LeaveTypeRow[]>([])
export const ATT_LEAVE_SCHEMAS = reactive<LeaveSchemaRow[]>([])
export const ATT_LEAVE_LOGS = reactive<LeaveBalanceLogRow[]>([])

// ──── 行归一化 (照 attendance/social 先例: 后端行按 unknown 收, 逐键落形状, 缺键出空串/兜底) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function numOr(v: unknown, fallback: number): number {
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
/** id 数组归一: 非数组退化 [], 元素字符串化去空 (Long→string 全局口径直存) */
function idList(v: unknown): string[] {
  return Array.isArray(v) ? v.map((x) => (x == null ? '' : String(x))).filter((x) => x !== '') : []
}

function toLeaveTypeRow(r: Record<string, unknown>): LeaveTypeRow {
  return {
    code: numOr(r.code, 0),
    name: text(r.name),
    hasSalary: boolOr(r.hasSalary, false),
    hasBalance: boolOr(r.hasBalance, false),
    unit: numOr(r.unit, LEAVE_UNITS.day),
    color: text(r.color),
    sortOrder: numOr(r.sortOrder, 0),
    isDefault: boolOr(r.isDefault, false),
    enabled: boolOr(r.enabled, true),
    minMinutes: numOr(r.minMinutes, 30),
    ruleExt: text(r.ext),
  }
}

function toSchemaRow(r: Record<string, unknown>): LeaveSchemaRow {
  const tiers = listOf<Record<string, unknown>>(r.seniorityTiers) ?? []
const yearDays = (listOf<Record<string, unknown>>(r.yearDays) ?? [])
    .map((y) => ({ year: numOr(y.year, 0), days: numOr(y.days, 0) }))
  const assign = r.assign != null && typeof r.assign === 'object' ? r.assign as Record<string, unknown> : {}
  return {
    id: text(r.id),
    leaveType: numOr(r.leaveType, 0),
    leaveTypeText: text(r.leaveTypeText),
    name: text(r.name),
    expiryMode: numOr(r.expiryMode, EXPIRY_MODES.naturalYear),
    expiryModeText: text(r.expiryModeText),
    autoGrant: boolOr(r.autoGrant, false),
    seniorityTiers: tiers.map((t) => ({ minYears: numOr(t.minYears, 0), days: numOr(t.days, 0) })),
    employeeIds: (listOf<unknown>(r.employeeIds) ?? []).map((v) => text(v)),
    employeeNames: (listOf<unknown>(r.employeeNames) ?? []).map((v) => text(v)),
    startDate: text(r.startDate),
    endDate: text(r.endDate),
    yearDays,
    daysTotal: numOr(r.daysTotal, yearDays.reduce((sum, y) => sum + y.days, 0)),
    priority: numOr(r.priority, 0),
    enabled: boolOr(r.enabled, true),
    assign: {
      deptIds: idList(assign.deptIds),
      userIds: idList(assign.userIds),
      roleIds: idList(assign.roleIds),
    },
  }
}

function toLogRow(r: Record<string, unknown>): LeaveBalanceLogRow {
  return {
    id: text(r.id),
    employeeId: text(r.employeeId),
    employeeName: text(r.employeeName),
    leaveType: numOr(r.leaveType, 0),
    leaveTypeText: text(r.leaveTypeText),
    statYear: numOr(r.statYear, 0),
    changeType: numOr(r.changeType, 0),
    changeTypeText: text(r.changeTypeText),
    days: numOr(r.days, 0),
    balanceAfter: numOr(r.balanceAfter, 0),
    sourceFormId: text(r.sourceFormId),
    remark: text(r.remark),
    createdAt: text(r.createdAt),
    attachments: listOf<BalanceAttachmentRef>(r.attachments) ?? undefined,
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 视图读面失败走 readWithToast) ────

/** 假种字典全量 (无分页; 含停用行, 下拉类自行过滤 enabled) */
const leaveTypesSeq = reqSeq()

export async function loadLeaveTypes(): Promise<void> {
  const my = leaveTypesSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>('/attendance/leave-types'), '读取假种字典')
  const rows = listOf<Record<string, unknown>>(shell.rows?.rows) ?? []
  if (!leaveTypesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length, ...rows.map(toLeaveTypeRow))
}

/** 假期方案全量 (无分页) */
const leaveSchemasSeq = reqSeq()

export async function loadLeaveSchemas(): Promise<void> {
  const my = leaveSchemasSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>('/attendance/leave-schemas'), '读取假期方案')
  const rows = listOf<Record<string, unknown>>(shell.rows?.rows) ?? []
  if (!leaveSchemasSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  ATT_LEAVE_SCHEMAS.splice(0, ATT_LEAVE_SCHEMAS.length, ...rows.map(toSchemaRow))
}

/** 余额流水的筛选查询 (年/员工/假种; 写口不自动重拉 — 流水页自行按筛选刷新) */
const leaveBalanceLogsSeq = reqSeq()

export async function loadLeaveBalanceLogs(q: LeaveLogQuery): Promise<void> {
  const my = leaveBalanceLogsSeq.next()
  const params = new URLSearchParams()
  const year = trimText(q.year)
  if (year) params.set('year', year)
  if (q.employeeId) params.set('employeeId', q.employeeId)
  if (q.leaveType) params.set('leaveType', q.leaveType)
  const qs = params.toString()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/leave-balance-logs${qs ? `?${qs}` : ''}`), '读取余额流水')
  const rows = listOf<Record<string, unknown>>(shell.rows?.rows) ?? []
  if (!leaveBalanceLogsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  ATT_LEAVE_LOGS.splice(0, ATT_LEAVE_LOGS.length, ...rows.map(toLogRow))
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/**
 * 新增/编辑假种 (code 即 upsert 主键: 存在改、不存在建; 码 1~14 后端闸同口径)。
 * 名称/码位前端薄预检, 在用闸等拒因一律以后端信封原句上屏; 成功后重拉字典。
 */
export async function saveLeaveType(form: LeaveTypeForm): Promise<void> {
  assertApiOn(LEAVE_API_ON, '假期管理', '保存假种')
  if (!Number.isInteger(form.code) || form.code < 1 || form.code > LEAVE_CODE_MAX) {
    throw new Error(`假种代码须为 1~${LEAVE_CODE_MAX} 的整数`)
  }
  const name = form.name.trim()
  if (!name) throw new Error('假种名称为必填')
  if (!Number.isInteger(form.minMinutes) || form.minMinutes < 0 || form.minMinutes > LEAVE_MIN_MINUTES_MAX) {
    throw new Error(`最小申请单位须为 0~${LEAVE_MIN_MINUTES_MAX} 的整数分钟（0 = 不限）`)
  }
  const body: Record<string, unknown> = {
    code: form.code,
    name,
    hasSalary: form.hasSalary,
    hasBalance: form.hasBalance,
    unit: form.unit,
    color: form.color.trim(),
    sortOrder: form.sortOrder,
    isDefault: form.isDefault,
    enabled: form.enabled,
    minMinutes: form.minMinutes,
    ext: form.ruleExt.trim() || undefined,
  }
  unwrap(await post<Envelope<unknown>>('/attendance/leave-type/save', body), '保存假种')
  await loadLeaveTypes()
}

/** 删除假种 (软删; 仅白名单码位; 信息后重拉字典; 有引用/非白名单等后端拒因原句上屏) */
export async function deleteLeaveType(code: number): Promise<void> {
  assertApiOn(LEAVE_API_ON, '假期管理', '删除假种')
  if (!Number.isInteger(code)) throw new Error('假种代码须为整数')
  if (!isLeaveTypeDeletable(code)) throw new Error('该假期类型不支持删除')
  unwrapVoid(await post<Envelope<null>>('/attendance/leave-type/delete', { code }), '删除假种')
  await loadLeaveTypes()
}

/**
 * 新增/编辑假期方案 (id 空 = 新增):
 * 年假: 年资档折 JSON 字符串, 乱序/负数后端拒 ATT-1068, 前端 tiersError 同判据先拦;
 * 非年假: 起止日期 + 员工多选 + 按年度天数, 前端 schemaAssignError 预检, 后端 ATT-1121~1125 严闸兜底。
 * 成功后重拉方案列表。
 */
export async function saveLeaveSchema(form: LeaveSchemaForm): Promise<void> {
  assertApiOn(LEAVE_API_ON, '假期管理', '保存假期方案')
  if (!form.leaveType) throw new Error('假种为必填')
  const name = form.name.trim()
  if (!name) throw new Error('方案名称为必填')
  if (!form.expiryMode) throw new Error('有效期模式为必填')
let body: Record<string, unknown>
  if (isAnnualLeaveCode(form.leaveType)) {
    if (form.expiryMode !== EXPIRY_MODES.naturalYear && form.expiryMode !== EXPIRY_MODES.hireDate) {
      throw new Error('年假方案有效期模式须为自然年或入职日顺延')
    }
    const tierErr = tiersError(form.tiers)
    if (tierErr) throw new Error(tierErr)
    body = {
      id: form.id || undefined,
      leaveType: form.leaveType,
      name,
      expiryMode: form.expiryMode,
      autoGrant: form.autoGrant,
      seniorityTiers: JSON.stringify(form.tiers.map((t) => ({ minYears: t.minYears, days: t.days }))),
      priority: form.priority,
      enabled: form.enabled,
      deptIds: form.deptIds ?? [],
      userIds: form.userIds ?? [],
      roleIds: form.roleIds ?? [],
    }
  } else {
    if (form.expiryMode !== EXPIRY_MODES.dateRange) throw new Error('非年假方案有效期模式须为起止日期')
    const assignErr = schemaAssignError(form)
    if (assignErr) throw new Error(assignErr)
    body = {
      id: form.id || undefined,
      leaveType: form.leaveType,
      name,
      expiryMode: form.expiryMode,
      autoGrant: false,
      seniorityTiers: '[]',
      employeeIds: form.employeeIds ?? [],
      startDate: form.startDate ?? '',
      endDate: form.endDate ?? '',
      yearDays: JSON.stringify((form.yearDays ?? []).map((y) => ({ year: y.year, days: y.days }))),
      priority: form.priority,
      enabled: form.enabled,
      deptIds: [],
      userIds: [],
      roleIds: [],
    }
  }
  unwrap(await post<Envelope<unknown>>('/attendance/leave-schema/save', body), '保存假期方案')
  await loadLeaveSchemas()
}

/** 删除假期方案 (逻辑删; 成功后重拉方案列表) */
export async function deleteLeaveSchema(id: string): Promise<void> {
  assertApiOn(LEAVE_API_ON, '假期管理', '删除假期方案')
  if (!id) throw new Error('缺少方案 id')
  unwrapVoid(await post<Envelope<null>>('/attendance/leave-schema/delete', { id }), '删除假期方案')
  await loadLeaveSchemas()
}

/** 手动配给结果 (AttendanceAutoGrantResultView) */
interface AutoGrantResult {
  year: number
  granted: number
  skipped: number
}

/** 手动触发年假自动配给 (余额为空刀 2026-11-05: 幂等只补缺, 已有流水的员工自动跳过) */
export async function autoGrantLeaveYear(year: number): Promise<AutoGrantResult> {
  assertApiOn(LEAVE_API_ON, '假期管理', '触发年假自动配给')
  return unwrap(await post<Envelope<AutoGrantResult>>('/attendance/leave-schema/auto-grant', { year }),
    '触发年假自动配给')
}

/** 手动调整公共字段校验 + 请求体组装 (单人/批量共用; 必填闸文案同后端) */
function adjustFieldsOf(input: Omit<BalanceAdjustInput, 'employeeId'>): Record<string, unknown> {
  if (!input.leaveType) throw new Error('请选择假种')
  // 下拉 ❌ 清空落 null 的必填件 (后端动作值域闸兜底; 前端先拦, 免得静默提交 null)
  if (input.action === null) throw new Error('请选择调整动作')
  const year = trimText(input.statYear)
  if (!year) throw new Error('年度为必填')
  const clearing = input.action === ADJUST_ACTIONS.clear
  if (!clearing && !(input.days > 0)) throw new Error('天数须大于 0')
  return {
    leaveType: input.leaveType, statYear: year, action: input.action,
    days: clearing ? 0 : input.days, remark: input.remark.trim() || undefined,
  }
}

/**
 * 余额手动调整 (发放/扣减/清零; 扣减传正数后端折负, 超余拒 ATT-1071 原句「假期余额不足: 当前剩余 X」)。
 * 清零不传天数。不自动重拉列表 —— 余额/流水两个读面各自按手头筛选刷新 (调用方 saved 后触发)。
 */
export async function adjustLeaveBalance(input: BalanceAdjustInput): Promise<void> {
  assertApiOn(LEAVE_API_ON, '假期管理', '调整假期余额')
  if (!input.employeeId) throw new Error('请选择员工')
  const body = { employeeId: input.employeeId, ...adjustFieldsOf(input) }
  unwrapVoid(await post<Envelope<null>>('/attendance/leave-balance/adjust', body), '调整假期余额')
}

/** 多选员工批量手动调整 (同一事务, 任一员工失败整批回滚; 不自动重拉列表同单笔) */
export async function adjustLeaveBalances(input: BalanceAdjustBatchInput): Promise<void> {
  assertApiOn(LEAVE_API_ON, '假期管理', '调整假期余额')
  const ids = [...new Set(input.employeeIds.map((x) => String(x).trim()).filter(Boolean))]
  if (!ids.length) throw new Error('请选择员工')
  const body = { employeeIds: ids, ...adjustFieldsOf(input) }
  unwrapVoid(await post<Envelope<null>>('/attendance/leave-balance/adjust-batch', body), '调整假期余额')
}

// ──── 展示派生辅助 (标签/色档单源留 data 层, 视图不重复造; 红线 A3) ────

/** 假种文案: 字典现值优先 (码位复用/改名取当前名), 缺了吃行上 leaveTypeText, 再缺吃兜底码表, 都没有出 — */
export function leaveTypeTextOf(code: number, rowText?: string): string {
  return ATT_LEAVE_TYPES.find((t) => t.code === code)?.name
    || rowText
    || LEAVE_TYPE_FALLBACKS.find((t) => t.code === code)?.label
    || '—'
}

/** 全量假种下拉 (字典 enabled 行优先; 字典没拉到落兜底码表 — 发起审批弹窗等消费) */
export function leaveTypeOptions(): { code: number; label: string }[] {
  const rows = ATT_LEAVE_TYPES.filter((t) => t.enabled)
  if (!rows.length) return [...LEAVE_TYPE_FALLBACKS]
  return rows.map((t) => ({ code: t.code, label: t.name }))
}

/** 假种字典行 (码查; 未加载/查无 = null —— 单位「天/小时」判定单源, 调用方按天兜底) */
export function leaveTypeRowOf(code: number | null | undefined): LeaveTypeRow | null {
  if (code === null || code === undefined) return null
  return ATT_LEAVE_TYPES.find((t) => t.code === code) ?? null
}

/**
 * 请假发起走「按小时档」(日期+时刻/时长 X.X 小时) 判据单源: 假种单位 = 小时, 或事假
 * (2026-11-05 拍板库值一律不动: 事假 unit 留「天」但按分钟制申请, 见 MINUTE_BASED_LEAVE_CODES)。
 * server 侧同口径 (ApprovalAttendanceRuleValidator.byHour 与 web 同值双源)。
 */
export function isHourLeaveType(code: number | null | undefined, unit: number | null | undefined): boolean {
  return unit === LEAVE_UNITS.hour || code === LEAVE_CODES.personal
}

/** 额度假种下拉 (enabled 且 hasBalance; 余额授予/手动调整消费 — 兜底只 5 年假 / 6 调休假) */
export function balanceLeaveTypeOptions(): { code: number; label: string }[] {
  const rows = ATT_LEAVE_TYPES.filter((t) => t.enabled && t.hasBalance)
  if (!rows.length) {
    return LEAVE_TYPE_FALLBACKS
      .filter((t) => t.code === LEAVE_CODES.annual || t.code === LEAVE_CODES.compensatory)
      .map((t) => ({ code: t.code, label: t.label }))
  }
  return rows.map((t) => ({ code: t.code, label: t.name }))
}

/** 单位码 → 文案 (未知码回落「天」) */
export function leaveUnitText(unit: number): string {
  return unit === LEAVE_UNITS.hour ? '小时' : '天'
}

/** 带符号天数: 正数显 +、负数自带 -、零出 0 (千分位最多两位小数, moneyMax 单源; 余额流水「变动」列用) */
export function signedDaysText(days: number): string {
  return days > 0 ? `+${moneyMax(days)}` : moneyMax(days)
}

/** 变动方向色档: 负红正绿零灰 (badge up/down/mute; 余额流水「变动」列单源) */
export function signBadge(days: number): string {
  if (days < 0) return 'down'
  if (days > 0) return 'up'
  return 'mute'
}

/** 两态开关色档: 开 up、关 mute (假种「启用/额度种」、方案「启用」列单源; 列表控件统一刀自模板内联三元下沉) */
export function toggleBadge(on: boolean): string {
  return on ? 'up' : 'mute'
}

// ──── 发起请假表单读面 (刀B 2026-11-06; 失败抛错, 调用方折行内提示, 不弹 toast) ────

/** 我的假期余额行 (self 读口行键; 调休另有分钟账 V201, 天/分钟两套单位互斥) */
interface SelfLeaveBalanceRow {
  leaveType: number
  statYear: number
  remainingDays: number
  remainingMinutes: number | null
}

/** 我的在途占用行 (审批中单按假种聚合; 调休出 minutes, 其余出 days) */
interface SelfLeaveInflightRow {
  leaveType: number
  days: number | null
  minutes: number | null
}

export interface SelfLeaveBalances {
  rows: SelfLeaveBalanceRow[]
  inflight: SelfLeaveInflightRow[]
}

/** 我的假期余额 + 在途占用 (会话反查身份, 发起表单打开即拉) */
export async function fetchSelfLeaveBalances(): Promise<SelfLeaveBalances> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>, inflight?: unknown }>>(
    '/attendance/self/leave-balance'), '读取我的假期余额')
  return {
    rows: (listOf<Record<string, unknown>>(shell.rows?.rows) ?? []).map((r) => ({
      leaveType: numOr(r.leaveType, 0),
      statYear: numOr(r.statYear, 0),
      remainingDays: numOr(r.remainingDays, 0),
      remainingMinutes: r.remainingMinutes == null ? null : numOr(r.remainingMinutes, 0),
    })),
    inflight: (listOf<Record<string, unknown>>(shell.inflight) ?? []).map((r) => ({
      leaveType: numOr(r.leaveType, 0),
      days: r.days == null ? null : numOr(r.days, 0),
      minutes: r.minutes == null ? null : numOr(r.minutes, 0),
    })),
  }
}

/** 请假时长试算结果 (考勤日历逐出勤日 × 当日班次实际段, 与发起预检同一算法) */
export interface LeaveEstimate {
  hours: number
  days: number
  minutes: number
  naturalDays: number
  restDays: number
  /** false = 未挂考勤组 (全零, 不能请假) */
  hasGroup: boolean
}

/** 请假时长试算 (时段 0 = 全天档, 不传; 事假传 startTime/endTime → 窗口工时精算 V301) */
export async function fetchLeaveEstimate(start: string, end: string, startSlot: number, endSlot: number,
  startTime?: string, endTime?: string): Promise<LeaveEstimate> {
  const params = new URLSearchParams({ start, end })
  if (startSlot) params.set('startSlot', String(startSlot))
  if (endSlot) params.set('endSlot', String(endSlot))
  if (startTime) params.set('startTime', startTime)
  if (endTime) params.set('endTime', endTime)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/attendance/self/leave-estimate?${params.toString()}`), '试算请假时长')
  const r = shell.rows ?? {}
  return {
    hours: numOr(r.hours, 0),
    days: numOr(r.days, 0),
    minutes: numOr(r.minutes, 0),
    naturalDays: numOr(r.naturalDays, 0),
    restDays: numOr(r.restDays, 0),
    hasGroup: boolOr(r.hasGroup, true),
  }
}
