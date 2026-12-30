// 需求管理数据层 — GET /api/demand (列表, 读键 demand) + GET /api/demand/detail (详情, 读键 demandDetail)
// + GET /api/demand/stats (月度统计, 读键 demandStats) + POST /api/demand/<action> (12 写端点
// + /export, V273/V274 契约照 server com.jc.oa.demand 实装)。
//   读: data = { rows, hiddenColumns }; 列表 rows = PageView{total,page,size,rows[]}; 统计 rows = 单个
//       DemandStats (照合同概况 stats 先例)。视图由 tab 一个参数表达 (mine 默认 / assigned / all,
//       all 需 act:demand.manage 否则 DEMAND-1011); rows=null = 整键不发 (供应商基线), 前端保持现值不清空。
//   写: 统一回执 DemandView (写后受影响行); HTTP 恒 200, 业务失败走信封 code, 本层折 Error(后端原句);
//       写后按最近查询态自拉列表 (D4① 页内写后自闭环), 详情页由页面自行重拉详情。
//   导出: POST /api/demand/export 二进制直出 (fetchBlob 单源), 文件名与后端同形 (fetchBlob 调用方定名)。
//   状态文案/优先级/工作量文案全部服务端译好随行下发 —— 前端不揣码表 (动作判定除外, 见 biz/demand)。
// 轨口径照 task/approval 裁决 (红线 G): 只认真轨 —— mock 种子不做; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { fetchBlob, get, post } from '@/api/http'
import type { AttachFile } from '@/biz/attach'
import { appendTableFilterParams, type ColumnFilterMap, type FacetResult, type TableSortState } from '@/biz/tableFilter'
import { queryServerFacets } from '@/data/tableFilterApi'
import { reqSeq } from '@/utils/reqSeq'
import { downloadBlob } from '@/utils/csv'
import { BOOT_ERRORS, assertApiOn, bootErrorText, logHydrate, unwrap, unwrapRow } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓口径一致) */
export const DEMAND_API_ON: boolean = domainOn('demand')

const BOOT_TAG = 'demand'

// ──── 视图码与页签 (红线 A3: 词面只住 data/biz 层) ────

/** 三视图码 (后端 DemandConstants.TAB_*) + 统计签码 (本签走 /stats, 不进列表查询参数) */
export const DEMAND_VIEWS = {
  mine: 'mine',
  assigned: 'assigned',
  all: 'all',
  stats: 'stats',
} as const

export type DemandView = typeof DEMAND_VIEWS[keyof typeof DEMAND_VIEWS]

/** 页内四个页签: key 即请求参数 tab (统计签由页面分派到 DemandStatsPanel, 不发列表请求) */
export const DEMAND_TABS: readonly { key: DemandView, label: string }[] = [
  { key: DEMAND_VIEWS.mine, label: '我提交的' },
  { key: DEMAND_VIEWS.assigned, label: '指派给我的' },
  { key: DEMAND_VIEWS.all, label: '全部需求' },
  { key: DEMAND_VIEWS.stats, label: '统计' },
]

// ──── 长度上限 (后端 DemandConstants 同值; 前端只做输入框 maxlength 与必填薄预检) ────

export const DEMAND_TITLE_MAX = 100
export const DEMAND_DESC_MAX = 2000
export const DEMAND_TEXT_MAX = 1000
export const DEMAND_ATTACH_MAX = 5

// ──── 行形状 (wire = 后端 DemandView/DemandDetailView; Long 键经全局 Jackson 序列化成字符串) ────

/** 附件元数据快照 (V273 JSONB [{id,name,size,type,path}]; 本体 FileStore biz=demand) */
interface DemandAttach {
  id: string
  name: string
  size: number
  type: string
  path: string
}

