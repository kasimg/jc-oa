// 组织域·岗位与职务类别数据层 (刀D1 自 org.ts 拆出, 纯搬移零行为变化)
// 契约照后端实装 (server com.jc.oa.hros.org): 读 GET /org/job-categories | /org/positions (分页, rows
//   再嵌一层 {total,page,size,rows[]} 分页体) | /org/positions/options (全站岗位下拉唯一数据源) |
//   /org/position/{relation,history} ; 写 POST /org/job-category/{save,delete} /org/position/{save,delete,
//   disable,re-enable,merge,role,level-range,valid-exist-name} /org/job-position/{add,merge,delete,set-sort}。
// 域开关与部门系/boot 留 hub org.ts (ORG_API_ON 下沉 orgShared); 归一化小助手照仓内惯例本地一份。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { queryServerFacets } from '@/data/tableFilterApi'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, seedRows, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ORG_API_ON } from './orgShared'
import type { DeptHistoryRow } from './org'

/** 岗位类别树节点 (GET /api/org/job-categories 行形态, 照后端 JobCategoryNodeView; positionCount = 直属未删岗位数) */
export interface OrgJobCategoryNode {
  id: string
  parentId: string // 根节点后端回 null, 收敛成空串
  name: string
  code: string
  description: string
  sort: number
  positionCount: number
  children: OrgJobCategoryNode[]
}

/**
 * 岗位行 (GET /api/org/positions 分页体内行形态, 照 PositionView 全字段)。
 * 键面 = 原站 job_title/info 行全集 + 在职统计列; 末段 code/categoryId/categoryName/description/
 * jobLevelId/onDutyCount 是旧契约别名 (后端同源回读, 本层保留以免其他消费方断裂)。
 */
export interface OrgPositionRow {
  id: string
  name: string
  jobTitleNumber: string
  alias: string
  jobTitleGroupId: string
  jobTitleGroupFullname: string
  departmentId: string
  departmentName: string // 空 = 未挂组织
  duty: string
  educationRequirement: string
  jobTitleRequirement: string
  isManagement: boolean
  isKeyRole: boolean
  isDeveloper: boolean
  status: number // 1 启用 / 2 停用 (后端 OrgPositionStatusEnum)
  openDate: string
  closeDate: string
  closeReason: string
  defaultJobLevelId: string
  jobLevelTopId: string
  jobLevelFloorId: string
  parentJobTitleText: string
  childrenJobTitleText: string
  remark: string
  sortText: string
  addDt: number | null // 毫秒时间戳
  currentEmpCount: number
  fullEmpCount: number
  onleaveEmpCount: number
  departingEmpCount: number
  intentEmpCount: number
  subEmpCount: number
  depSet: string[]
  // ==== 刀2 岗位对应角色回显 (2026-11-01; 未映射 = 空串) ====
  postRoleName: string
  // ==== 旧契约别名 (与上方真值同源, 新代码勿读) ====
  code: string
  categoryId: string
  categoryName: string
  description: string
  jobLevelId: string
  onDutyCount: number
}

