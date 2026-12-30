// 组织域·工作地点数据层 (刀D1 自 org.ts 拆出, 纯搬移零行为变化): 区域树 + 地点列表 + 区划字典
// 契约照后端实装 (server com.jc.oa.hros.org): 读 GET /org/work-areas | /org/work-places |
//   /org/work-districts | /org/work-area/history?areaId= ; 写 POST /org/work-area/{create,update,
//   bulk-delete} /org/work-place/{create,update,delete}。
// 域开关与 boot 留 hub org.ts (ORG_API_ON 下沉 orgShared); 归一化小助手照仓内惯例本地一份。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, seedRows, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ORG_API_ON } from './orgShared'

/** 工作区域树节点 (GET /api/org/work-areas; 空数据回 unknown_group 虚拟根, 层级上限 3) */
export interface OrgWorkAreaNode {
  id: string
  name: string
  parentId: string
  level: number
  serialNo: string
  sortText: string
  empCount: number
  childrenCount: number
  children: OrgWorkAreaNode[]
}

/** 工作区域变更记录行 (GET /api/org/work-area/history; actionDt = 毫秒) */
export interface OrgWorkAreaHistoryRow {
  id: string
  content: string
  actionName: string
  actionType: string
  actionDt: number | null
}

/** 工作地点行 (GET /api/org/work-places; 省市名由后端区划字典拼) */
export interface OrgWorkPlaceRow {
  id: string
  name: string
  address: string
  provinceId: string
  provinceName: string
  cityId: string
  cityName: string
  sort: number
}

/** 区划下拉行 (GET /api/org/work-districts; level=1 省 / 2 市) */
export interface OrgWorkDistrictRow {
  id: string
  name: string
  parentId: string
  level: number
}

/** 工作区域树 (空数据回 unknown_group 虚拟根) */
export const ORG_WORK_AREAS = reactive<OrgWorkAreaNode[]>(seedRows('org', []))
/** 工作地点全集 (按 sort/id 升序) */
export const ORG_WORK_PLACES = reactive<OrgWorkPlaceRow[]>(seedRows('org', []))
/** 区划字典 (省份 + 城市; 地点表单级联下拉) */
export const ORG_WORK_DISTRICTS = reactive<OrgWorkDistrictRow[]>(seedRows('org', []))
/** 当前查看工作区域的变更记录 */
export const ORG_WORK_AREA_HISTORY = reactive<OrgWorkAreaHistoryRow[]>(seedRows('org', []))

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
function listOf<T extends object>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

/** 读端点壳 {rows, hiddenColumns} 拆 rows; code≠OK 抛后端原句 (hide/换水失败同一路) */
function rowsOf(env: Envelope<{ rows?: unknown }>, action: string): unknown[] {
  return listOf(unwrap(env, action).rows) ?? []
}

interface WorkAreaNodeDto {
  id?: unknown
  name?: unknown
  parentId?: unknown
  level?: unknown
  serialNo?: unknown
  sortText?: unknown
  empCount?: unknown
  childrenCount?: unknown
  children?: unknown
}

function toWorkAreaNode(r: WorkAreaNodeDto): OrgWorkAreaNode {
  return {
    id: text(r.id),
    name: text(r.name),
    parentId: text(r.parentId),
    level: num(r.level),
    serialNo: text(r.serialNo),
    sortText: text(r.sortText),
    empCount: num(r.empCount),
    childrenCount: num(r.childrenCount),
    children: listOf<WorkAreaNodeDto>(r.children)?.map(toWorkAreaNode) ?? [],
  }
}

function toWorkPlaceRow(r: Record<string, unknown>): OrgWorkPlaceRow {
  return {
    id: text(r.id),
    name: text(r.name),
    address: text(r.address),
    provinceId: text(r.provinceId),
    provinceName: text(r.provinceName),
    cityId: text(r.cityId),
    cityName: text(r.cityName),
    sort: num(r.sort),
  }
}

function toWorkDistrictRow(r: Record<string, unknown>): OrgWorkDistrictRow {
  return {
    id: text(r.id),
    name: text(r.name),
    parentId: text(r.parentId),
    level: num(r.level),
  }
}

function toWorkAreaHistoryRow(r: Record<string, unknown>): OrgWorkAreaHistoryRow {
  return {
    id: text(r.id),
    content: text(r.content),
    actionName: text(r.actionName),
    actionType: text(r.actionType),
    actionDt: numOrNull(r.actionDt),
  }
}

const workAreasSeq = reqSeq()