/** 列表行 (mine/assigned/all 三视图共用) */
export interface DemandRow {
  id: string
  code: string
  title: string
  description: string
  category: string
  priority: number
  priorityText: string
  dueDate: string
  submitterUserId: string
  submitterName: string
  handlerUserId: string
  handlerName: string
  status: number
  statusText: string
  submittedAt: string
  acceptedAt: string
  finishedAt: string
  verifiedAt: string
  closedAt: string
  workload: number | null
  workloadText: string
  proxy: boolean
  /** 服务端查询现算: 待验收且完成超 7 天 (状态不变不自动结单) */
  overdueVerify: boolean
}

/** 流水行 (时间线; 动作文案服务端译好) */
interface DemandLog {
  id: string
  at: string
  action: string
  actionText: string
  fromStatus: number | null
  toStatus: number | null
  operatorUserId: string
  operatorName: string
  adminOverride: boolean
  note: string
}

/** 留言行 (append-only) */
interface DemandComment {
  id: string
  at: string
  userId: string
  userName: string
  content: string
}

/** 详情单行 = 列表列 + 处理/验收/评分面 + 流水 + 留言 + 附件 */
export interface DemandDetail extends DemandRow {
  handleNote: string
  acceptNote: string
  closeReason: string
  ratingSpeed: number | null
  ratingProfessional: number | null
  ratingCommunication: number | null
  ratingOverall: number | null
  ratingAvg: number | null
  attachments: DemandAttach[]
  logs: DemandLog[]
  comments: DemandComment[]
}