/** 岗位分页查询参数 (keyword 模糊名称/编码; categoryId/departmentId 精确; 页码 1 起) */
export interface OrgPositionsQuery {
  keyword: string
  categoryId: string
  departmentId: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 岗位类别表单 (照 JobCategorySaveRequest; id 空 = 新增) */
export interface OrgJobCategoryForm {
  id: string
  parentId: string // 空串 = 根
  name: string
  code: string
  description: string
  sort: number
}

/** 岗位表单 (照 PositionSaveRequest 全字段; add 仅 name 必填, 其余可空 = 未填) */
export interface OrgPositionForm {
  id: string
  name: string
  jobTitleNumber: string
  alias: string
  jobTitleGroupId: string
  departmentId: string
  duty: string
  educationRequirement: string
  jobTitleRequirement: string
  isManagement: boolean
  isKeyRole: boolean
  isDeveloper: boolean
  defaultJobLevelId: string
  jobLevelTopId: string
  jobLevelFloorId: string
  parentJobTitleText: string
  childrenJobTitleText: string
  remark: string
  openDate: string
}

/** 岗位名称查重结果 (POST /api/org/position/valid-exist-name; isValid=true = 查到同名行) */
export interface OrgPositionNameCheck {
  isValid: boolean
  existObjs: { id: string, name: string, status: number }[]
}

/** 汇报关系里的岗位引用行 (PositionRefView) */
export interface OrgPositionRef {
  id: string
  name: string
}

/** 岗位汇报关系 (PositionRelationView; parent/children 数组双向一致) */
export interface OrgPositionRelationRow {
  parentJobTitleText: string
  childrenJobTitleText: string
  parentJobTitle: OrgPositionRef[]
  childrenJobTitle: OrgPositionRef[]
}

/** 岗位职级范围保存结果 (PositionLevelRangeResultView; relatedCount = 在职员工数) */
export interface OrgPositionLevelRangeResult {
  defaultJobLevelId: string[]
  jobLevelTopId: string[]
  jobLevelFloorId: string[]
  relatedCount: number
}

/** 职务字典行 (GET /api/org/job-positions, 照 JobPositionView; 扁平字典) */
export interface OrgJobPositionRow {
  id: string
  name: string
  serialNo: string
  description: string
  competence: string
  empCount: number
  sort: number
  sortText: string
  addById: string
  addDt: number | null
}

/** 职务新增表单 (JobPositionAddRequest; 仅 name 必填) */
export interface OrgJobPositionForm {
  name: string
  serialNo: string
  description: string
  competence: string
}

/** 岗位类别树根数组 (嵌套 children, 节点带直属岗位数) */
export const ORG_JOB_CATEGORIES = reactive<OrgJobCategoryNode[]>(seedRows('org', []))
/** 岗位分页体 (照 personnel 先例: 写后按「最近一次查询」重拉, 模块级记 query) */
export const ORG_POSITIONS = reactive<{ rows: OrgPositionRow[]; total: number; page: number; size: number; hiddenColumns: string[] }>({
  rows: [], total: 0, page: 1, size: 20, hiddenColumns: [],
})
/** 岗位候选行 (数据源单源刀窄投影; 含停用行 —— 存量引用回显与合并目标都要选得到) */
export interface OrgPositionOptionRow {
  id: string
  name: string
  jobTitleNumber: string
  departmentId: string
  status: number
}
/** 岗位候选台账 (GET /api/org/positions/options = 全站岗位下拉唯一数据源; orgPositionOptions 读键) */
export const ORG_POSITION_OPTIONS = reactive<OrgPositionOptionRow[]>(seedRows('org', []))
/** 当前查看岗位的汇报关系 (抽屉打开时重拉) */
export const ORG_POSITION_RELATION = reactive<OrgPositionRelationRow>({
  parentJobTitleText: '', childrenJobTitleText: '', parentJobTitle: [], childrenJobTitle: [],
})
/** 当前查看岗位的变更记录 (抽屉打开与写操作后重拉) */
export const ORG_POSITION_HISTORY = reactive<DeptHistoryRow[]>(seedRows('org', []))
/** 职务字典全集 (职务管理页签) */
export const ORG_JOB_POSITIONS = reactive<OrgJobPositionRow[]>(seedRows('org', []))

/** 岗位状态码 (后端 OrgPositionStatusEnum: 1 启用 / 2 停用) */
export const POSITION_STATUSES = { enabled: 1, disabled: 2 } as const
/** 岗位状态词面单源 (A3: 标签映射只许住 data/biz 层) */
export const POSITION_STATUS_TEXT: Record<number, string> = {
  [POSITION_STATUSES.enabled]: '启用',
  [POSITION_STATUSES.disabled]: '停用',
}
export function positionStatusText(status: number): string {
  return POSITION_STATUS_TEXT[status] ?? '未知'
}
/** 岗位状态码字符串 → 展示标签（表头胶囊与分面补齐共用） */
export function positionStatusLabel(v: string): string {
  return POSITION_STATUS_TEXT[Number(v)] ?? v
}
/** 岗位状态色档单源 (A3, 列表控件统一刀2: 岗位列表与部门岗位面板共用一份 up/mute) */
export function positionStatusBadge(status: number): string {
  return status === POSITION_STATUSES.disabled ? 'mute' : 'up'
}

let lastPositionsQuery: OrgPositionsQuery = { keyword: '', categoryId: '', departmentId: '', page: 1, size: 20 }

// ──── 行归一化: 后端行按 unknown 收, 逐键取值落形状 (缺键出空串/0, 不把 undefined 写进数组) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}
/** 可空数值 (后端回 null 表示未设, 不折成 0) */
function numOrNull(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function bool(v: unknown): boolean {
  return v === true || v === 'true' || v === 1
}
function listOf<T extends object>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}
/** 字符串数组取值 (Long 键全局序列化成字符串; 非数组一律折空数组) */
function stringList(v: unknown): string[] {
  return Array.isArray(v) ? v.map(text) : []
}

/** 读端点壳 {rows, hiddenColumns} 拆 rows; code≠OK 抛后端原句 (hide/换水失败同一路) */
function rowsOf(env: Envelope<{ rows?: unknown }>, action: string): unknown[] {
  return listOf(unwrap(env, action).rows) ?? []
}

interface CategoryNodeDto {
  id?: unknown
  parentId?: unknown
  name?: unknown
  code?: unknown
  description?: unknown
  sort?: unknown
  positionCount?: unknown
  children?: unknown
}

function toCategoryNode(r: CategoryNodeDto): OrgJobCategoryNode {
  return {
    id: text(r.id),
    parentId: text(r.parentId),
    name: text(r.name),
    code: text(r.code),
    description: text(r.description),
    sort: num(r.sort),
    positionCount: num(r.positionCount),
    children: listOf<CategoryNodeDto>(r.children)?.map(toCategoryNode) ?? [],
  }
}

function toPositionRow(r: Record<string, unknown>): OrgPositionRow {
  const jobTitleGroupId = text(r.jobTitleGroupId) || text(r.categoryId)
  const jobTitleNumber = text(r.jobTitleNumber) || text(r.code)
  const duty = text(r.duty) || text(r.description)
  const defaultJobLevelId = text(r.defaultJobLevelId) || text(r.jobLevelId)
  const currentEmpCount = num(r.currentEmpCount)
  return {
    id: text(r.id),
    name: text(r.name),
    jobTitleNumber,
    alias: text(r.alias),
    jobTitleGroupId,
    jobTitleGroupFullname: text(r.jobTitleGroupFullname) || text(r.categoryName),
    departmentId: text(r.departmentId),
    departmentName: text(r.departmentName),
    duty,
    educationRequirement: text(r.educationRequirement),
    jobTitleRequirement: text(r.jobTitleRequirement),
    isManagement: bool(r.isManagement),
    isKeyRole: bool(r.isKeyRole),
    isDeveloper: bool(r.isDeveloper),
    status: num(r.status),
    openDate: text(r.openDate),
    closeDate: text(r.closeDate),
    closeReason: text(r.closeReason),
    defaultJobLevelId,
    jobLevelTopId: text(r.jobLevelTopId),
    jobLevelFloorId: text(r.jobLevelFloorId),
    parentJobTitleText: text(r.parentJobTitleText),
    childrenJobTitleText: text(r.childrenJobTitleText),
    remark: text(r.remark),
    sortText: text(r.sortText),
    addDt: numOrNull(r.addDt),
    currentEmpCount,
    fullEmpCount: num(r.fullEmpCount),
    onleaveEmpCount: num(r.onleaveEmpCount),
    departingEmpCount: num(r.departingEmpCount),
    intentEmpCount: num(r.intentEmpCount),
    subEmpCount: num(r.subEmpCount),
    depSet: stringList(r.depSet),
    postRoleName: text(r.postRoleName),
    code: jobTitleNumber,
    categoryId: jobTitleGroupId,
    categoryName: text(r.categoryName) || text(r.jobTitleGroupFullname),
    description: duty,
    jobLevelId: defaultJobLevelId,
    onDutyCount: num(r.onDutyCount) || currentEmpCount,
  }
}

function toPositionRef(r: Record<string, unknown>): OrgPositionRef {
  return { id: text(r.id), name: text(r.name) }
}

function toJobPositionRow(r: Record<string, unknown>): OrgJobPositionRow {
  return {
    id: text(r.id),
    name: text(r.name),
    serialNo: text(r.serialNo),
    description: text(r.description),
    competence: text(r.competence),
    empCount: num(r.empCount),
    sort: num(r.sort),
    sortText: text(r.sortText),
    addById: text(r.addById),
    addDt: numOrNull(r.addDt),
  }
}

/** 变更记录行归一化 (与 hub org.ts 同款; ORG_POSITION_HISTORY 随岗位域住这里) */
function toHistoryRow(r: Record<string, unknown>): DeptHistoryRow {
  return {
    content: text(r.content),
    link: text(r.link),
    linkText: text(r.linkText),
    remark: text(r.remark),
    addDt: numOrNull(r.addDt),
  }
}

/** 岗位候选换水 (数据源单源刀): 消费弹窗/页签打开即重拉 (D4②), 无分页无截断 */
const positionOptionsSeq = reqSeq()

export async function loadOrgPositionOptions(): Promise<void> {
  if (!ORG_API_ON) return
  const my = positionOptionsSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/positions/options'), '读取岗位候选')
  if (!positionOptionsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  ORG_POSITION_OPTIONS.splice(0, ORG_POSITION_OPTIONS.length, ...rows.map((r) => {
    const x = r as Record<string, unknown>
    return {
      id: text(x.id),
      name: text(x.name),
      jobTitleNumber: text(x.jobTitleNumber),
      departmentId: text(x.departmentId),
      status: num(x.status),
    }
  }))
}

const jobCategoriesSeq = reqSeq()

export async function fetchJobCategories(): Promise<void> {
  const my = jobCategoriesSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/job-categories'), '读取岗位类别树')
  if (!jobCategoriesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态 (连续写动作重拉)
  ORG_JOB_CATEGORIES.splice(0, ORG_JOB_CATEGORIES.length, ...rows.map((r) => toCategoryNode(r as CategoryNodeDto)))
}

/** 职务字典全量 (GET /api/org/job-positions; 扁平行集按 sort 升序) */
const jobPositionsSeq = reqSeq()

export async function fetchJobPositions(): Promise<void> {
  const my = jobPositionsSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/job-positions'), '读取职务字典')
  if (!jobPositionsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态 (连续写动作重拉)
  ORG_JOB_POSITIONS.splice(0, ORG_JOB_POSITIONS.length, ...rows.map((r) => toJobPositionRow(r as Record<string, unknown>)))
}

/** 岗位分页查询体 (positions 读端点的 rows = PositionsPageView 对象, 不是行数组) */
export async function fetchPositionsPage(q: OrgPositionsQuery): Promise<{ rows: OrgPositionRow[], total: number, page: number, size: number, hiddenColumns: string[] }> {
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  if (q.categoryId) params.set('categoryId', q.categoryId)
  if (q.departmentId) params.set('departmentId', q.departmentId)
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const env = await get<Envelope<{ rows?: unknown, hiddenColumns?: Record<string, string[]> | null }>>(`/org/positions?${params}`)
  unwrap(env, '读取岗位列表')
  const pageShell = env.data?.rows && !Array.isArray(env.data.rows) ? env.data.rows as Record<string, unknown> : {}
  const rows = listOf<Record<string, unknown>>(pageShell.rows) ?? []
  const hiddenColumns = Array.isArray(env.data?.hiddenColumns?.orgPositions) ? env.data.hiddenColumns.orgPositions : []
  return {
    rows: rows.map(toPositionRow),
    total: num(pageShell.total),
    page: num(pageShell.page) || q.page,
    size: num(pageShell.size) || q.size,
    hiddenColumns,
  }
}

/** 岗位列表列交叉分面查询 (GET /api/org/positions/facets) */
export function queryOrgPositionFacets(
  extra: { keyword?: string, categoryId?: string, departmentId?: string },
  colKey: string,
  keyword: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets(
    '/org/positions/facets',
    colKey,
    keyword,
    activeFilters,
    {
      keyword: extra.keyword?.trim() || undefined,
      categoryId: extra.categoryId || undefined,
      departmentId: extra.departmentId || undefined,
    },
    { actionLabel: '读取岗位列筛选项' },
  )
}

/** 拉岗位分页并落到 ORG_POSITIONS (记住本次 query 供写后按原筛选重拉) */
const positionsPageSeq = reqSeq()

export async function loadOrgPositionsPage(q: OrgPositionsQuery): Promise<void> {
  lastPositionsQuery = { ...q }
  const my = positionsPageSeq.next()
  const pageData = await fetchPositionsPage(q)
  if (!positionsPageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  ORG_POSITIONS.rows = pageData.rows
  ORG_POSITIONS.total = pageData.total
  ORG_POSITIONS.page = pageData.page
  ORG_POSITIONS.size = pageData.size
  ORG_POSITIONS.hiddenColumns = pageData.hiddenColumns
}

/** 按「最近一次查询」重拉岗位页 (类别改名等写后刷新内嵌名用) */
async function reloadPositionsPage(): Promise<void> {
  await loadOrgPositionsPage(lastPositionsQuery)
}

// ──── 职位类别树 helpers (与部门树同款纪律: 环预筛/缩进候选, 后端仍是最终闸) ────

export function findCategory(id: string, nodes: OrgJobCategoryNode[] = ORG_JOB_CATEGORIES): OrgJobCategoryNode | null {
  for (const n of nodes) {
    if (n.id === id) return n
    const hit = findCategory(id, n.children)
    if (hit) return hit
  }
  return null
}

/** 某类别及其全部后代 id (换父防环 ORG-1015 的前端预筛) */
export function categorySubtreeIds(node: OrgJobCategoryNode): Set<string> {
  const out = new Set<string>()
  const walk = (n: OrgJobCategoryNode): void => {
    out.add(n.id)
    n.children.forEach(walk)
  }
  walk(node)
  return out
}

/** 上级类别候选扁平表 (depth 缩进; exclude 命中整支剔除; 排除集逻辑同 deptParentOptions) */
export function categoryParentOptions(exclude?: OrgJobCategoryNode | null): { id: string, label: string }[] {
  const banned = exclude ? categorySubtreeIds(exclude) : null
  const out: { id: string, label: string }[] = []
  const walk = (nodes: OrgJobCategoryNode[], depth: number): void => {
    for (const n of nodes) {
      if (!banned?.has(n.id)) out.push({ id: n.id, label: `${'\u3000'.repeat(depth)}${n.name}` })
      walk(n.children, depth + 1)
    }
  }
  walk(ORG_JOB_CATEGORIES, 0)
  return out
}

/** 类别全量扁平 (岗位表单「必选且存在」的下拉源, 不做排除集) */
export function categoryFlatOptions(): { id: string, label: string }[] {
  return categoryParentOptions()
}

/** 类别树可见行扁平化 (列表渲染用, 深度缩进; 折叠登记由视图自管) */
export function categoryVisibleRows(collapsedIds: Record<string, true>): { node: OrgJobCategoryNode, depth: number }[] {
  const out: { node: OrgJobCategoryNode, depth: number }[] = []
  const walk = (nodes: OrgJobCategoryNode[], depth: number): void => {
    for (const node of nodes) {
      out.push({ node, depth })
      if (!collapsedIds[node.id]) walk(node.children, depth + 1)
    }
  }
  walk(ORG_JOB_CATEGORIES, 0)
  return out
}

// ──── 职位写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/**
 * 新增/编辑岗位类别 (id 空 = 新增)。编码未删行内唯一 (ORG-1014)、换父带环校验 (ORG-1015) 都在后端;
 * 成功后重拉类别树 + 岗位页 (类别改名会体现在岗位行的内嵌 categoryName)。
 * 请求体照 JobCategorySaveRequest: 单发也要包 groups[] (原站批量 add 口径)。
 */
export async function saveJobCategory(form: OrgJobCategoryForm): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '保存岗位类别')
  const name = form.name.trim()
  const code = form.code.trim()
  if (!name) throw new Error('类别名称为必填')
  if (!code) throw new Error('类别编码为必填')
  const env = await post<Envelope<unknown>>('/org/job-category/save', {
    groups: [{
      id: form.id,
      title: name,
      supJobTitleGroupId: form.parentId,
      code,
      description: form.description.trim(),
      sort: form.sort,
    }],
  })
  unwrapVoid(env, '保存岗位类别')
  await Promise.all([fetchJobCategories(), reloadPositionsPage()])
}

/** 删除岗位类别。有子类别 (ORG-1012) 或有岗位引用 (ORG-1013) 的拒因原句抛出 */
export async function removeJobCategory(id: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除岗位类别')
  const env = await post<Envelope<null>>('/org/job-category/delete', { id })
  unwrapVoid(env, '删除岗位类别')
  await Promise.all([fetchJobCategories(), reloadPositionsPage()])
}

/** 岗位名称查重 (POST /api/org/position/valid-exist-name; 编辑态传 id 排除自身) */
export async function checkPositionName(name: string, id = ''): Promise<OrgPositionNameCheck> {
  assertApiOn(ORG_API_ON, '组织架构', '岗位名称查重')
  const trimmed = name.trim()
  if (!trimmed) throw new Error('岗位名称为必填')
  const env = await post<Envelope<unknown>>('/org/position/valid-exist-name', { name: trimmed, id: id || null })
  unwrap(env, '岗位名称查重')
  const data = (env.data ?? {}) as Record<string, unknown>
  const rows = listOf<Record<string, unknown>>(data.existObjs) ?? []
  return {
    isValid: bool(data.isValid),
    existObjs: rows.map((r) => ({ id: text(r.id), name: text(r.name), status: num(r.status) })),
  }
}

/** 岗位写后刷新面: 列表分页 + 类别树岗位数 (两张一起吃岗位写) */
async function reloadPositionViews(): Promise<void> {
  await Promise.all([reloadPositionsPage(), fetchJobCategories()])
}

/**
 * 新增/编辑岗位 (id 空 = 新增)。全字段照 PositionSaveRequest: 仅 name 必填,
 * 编号非空时未删行内唯一 (ORG-1022); 类别/部门/职级传了必须存在, 空串 = 清空。
 * 保存前先走 valid-exist-name 查重 (编辑态排除自身), 重名按接口结果折人话上屏。
 */
export async function savePosition(form: OrgPositionForm): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '保存岗位')
  const name = form.name.trim()
  if (!name) throw new Error('岗位名称为必填')
  const nameCheck = await checkPositionName(name, form.id)
  if (nameCheck.isValid) {
    const hit = nameCheck.existObjs[0]
    const state = hit ? positionStatusText(hit.status) : ''
    throw new Error(hit
      ? `岗位名称「${name}」已被占用（同名的${state}岗位：${hit.name}）`
      : `岗位名称「${name}」已经存在`)
  }
  const env = await post<Envelope<unknown>>('/org/position/save', {
    id: form.id,
    name,
    jobTitleNumber: form.jobTitleNumber.trim(),
    alias: form.alias.trim(),
    jobTitleGroupId: form.jobTitleGroupId,
    departmentId: form.departmentId,
    duty: form.duty.trim(),
    educationRequirement: form.educationRequirement.trim(),
    jobTitleRequirement: form.jobTitleRequirement.trim(),
    isManagement: form.isManagement,
    isKeyRole: form.isKeyRole,
    isDeveloper: form.isDeveloper,
    defaultJobLevelId: form.defaultJobLevelId,
    jobLevelTopId: form.jobLevelTopId,
    jobLevelFloorId: form.jobLevelFloorId,
    parentJobTitleText: form.parentJobTitleText.trim(),
    childrenJobTitleText: form.childrenJobTitleText.trim(),
    remark: form.remark.trim(),
    openDate: form.openDate || null,
  })
  unwrapVoid(env, '保存岗位')
  await reloadPositionViews()
}

/** 删除岗位 (先摘汇报关系边再逻辑删; 拒因走信封原句) */
export async function removePosition(id: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除岗位')
  const env = await post<Envelope<null>>('/org/position/delete', { id })
  unwrapVoid(env, '删除岗位')
  await reloadPositionViews()
}

/** 停用岗位 (原站载荷只传 id; 停用日期/原因可空, 本层不传) */
export async function disablePosition(id: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '停用岗位')
  if (!id) throw new Error('岗位 id 为必填')
  const env = await post<Envelope<unknown>>('/org/position/disable', { id })
  unwrapVoid(env, '停用岗位')
  await reloadPositionViews()
}

