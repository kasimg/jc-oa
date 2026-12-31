// 组织架构（部门树 + 职位类别/岗位/职级/职务/架构图）数据层 — /org 与 /org/positions 页单源
// 契约照后端实装 (server com.jc.oa.hros.org): 读 GET /api/org/departments | /org-types |
//   /department/closed | /department/history?departmentId= | /department/select-search?name= |
//   /job-categories | /positions (分页) | /job-levels (响应壳 {rows, hiddenColumns},
//   positions 的 rows 再嵌套一层 {total,page,size,rows[]} 分页体; Long 键全局序列化成字符串);
//   写 POST /api/org/department/{save,delete,close,open,merge} 与岗位/职级族 save|delete,
//   HTTP 恒 200, 业务失败走信封 code (ORG-1xxx),
//   data 层把 code≠OK 折成 Error(后端原句人话) —— 拒因文案单源在后端 OrgErrorCode, 本层不复写。
// 部门行口径: 树节点自带 serialNo/category/categoryName/status/statusText/sort,
//   详情面板把树行能拿到的字段全量展示; 短名/职能/描述/备注等扩展列随树行返回则自动上屏 (映射按 unknown 取键)。
// 轨口径裁决 (红线 G「此处为何不做 X」): 本域是沙箱重接第一刀, 只认真轨 ——
//   mock 轨种子与本地 mutate 不做 (ORG 无历史 mock 消费方, 造种子是给后人多维护一份假数据);
//   VITE_API_DOMAINS='mock' 降轨时页面显式空树, 写动作直接抛「未开启真轨」人话, 不静默。
// 刀D1 拆分 (2026-11-09): 岗位/类别 (orgPosition) 职级三层 (orgGrade) 工作地点 (orgWorkplace)
//   员工标签 (orgLabel) 架构图 (orgChart) 组织设置 (orgSetting) 导入导出 (orgExcel) 各住子模块,
//   域开关下沉 orgShared —— 本文件保留部门系 + boot + 文尾汇总转发 (引用方 import 不变)。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, makeBoot, seedRows, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { todayText } from '@/utils/format'
import { ORG_API_ON } from './orgShared'
import { fetchJobCategories, fetchJobPositions } from './orgJobCategory'
import { fetchJobLevelLayers, fetchJobLevels } from './orgGrade'

/**
 * 部门树节点 (GET /api/org/departments 行形态, 照后端 DepartmentNodeView)。
 * 树行是详情面板的唯一数据源: 后端当前回 id/name/serialNo/category/status/sort 一组,
 * 扩展列 (shortName/ability/description/remark/isVirtual/openDate/leaderName…) 一并按可选键映射,
 * 后端补列后无需改前端即可上屏; 缺列时详情面板显「—」。
 * code 为迁移期镜像列 (= serialNo), 新页面一律读 serialNo, 保留键只因其他域仍在消费。
 */
export interface OrgDeptNode {
  id: string
  parentId: string // 根节点后端回 null, 收敛成空串
  name: string
  serialNo: string
  code: string // 兼容镜像 (= serialNo), 新代码勿读
  category: number // 组织类型 typeKey (13 类只读字典)
  categoryName: string
  status: number // 部门态反向编号: 2 = 启用 (与岗位相反, 勿共用)
  statusText: string
  shortName: string
  ability: string
  description: string
  remark: string
  isVirtual: boolean
  openDate: string // yyyy-MM-dd, 可空
  leaderName: string
  branchLeaderName: string
  sort: number
  childCount: number // 直属未删子部门数 (删除预校验提示)
  children: OrgDeptNode[]
}

/** 组织类型字典行 (GET /api/org/org-types, 照 OrgTypeView; 13 类只读, 启停不可写) */
interface OrgTypeRow {
  id: string
  typeKey: number
  name: string
  sort: number
  isDefault: boolean
  isUsed: boolean
}

/** 回收站行 (GET /api/org/department/closed, 照 ClosedDepartmentView; 父链以文本呈现) */
export interface ClosedDeptRow {
  id: string
  name: string
  serialNo: string
  category: number
  categoryName: string
  status: number
  statusText: string
  shortName: string
  openDate: string
  closeDate: string
  closeReason: string
  leaderName: string
  branchLeaderName: string
  fullSupDepartmentName: string
  updateById: string
  hrName: string
  sort: number
}

