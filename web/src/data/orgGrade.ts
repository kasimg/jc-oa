// 组织域·职级三层 (通道/分组/职等) 数据层 (刀D1 自 org.ts 拆出, 纯搬移零行为变化)
// 契约照后端实装 (server com.jc.oa.hros.org): 读 GET /org/job-levels | /org/job-channels |
//   /org/job-groups | /org/job-levels/tree (三层一并换水); 写 POST /org/job-level/{save,delete,bulk-add,
//   templates} /org/job-channel/{save,delete} /org/job-group/{save,delete}。
// 域开关与 boot 留 hub org.ts (ORG_API_ON 下沉 orgShared); 归一化小助手照仓内惯例本地一份。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, seedRows, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ORG_API_ON } from './orgShared'

/** 职级行 (GET /api/org/job-levels, 照 JobLevelView; 三层字段为主, 旧序列字段保留兼容) */
export interface OrgJobLevelRow {
  id: string
  name: string
  code: string
  series: string
  seriesName: string
  levelNo: number
  sort: number
  grade: number
  channelId: string
  channelName: string
  groupId: string
  groupName: string
}

/** 职级通道行 (GET /api/org/job-channels, 照 JobChannelView; isGroup = 分组开关, 只提示不拦) */
export interface OrgJobChannelRow {
  id: string
  name: string
  isGroup: boolean
  sort: number
  currentLevelCount: number
}

/** 职级分组行 (GET /api/org/job-groups, 照 JobGroupView; 所属通道名由后端拼) */
export interface OrgJobGroupRow {
  id: string
  name: string
  supChannelId: string
  supChannelName: string
  sort: number
}

/** 职级树叶子 (POST /api/org/job-levels/tree 的 levels 行) */
export interface OrgJobLevelLeaf {
  id: string
  name: string
  grade: number
  groupId: string
  groupName: string
  sort: number
  selectName: string
}

/** 职级树通道节点 (通道 → 职级平铺, 分组名内嵌在叶子上) */
export interface OrgJobChannelTreeRow {
  channelId: string
  channelName: string
  isGroup: boolean
  sort: number
  levels: OrgJobLevelLeaf[]
}

/** 职级表单 (照 JobLevelSaveRequest; 三层挂载 channelId 必填, groupId 可空, grade 1..100) */
export interface OrgJobLevelForm {
  id: string
  name: string
  code: string
  channelId: string
  groupId: string
  grade: number
  sort: number
}

/** 职级全集 (后端按 通道 + 职等 升序出; 岗位表单下拉共用) */
export const ORG_JOB_LEVELS = reactive<OrgJobLevelRow[]>(seedRows('org', []))
/** 职级通道全集 (三层第一层; 行带当前职级数) */
export const ORG_JOB_CHANNELS = reactive<OrgJobChannelRow[]>(seedRows('org', []))
/** 职级分组全集 (三层第二层; 行带所属通道名) */
export const ORG_JOB_GROUPS = reactive<OrgJobGroupRow[]>(seedRows('org', []))
/** 职级树 (通道 → 职级叶; 职级页签按此渲染) */
export const ORG_JOB_LEVEL_TREE = reactive<OrgJobChannelTreeRow[]>(seedRows('org', []))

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

/** 读端点壳 {rows, hiddenColumns} 拆 rows; code≠OK 抛后端原句 (hide/换水失败同一路) */
function rowsOf(env: Envelope<{ rows?: unknown }>, action: string): unknown[] {
  return listOf(unwrap(env, action).rows) ?? []
}

function toJobLevelRow(r: Record<string, unknown>): OrgJobLevelRow {
  return {
    id: text(r.id),
    name: text(r.name),
    code: text(r.code),
    series: text(r.series),
    seriesName: text(r.seriesName),
    levelNo: num(r.levelNo),
    sort: num(r.sort),
    grade: num(r.grade),
    channelId: text(r.channelId),
    channelName: text(r.channelName),
    groupId: text(r.groupId),
    groupName: text(r.groupName),
  }
}

function toJobChannelRow(r: Record<string, unknown>): OrgJobChannelRow {
  return {
    id: text(r.id),
    name: text(r.name),
    isGroup: bool(r.isGroup),
    sort: num(r.sort),
    currentLevelCount: num(r.currentLevelCount),
  }
}

function toJobGroupRow(r: Record<string, unknown>): OrgJobGroupRow {
  return {
    id: text(r.id),
    name: text(r.name),
    supChannelId: text(r.supChannelId),
    supChannelName: text(r.supChannelName),
    sort: num(r.sort),
  }
}

function toJobLevelTreeRow(r: Record<string, unknown>): OrgJobChannelTreeRow {
  return {
    channelId: text(r.channelId),
    channelName: text(r.channelName),
    isGroup: bool(r.isGroup),
    sort: num(r.sort),
    levels: listOf<Record<string, unknown>>(r.levels)?.map((leaf) => ({
      id: text(leaf.id),
      name: text(leaf.name),
      grade: num(leaf.grade),
      groupId: text(leaf.groupId),
      groupName: text(leaf.groupName),
      sort: num(leaf.sort),
      selectName: text(leaf.selectName),
    })) ?? [],
  }
}

const jobLevelsSeq = reqSeq()