/**
 * 保存岗位对应角色 (刀2 联动 2026-11-01, 写闸 act:org.position.role 仅管理员+总经办):
 * roleId 空 = 清映射; 红线 (预置/停用角色) 后端原句上屏; 写后按最近查询重拉列表回显。
 */
export async function savePositionRole(id: string, roleKey: string | null): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '保存岗位对应角色')
  if (!id) throw new Error('岗位 id 为必填')
  const env = await post<Envelope<unknown>>('/org/position/role', {
    positionId: Number(id),
    roleKey: roleKey || null,
  })
  unwrapVoid(env, '保存岗位对应角色')
  await reloadPositionsPage()
}

/** 启用岗位 (id + name 均必填; name 须与停用前一致, 后端 ORG-1078 原句上屏) */
export async function reEnablePosition(id: string, name: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '启用岗位')
  if (!id) throw new Error('岗位 id 为必填')
  const reopenName = name.trim()
  if (!reopenName) throw new Error('启用时岗位名称为必填')
  const env = await post<Envelope<unknown>>('/org/position/re-enable', { id, name: reopenName })
  unwrapVoid(env, '启用岗位')
  await reloadPositionViews()
}

/** 合并岗位: 源岗位对外消失 (逻辑删), 源岗位员工改挂目标岗位 —— 与部门合并语义相反 */
export async function mergePositions(srcId: string, destId: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '合并岗位')
  if (!srcId) throw new Error('源岗位 id 为必填')
  if (!destId) throw new Error('请选择合并目标岗位')
  if (srcId === destId) throw new Error('合并的源岗位和目标岗位不能相同')
  const env = await post<Envelope<null>>('/org/position/merge', { srcId, destId })
  unwrapVoid(env, '合并岗位')
  await reloadPositionViews()
}