const text = (v: unknown): string => (v === null || v === undefined ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}
const numOrNull = (v: unknown): number | null => {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
const listOf = <T>(v: unknown): T[] => (Array.isArray(v) ? v as T[] : [])

function attachOf(raw: Record<string, unknown>): DemandAttach {
  return {
    id: text(raw.id),
    name: text(raw.name),
    size: num(raw.size),
    type: text(raw.type),
    path: text(raw.path),
  }
}

function logOf(raw: Record<string, unknown>): DemandLog {
  return {
    id: text(raw.id),
    at: text(raw.at),
    action: text(raw.action),
    actionText: text(raw.actionText),
    fromStatus: numOrNull(raw.fromStatus),
    toStatus: numOrNull(raw.toStatus),
    operatorUserId: text(raw.operatorUserId),
    operatorName: text(raw.operatorName),
    adminOverride: raw.adminOverride === true,
    note: text(raw.note),
  }
}

function commentOf(raw: Record<string, unknown>): DemandComment {
  return {
    id: text(raw.id),
    at: text(raw.at),
    userId: text(raw.userId),
    userName: text(raw.userName),
    content: text(raw.content),
  }
}

/** 后端列表行 → 前端行 (逐键归一; 布尔/数字脏值容忍) */
function demandRowOf(raw: Record<string, unknown>): DemandRow {
  return {
    id: text(raw.id),
    code: text(raw.code),
    title: text(raw.title),
    description: text(raw.description),
    category: text(raw.category),
    priority: num(raw.priority),
    priorityText: text(raw.priorityText),
    dueDate: text(raw.dueDate),
    submitterUserId: text(raw.submitterUserId),
    submitterName: text(raw.submitterName),
    handlerUserId: text(raw.handlerUserId),
    handlerName: text(raw.handlerName),
    status: num(raw.status),
    statusText: text(raw.statusText),
    submittedAt: text(raw.submittedAt),
    acceptedAt: text(raw.acceptedAt),
    finishedAt: text(raw.finishedAt),
    verifiedAt: text(raw.verifiedAt),
    closedAt: text(raw.closedAt),
    workload: numOrNull(raw.workload),
    workloadText: text(raw.workloadText),
    proxy: raw.proxy === true,
    overdueVerify: raw.overdueVerify === true,
  }
}

/** 后端详情行 → 前端详情行 (数组键非数组退化 []) */
function demandDetailOf(raw: Record<string, unknown>): DemandDetail {
  return {
    ...demandRowOf(raw),
    handleNote: text(raw.handleNote),
    acceptNote: text(raw.acceptNote),
    closeReason: text(raw.closeReason),
    ratingSpeed: numOrNull(raw.ratingSpeed),
    ratingProfessional: numOrNull(raw.ratingProfessional),
    ratingCommunication: numOrNull(raw.ratingCommunication),
    ratingOverall: numOrNull(raw.ratingOverall),
    ratingAvg: numOrNull(raw.ratingAvg),
    attachments: listOf<Record<string, unknown>>(raw.attachments).map(attachOf),
    logs: listOf<Record<string, unknown>>(raw.logs).map(logOf),
    comments: listOf<Record<string, unknown>>(raw.comments).map(commentOf),
  }
}

// ──── 读轨: 视图 × 状态 × 分类 × 关键字 (服务端筛 + 服务端分页) ────

/** reactive 包一层: 换水原地 splice 不换引用, 视图 computed 自然重算 */
export const DEMAND_ROWS = reactive<DemandRow[]>([])
/** 服务端分页总数与字段 ACL 隐藏列 (OaTable 服务端模式) */
export const DEMAND_TOTAL = reactive<{ total: number, hiddenColumns: string[] }>({
  total: 0,
  hiddenColumns: [],
})

/** 查询态 (写后自闭环重拉用; 视图不手动补拉 —— D4①) */
interface DemandQuery {
  tab: DemandView
  status: string
  category: string
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

let lastQuery: DemandQuery = {
  tab: DEMAND_VIEWS.mine, status: '', category: '', keyword: '', page: 1, size: 20,
}

const loadSeq = reqSeq()

/**
 * 拉一页列表 (失败挂 BOOT_ERRORS 由 DataLoadBanner 显式警示 + 重试, 不回落假数据 —— D2)。
 * rows=null (供应商基线整键不发) 保持现值不清空; 迟到响应丢弃。
 */
export async function loadDemands(query: DemandQuery): Promise<void> {
  if (!DEMAND_API_ON) return
  lastQuery = { ...query }
  const seq = loadSeq.next()
  const qs = new URLSearchParams({ tab: query.tab, page: String(query.page), size: String(query.size) })
  if (query.status !== '') qs.set('status', query.status)
  if (query.category) qs.set('category', query.category)
  if (query.keyword.trim()) qs.set('keyword', query.keyword.trim())
  appendTableFilterParams(qs, query.colFilters ?? {}, query.sort)
  try {
    const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> | null, hiddenColumns?: Record<string, string[]> | null }>>(
      `/demand?${qs.toString()}`), '读取需求列表')
    if (!loadSeq.isLatest(seq)) return
    const page = shell.rows
    if (!page) return
    const rows = listOf<Record<string, unknown>>(page.rows)
    DEMAND_ROWS.splice(0, DEMAND_ROWS.length, ...rows.map(demandRowOf))
    DEMAND_TOTAL.total = num(page.total)
    DEMAND_TOTAL.hiddenColumns = Array.isArray(shell.hiddenColumns?.demand) ? shell.hiddenColumns.demand : []
    delete BOOT_ERRORS[BOOT_TAG]
  } catch (e) {
    if (!loadSeq.isLatest(seq)) return
    BOOT_ERRORS[BOOT_TAG] = bootErrorText(e)
    logHydrate(BOOT_TAG, e)
  }
}

/** 需求列表表头列交叉分面查询 (GET /api/demand/facets) */
export function queryDemandFacets(
  extra: { tab: DemandView, keyword?: string },
  colKey: string,
  keyword: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets(
    '/demand/facets',
    colKey,
    keyword,
    activeFilters,
    { tab: extra.tab, keyword: extra.keyword?.trim() || undefined },
    { actionLabel: '读取需求列筛选项' },
  )
}

/** 写成功后按最近查询态重拉 (D4① 页内写后自闭环) */
async function refreshAfterWrite(): Promise<void> {
  await loadDemands(lastQuery)
}

