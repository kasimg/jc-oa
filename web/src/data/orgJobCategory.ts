// 组织域·岗位类别树与职务字典数据层 — 从 orgPosition.ts 拆出控文件长
// 读 GET /org/job-categories | /org/job-positions; 写 POST /org/job-position/{add,merge,delete,set-sort}。
// 注: saveJobCategory/removeJobCategory 因写后需联动 reloadPositionsPage 留住 orgPosition.ts (单向零环)。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, seedRows, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ORG_API_ON } from './orgShared'

/** 岗位类别树节点 (GET /api/org/job-categories 行形态; positionCount = 直属未删岗位数) */
export interface OrgJobCategoryNode {
  id: string
  parentId: string
  name: string
  code: string
  description: string
  sort: number
  positionCount: number
  children: OrgJobCategoryNode[]
}

/** 岗位类别表单 (照 JobCategorySaveRequest; id 空 = 新增) */
export interface OrgJobCategoryForm {
  id: string
  parentId: string
  name: string
  code: string
  description: string
  sort: number
}

/** 职务字典行 (GET /api/org/job-positions, 扁平字典) */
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

/** 职务字典全集 (职务管理页签) */
export const ORG_JOB_POSITIONS = reactive<OrgJobPositionRow[]>(seedRows('org', []))

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}
function numOrNull(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function listOf<T extends object>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}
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

const jobCategoriesSeq = reqSeq()

export async function fetchJobCategories(): Promise<void> {
  const my = jobCategoriesSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/job-categories'), '读取岗位类别树')
  if (!jobCategoriesSeq.isLatest(my)) return
  ORG_JOB_CATEGORIES.splice(0, ORG_JOB_CATEGORIES.length, ...rows.map((r) => toCategoryNode(r as CategoryNodeDto)))
}

/** 职务字典全量 (GET /api/org/job-positions; 扁平行集按 sort 升序) */
const jobPositionsSeq = reqSeq()

export async function fetchJobPositions(): Promise<void> {
  const my = jobPositionsSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/job-positions'), '读取职务字典')
  if (!jobPositionsSeq.isLatest(my)) return
  ORG_JOB_POSITIONS.splice(0, ORG_JOB_POSITIONS.length, ...rows.map((r) => toJobPositionRow(r as Record<string, unknown>)))
}

// ──── 职位类别树 helpers ────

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

/** 上级类别候选扁平表 (depth 缩进; exclude 命中整支剔除) */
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

// ──── 职务字典写动作 ────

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

/** 合并职务: 源职务对外消失, 目标保留 */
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