/** 变更记录行 (GET /api/org/department/history, 照 OrgChangeHistoryView; addDt = 毫秒时间戳) */
export interface DeptHistoryRow {
  content: string
  link: string
  linkText: string
  remark: string
  addDt: number | null
}

/** 平铺搜索行 (GET /api/org/department/select-search, 照 DepartmentSelectRowView; fullName 斜杠全路径) */
export interface DeptSelectRow {
  id: string
  parentId: string
  name: string
  fullName: string
  level: number
  status: number
  statusText: string
  category: number
  categoryName: string
  serialNo: string
}

/** 部门表单入参 (照 DepartmentSaveRequest; id 空 = 新增, parentId 空 = 根; 旧 code 键已摘除) */
export interface OrgDeptForm {
  id: string
  parentId: string
  name: string
  serialNo: string
  category: number
  shortName: string
  ability: string
  description: string
  remark: string
  isVirtual: boolean
  openDate: string
  leaderName: string
  branchLeaderName: string
  sort: number
}

/** 部门树根数组 (嵌套 children; 后端按 sort 升序出, 本层不重排)。真轨初始空, 等换水 */
export const ORG_DEPT_TREE = reactive<OrgDeptNode[]>(seedRows('org', []))
/** 组织类型只读字典 (13 类; 部门表单的类型下拉吃这一份) */
export const ORG_ORG_TYPES = reactive<OrgTypeRow[]>(seedRows('org', []))
/** 部门回收站行集 (停用整棵子树后逐节点入列; 打开回收站/还原后重拉) */
export const ORG_CLOSED_DEPTS = reactive<ClosedDeptRow[]>(seedRows('org', []))
/** 当前选中部门的变更记录 (抽屉打开与写操作后重拉) */
export const ORG_DEPT_HISTORY = reactive<DeptHistoryRow[]>(seedRows('org', []))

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

interface DeptNodeDto {
  id?: unknown
  parentId?: unknown
  name?: unknown
  serialNo?: unknown
  code?: unknown
  category?: unknown
  categoryName?: unknown
  status?: unknown
  statusText?: unknown
  shortName?: unknown
  ability?: unknown
  description?: unknown
  remark?: unknown
  isVirtual?: unknown
  openDate?: unknown
  leaderName?: unknown
  branchLeaderName?: unknown
  sort?: unknown
  childCount?: unknown
  children?: unknown
}

function toDeptNode(r: DeptNodeDto): OrgDeptNode {
  const serialNo = text(r.serialNo) || text(r.code)
  return {
    id: text(r.id),
    parentId: text(r.parentId),
    name: text(r.name),
    serialNo,
    code: text(r.code) || serialNo,
    category: num(r.category),
    categoryName: text(r.categoryName),
    status: num(r.status),
    statusText: text(r.statusText),
    shortName: text(r.shortName),
    ability: text(r.ability),
    description: text(r.description),
    remark: text(r.remark),
    isVirtual: bool(r.isVirtual),
    openDate: text(r.openDate),
    leaderName: text(r.leaderName),
    branchLeaderName: text(r.branchLeaderName),
    sort: num(r.sort),
    childCount: num(r.childCount),
    children: listOf<DeptNodeDto>(r.children)?.map(toDeptNode) ?? [],
  }
}

function toOrgTypeRow(r: Record<string, unknown>): OrgTypeRow {
  return {
    id: text(r.id),
    typeKey: num(r.typeKey),
    name: text(r.name),
    sort: num(r.sort),
    isDefault: bool(r.isDefault),
    isUsed: bool(r.isUsed),
  }
}

function toClosedRow(r: Record<string, unknown>): ClosedDeptRow {
  return {
    id: text(r.id),
    name: text(r.name),
    serialNo: text(r.serialNo),
    category: num(r.category),
    categoryName: text(r.categoryName),
    status: num(r.status),
    statusText: text(r.statusText),
    shortName: text(r.shortName),
    openDate: text(r.openDate),
    closeDate: text(r.closeDate),
    closeReason: text(r.closeReason),
    leaderName: text(r.leaderName),
    branchLeaderName: text(r.branchLeaderName),
    fullSupDepartmentName: text(r.fullSupDepartmentName),
    updateById: text(r.updateById),
    hrName: text(r.hrName),
    sort: num(r.sort),
  }
}

function toHistoryRow(r: Record<string, unknown>): DeptHistoryRow {
  return {
    content: text(r.content),
    link: text(r.link),
    linkText: text(r.linkText),
    remark: text(r.remark),
    addDt: numOrNull(r.addDt),
  }
}