/** 汇报关系重拉 (id 空 = 清空; 行 = 父/子数组 + 文本快照) */
const positionRelationSeq = reqSeq()

export async function loadPositionRelation(id: string): Promise<void> {
  const my = positionRelationSeq.next()
  if (!id) {
    Object.assign(ORG_POSITION_RELATION, {
      parentJobTitleText: '', childrenJobTitleText: '', parentJobTitle: [], childrenJobTitle: [],
    })
    return
  }
  const env = await get<Envelope<{ rows?: unknown }>>(`/org/position/relation?${new URLSearchParams({ id })}`)
  unwrap(env, '读取汇报关系')
  if (!positionRelationSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中岗位
  const row = env.data?.rows && !Array.isArray(env.data.rows) ? env.data.rows as Record<string, unknown> : {}
  const parents = listOf<Record<string, unknown>>(row.parentJobTitle) ?? []
  const children = listOf<Record<string, unknown>>(row.childrenJobTitle) ?? []
  Object.assign(ORG_POSITION_RELATION, {
    parentJobTitleText: text(row.parentJobTitleText),
    childrenJobTitleText: text(row.childrenJobTitleText),
    parentJobTitle: parents.map(toPositionRef),
    childrenJobTitle: children.map(toPositionRef),
  })
}

/** 保存汇报关系 (全量替换父/子; 后端双向维护 + 成环 ORG-1085 原句) */
export async function savePositionRelation(input: {
  id: string
  parentIds: string[]
  childrenIds: string[]
}): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '保存汇报关系')
  if (!input.id) throw new Error('岗位 id 为必填')
  const env = await post<Envelope<{ rows?: unknown }>>('/org/position/relation', {
    id: input.id,
    parentJobTitle: input.parentIds,
    childrenJobTitle: input.childrenIds,
  })
  unwrapVoid(env, '保存汇报关系')
  await Promise.all([loadPositionRelation(input.id), reloadPositionsPage()])
}

