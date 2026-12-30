// 组织域·架构图数据层 (刀D1 自 org.ts 拆出, 纯搬移零行为变化): 标准图 + 管理机构 + 公司负责人
// 契约照后端实装 (server com.jc.oa.hros.org): 读 GET /org/chart/detail | /org/chart/stat-info
//   (两读一起换水; detail 的 rows 是根节点对象不是数组); 写 POST /org/chart/{agency,agency/delete,
//   company-leader}。
// 不吃部门树台账 (写后只重拉本模块两读面), 与部门系零值依赖; 域开关与 boot 留 hub org.ts。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ORG_API_ON } from './orgShared'

/** 架构图内嵌岗位框 (仅部门节点带; parentId 空 = 本部门内无上级, 跨部门关系不上图) */
export interface OrgChartPosition {
  id: string
  name: string
  parentId: string
}

/** 架构图节点 (GET /api/org/chart/detail; type 1 公司根 / 2 部门 / 4 管理机构) */
export interface OrgChartNode {
  id: string
  name: string
  type: number
  supDepartmentId: string
  leaderId: string
  leaderName: string
  leaderJobTitle: string
  count: number
  fullCount: number
  isInUserManagement: boolean
  showOrganization: boolean
  list: OrgChartNode[]
  positions: OrgChartPosition[]
}

/** 架构图统计卡 (GET /api/org/chart/stat-info; deptCount 含公司根) */
export interface OrgChartStatInfo {
  count: number
  deptCount: number
  deptLevel: number
}

/** 架构图根节点与统计卡 (打开架构图页/写动作后重拉) */
export const ORG_CHART = reactive<{ root: OrgChartNode | null; stat: OrgChartStatInfo }>({
  root: null, stat: { count: 0, deptCount: 0, deptLevel: 0 },
})

// ──── 行归一化: 后端行按 unknown 收, 逐键取值落形状 (缺键出空串/0, 不把 undefined 写进数组) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}
function bool(v: unknown): boolean {
  return v === true || v === 'true' || v === 1
}
function listOf<T extends object>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

interface ChartNodeDto {
  id?: unknown
  name?: unknown
  type?: unknown
  supDepartmentId?: unknown
  leaderId?: unknown
  leaderName?: unknown
  leaderJobTitle?: unknown
  count?: unknown
  fullCount?: unknown
  isInUserManagement?: unknown
  showOrganization?: unknown
  list?: unknown
  positions?: unknown
}

function toChartPosition(r: Record<string, unknown>): OrgChartPosition {
  return { id: text(r.id), name: text(r.name), parentId: text(r.parentId) }
}

function toChartNode(r: ChartNodeDto): OrgChartNode {
  return {
    id: text(r.id),
    name: text(r.name),
    type: num(r.type),
    supDepartmentId: text(r.supDepartmentId),
    leaderId: text(r.leaderId),
    leaderName: text(r.leaderName),
    leaderJobTitle: text(r.leaderJobTitle),
    count: num(r.count),
    fullCount: num(r.fullCount),
    isInUserManagement: bool(r.isInUserManagement),
    showOrganization: bool(r.showOrganization),
    list: listOf<ChartNodeDto>(r.list)?.map(toChartNode) ?? [],
    positions: listOf<Record<string, unknown>>(r.positions)?.map(toChartPosition) ?? [],
  }
}

/** 架构图详情 + 统计卡 (两读一起换水; detail 的 rows 是根节点对象不是数组) */
const orgChartSeq = reqSeq()

export async function loadOrgChart(): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '读取架构图')
  const my = orgChartSeq.next()
  const [detail, stat] = await Promise.all([
    get<Envelope<{ rows?: unknown }>>('/org/chart/detail'),
    get<Envelope<{ rows?: unknown }>>('/org/chart/stat-info'),
  ])
  unwrap(detail, '读取架构图')
  unwrap(stat, '读取架构图统计')
  if (!orgChartSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const root = detail.data?.rows
  ORG_CHART.root = root && typeof root === 'object' && !Array.isArray(root)
    ? toChartNode(root as ChartNodeDto) : null
  const s = (stat.data?.rows && typeof stat.data.rows === 'object')
    ? stat.data.rows as Record<string, unknown> : {}
  ORG_CHART.stat = { count: num(s.count), deptCount: num(s.deptCount), deptLevel: num(s.deptLevel) }
}

// ──── 架构图 (5: 标准图 + 管理机构 + 公司负责人) ────

/** 新建管理机构节点 (type=4 服务端置值; 挂在公司根下) */
export async function createOrgAgency(name: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '新建管理机构')
  const trimmed = name.trim()
  if (!trimmed) throw new Error('管理机构名称为必填')
  const env = await post<Envelope<unknown>>('/org/chart/agency', { name: trimmed })
  unwrapVoid(env, '新建管理机构')
  await loadOrgChart()
}

/** 删除管理机构节点 (部门节点不可经此口删除) */
export async function removeOrgAgency(id: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除管理机构')
  const env = await post<Envelope<null>>('/org/chart/agency/delete', { id })
  unwrapVoid(env, '删除管理机构')
  await loadOrgChart()
}

/** 设置公司负责人 (empId 空 = 卸任; 岗位职务快照由员工档案回读) */
export async function setOrgCompanyLeader(empId: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '设置公司负责人')
  const env = await post<Envelope<{ leaderId?: unknown; leaderName?: unknown }>>(
    '/org/chart/company-leader', { empId },
  )
  unwrapVoid(env, '设置公司负责人')
  await loadOrgChart()
}