function toSelectRow(r: Record<string, unknown>): DeptSelectRow {
  return {
    id: text(r.id),
    parentId: text(r.parentId),
    name: text(r.name),
    fullName: text(r.fullName),
    level: num(r.level),
    status: num(r.status),
    statusText: text(r.statusText),
    category: num(r.category),
    categoryName: text(r.categoryName),
    serialNo: text(r.serialNo),
  }
}

/** 读端点壳 {rows, hiddenColumns} 拆 rows; code≠OK 抛后端原句 (hide/换水失败同一路) */
function rowsOf(env: Envelope<{ rows?: unknown }>, action: string): unknown[] {
  return listOf(unwrap(env, action).rows) ?? []
}

/**
 * 写后详情缓存 (会话级、不落库): 部门树节点只回 id/名称/编码/类型/状态/排序,
 * 而 save 响应回 DepartmentView 全字段 —— 刚建/刚改的行把全字段留在这里,
 * 树重拉后覆盖到同 id 节点上, 详情面板不至于把「刚填过的描述/负责人」显示成「—」。
 * 页面整刷即失效 (缓存只在内存), 不冒充跨会话事实源。
 */
const deptDetailCache: Record<string, Partial<OrgDeptNode>> = {}

function cacheDetailFromView(data: unknown): void {
  if (!data || typeof data !== 'object') return
  const r = data as Record<string, unknown>
  const id = text(r.id)
  if (!id) return
  deptDetailCache[id] = {
    serialNo: text(r.serialNo),
    category: num(r.category),
    categoryName: text(r.categoryName),
    status: num(r.status),
    statusText: text(r.statusText),
    shortName: text(r.shortName),
    ability: text(r.ability),
    description: text(r.description),
    remark: text(r.remark),
    isVirtual: bool(r.isVirtual),
    openDate: text(r.openDate),
    leaderName: text(r.leaderName),
    branchLeaderName: text(r.branchLeaderName),
    sort: num(r.sort),
  }
}

function withCachedDetail(node: OrgDeptNode): OrgDeptNode {
  return {
    ...node,
    ...(deptDetailCache[node.id] ?? {}),
    children: node.children.map(withCachedDetail),
  }
}

const departmentsSeq = reqSeq()