/** 详情读 (提交人/受理人/admin 可读; 无关人服务端折「不存在」) —— 失败一律 throw */
export async function fetchDemandDetail(id: string): Promise<DemandDetail> {
  assertApiOn(DEMAND_API_ON, '需求管理', '读取需求详情')
  const demandId = id.trim()
  if (!demandId) throw new Error('需求不存在或无权查看')
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
    `/demand/detail?id=${encodeURIComponent(demandId)}`), '读取需求详情')
  const rows = Array.isArray(shell.rows) ? shell.rows : []
  const first = rows[0]
  if (!first) throw new Error('需求不存在或无权查看')
  return demandDetailOf(first)
}

// ──── 月度统计 (读键 demandStats; 公式/空分母文案全在服务端 §3.2, 前端只做展示映射) ────

/** 分类分布行 */
interface DemandStatsCat {
  category: string
  count: number
}

/** 月度统计 (我的统计 = 受理人视角; admin 可全员/按受理人筛选) */
export interface DemandStats {
  newCount: number
  doneCount: number
  /** 平均处理时长文案 (小时 1 位 / —) */
  avgHandleText: string
  /** 平均生命周期文案 (天 1 位 / —) */
  avgLifecycleText: string
  /** 按时率文案 (85% / —) */
  onTimeText: string
  onTimeCount: number
  onTimeBase: number
  /** 加权分 = Σ workload */
  workloadScore: number
  ratingSpeed: number | null
  ratingProfessional: number | null
  ratingCommunication: number | null
  ratingOverall: number | null
  /** 综合分 (1 位; 未评价 null) */
  ratingAvg: number | null
  categories: DemandStatsCat[]
}

/** reactive 包一层: 换水原地 assign, 视图 computed 自然重算 */
export const DEMAND_STATS = reactive<DemandStats>({
  newCount: 0,
  doneCount: 0,
  avgHandleText: '',
  avgLifecycleText: '',
  onTimeText: '',
  onTimeCount: 0,
  onTimeBase: 0,
  workloadScore: 0,
  ratingSpeed: null,
  ratingProfessional: null,
  ratingCommunication: null,
  ratingOverall: null,
  ratingAvg: null,
  categories: [],
})

const BOOT_TAG_STATS = 'demandStats'
const statsSeq = reqSeq()

/** 后端统计行 → 前端统计 (Long/BigDecimal 全局序列化成字符串, num 归一) */
function demandStatsOf(raw: Record<string, unknown>): DemandStats {
  return {
    newCount: num(raw.newCount),
    doneCount: num(raw.doneCount),
    avgHandleText: text(raw.avgHandleText),
    avgLifecycleText: text(raw.avgLifecycleText),
    onTimeText: text(raw.onTimeText),
    onTimeCount: num(raw.onTimeCount),
    onTimeBase: num(raw.onTimeBase),
    workloadScore: num(raw.workloadScore),
    ratingSpeed: numOrNull(raw.ratingSpeed),
    ratingProfessional: numOrNull(raw.ratingProfessional),
    ratingCommunication: numOrNull(raw.ratingCommunication),
    ratingOverall: numOrNull(raw.ratingOverall),
    ratingAvg: numOrNull(raw.ratingAvg),
    categories: listOf<Record<string, unknown>>(raw.categories)
      .map((c) => ({ category: text(c.category), count: num(c.count) })),
  }
}

/**
 * 拉月度统计 (month 空 = 当月; handlerId 只对管理点生效 = 全员/按受理人)。
 * 失败挂 BOOT_ERRORS[demandStats] 由 DataLoadBanner 显式警示 + 重试 (D2), rows=null 保持现值。
 */