/** 保存岗位职级范围 (三键必须是数组; 当前岗位单值列取首元素, 响应回显落库数组 + relatedCount) */
export async function savePositionLevelRange(input: {
  id: string
  defaultJobLevelId: string[]
  jobLevelTopId: string[]
  jobLevelFloorId: string[]
}): Promise<OrgPositionLevelRangeResult> {
  assertApiOn(ORG_API_ON, '组织架构', '保存职级范围')
  if (!input.id) throw new Error('岗位 id 为必填')
  const env = await post<Envelope<Record<string, unknown>>>('/org/position/level-range', {
    id: input.id,
    defaultJobLevelId: input.defaultJobLevelId,
    jobLevelTopId: input.jobLevelTopId,
    jobLevelFloorId: input.jobLevelFloorId,
  })
  unwrap(env, '保存职级范围')
  const data = env.data ?? {}
  const result: OrgPositionLevelRangeResult = {
    defaultJobLevelId: stringList(data.defaultJobLevelId),
    jobLevelTopId: stringList(data.jobLevelTopId),
    jobLevelFloorId: stringList(data.jobLevelFloorId),
    relatedCount: num(data.relatedCount),
  }
  await reloadPositionsPage()
  return result
}

/** 岗位变更记录重拉 (id 空 = 清空; 行 = content 中文一句 + addDt 毫秒) */
const positionHistorySeq = reqSeq()

