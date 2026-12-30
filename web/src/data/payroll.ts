// 薪酬配置面数据层 — /payroll 页单源 (契约照后端实装: server com.jc.oa.hros.payroll controller + dto 现读现抄)
//   读 GET /api/payroll/items (rows = 行数组, 非分页)、/templates (rows = {total,page,size,rows[]} 嵌套分页壳)、
//     /template?id (rows = 单模板行, itemIds 有序列定义)、/groups/options (候选行数组)、
//     /group?attendanceGroupId (rows = PayrollGroupDetailView, 考勤组的薪资配置; 配置可空)。
//     Long 键 (id/total/memberCount) 经全局 Jackson 序列化成字符串, 本层统一 Number/String 收敛。
//   写 POST /api/payroll/item|template|group 的 save/toggle/delete —— 薪资组已并入考勤组:
//     group 只留按考勤组 upsert 的 save (配置面), 组员即考勤组在册成员, member 端点已退役;
//     HTTP 恒 200, 业务失败走信封 code (SAL-1xxx), 本层把 code≠OK 折成 Error(后端原句人话) ——
//     拒因文案单源在后端 PayrollErrorCode, 不在这层复写 (系统项目禁删 SAL-1005 / 被模板引用拒删 SAL-1004 /
//     模板查无 SAL-1022 / 发薪日与周期越界 SAL-1023 一律原句上屏)。
// 轨口径照 org/personnel/approval/attendance 裁决 (红线 G): 只认真轨 —— mock 种子不做; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { queryServerFacets } from '@/data/tableFilterApi'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, makeBoot, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ensureOrgBoot, ORG_DEPT_TREE, deptSubtreeIds, type OrgDeptNode } from '@/data/org'
import { domainOn } from '@/utils/apiDomains'
import { loadPersonCandidates, PERSON_ARCHIVE } from '@/data/personSource'
import { currentPayrollZone } from '@/utils/payrollApi'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓 C7 口径一致) */
export const PAYROLL_API_ON: boolean = domainOn('payroll')

// ──── 枚举与值域常量 (红线 A3: 状态/枚举标签映射只住 data 层; 码值照后端 PayrollItemCategoryEnum) ────

/** 工资项目类别码 (1 应发 / 2 扣项) */
export const ITEM_CATEGORIES = { gross: 1, deduction: 2 } as const

/** 项目类别下拉 (表单; 列表展示文案吃后端 categoryText 单源) */
export const ITEM_CATEGORY_OPTIONS: readonly { code: number; label: string }[] = [
  { code: ITEM_CATEGORIES.gross, label: '应发' },
  { code: ITEM_CATEGORIES.deduction, label: '扣项' },
]

/** 项目类别色档: 应发 up / 扣项 warn (列表控件统一刀2批3 自页面内联三元下沉, A3 单源) */
export function itemCategoryBadge(category: number): string {
  return category === ITEM_CATEGORIES.gross ? 'up' : 'warn'
}

/** 固定值归类码 (V281/方案 D13: 1 基准值 / 2 每月手填; 仅计算类型 = 固定值适用, 非固定值恒基准值) */
export const FIXED_VALUE_MODES = { base: 1, monthly: 2 } as const

/** 固定值归类单选 (表单; 行展示吃后端 fixedValueModeText 单源) */
export const FIXED_VALUE_MODE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: FIXED_VALUE_MODES.base, label: '基准值' },
  { code: FIXED_VALUE_MODES.monthly, label: '每月手填' },
]

/** 发薪日 / 计薪周期月号值域 (后端 SAL-1023 闸同口径, 表单做 min/max 提示) */
export const PERIOD_DAY_MIN = 1
export const PERIOD_DAY_MAX = 31

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