export async function loadDemandStats(month: string, handlerId: string): Promise<void> {
  if (!DEMAND_API_ON) return
  const seq = statsSeq.next()
  const qs = new URLSearchParams()
  if (month.trim()) qs.set('month', month.trim())
  if (handlerId) qs.set('handlerId', handlerId)
  const suffix = qs.toString() ? `?${qs.toString()}` : ''
  try {
    const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> | null }>>(
      `/demand/stats${suffix}`), '读取需求统计')
    if (!statsSeq.isLatest(seq)) return
    if (!shell.rows) return
    Object.assign(DEMAND_STATS, demandStatsOf(shell.rows))
    delete BOOT_ERRORS[BOOT_TAG_STATS]
  } catch (e) {
    if (!statsSeq.isLatest(seq)) return
    BOOT_ERRORS[BOOT_TAG_STATS] = bootErrorText(e)
    logHydrate(BOOT_TAG_STATS, e)
  }
}

/** 导出需求明细 xlsx (manage 点; 月内明细, 失败一律 throw 原句) */
export async function exportDemands(month: string): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '导出需求明细')
  const value = month.trim()
  const fileName = value ? `需求明细-${value}.xlsx` : '需求明细.xlsx'
  const suffix = value ? `?${new URLSearchParams({ month: value }).toString()}` : ''
  downloadBlob(fileName, await fetchBlob(`/demand/export${suffix}`, { method: 'POST' }))
}

// ──── 写轨 (A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

async function writeCall(path: string, body: unknown, action: string): Promise<void> {
  const env = await post<Envelope<Record<string, unknown>>>(path, body)
  unwrapRow(env, action, '需求不存在或已被删除')
  await refreshAfterWrite()
}

/** 附件选择器回值 (AttachFile 七键) → 写端点五键 [{id,name,size,type,path}] (at/by 是展示盖章, 不上送) */
export function demandAttachInputs(files: AttachFile[]): DemandAttach[] {
  return files.map((a) => ({ id: a.id, name: a.name, size: a.size, type: a.type, path: a.path }))
}

/** 表单形态 (提交 / 编辑 / 管理员代录) */
export type DemandFormMode = 'create' | 'edit' | 'proxy'

/** 提交/代录共用表单值 (受理人 id 字符串; 表单展示层负责选人) */
interface DemandFormInput {
  title: string
  description: string
  category: string
  priority: number
  dueDate: string
  handlerId: string
  attachments: DemandAttach[]
}

interface DemandEditInput extends Omit<DemandFormInput, 'handlerId'> {
  id: string
}

interface DemandProxyInput extends DemandFormInput {
  submitterId: string
}

/** 提交/编辑/代录共用的内容面 (必填薄预检 + trim; 值域/字典/状态机仍由服务端裁决) */
function textBody(input: Omit<DemandFormInput, 'handlerId'>): Record<string, unknown> {
  const title = input.title.trim()
  const description = input.description.trim()
  if (!title) throw new Error('标题不能为空')
  if (!description) throw new Error('描述不能为空')
  if (!input.category) throw new Error('请选择分类')
  return {
    title,
    description,
    category: input.category,
    priority: input.priority,
    dueDate: input.dueDate.trim() || undefined,
    attachments: input.attachments,
  }
}

function formBody(input: DemandFormInput): Record<string, unknown> {
  if (!input.handlerId) throw new Error('请选择受理人')
  return { ...textBody(input), handlerId: input.handlerId }
}

/** 提交需求 (提交人 = 会话人, 受理人必填指定; 单号与通知服务端生成) */
export async function createDemand(input: DemandFormInput): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '提交需求')
  await writeCall('/demand/create', formBody(input), '提交需求')
}

/** 编辑需求 (只有提交人且只有待受理; 受理人不可改) */
export async function editDemand(input: DemandEditInput): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '保存需求')
  if (!input.id) throw new Error('缺少需求 id')
  await writeCall('/demand/edit', { id: input.id, ...textBody(input) }, '保存需求')
}

/** 代录需求 (admin 指定提交人 + 受理人; 仍待受理后受理) */
export async function proxyCreateDemand(input: DemandProxyInput): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '代录需求')
  if (!input.submitterId) throw new Error('请选择提交人')
  await writeCall('/demand/proxy-create', {
    ...formBody(input),
    submitterId: input.submitterId,
  }, '代录需求')
}