export async function loadPositionHistory(id: string): Promise<void> {
  const my = positionHistorySeq.next()
  if (!id) {
    ORG_POSITION_HISTORY.splice(0, ORG_POSITION_HISTORY.length) // 同步清空即当前意图, 晚到的旧记录被 seq 拦截
    return
  }
  const env = await get<Envelope<{ rows?: unknown }>>(`/org/position/history?${new URLSearchParams({ id })}`)
  unwrap(env, '读取岗位变更记录')
  const rows = listOf<Record<string, unknown>>(env.data?.rows) ?? []
  if (!positionHistorySeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中岗位
  ORG_POSITION_HISTORY.splice(0, ORG_POSITION_HISTORY.length,
    ...rows.map((r) => toHistoryRow(r)))
}

/** 新增职务 (仅 name 必填; 重名不拦, 去重走合并) */
export async function addJobPosition(form: OrgJobPositionForm): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '新增职务')
  const name = form.name.trim()
  if (!name) throw new Error('职务名称为必填')
  const env = await post<Envelope<unknown>>('/org/job-position/add', {
    name,
    serialNo: form.serialNo.trim(),
    description: form.description.trim(),
    competence: form.competence.trim(),
  })
  unwrapVoid(env, '新增职务')
  await fetchJobPositions()
}