/** 工资项目行 (PayrollItemView; isSystem 只由 V119 播种产生, 写侧不可改) */
export interface PayrollItemRow {
  id: string
  name: string
  category: number
  categoryText: string
  isSystem: boolean
  includeGross: boolean
  taxable: boolean
  includeNet: boolean
  includeCost: boolean
  sortOrder: number
  enabled: boolean
  /** 计算类型 (CALC_KINDS 码) + 后端词面 */
  valueKind: number
  valueKindText: string
  /** 固定值归类 (V281: 1 基准值 / 2 每月手填; 非固定值恒 1) + 后端词面 */
  fixedValueMode: number
  fixedValueModeText: string
  /** 项目配置: 日工资基数项 (事假/病假) / 全勤奖项 (日报及迟到早退扣款), 无配置位的类型恒空 */
  dayWageBaseItemIds: string[]
  fullAttendanceItemId: string
  /** v7 参数 (B 刀配置下沉): 病假比例 / 工龄系数 / 加班时薪, 空串 = 未配置走引擎缺省 */
  sickPercent: string
  seniorityPerYear: string
  otHourlyWage: string
  /** 项目绑定价 (D 刀 V234): 绑定项目编号 (kind 9 超量绩效必绑 / kind 1 按项目带出) + 单位行, 空 = 未绑 */
  projectCode: string
  unitPrices: { unit: string; price: string }[]
  unitFixed: { unit: string; amount: string }[]
  /** 比例×基数 (1a 刀 V248): 基数项目 id + 比例串 + 按组覆写行, 非 kind 11 恒空 */
  rateBaseItemId: string
  rate: string
  groupRates: { groupId: string; rate: string }[]
  /** 计时工资 (1c 刀 V250): 时薪项目 id, 非 kind 12 恒空 */
  hourWageBaseItemId: string
  /** 统计(合计) (kind 13): 源项目 id 有序去重 + 统计方式 (现只 SUM) */
  statSourceItemIds: string[]
  statOp: string
}

/** 计薪模板行 (PayrollTemplateView; itemIds = 有序列定义, 元素是项目 id 字符串) */
export interface PayrollTemplateRow {
  id: string
  name: string
  itemIds: string[]
  createdAt: string
}

/** 薪资配置 (挂考勤组; PayrollGroupView 配置面, 组员即考勤组在册成员不在此形状) */
interface PayrollGroupConfig {
  /** 配置行 id (hros_sal_group.id; 工资单/工资条存量快照 group_id 语义不变) */
  id: string
  /** 绑定考勤组 id/名 (服务端投影; 工资单组名 = 考勤组名) */
  attendanceGroupId: string
  attendanceGroupName: string
  payDay: number
  periodStartDay: number
  periodEndDay: number
  templateId: string
  templateName: string
  customDays: number
  formalAdjustMode: number
  formalAdjustModeText: string
}

/** 薪资配置保存入参 (照 PayrollGroupSaveRequest: 按考勤组 upsert, 无 id/name/enabled/部门) */
interface PayrollGroupConfigInput {
  attendanceGroupId: string
  payDay: number
  periodStartDay?: number
  periodEndDay?: number
  templateId: string
  customDays?: number
  formalAdjustMode?: number
}

/** 员工下拉候选 (人事域 employees 端点的消费侧投影, 只留选择要用的键) */
interface PayrollEmployeeOption {
  id: string
  name: string
}

/** 模板分页查询参数 (页码 1 起) */
interface PayrollTemplateQuery {
  keyword: string
  page: number
  size: number
}

/** 工资项目新增/编辑表单 (照 PayrollItemSaveRequest; id 空=新增; is_system/enabled 不吃 save) */
export interface PayrollItemForm {
  id: string
  name: string
  category: number | null // null = 下拉被 ❌ 清空 (未选, 保存时薄预检拦)
  includeGross: boolean
  taxable: boolean
  includeNet: boolean
  includeCost: boolean
  sortOrder: number
  valueKind: number | null // null = 下拉被 ❌ 清空 (未选, 保存时薄预检拦)
  /** 固定值归类 (V281; 仅 valueKind=1 有意义, 其它类型保存时归 1) */
  fixedValueMode: number
  dayWageBaseItemIds: string[]
  fullAttendanceItemId: string
  /** v7 参数 (B 刀配置下沉, 表单传空 = 引擎缺省) */
  sickPercent: string
  seniorityPerYear: string
  otHourlyWage: string
  /** 项目绑定价 (D 刀 V234): 绑定项目编号 + 单位行 (kind 9 必填, kind 1 可选「按项目带出」) */
  projectCode: string
  unitPrices: { unit: string; price: string }[]
  unitFixed: { unit: string; amount: string }[]
  /** 比例×基数 (1a 刀 V248): 基数项目 id + 比例 + 按组覆写行 (kind 11 必填) */
  rateBaseItemId: string
  rate: string
  groupRates: { groupId: string; rate: string }[]
  /** 计时工资 (1c 刀 V250, kind 12 必填): 时薪项目 id */
  hourWageBaseItemId: string
  /** 统计(合计) (kind 13 必填): 源项目 id 列表 (至少 1 个) */
  statSourceItemIds: string[]
  statOp: string
}