async function fetchDepartments(): Promise<void> {
  const my = departmentsSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/departments'), '读取部门树')
  if (!departmentsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新树 (连续写动作重拉)
  ORG_DEPT_TREE.splice(0, ORG_DEPT_TREE.length,
    ...rows.map((r) => withCachedDetail(toDeptNode(r as DeptNodeDto))))
}

/** 组织类型只读字典 (13 类; 部门表单下拉源, 不进 boot 时也会在弹窗打开前补拉) */
async function fetchOrgTypes(): Promise<void> {
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/org-types'), '读取组织类型')
  ORG_ORG_TYPES.splice(0, ORG_ORG_TYPES.length, ...rows.map((r) => toOrgTypeRow(r as Record<string, unknown>)))
}

/** 回收站重拉 (停用/还原后抽屉开着时由视图再调一次) */
const closedDeptsSeq = reqSeq()

export async function loadClosedDepartments(): Promise<void> {
  const my = closedDeptsSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/department/closed'), '读取部门回收站')
  if (!closedDeptsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  ORG_CLOSED_DEPTS.splice(0, ORG_CLOSED_DEPTS.length, ...rows.map((r) => toClosedRow(r as Record<string, unknown>)))
}

/** 变更记录重拉 (departmentId 空 = 清空; 写动作成功后由视图再调一次让抽屉保持最新) */
const deptHistorySeq = reqSeq()

export async function loadDeptHistory(departmentId: string): Promise<void> {
  const my = deptHistorySeq.next()
  if (!departmentId) {
    ORG_DEPT_HISTORY.splice(0, ORG_DEPT_HISTORY.length) // 同步清空即当前意图, 晚到的旧记录被 seq 拦截
    return
  }
  const params = new URLSearchParams({ departmentId })
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>(`/org/department/history?${params}`), '读取变更记录')
  if (!deptHistorySeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中部门
  ORG_DEPT_HISTORY.splice(0, ORG_DEPT_HISTORY.length, ...rows.map((r) => toHistoryRow(r as Record<string, unknown>)))
}

/** 平铺搜索 (只回启用部门; name 空 = 全量; 行带 fullName 全路径, 供搜索结果与合并目标共用) */
export async function searchDepartments(name: string): Promise<DeptSelectRow[]> {
  const q = name.trim()
  const suffix = q ? `?${new URLSearchParams({ name: q })}` : ''
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>(`/org/department/select-search${suffix}`), '搜索部门')
  return rows.map((r) => toSelectRow(r as Record<string, unknown>))
}

/** 换水单飞 (helpers.makeBoot 样板): 五读面一起灌; 岗位列表由使用方按需查询 (部门面板/岗位页各自驱动) */
const orgBoot = makeBoot(ORG_API_ON, async () => {
  await Promise.all([
    fetchDepartments(), fetchOrgTypes(), fetchJobCategories(), fetchJobLevels(),
    fetchJobLevelLayers(), fetchJobPositions(),
  ])
}, 'org')
export const ensureOrgBoot = orgBoot.boot

/** 露面真重拉 (进页即拉治理刀 2026-11-11, K1 同 refreshSettles): 作废 boot 备忘再换水, 失败静默走 BOOT_ERRORS */
export async function refreshOrg(): Promise<void> {
  orgBoot.reset()
  await ensureOrgBoot()
}

// ──── 查询 helpers (纯读派生, 视图直接用) ────

export function findDept(id: string, nodes: OrgDeptNode[] = ORG_DEPT_TREE): OrgDeptNode | null {
  for (const n of nodes) {
    if (n.id === id) return n
    const hit = findDept(id, n.children)
    if (hit) return hit
  }
  return null
}

/** 某部门及其全部后代 id (上级候选排除集 —— 换父防环 ORG-1006 的前端预筛, 后端仍兜底) */
export function deptSubtreeIds(node: OrgDeptNode): Set<string> {
  const out = new Set<string>()
  const walk = (n: OrgDeptNode): void => {
    out.add(n.id)
    n.children.forEach(walk)
  }
  walk(node)
  return out
}

/** 部门树全部节点 id (前序; 分配默认全选/候选上限共用) */
export function deptTreeIds(nodes: OrgDeptNode[]): string[] {
  const out: string[] = []
  const walk = (list: OrgDeptNode[]): void => {
    for (const n of list) {
      out.push(n.id)
      walk(n.children)
    }
  }
  walk(nodes)
  return out
}

/** 所选部门 id 集 → 子树并集 id 集 (含自身; 未知 id 忽略; 列表筛选与分配抽屉联动共用) */
export function expandDeptIds(ids: string[], nodes: OrgDeptNode[] = ORG_DEPT_TREE): Set<string> {
  const out = new Set<string>()
  for (const id of ids) {
    const node = findDept(id, nodes)
    if (node) deptSubtreeIds(node).forEach((x) => out.add(x))
  }
  return out
}

/** 祖先链名称路径 (含自身), 详情页与上级候选缩进都用它 */
export function deptPathText(id: string, sep = ' / '): string {
  const chain: OrgDeptNode[] = []
  let cur = findDept(id)
  let guard = 0
  while (cur && guard++ < 32) {
    chain.unshift(cur)
    cur = cur.parentId ? findDept(cur.parentId) : null
  }
  return chain.map((n) => n.name).join(sep)
}

/** 上级部门候选扁平表 (depth 缩进用 pathText; excludeIds 命中及其整支后代一并剔除) */
export function deptParentOptions(exclude?: OrgDeptNode | null): { id: string, label: string }[] {
  const banned = exclude ? deptSubtreeIds(exclude) : null
  const out: { id: string, label: string }[] = []
  const walk = (nodes: OrgDeptNode[], depth: number): void => {
    for (const n of nodes) {
      if (!banned?.has(n.id)) out.push({ id: n.id, label: `${'\u3000'.repeat(depth)}${n.name}` })
      walk(n.children, depth + 1)
    }
  }
  walk(ORG_DEPT_TREE, 0)
  return out
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(人话); 视图只经 submitWithToast 收口) ────

/**
 * 新增/编辑部门 (id 空 = 新增)。字段面照 DepartmentSaveRequest 全量: 名称 2~100 必填、
 * 旧 code 键已摘除 (只传 serialNo)、Long 键 (id/parentId) 传字符串。
 * 名称含「/」、编码重复、换父成环、类型不在字典等拒因全部由后端原句上屏, 本层只做长度前置。
 * 成功后整树重拉 (子部门数/排序都随树变化)。
 */
export async function saveDepartment(form: OrgDeptForm): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '保存部门')
  const name = form.name.trim()
  if (!name) throw new Error('部门名称为必填')
  if (name.length < 2 || name.length > 100) throw new Error('部门名称须为 2~100 字')
  const serialNo = form.serialNo.trim()
  if (serialNo.length > 30) throw new Error('组织编码过长')
  const shortName = form.shortName.trim()
  if (shortName && (shortName.length < 2 || shortName.length > 15)) throw new Error('组织简称须为 2~15 字')
  if (form.id && form.parentId === form.id) throw new Error('部门不能挂到自己或自己的下级之下')
  const openDate = form.openDate.trim() || todayText()
  const env = await post<Envelope<unknown>>('/org/department/save', {
    id: form.id,
    parentId: form.parentId,
    name,
    serialNo,
    category: form.category,
    shortName,
    ability: form.ability.trim(),
    description: form.description.trim(),
    remark: form.remark.trim(),
    isVirtual: form.isVirtual,
    openDate,
    leaderName: form.leaderName.trim(),
    branchLeaderName: form.branchLeaderName.trim(),
    sort: form.sort,
  })
  unwrap(env, '保存部门')
  cacheDetailFromView(env.data)
  await fetchDepartments()
}