export async function fetchJobLevels(): Promise<void> {
  const my = jobLevelsSeq.next()
  const rows = rowsOf(await get<Envelope<{ rows?: unknown }>>('/org/job-levels'), '读取职级列表')
  if (!jobLevelsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态 (连续写动作重拉)
  ORG_JOB_LEVELS.splice(0, ORG_JOB_LEVELS.length, ...rows.map((r) => toJobLevelRow(r as Record<string, unknown>)))
}

/** 职级三层 (通道/分组/树) 一并重拉: 任一写动作后三层现数与叶子都要同步 */
const jobLevelLayersSeq = reqSeq()

export async function fetchJobLevelLayers(): Promise<void> {
  const my = jobLevelLayersSeq.next()
  const [channelRows, groupRows, treeRows] = await Promise.all([
    get<Envelope<{ rows?: unknown }>>('/org/job-channels'),
    get<Envelope<{ rows?: unknown }>>('/org/job-groups'),
    get<Envelope<{ rows?: unknown }>>('/org/job-levels/tree'),
  ])
  const channels = rowsOf(channelRows, '读取职级通道')
  if (!jobLevelLayersSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态
  const groups = rowsOf(groupRows, '读取职级分组')
  const tree = rowsOf(treeRows, '读取职级树')
  ORG_JOB_CHANNELS.splice(0, ORG_JOB_CHANNELS.length,
    ...channels.map((r) => toJobChannelRow(r as Record<string, unknown>)))
  ORG_JOB_GROUPS.splice(0, ORG_JOB_GROUPS.length,
    ...groups.map((r) => toJobGroupRow(r as Record<string, unknown>)))
  ORG_JOB_LEVEL_TREE.splice(0, ORG_JOB_LEVEL_TREE.length,
    ...tree.map((r) => toJobLevelTreeRow(r as Record<string, unknown>)))
}

// ──── 职级下拉选项源 (岗位页表单共用) ────

export function jobLevelOptions(): { id: string, label: string }[] {
  return ORG_JOB_LEVELS.map((r) => ({ id: r.id, label: `${r.name}（${r.series}${r.levelNo} · ${r.code}）` }))
}

// ──── 职级写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/** 新增/编辑职级 (id 空 = 新增)。必填名 + 通道 + 职等 1..100; 编码唯一 ORG-1032 */
export async function saveJobLevel(form: OrgJobLevelForm): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '保存职级')
  const name = form.name.trim()
  const code = form.code.trim()
  if (!name) throw new Error('职级名称为必填')
  if (!form.channelId) throw new Error('所属通道为必填')
  if (!Number.isInteger(form.grade) || form.grade < 1 || form.grade > 100) {
    throw new Error('职等须为 1~100 的整数')
  }
  const env = await post<Envelope<unknown>>('/org/job-level/save', {
    id: form.id,
    name,
    code,
    channelId: form.channelId,
    groupId: form.groupId,
    grade: form.grade,
    sort: form.sort,
  })
  unwrapVoid(env, '保存职级')
  await Promise.all([fetchJobLevels(), fetchJobLevelLayers()])
}

/** 新增职级通道 (原站无编辑口); 重名 ORG-1058 原句抛出 */
export async function saveJobChannel(name: string, isGroup: boolean): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '新增职级通道')
  const trimmed = name.trim()
  if (!trimmed) throw new Error('通道名称为必填')
  const env = await post<Envelope<unknown>>('/org/job-channel/save', { name: trimmed, isGroup })
  unwrapVoid(env, '新增通道')
  await fetchJobLevelLayers()
}

/** 删除职级通道 (通道下还有分组或职级即拒 ORG-1059) */
export async function removeJobChannel(id: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除职级通道')
  const env = await post<Envelope<null>>('/org/job-channel/delete', { id })
  unwrapVoid(env, '删除通道')
  await fetchJobLevelLayers()
}

/** 新增职级分组 (同通道内重名 ORG-1017; 所属通道必填) */
export async function saveJobGroup(name: string, supChannelId: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '新增职级分组')
  const trimmed = name.trim()
  if (!trimmed) throw new Error('分组名称为必填')
  if (!supChannelId) throw new Error('所属通道为必填')
  const env = await post<Envelope<unknown>>('/org/job-group/save', {
    name: trimmed, supChannelId,
  })
  unwrapVoid(env, '新增分组')
  await fetchJobLevelLayers()
}

/** 删除职级分组 (分组下还有职级即拒 ORG-1062) */
export async function removeJobGroup(id: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除职级分组')
  const env = await post<Envelope<null>>('/org/job-group/delete', { id })
  unwrapVoid(env, '删除分组')
  await fetchJobLevelLayers()
}

/** 按职等批量建级 (命名「分组名-职等」; 已占职等跳过), 返回实际新建数 */
export async function bulkAddJobLevels(
  channelId: string, groupId: string, grades: number[],
): Promise<number> {
  assertApiOn(ORG_API_ON, '组织架构', '批量建职级')
  if (!channelId) throw new Error('所属通道为必填')
  if (!grades.length) throw new Error('请至少选择一个职等')
  const env = await post<Envelope<{ createdCount?: unknown }>>('/org/job-level/bulk-add', {
    channelId, groupId, grades,
  })
  unwrap(env, '批量建职级')
  await Promise.all([fetchJobLevels(), fetchJobLevelLayers()])
  return num(env.data?.createdCount)
}

/** 套用职级模板 (原站仅采到「管理通道 6 级」一套), 返回实际新建数 */
export async function applyJobLevelTemplate(id: string): Promise<number> {
  assertApiOn(ORG_API_ON, '组织架构', '套用职级模板')
  const env = await post<Envelope<{ createdCount?: unknown }>>('/org/job-level/templates', { id })
  unwrap(env, '套用模板')
  await Promise.all([fetchJobLevels(), fetchJobLevelLayers()])
  return num(env.data?.createdCount)
}

/** 删除职级。被岗位职级范围引用 ORG-1067, 原句抛出 */
export async function removeJobLevel(id: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '删除职级')
  const env = await post<Envelope<null>>('/org/job-level/delete', { id })
  unwrapVoid(env, '删除职级')
  await Promise.all([fetchJobLevels(), fetchJobLevelLayers()])
}