async function fetchWorkAreas(): Promise<void> {
  const my = workAreasSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/work-areas'), '读取工作区域')
  if (!workAreasSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态 (连续写动作重拉)
  ORG_WORK_AREAS.splice(0, ORG_WORK_AREAS.length,
    ...rows.map((r) => toWorkAreaNode(r as WorkAreaNodeDto)))
}

const workPlacesSeq = reqSeq()

async function fetchWorkPlaces(): Promise<void> {
  const my = workPlacesSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/work-places'), '读取工作地点')
  if (!workPlacesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态 (连续写动作重拉)
  ORG_WORK_PLACES.splice(0, ORG_WORK_PLACES.length,
    ...rows.map((r) => toWorkPlaceRow(r as Record<string, unknown>)))
}

const workDistrictsSeq = reqSeq()

async function fetchWorkDistricts(): Promise<void> {
  const my = workDistrictsSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/work-districts'), '读取区划字典')
  if (!workDistrictsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态 (弹窗打开前补拉)
  ORG_WORK_DISTRICTS.splice(0, ORG_WORK_DISTRICTS.length,
    ...rows.map((r) => toWorkDistrictRow(r as Record<string, unknown>)))
}

// ──── 工作地点 (5: 区域树 + 地点列表 + 区划字典) ────

/** 工作地点表单 (照 WorkPlaceCreate/UpdateRequest; name/address/provinceId 必填) */
export interface OrgWorkPlaceForm {
  id: string
  name: string
  address: string
  provinceId: string
  cityId: string
  sort: number
}

/** 工作区域树换水 (空数据回 unknown_group 虚拟根, 虚拟根不入库也不可改名/删除) */
export async function loadWorkAreaTree(): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '读取工作区域')
  await fetchWorkAreas()
}

/** 工作地点全集换水 */
export async function loadWorkPlaces(): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '读取工作地点')
  await fetchWorkPlaces()
}

/** 区划字典换水 (省/市两级; 地点弹窗首次打开前补拉) */
export async function loadWorkDistricts(): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '读取区划字典')
  await fetchWorkDistricts()
}

/** 工作区域变更记录 (areaId 空/虚拟根 = 清空) */
const workAreaHistorySeq = reqSeq()

export async function loadWorkAreaHistory(areaId: string): Promise<void> {
  const my = workAreaHistorySeq.next()
  if (!areaId || !/^\d+$/.test(areaId)) {
    ORG_WORK_AREA_HISTORY.splice(0, ORG_WORK_AREA_HISTORY.length) // 同步清空即当前意图, 晚到的旧记录被 seq 拦截
    return
  }
  const params = new URLSearchParams({ areaId })
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>(`/org/work-area/history?${params}`), '读取区域变更记录')
  if (!workAreaHistorySeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中区域
  ORG_WORK_AREA_HISTORY.splice(0, ORG_WORK_AREA_HISTORY.length,
    ...rows.map((r) => toWorkAreaHistoryRow(r as Record<string, unknown>)))
}

/** 新建工作区域 (parentId 空 = 根; 第 4 级拦 ORG-1074 原句上屏) */
export async function createWorkArea(name: string, parentId: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '新建工作区域')
  const trimmed = name.trim()
  if (!trimmed) throw new Error('区域名称为必填')
  const env = await post<Envelope<unknown>>('/org/work-area/create', { name: trimmed, parentId })
  unwrapVoid(env, '新建区域')
  await fetchWorkAreas()
}

/** 工作区域改名 (挂载关系不变) */
export async function renameWorkArea(id: string, name: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '重命名工作区域')
  const trimmed = name.trim()
  if (!trimmed) throw new Error('区域名称为必填')
  const env = await post<Envelope<unknown>>('/org/work-area/update', { id, name: trimmed })
  unwrapVoid(env, '重命名区域')
  await fetchWorkAreas()
}

/** 批量删除工作区域 (连带子树; 原站 bulk_delete 语义) */
export async function removeWorkAreas(ids: string[]): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除工作区域')
  if (!ids.length) throw new Error('请先选择要删除的区域')
  const env = await post<Envelope<null>>('/org/work-area/bulk-delete', { ids })
  unwrapVoid(env, '删除区域')
  await fetchWorkAreas()
}

/** 新建工作地点 (区划须在字典内, 城市须属所选省) */
export async function createWorkPlace(form: OrgWorkPlaceForm): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '新建工作地点')
  assertWorkPlaceForm(form)
  const env = await post<Envelope<unknown>>('/org/work-place/create', workPlaceBody(form))
  unwrapVoid(env, '新建工作地点')
  await fetchWorkPlaces()
}

/** 编辑工作地点 (名称/地址/区划可改, sort 保留原值) */
export async function updateWorkPlace(form: OrgWorkPlaceForm): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '编辑工作地点')
  if (!form.id) throw new Error('工作地点 id 为必填')
  assertWorkPlaceForm(form)
  const env = await post<Envelope<unknown>>('/org/work-place/update', { id: form.id, ...workPlaceBody(form) })
  unwrapVoid(env, '编辑工作地点')
  await fetchWorkPlaces()
}

/** 删除工作地点 (逻辑删) */
export async function removeWorkPlace(id: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除工作地点')
  const env = await post<Envelope<null>>('/org/work-place/delete', { id })
  unwrapVoid(env, '删除工作地点')
  await fetchWorkPlaces()
}

function assertWorkPlaceForm(form: OrgWorkPlaceForm): void {
  if (!form.name.trim()) throw new Error('地点名称为必填')
  if (!form.address.trim()) throw new Error('详细地址为必填')
  if (!form.provinceId) throw new Error('省份为必填')
}

function workPlaceBody(form: OrgWorkPlaceForm): Record<string, unknown> {
  return {
    name: form.name.trim(),
    address: form.address.trim(),
    provinceId: form.provinceId,
    cityId: form.cityId,
    sort: form.sort,
  }
}