/** 删除部门。后端四连校验 (子部门/在职员工/负责人占用/岗位引用) 的拒因原句抛出, 由 toast 展示 */
export async function removeDepartment(id: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除部门')
  const env = await post<Envelope<null>>('/org/department/delete', { id })
  unwrapVoid(env, '删除部门')
  await fetchDepartments()
}

/** 停用部门 (整棵子树连带停用, 逐节点留痕): closeDate 必填, closeReason 可空 */
export async function closeDepartment(id: string, closeDate: string, closeReason: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '停用部门')
  if (!id) throw new Error('部门 id 为必填')
  const date = closeDate.trim()
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) throw new Error('停用日期为必填，格式须为 yyyy-MM-dd')
  const env = await post<Envelope<null>>('/org/department/close', {
    id,
    closeDate: date,
    closeReason: closeReason.trim(),
  })
  unwrapVoid(env, '停用部门')
  await fetchDepartments()
}

/** 还原部门 (逐个还原; name 须与停用前一致, 父链须已启用, 拒因后端原句) */
export async function openDepartment(id: string, name: string, openDate: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '还原部门')
  if (!id) throw new Error('部门 id 为必填')
  const reopenName = name.trim()
  if (!reopenName) throw new Error('还原时组织名称为必填')
  const date = openDate.trim()
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) throw new Error('启用日期为必填，格式须为 yyyy-MM-dd')
  const env = await post<Envelope<null>>('/org/department/open', { id, name: reopenName, openDate: date })
  unwrapVoid(env, '还原部门')
  const cached = deptDetailCache[id]
  if (cached) cached.openDate = date
  await fetchDepartments()
}

/** 合并部门: 只迁源部门在职员工到目标部门, 源部门保留启用 (后端语义, 无合并留痕) */
export async function mergeDepartments(srcId: string, destId: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '合并部门')
  if (!srcId) throw new Error('源部门 id 为必填')
  if (!destId) throw new Error('请选择合并目标部门')
  if (srcId === destId) throw new Error('合并的源部门和目标部门不能相同')
  const env = await post<Envelope<null>>('/org/department/merge', { srcId, destId })
  unwrapVoid(env, '合并部门')
  await fetchDepartments()
}

// ──── 部门员工 (人事域事件随同事务改挂, 本域只提供读面与批量调动口) ────

/** 部门直属在职员工行 (GET /org/department/employees) */
export interface OrgDeptEmployeeRow {
  id: string
  empNo: string
  empName: string
  positionName: string
  statusText: string
}

/** 部门直属在职员工 (试用/正式/待离职), 用于部门员工抽屉与批量调动勾选 */
export async function loadDepartmentEmployees(departmentId: string): Promise<OrgDeptEmployeeRow[]> {
  assertApiOn(ORG_API_ON, '组织架构', '读取部门员工')
  const params = new URLSearchParams({ departmentId })
  const env = await get<Envelope<{ rows?: unknown }>>(`/org/department/employees?${params}`)
  const rows = rowsOf(env, '读取部门员工')
  return rows.map((r) => {
    const row = r as Record<string, unknown>
    return {
      id: text(row.id),
      empNo: text(row.empNo),
      empName: text(row.empName),
      positionName: text(row.positionName),
      statusText: text(row.statusText),
    }
  })
}

