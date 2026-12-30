// 组织域·组织设置数据层 (刀D1 自 org.ts 拆出, 纯搬移零行为变化): 开关只读 + 数据范围勾选树
// 契约照后端实装 (server com.jc.oa.hros.org): 读 GET /org/switchs | /org/scope/info (读口 data 是
//   扁平对象, 不套 rows 壳); 写 POST /org/scope/update (整类覆盖, selectAll=true 时明细清空)。
// 域开关与 boot 留 hub org.ts (ORG_API_ON 下沉 orgShared); 归一化小助手照仓内惯例本地一份。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ORG_API_ON } from './orgShared'

/** 租户组织开关 (GET /api/org/switchs; 7 键只读) */
export interface OrgSwitches {
  usedContractCompany: boolean
  usedEmpNo: boolean
  usedJobGroup: boolean
  usedJobLevel: boolean
  usedWorkCity: boolean
  usedWorkPlace: boolean
  usedWorkType: boolean
}

/** 数据范围勾选树节点 (scope/info; isSelect 逐节点布尔) */
export interface OrgScopeNode {
  id: string
  supDepartmentId: string
  name: string
  level: number
  isSelect: boolean
  list: OrgScopeNode[]
}

/** 数据范围单类对象 (空类 = objs 空 + selectAll null) */
export interface OrgScopeCategory {
  objs: OrgScopeNode[]
  selectAll: boolean | null
}

/** 数据范围四类对象 (scope/info; 后两类沙箱无实体源恒空) */
export interface OrgScopeInfo {
  workArea: OrgScopeCategory
  dept: OrgScopeCategory
  contractCompany: OrgScopeCategory
  businessLine: OrgScopeCategory
}

/** 租户组织开关 (7 键只读) */
export const ORG_SWITCHES = reactive<OrgSwitches>({
  usedContractCompany: false,
  usedEmpNo: false,
  usedJobGroup: false,
  usedJobLevel: false,
  usedWorkCity: false,
  usedWorkPlace: false,
  usedWorkType: false,
})
/** 数据范围四类勾选树 (后两类沙箱无实体源恒空) */
export const ORG_SCOPE = reactive<OrgScopeInfo>({
  workArea: { objs: [], selectAll: null },
  dept: { objs: [], selectAll: null },
  contractCompany: { objs: [], selectAll: null },
  businessLine: { objs: [], selectAll: null },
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

function toScopeNode(r: Record<string, unknown>): OrgScopeNode {
  return {
    id: text(r.id),
    supDepartmentId: text(r.sup_department_id),
    name: text(r.name),
    level: num(r.level),
    isSelect: bool(r.is_select),
    list: listOf<Record<string, unknown>>(r.list)?.map(toScopeNode) ?? [],
  }
}

function toScopeCategory(v: unknown): OrgScopeCategory {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return { objs: [], selectAll: null }
  const r = v as Record<string, unknown>
  const objs = listOf<Record<string, unknown>>(r.objs)?.map(toScopeNode) ?? []
  return {
    objs,
    selectAll: r.select_all === null || r.select_all === undefined ? null : bool(r.select_all),
  }
}

/** 租户开关 + 数据范围 (设置页换水; 读口 data 是扁平对象, 不套 rows 壳) */
const switchAndScopeSeq = reqSeq()

async function fetchSwitchAndScope(): Promise<void> {
  const my = switchAndScopeSeq.next()
  const [switchEnv, scopeEnv] = await Promise.all([
    get<Envelope<Record<string, unknown>>>(`/org/switchs`),
    get<Envelope<Record<string, unknown>>>(`/org/scope/info`),
  ])
  unwrap(switchEnv, '读取组织开关')
  unwrap(scopeEnv, '读取数据范围')
  if (!switchAndScopeSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态 (保存后重拉)
  const sw = switchEnv.data ?? {}
  Object.assign(ORG_SWITCHES, {
    usedContractCompany: bool(sw.used_contract_company),
    usedEmpNo: bool(sw.used_emp_no),
    usedJobGroup: bool(sw.used_job_group),
    usedJobLevel: bool(sw.used_job_level),
    usedWorkCity: bool(sw.used_work_city),
    usedWorkPlace: bool(sw.used_work_place),
    usedWorkType: bool(sw.used_work_type),
  })
  const scope = scopeEnv.data ?? {}
  ORG_SCOPE.workArea = toScopeCategory(scope.work_area)
  ORG_SCOPE.dept = toScopeCategory(scope.dept)
  ORG_SCOPE.contractCompany = toScopeCategory(scope.contract_company)
  ORG_SCOPE.businessLine = toScopeCategory(scope.business_line)
}

// ──── 组织设置 (5: 开关只读 + 数据范围勾选树) ────

/** 开关 + 数据范围换水 (设置页 onMounted 与保存后重拉) */
export async function loadOrgSwitchAndScope(): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '读取组织设置')
  await fetchSwitchAndScope()
}

/** 保存单类数据范围 (整类覆盖; selectAll=true 时明细清空) */
export async function saveOrgScope(
  scopeType: 'dept' | 'work_area' | 'contract_company' | 'business_line',
  selectAll: boolean,
  objectIds: string[],
): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '保存数据范围')
  const env = await post<Envelope<null>>('/org/scope/update', { scopeType, selectAll, objectIds })
  unwrapVoid(env, '保存数据范围')
  await fetchSwitchAndScope()
}