/** 计薪模板新增/编辑表单 (照 PayrollTemplateSaveRequest; itemIds 有序去重) */
interface PayrollTemplateForm {
  id: string
  name: string
  itemIds: string[]
}

/** 转正调薪月规则下拉 (词面自拟对齐原站 bundle 语义; 列表展示吃后端 *Text 单源) */
export const FORMAL_ADJUST_MODE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '按转正后工资' },
  { code: 2, label: '按转正前工资' },
  { code: 3, label: '转正前后分段' },
]

/** 分页列表容器 */
export interface PayrollPage<T> {
  rows: T[]
  total: number
  page: number
  size: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

export const SAL_ITEMS = reactive<PayrollItemRow[]>([])
export const SAL_TEMPLATES = reactive<PayrollPage<PayrollTemplateRow>>({ rows: [], total: 0, page: 1, size: 20 })
/** 员工下拉全集 (计薪/工资条/结算的选人候选; 2026-11-07 人员入口统一刀改道 personSource 档案域) */
export const SAL_EMPLOYEES = reactive<PayrollEmployeeOption[]>([])
/** 薪资组候选行 (数据源单源刀窄投影; enabled 前端自裁标「停用」词面) */
interface PayrollGroupOptionRow {
  id: string
  name: string
  enabled: boolean
}
/**
 * 薪资组候选台账 (GET /api/payroll/groups/options = 全站薪资组下拉唯一数据源)
 * 已配置组候选 (档案/月度下拉); 新「薪资设置」页下拉吃全量考勤组候选 ATT_GROUP_OPTIONS (data/attendance),
 * 两者不混用。
 */
export const SAL_GROUP_OPTIONS = reactive<PayrollGroupOptionRow[]>([])
/** 计薪模板候选台账 (GET /api/payroll/templates/options = 薪资组「适用模板」唯一数据源) */
export const SAL_TEMPLATE_OPTIONS = reactive<PayrollTemplateRow[]>([])

/** 薪资组候选换水 (数据源单源刀): 消费面板/弹窗打开即重拉 (D4②), 无分页无截断 */
const groupOptionsSeq = reqSeq()

export async function loadPayrollGroupOptions(): Promise<void> {
  const my = groupOptionsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/payroll/groups/options'), '读取薪资组候选')
  if (!groupOptionsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const rows = (Array.isArray(shell.rows) ? shell.rows : []) as Record<string, unknown>[]
  SAL_GROUP_OPTIONS.splice(0, SAL_GROUP_OPTIONS.length, ...rows.map((r) => ({
    id: text(r.id),
    name: text(r.name),
    enabled: r.enabled === true,
  })))
}

/** 计薪模板候选换水 (数据源单源刀): 组表单打开即拉 (D4②), 无分页无截断 */
const templateOptionsSeq = reqSeq()

export async function loadPayrollTemplateOptions(): Promise<void> {
  const my = templateOptionsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/payroll/templates/options'), '读取计薪模板候选')
  if (!templateOptionsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const rows = (Array.isArray(shell.rows) ? shell.rows : []) as Record<string, unknown>[]
  SAL_TEMPLATE_OPTIONS.splice(0, SAL_TEMPLATE_OPTIONS.length, ...rows.map(toTemplateRow))
}

// 写成功后按「最近一次查询」重拉 —— 模块级记一笔, 视图不必把 query 穿透每个写函数
let lastTemplateQuery: PayrollTemplateQuery = { keyword: '', page: 1, size: 20 }

// ──── 行归一化 (照 org/attendance 先例: 后端行按 unknown 收, 逐键落形状, 缺键出空串/默认) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
/** 小数键 (customDays BigDecimal 序列化成字符串; 21.75 不能被 intOr 截成 21) */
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
function idList(v: unknown): string[] {
  return Array.isArray(v) ? v.map((x) => text(x)).filter(Boolean) : []
}

function toItemRow(r: Record<string, unknown>): PayrollItemRow {
  return {
    id: text(r.id),
    name: text(r.name),
    category: intOr(r.category, ITEM_CATEGORIES.gross),
    categoryText: text(r.categoryText),
    isSystem: boolOr(r.isSystem, false),
    includeGross: boolOr(r.includeGross, true),
    taxable: boolOr(r.taxable, true),
    includeNet: boolOr(r.includeNet, true),
    includeCost: boolOr(r.includeCost, false),
    sortOrder: intOr(r.sortOrder, 0),
    enabled: boolOr(r.enabled, true),
    valueKind: intOr(r.valueKind, 1),
    valueKindText: text(r.valueKindText),
    fixedValueMode: intOr(r.fixedValueMode, FIXED_VALUE_MODES.base),
    fixedValueModeText: text(r.fixedValueModeText),
    dayWageBaseItemIds: idList(r.dayWageBaseItemIds),
    fullAttendanceItemId: text(r.fullAttendanceItemId),
    sickPercent: text(r.sickPercent),
    seniorityPerYear: text(r.seniorityPerYear),
    otHourlyWage: text(r.otHourlyWage),
    projectCode: text(r.projectCode),
    unitPrices: (listOf<Record<string, unknown>>(r.unitPrices) ?? []).map((u) => ({
      unit: text(u.unit), price: text(u.price),
    })),
    unitFixed: (listOf<Record<string, unknown>>(r.unitFixed) ?? []).map((u) => ({
      unit: text(u.unit), amount: text(u.amount),
    })),
    rateBaseItemId: text(r.rateBaseItemId),
    rate: text(r.rate),
    groupRates: (listOf<Record<string, unknown>>(r.groupRates) ?? []).map((g) => ({
      groupId: text(g.groupId), rate: text(g.rate),
    })),
    hourWageBaseItemId: text(r.hourWageBaseItemId),
    statSourceItemIds: idList(r.statSourceItemIds),
    statOp: text(r.statOp),
  }
}

function toTemplateRow(r: Record<string, unknown>): PayrollTemplateRow {
  return {
    id: text(r.id),
    name: text(r.name),
    itemIds: idList(r.itemIds),
    createdAt: text(r.createdAt),
  }
}

function toGroupConfig(r: Record<string, unknown>): PayrollGroupConfig {
  return {
    id: text(r.id),
    attendanceGroupId: text(r.attendanceGroupId),
    attendanceGroupName: text(r.attendanceGroupName),
    payDay: intOr(r.payDay, 0),
    periodStartDay: intOr(r.periodStartDay, 0),
    periodEndDay: intOr(r.periodEndDay, 0),
    templateId: text(r.templateId),
    templateName: text(r.templateName),
    customDays: numOr(r.customDays, 21.75),
    formalAdjustMode: intOr(r.formalAdjustMode, 0),
    formalAdjustModeText: text(r.formalAdjustModeText),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 视图写反馈走 submitWithToast) ────

/** code≠OK 折 Error, 但允许 data 为 null (Void 端点如删项目/删模板) */

/** 拉工资项目全量并落 SAL_ITEMS (非分页; sort_order 升序、id 升序, 停用行携带回显) */
const itemsSeq = reqSeq()

export async function loadPayrollItems(): Promise<void> {
  const my = itemsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/payroll/items'), '读取工资项目')
  if (!itemsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  SAL_ITEMS.splice(0, SAL_ITEMS.length, ...(listOf<Record<string, unknown>>(shell.rows) ?? []).map(toItemRow))
}

/** 拉模板分页并落 SAL_TEMPLATES (keyword 模糊模板名; 记住 query 供写后重拉) */
const templatesSeq = reqSeq()

export async function loadPayrollTemplates(
  q: PayrollTemplateQuery & { colFilters?: ColumnFilterMap; sort?: TableSortState },
): Promise<void> {
  lastTemplateQuery = { keyword: q.keyword, page: q.page, size: q.size }
  const my = templatesSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/payroll/templates?${params}`), '读取计薪模板')
  if (!templatesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  SAL_TEMPLATES.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toTemplateRow)
  SAL_TEMPLATES.total = intOr(pageShell.total, 0)
  SAL_TEMPLATES.page = intOr(pageShell.page, q.page)
  SAL_TEMPLATES.size = intOr(pageShell.size, q.size)
}

/** 查询计薪模板列交叉分面 */
export function queryPayrollTemplatesFacets(
  colKey: string, keyword: string, activeFilters: ColumnFilterMap, topKeyword = '',
): Promise<FacetResult> {
  return queryServerFacets('/payroll/templates/facets', colKey, keyword, activeFilters,
    { keyword: topKeyword.trim() || undefined }, { actionLabel: '读取计薪模板筛选候选项' })
}

/** 模板详情 (编辑弹窗回填有序 itemIds; 查无/非数字 SAL-1011 原句折 Error) */
export async function fetchPayrollTemplate(id: string): Promise<PayrollTemplateRow> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/payroll/template?id=${encodeURIComponent(id)}`), '读取计薪模板详情')
  return toTemplateRow(shell.rows ?? {})
}

/** 考勤组薪资配置详情 (SAL-1020 = 该考勤组还没有配置, 属正常业务态: 折 null 让表单留空, 不弹错) */
export async function loadPayrollGroupConfig(attendanceGroupId: string): Promise<PayrollGroupConfig | null> {
  if (!attendanceGroupId) return null
  const env = await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/payroll/group?attendanceGroupId=${encodeURIComponent(attendanceGroupId)}`)
  if (env.code === 'SAL-1020') return null
  const shell = unwrap(env, '读取薪资配置')
  const raw = shell.rows?.group
  return raw && typeof raw === 'object'
    ? toGroupConfig(raw as Record<string, unknown>)
    : null
}

/** 员工下拉换水 (2026-11-07 人员入口统一刀: 改道 personSource 档案域, 不再借分页端点) */
const employeesSeq = reqSeq()

export async function loadPayrollEmployees(): Promise<void> {
  const my = employeesSeq.next()
  await Promise.all([loadPersonCandidates(), ensureOrgBoot()]) // 档案域自身有 seq 守卫, 晚到不落 PERSON_ARCHIVE
  if (!employeesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  // 保密区口径 (V333): 员工候选按「镇江保密区」部门子树过滤 (后端仍为权威写闸; 前端只做选人收口)
  const confDeptIds = confidentialDeptIds()
  const isConf = (deptId: string): boolean => confDeptIds.has(deptId)
  const filtered = currentPayrollZone() === 'confidential'
    ? PERSON_ARCHIVE.filter((r) => isConf(r.departmentId))
    : PERSON_ARCHIVE.filter((r) => !isConf(r.departmentId))
  SAL_EMPLOYEES.splice(0, SAL_EMPLOYEES.length,
    ...filtered.map((r) => ({ id: r.employeeId, name: r.empName })))
}

/** 组织树里「镇江保密区」节点及全部下级部门 id (缺树/缺节点 = 空集) */
function confidentialDeptIds(): Set<string> {
  const findByName = (nodes: OrgDeptNode[], name: string): OrgDeptNode | null => {
    for (const n of nodes) {
      if (n.name === name) return n
      const hit = findByName(n.children, name)
      if (hit) return hit
    }
    return null
  }
  const root = findByName(ORG_DEPT_TREE, '镇江保密区')
  return root ? deptSubtreeIds(root) : new Set<string>()
}

/** 项目 id → 名称 (模板列定义回显; 查无 = 「已删除项目」占位, 后端 SAL-1013 会拦新引用, 快照旧引用只显不给选) */
export function itemNameById(id: string): string {
  return SAL_ITEMS.find((i) => i.id === id)?.name ?? '已删除项目'
}

// ──── 换水单飞 (helpers.makeBoot): 项目 + 模板首页 + 员工下拉 + 部门树一起灌
//      (薪资组分页随合组刀退役; 部门树仍供薪资档案人员筛选, 面板自己不另取数) ────

const payrollBoot = makeBoot(PAYROLL_API_ON, async () => {
  await Promise.all([
    loadPayrollItems(),
    loadPayrollTemplates(lastTemplateQuery),
    loadPayrollEmployees(),
    ensureOrgBoot(),
  ])
}, 'payroll')

/**
 * 切换薪酬区 (V333): 普通 /payroll 与 /payroll-confidential 两页共用本域模块级状态, 首次进入另一区时
 * 清空台账并作废 boot 缓存, 后续 ensurePayrollBoot 按当前路径前缀重新换水 (http 层改写接口前缀)。
 * 必须在页面 setup (子面板挂载前) 与 KeepAlive 露面回调调用 —— 免得先挂旧区数据。
 */
let bootZone: string | null = null
export function preparePayrollZone(): void {
  const zone = currentPayrollZone()
  if (bootZone === zone) return
  const switching = bootZone !== null
  bootZone = zone
  if (!switching) return
  payrollBoot.reset()
  SAL_ITEMS.splice(0, SAL_ITEMS.length)
  SAL_TEMPLATES.rows = []
  SAL_TEMPLATES.total = 0
  SAL_TEMPLATES.page = 1
  SAL_TEMPLATES.size = 20
  SAL_EMPLOYEES.splice(0, SAL_EMPLOYEES.length)
  SAL_GROUP_OPTIONS.splice(0, SAL_GROUP_OPTIONS.length)
  SAL_TEMPLATE_OPTIONS.splice(0, SAL_TEMPLATE_OPTIONS.length)
  lastTemplateQuery = { keyword: '', page: 1, size: 20 }
}

export function ensurePayrollBoot(): Promise<void> {
  preparePayrollZone()
  return payrollBoot.boot()
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/**
 * 数字参数组装 (2026-11-13 bug 刀): v-model number 化下 0 是合法业务值 (如病假比例 0 = 明确不扣),
 * 旧 `|| undefined` 会吞 0 折成「没传」; 空串/null 折 undefined (必填闸与「空 = 回落缺省」语义守恒)。
 */
function numOrUndef(v: string | number | null | undefined): string | undefined {
  return v === null || v === undefined || v === '' ? undefined : String(v)
}

/**
 * 新增/编辑工资项目 (id 空 = 新增)。前端只做必填薄预检 (名称/类别/计算类型); 同名 (SAL-1002)/
 * 类别码 (SAL-1003)/排序值域 (SAL-1006) 以后端原句闸为准折 Error 上屏, is_system/enabled 不吃 save (启停走 toggle)。
 */
export async function savePayrollItem(form: PayrollItemForm): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '薪酬配置', '保存工资项目')
  const name = form.name.trim()
  if (!name) throw new Error('项目名称为必填')
  if (form.category === null) throw new Error('项目类别为必填')
  if (form.valueKind === null) throw new Error('计算类型为必填')
  // 项目绑定价薄预检 (kind 9 必绑, 后端 SAL-1117 同口径原句兜底); 单位行随类型透传, 非对应段不发
  if (form.valueKind === 9 && !form.projectCode) throw new Error('超量绩效要选绑定项目')
  if (form.valueKind === 11 && !form.rateBaseItemId) throw new Error('比例×基数要选基数项目')
  if (form.valueKind === 12 && !form.hourWageBaseItemId) throw new Error('计时工资要选时薪项目')
  if (form.valueKind === 13 && form.statSourceItemIds.length === 0) throw new Error('统计(合计)要至少选一个源项目')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    name,
    category: form.category,
    includeGross: form.includeGross,
    taxable: form.taxable,
    includeNet: form.includeNet,
    includeCost: form.includeCost,
    sortOrder: form.sortOrder,
    valueKind: form.valueKind,
    fixedValueMode: form.fixedValueMode,
    dayWageBaseItemIds: form.dayWageBaseItemIds,
    fullAttendanceItemId: form.fullAttendanceItemId || undefined,
    sickPercent: numOrUndef(form.sickPercent),
    seniorityPerYear: numOrUndef(form.seniorityPerYear),
    otHourlyWage: numOrUndef(form.otHourlyWage),
    projectCode: form.projectCode || undefined,
    unitPrices: form.valueKind === 9
      ? form.unitPrices.map((u) => ({ unit: u.unit, price: numOrUndef(u.price) }))
      : undefined,
    unitFixed: form.valueKind === 1
      ? form.unitFixed.map((u) => ({ unit: u.unit, amount: numOrUndef(u.amount) }))
      : undefined,
    rateBaseItemId: form.valueKind === 11 ? form.rateBaseItemId || undefined : undefined,
    rate: form.valueKind === 11 ? numOrUndef(form.rate) : undefined,
    groupRates: form.valueKind === 11
      ? form.groupRates.map((g) => ({ groupId: g.groupId, rate: numOrUndef(g.rate) }))
      : undefined,
    hourWageBaseItemId: form.valueKind === 12 ? form.hourWageBaseItemId || undefined : undefined,
    statSourceItemIds: form.valueKind === 13 ? form.statSourceItemIds : undefined,
    statOp: form.valueKind === 13 ? 'SUM' : undefined,
  }
  unwrap(await post<Envelope<unknown>>('/payroll/item/save', body), '保存工资项目')
  await loadPayrollItems()
}

/** 启用/停用工资项目 (翻转单列); 回传翻转后的行供视图组「已启用/已停用」回执 */
export async function togglePayrollItem(id: string): Promise<PayrollItemRow> {
  assertApiOn(PAYROLL_API_ON, '薪酬配置', '启停工资项目')
  if (!id) throw new Error('缺少项目 id')
  const row = unwrap(await post<Envelope<Record<string, unknown>>>('/payroll/item/toggle', { id }), '启停工资项目')
  const view = toItemRow(row)
  await loadPayrollItems()
  return view
}

/** 删除工资项目 (逻辑删; 系统项目禁删 SAL-1005 / 被模板引用拒删 SAL-1004 原句上屏) */
export async function deletePayrollItem(id: string): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '薪酬配置', '删除工资项目')
  if (!id) throw new Error('缺少项目 id')
  unwrapVoid(await post<Envelope<null>>('/payroll/item/delete', { id }), '删除工资项目')
  await loadPayrollItems()
}

/**
 * 新增/编辑计薪模板 (id 空 = 新增)。
 * itemIds 有序数组去重保序落列定义; 未知/已删项目由后端 SAL-1013 逐个校验拒 (停用项目允许快照引用);
 * 模板名未删行内唯一 SAL-1012 原句上屏。
 */
export async function savePayrollTemplate(form: PayrollTemplateForm): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '薪酬配置', '保存计薪模板')
  const name = form.name.trim()
  if (!name) throw new Error('模板名称为必填')
  if (!form.itemIds.length) throw new Error('请至少勾选一个工资项目')
  const body: Record<string, unknown> = { id: form.id || undefined, name, itemIds: form.itemIds }
  unwrap(await post<Envelope<unknown>>('/payroll/template/save', body), '保存计薪模板')
  await loadPayrollTemplates(lastTemplateQuery)
}

/** 删除计薪模板 (逻辑删; 仍被薪资组挂载拒删 SAL-1014 原句上屏) */
export async function deletePayrollTemplate(id: string): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '薪酬配置', '删除计薪模板')
  if (!id) throw new Error('缺少模板 id')
  unwrapVoid(await post<Envelope<null>>('/payroll/template/delete', { id }), '删除计薪模板')
  await loadPayrollTemplates(lastTemplateQuery)
}

/**
 * 新增/编辑考勤组薪资配置 (按 attendanceGroupId upsert, 无改绑/启停/删除端点)。
 * 考勤组须未删存在 (SAL-1026) / 模板须未删 (SAL-1022) / 发薪日与周期月号 1~31 (SAL-1023)
 * 以后端闸为准; 前端只做必填/值域薄预检 (表单侧同一口径给行内红字)。
 */
export async function savePayrollGroupConfig(input: PayrollGroupConfigInput): Promise<void> {
  assertApiOn(PAYROLL_API_ON, '薪酬配置', '保存薪资设置')
  if (!input.attendanceGroupId) throw new Error('考勤组 id 为必填')
  if (!(input.payDay >= PERIOD_DAY_MIN && input.payDay <= PERIOD_DAY_MAX)) throw new Error('发薪日须为 1~31')
  if (!input.templateId) throw new Error('适用模板为必填')
  const body: Record<string, unknown> = {
    attendanceGroupId: input.attendanceGroupId,
    payDay: input.payDay,
    periodStartDay: input.periodStartDay || undefined,
    periodEndDay: input.periodEndDay || undefined,
    templateId: input.templateId,
    customDays: input.customDays === undefined ? undefined : String(input.customDays),
    formalAdjustMode: input.formalAdjustMode || undefined,
  }
  unwrap(await post<Envelope<unknown>>('/payroll/group/save', body), '保存薪资设置')
  // 组候选形状不变 (id=配置行 id / name=考勤组名); 新配置要让全站下拉即时可见, 失败静默旧名单兜底
  await loadPayrollGroupOptions().catch(() => undefined)
}

// ──── 展示派生辅助 (标签/色档单源留 data 层, 视图不重复造; 红线 A3) ────

/** 项目四布尔属性的勾选摘要 (应发/计税/实发/成本; 缺项以 — 占位) */
export function itemAttrsText(row: PayrollItemRow): string {
  const parts: string[] = []
  if (row.includeGross) parts.push('应发')
  if (row.taxable) parts.push('计税')
  if (row.includeNet) parts.push('实发')
  if (row.includeCost) parts.push('成本')
  return parts.length ? parts.join('·') : '—'
}