/** 部门员工批量调动 (目标部门须启用; 事件在人事域同事务改挂) */
export async function changeDepartmentEmployees(
  destId: string, empIds: string[], taskDate: string,
): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '批量调动员工')
  const env = await post<Envelope<null>>('/org/department/employee-batch-change', {
    destId, empIds, ...(taskDate ? { taskDate } : {}),
  })
  unwrapVoid(env, '批量调动')
}

// ──── 子模块转发 (刀D1 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记;
//      与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export { ORG_API_ON } from './orgShared'
export type {
  OrgPositionRow, OrgPositionsQuery, OrgPositionForm,
  OrgPositionNameCheck, OrgPositionRef, OrgPositionRelationRow, OrgPositionLevelRangeResult,
  OrgPositionOptionRow,
} from './orgPosition'
export type {
  OrgJobCategoryNode, OrgJobCategoryForm, OrgJobPositionRow, OrgJobPositionForm,
} from './orgJobCategory'
export {
  ORG_POSITIONS, ORG_POSITION_OPTIONS, ORG_POSITION_RELATION,
  ORG_POSITION_HISTORY, POSITION_STATUSES, POSITION_STATUS_TEXT,
  positionStatusText, positionStatusLabel, positionStatusBadge, fetchPositionsPage, loadOrgPositionsPage, queryOrgPositionFacets, loadOrgPositionOptions,
  saveJobCategory, removeJobCategory, checkPositionName, savePosition, removePosition,
  disablePosition, savePositionRole, reEnablePosition, mergePositions, loadPositionRelation,
  savePositionRelation, savePositionLevelRange, loadPositionHistory,
} from './orgPosition'
export {
  ORG_JOB_CATEGORIES, ORG_JOB_POSITIONS,
  findCategory, categorySubtreeIds, categoryParentOptions, categoryFlatOptions, categoryVisibleRows,
  addJobPosition, mergeJobPositions, removeJobPositions, sortJobPositions,
} from './orgJobCategory'
export type {
  OrgJobLevelRow, OrgJobChannelRow, OrgJobGroupRow, OrgJobLevelLeaf, OrgJobChannelTreeRow, OrgJobLevelForm,
} from './orgGrade'
export {
  ORG_JOB_LEVELS, ORG_JOB_CHANNELS, ORG_JOB_GROUPS, ORG_JOB_LEVEL_TREE,
  jobLevelOptions, saveJobLevel, saveJobChannel, removeJobChannel, saveJobGroup, removeJobGroup,
  bulkAddJobLevels, applyJobLevelTemplate, removeJobLevel,
} from './orgGrade'
export type {
  OrgWorkAreaNode, OrgWorkAreaHistoryRow, OrgWorkPlaceRow, OrgWorkDistrictRow, OrgWorkPlaceForm,
} from './orgWorkplace'
export {
  ORG_WORK_AREAS, ORG_WORK_PLACES, ORG_WORK_DISTRICTS, ORG_WORK_AREA_HISTORY,
  loadWorkAreaTree, loadWorkPlaces, loadWorkDistricts, loadWorkAreaHistory,
  createWorkArea, renameWorkArea, removeWorkAreas, createWorkPlace, updateWorkPlace, removeWorkPlace,
} from './orgWorkplace'
export type { OrgEmployeeLabelRow } from './orgLabel'
export {
  ORG_EMPLOYEE_LABELS, loadEmployeeLabels, addEmployeeLabel, removeEmployeeLabel,
  bindEmployeeLabel, mergeEmployeeLabels, loadEmployeeLabelEmployees,
} from './orgLabel'
export type { OrgChartPosition, OrgChartNode, OrgChartStatInfo } from './orgChart'
export {
  ORG_CHART, loadOrgChart, createOrgAgency, removeOrgAgency, setOrgCompanyLeader,
} from './orgChart'
export type { OrgSwitches, OrgScopeNode, OrgScopeCategory, OrgScopeInfo } from './orgSetting'
export { ORG_SWITCHES, ORG_SCOPE, loadOrgSwitchAndScope, saveOrgScope } from './orgSetting'
export type { OrgImportResult } from './orgExcel'
export {
  uploadOrgImport, runOrgImport, exportOrgDepartments, exportOrgPositions, downloadOrgErrorExcel,
} from './orgExcel'