/** 合并职务: 源职务对外消失, 目标保留 (与岗位合并同理, 不迁移外部引用) */
export async function mergeJobPositions(srcId: string, destId: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '合并职务')
  if (!srcId) throw new Error('源职务为必填')
  if (!destId) throw new Error('请选择合并目标职务')
  if (srcId === destId) throw new Error('合并的源职务和目标职务不能相同')
  const env = await post<Envelope<null>>('/org/job-position/merge', { srcId, destId })
  unwrapVoid(env, '合并职务')
  await fetchJobPositions()
}

/** 批量删除职务 (ids 数组; 全量核存在后逐行逻辑删) */
export async function removeJobPositions(ids: string[]): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除职务')
  if (!ids.length) throw new Error('请先勾选要删除的职务')
  const env = await post<Envelope<null>>('/org/job-position/delete', { ids })
  unwrapVoid(env, '删除职务')
  await fetchJobPositions()
}

/** 职务显式排序 (sortList 明序数组; 后端按 id 落 sort) */
export async function sortJobPositions(list: { id: string, sort: number }[]): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '职务排序')
  if (!list.length) throw new Error('排序列表为必填')
  for (const item of list) {
    if (!Number.isInteger(item.sort)) throw new Error('排序值须为整数')
  }
  const env = await post<Envelope<null>>('/org/job-position/set-sort', { sortList: list })
  unwrapVoid(env, '职务排序')
  await fetchJobPositions()
}
