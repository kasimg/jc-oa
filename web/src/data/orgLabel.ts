// 组织域·员工标签数据层 (刀D1 自 org.ts 拆出, 纯搬移零行为变化): 扁平单层三写口 + 合并
// 契约照后端实装 (server com.jc.oa.hros.org): 读 GET /org/employee-labels ; 写 POST
//   /org/employee-label/{add,bind,to-one} 与 DELETE /org/employee-label/delete (原站 DELETE 动词带 body)。
// 域开关与 boot 留 hub org.ts (ORG_API_ON 下沉 orgShared); 归一化小助手照仓内惯例本地一份。
import { reactive } from 'vue'
import { get, http, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, seedRows, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ORG_API_ON } from './orgShared'

/** 员工标签行 (GET /api/org/employee-labels; 扁平单层, employeeNumber 一期恒 0) */
export interface OrgEmployeeLabelRow {
  id: string
  labelName: string
  disabled: boolean
  employeeNumber: number
  sort: number
  addDt: number | null
}

/** 员工标签全集 (扁平单层) */
export const ORG_EMPLOYEE_LABELS = reactive<OrgEmployeeLabelRow[]>(seedRows('org', []))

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

/** 读端点壳 {rows, hiddenColumns} 拆 rows; code≠OK 抛后端原句 (hide/换水失败同一路) */
function rowsOf(env: Envelope<{ rows?: unknown }>, action: string): unknown[] {
  return listOf(unwrap(env, action).rows) ?? []
}

function toEmployeeLabelRow(r: Record<string, unknown>): OrgEmployeeLabelRow {
  return {
    id: text(r.id),
    labelName: text(r.labelName),
    disabled: bool(r.disabled),
    employeeNumber: num(r.employeeNumber),
    sort: num(r.sort),
    addDt: numOrNull(r.addDt),
  }
}

const employeeLabelsSeq = reqSeq()

async function fetchEmployeeLabels(): Promise<void> {
  const my = employeeLabelsSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/employee-labels'), '读取员工标签')
  if (!employeeLabelsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态 (连续写动作重拉)
  ORG_EMPLOYEE_LABELS.splice(0, ORG_EMPLOYEE_LABELS.length,
    ...rows.map((r) => toEmployeeLabelRow(r as Record<string, unknown>)))
}

// ──── 员工标签 (5: 扁平单层三写口) ────

/** 员工标签全集换水 */
export async function loadEmployeeLabels(): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '读取员工标签')
  await fetchEmployeeLabels()
}

/** 新建标签 (重名 ORG-1071 原句上屏) */
export async function addEmployeeLabel(labelName: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '新建员工标签')
  const trimmed = labelName.trim()
  if (!trimmed) throw new Error('标签名称为必填')
  const env = await post<Envelope<unknown>>('/org/employee-label/add', { labelName: trimmed })
  unwrapVoid(env, '新建标签')
  await fetchEmployeeLabels()
}

/** 删除标签 (原站 DELETE 动词带 body {id}, 此处原样) */
export async function removeEmployeeLabel(id: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除员工标签')
  const env = await http<Envelope<null>>('/org/employee-label/delete', {
    method: 'DELETE',
    body: JSON.stringify({ id }),
  })
  unwrapVoid(env, '删除标签')
  await fetchEmployeeLabels()
}

/** 标签挂人 (V158: 一标签一份全量名单整批覆盖写, 空名单 = 清空; 回落库行数; ORG-1099 原句上屏) */
export async function bindEmployeeLabel(labelId: string, employeeIds: string[]): Promise<number> {
  assertApiOn(ORG_API_ON, '组织架构', '标签挂人')
  if (!labelId) throw new Error('缺少标签 id')
  const env = await post<Envelope<number>>('/org/employee-label/bind', {
    labelId,
    employeeIds,
  })
  unwrap(env, '标签挂人')
  await fetchEmployeeLabels()
  return Number(env.data ?? 0)
}

/** 某标签已挂员工 id 集 (挂人抽屉打开预勾选; 查无/非数字 id 后端回空集) */
export async function loadEmployeeLabelEmployees(labelId: string): Promise<string[]> {
  assertApiOn(ORG_API_ON, '组织架构', '读取标签已挂员工')
  const env = await get<Envelope<{ rows?: unknown }>>(
    `/org/employee-labels/${encodeURIComponent(labelId)}/employees`)
  const rows = listOf(unwrap(env, '读取标签已挂员工').rows) ?? []
  return rows.map((r) => text(r)).filter((id) => id !== '')
}

/** 合并标签 (旧标签消失, 目标保留; 旧 = 新 拦 ORG-1072) */
export async function mergeEmployeeLabels(oldLabel: string, newLabel: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '合并员工标签')
  if (!oldLabel || !newLabel) throw new Error('源标签与目标标签均为必填')
  const env = await post<Envelope<null>>('/org/employee-label/to-one', { oldLabel, newLabel })
  unwrapVoid(env, '合并标签')
  await fetchEmployeeLabels()
}