function reasonOf(reason: string): string {
  const value = reason.trim()
  if (!value) throw new Error('理由不能为空')
  if (value.length > DEMAND_TEXT_MAX) throw new Error(`理由最长 ${DEMAND_TEXT_MAX} 字`)
  return value
}

/** 撤回需求 0→5 (提交人或 admin, 理由必填) */
export async function cancelDemand(id: string, reason: string): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '撤回需求')
  await writeCall('/demand/cancel', { id, reason: reasonOf(reason) }, '撤回需求')
}

/** 受理需求 0→1 (受理人或 admin, 无理由) */
export async function acceptDemand(id: string): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '受理需求')
  await writeCall('/demand/accept', { id }, '受理需求')
}

/** 驳回需求 0→4 (受理人或 admin, 理由必填) */
export async function rejectDemand(id: string, reason: string): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '驳回需求')
  await writeCall('/demand/reject', { id, reason: reasonOf(reason) }, '驳回需求')
}

/** 完成需求 1→2 (受理人或 admin; 处理说明 + 工作量档位必填) */
export async function finishDemand(id: string, handleNote: string, workload: number): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '完成需求')
  const note = handleNote.trim()
  if (!note) throw new Error('处理说明不能为空')
  if (note.length > DEMAND_TEXT_MAX) throw new Error(`处理说明最长 ${DEMAND_TEXT_MAX} 字`)
  if (!workload) throw new Error('请选择工作量档位')
  await writeCall('/demand/finish', { id, handleNote: note, workload }, '完成需求')
}

/** 退回需求 2→1 (只有提交人, 理由必填) */
export async function returnDemand(id: string, reason: string): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '退回需求')
  await writeCall('/demand/return', { id, reason: reasonOf(reason) }, '退回需求')
}

/** 验收通过评分 (四维 1~5 必填; 验收意见可空) */
interface DemandRatingInput {
  speed: number
  professional: number
  communication: number
  overall: number
  acceptNote: string
}

function ratingOf(value: number): number {
  const n = Number(value)
  if (!Number.isInteger(n) || n < 1 || n > 5) throw new Error('四维评分都要打 1~5 星')
  return n
}

/** 验收通过 2→3 (只有提交人; 四维评分必填, 综合分服务端算) */
export async function verifyDemand(id: string, rating: DemandRatingInput): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '验收需求')
  const acceptNote = rating.acceptNote.trim()
  if (acceptNote.length > DEMAND_TEXT_MAX) throw new Error(`验收意见最长 ${DEMAND_TEXT_MAX} 字`)
  await writeCall('/demand/verify', {
    id,
    ratingSpeed: ratingOf(rating.speed),
    ratingProfessional: ratingOf(rating.professional),
    ratingCommunication: ratingOf(rating.communication),
    ratingOverall: ratingOf(rating.overall),
    acceptNote: acceptNote || undefined,
  }, '验收需求')
}

/** 新留言 (非终态 + 当事人; 内容必填 ≤1000) */
export async function commentDemand(id: string, content: string): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '发表留言')
  const value = content.trim()
  if (!value) throw new Error('留言内容不能为空')
  if (value.length > DEMAND_TEXT_MAX) throw new Error(`留言最长 ${DEMAND_TEXT_MAX} 字`)
  await writeCall('/demand/comment', { id, content: value }, '发表留言')
}

/** 改派受理人 (admin; 只有待受理期, 新受理人须存在且启用) */
export async function reassignDemand(id: string, handlerId: string): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '改派受理人')
  if (!handlerId) throw new Error('请选择新受理人')
  await writeCall('/demand/reassign', { id, handlerId }, '改派受理人')
}

/** 强制完成 2→3 (admin; 理由必填, 评分列留空不代填) */
export async function forceFinishDemand(id: string, reason: string): Promise<void> {
  assertApiOn(DEMAND_API_ON, '需求管理', '强制完成')
  await writeCall('/demand/force-finish', { id, reason: reasonOf(reason) }, '强制完成')
}