// 待入职池数据层 — /personnelintent 页单源
// 契约照后端实装 (server com.jc.oa.hros.personnel.PersonnelIntentController, 实拿报文核对):
//   读 GET /api/personnel/intent/list 与 /intent/give-up-list (data.rows = {total,page,size,rows[]},
//     keyword 模糊姓名/工号/手机; 待入职 -1 / 放弃入职 -2 共用同一行形状)、
//     GET /api/personnel/entry-sign/fields (data.rows 直接是分块数组, 每块 items[] 为只读字段配置)。
//   写 POST /api/personnel/intent/save|give-up|delete、/employee/bulk-confirm-entry;
//     HTTP 恒 200, 业务失败走信封 code (PER-1xxx), 本层把 code≠OK 折 Error(后端原句)。
// 批量口径: 后端逐条容错回 {successCount,errorCount,errorList,tips}; 有失败行时本层先刷列表再
// 抛一句汇总错误 (红线条目 A9 写函数只抛异常), 全成功才安静返回, 由视图弹成功回执。
// 状态机口径 (UI 动作可用性): 待入职 -1 →(确认入职, 试用期>0 →1 / =0 →2)→ 花名册;
// 待入职 →(放弃入职)→ -2; 池内 -1/-2 可删 (逻辑删, 不进员工回收站)。
// 轨口径照 org/personnel 裁决 (红线 G): 只认真轨; 写动作抛「未开启真实接口轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq, type ReqSeq } from '@/utils/reqSeq'
import { assertApiOn, makeBoot, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { fetchPersonnelPage, queryEmployeesFacets, type PersonnelPageResult } from '@/data/personnel'
import { queryServerFacets } from '@/data/tableFilterApi'
import {
  appendTableFilterParams,
  type ColumnFilterMap,
  type FacetResult,
  type TableSortState,
} from '@/biz/tableFilter'
import { domainOn } from '@/utils/apiDomains'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓 C7 口径一致) */
const PERSONNEL_INTENT_API_ON: boolean = domainOn('personnel')

// ──── 行形状 (照后端 IntentRowView 实键; Long 键序列化成字符串) ────

export interface IntentRow {
  id: string
  empName: string
  empNo: string
  mobile: string
  sex: number | null
  sexText: string
  hireDate: string
  workType: number | null
  workTypeText: string
  probationMonths: number | null
  departmentId: string
  departmentName: string
  positionId: string
  positionName: string
  remark: string
  giveUpDt: string
  addDt: string
}

/** 待入职表单 (照 IntentSaveRequest 实有键; id 空串 = 新建) */
export interface IntentForm {
  id: string
  empName: string
  sex: number | null
  mobile: string
  hireDate: string
  workType: number | null
  probationMonths: number | null
  departmentId: string
  positionId: string
  remark: string
}

/** 入职登记表字段项 (只读配置) */
interface EntrySignField {
  fieldKey: string
  title: string
  fieldType: number
  required: boolean
  placeholder: string
}

/** 入职登记表字段分块 (title = 中文段名; multiple = 该段可填多行) */
interface EntrySignBlock {
  sort: number
  title: string
  multiple: boolean
  items: EntrySignField[]
}

/** 分页查询 (两个页签共用; keyword 模糊姓名/工号/手机) */
export interface IntentQuery {
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 批量动作回执 (后端 FlowBatchResultView 消费侧投影) */
interface IntentBatchOutcome {
  successCount: number
  errorCount: number
  errorList: string[]
  tips: string
}

interface IntentPageState {
  rows: IntentRow[]
  total: number
  page: number
  size: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

export const INTENT_LIST = reactive<IntentPageState>({ rows: [], total: 0, page: 1, size: 20 })
export const GIVE_UP_LIST = reactive<IntentPageState>({ rows: [], total: 0, page: 1, size: 20 })
/** 已入职页签 (入册后的花名册行, 状态 1/2/3/4; 与花名册共享行形状) */
export const HIRED_LIST = reactive<PersonnelPageResult>({ rows: [], total: 0, page: 1, size: 20 })
export const ENTRY_SIGN_BLOCKS = reactive<EntrySignBlock[]>([])

let lastIntentQuery: IntentQuery = { keyword: '', page: 1, size: 20 }
let lastGiveUpQuery: IntentQuery = { keyword: '', page: 1, size: 20 }
let lastHiredQuery: IntentQuery = { keyword: '', page: 1, size: 20 }

// ──── 行归一化 (照 org/personnel 先例: 后端行按 unknown 收, 逐键落形状) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function intOr(v: unknown, fallback: number): number {
  return num(v) ?? fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toRow(r: Record<string, unknown>): IntentRow {
  return {
    id: text(r.id),
    empName: text(r.empName),
    empNo: text(r.empNo),
    mobile: text(r.mobile),
    sex: num(r.sex),
    sexText: text(r.sexText),
    hireDate: text(r.hireDate),
    workType: num(r.workType),
    workTypeText: text(r.workTypeText),
    probationMonths: num(r.probationMonths),
    departmentId: text(r.departmentId),
    departmentName: text(r.departmentName),
    positionId: text(r.positionId),
    positionName: text(r.positionName),
    remark: text(r.remark),
    giveUpDt: text(r.giveUpDt),
    addDt: text(r.addDt),
  }
}

function toBlock(r: Record<string, unknown>): EntrySignBlock {
  const items = listOf<Record<string, unknown>>(r.items) ?? []
  return {
    sort: intOr(r.sort, 0),
    title: text(r.title),
    multiple: r.multiple === true,
    items: items.map((it) => ({
      fieldKey: text(it.fieldKey),
      title: text(it.title),
      fieldType: intOr(it.fieldType, 0),
      required: it.required === true,
      placeholder: text(it.placeholder),
    })),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句)) ────

function pageParams(q: IntentQuery): string {
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  return params.toString()
}

async function loadList(path: string, q: IntentQuery, state: IntentPageState, action: string, seq?: ReqSeq): Promise<void> {
  const my = seq?.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`${path}?${pageParams(q)}`), action)
  if (seq && my !== undefined && !seq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  state.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toRow)
  state.total = intOr(pageShell.total, 0)
  state.page = intOr(pageShell.page, q.page)
  state.size = intOr(pageShell.size, q.size)
}

/** 拉待入职列表 (-1); 记本次查询供写后重拉 */
const intentPageSeq = reqSeq()

export async function loadIntentPage(q: IntentQuery): Promise<void> {
  lastIntentQuery = { ...q }
  await loadList('/personnel/intent/list', q, INTENT_LIST, '读取待入职列表', intentPageSeq)
}

/** 拉放弃入职列表 (-2) */
const giveUpPageSeq = reqSeq()

export async function loadGiveUpPage(q: IntentQuery): Promise<void> {
  lastGiveUpQuery = { ...q }
  await loadList('/personnel/intent/give-up-list', q, GIVE_UP_LIST, '读取放弃入职列表', giveUpPageSeq)
}

/** 拉已入职列表 (入册员工 1/2/3/4; keyword 模糊姓名/工号/手机) */
const hiredPageSeq = reqSeq()

export async function loadHiredPage(q: IntentQuery): Promise<void> {
  lastHiredQuery = { ...q }
  const my = hiredPageSeq.next()
  const result = await fetchPersonnelPage({
    keyword: q.keyword,
    departmentId: '',
    workStatus: '1,2,3,4',
    workType: '',
    page: q.page,
    size: q.size,
    colFilters: q.colFilters,
    sort: q.sort,
  })
  if (!hiredPageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  HIRED_LIST.rows = result.rows
  HIRED_LIST.total = result.total
  HIRED_LIST.page = result.page
  HIRED_LIST.size = result.size
}

export async function queryIntentFacets(
  q: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/personnel/intent/list/facets', colKey, kw, activeFilters, {
    keyword: q.keyword?.trim() || undefined,
  }, { actionLabel: '读取待入职筛选项' })
}

export async function queryGiveUpFacets(
  q: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/personnel/intent/give-up-list/facets', colKey, kw, activeFilters, {
    keyword: q.keyword?.trim() || undefined,
  }, { actionLabel: '读取放弃入职筛选项' })
}

export async function queryHiredFacets(
  q: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryEmployeesFacets(
    { keyword: q.keyword, workStatus: '1,2,3,4' },
    colKey,
    kw,
    activeFilters,
  )
}

/** 拉入职登记表字段配置 (只读分块) */
async function loadEntrySignFields(): Promise<void> {
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/personnel/entry-sign/fields'), '读取入职登记表字段')
  const rows = listOf<Record<string, unknown>>(shell.rows) ?? []
  ENTRY_SIGN_BLOCKS.splice(0, ENTRY_SIGN_BLOCKS.length, ...rows.map(toBlock))
}

/** 换水单飞: 三页签列表 + 字段配置一起灌 (页签计数与字段抽屉都要现份) */
const intentBoot = makeBoot(PERSONNEL_INTENT_API_ON, async () => {
  await Promise.all([
    loadIntentPage(lastIntentQuery),
    loadGiveUpPage(lastGiveUpQuery),
    loadHiredPage(lastHiredQuery),
    loadEntrySignFields(),
  ])
}, 'personnelIntent')
export const ensureIntentBoot = intentBoot.boot

/** 写后统一重拉三页签 (确认入职会同时改待入职与已入职两份名单) */
async function refreshAfterWrite(): Promise<void> {
  await Promise.all([loadIntentPage(lastIntentQuery), loadGiveUpPage(lastGiveUpQuery), loadHiredPage(lastHiredQuery)])
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(人话/后端原句); 视图只经 submitWithToast 收口) ────

/**
 * 新建/编辑待入职 (id 空 = 新建)。只做必填薄预检; 姓名格式/部门岗位存在性/日期合法性等
 * 一律以后端 PER-1xxx 原句为准 (本层不复写拒因文案)。备注随行回填、编辑原样提交。
 */
export async function saveIntent(form: IntentForm): Promise<void> {
  assertApiOn(PERSONNEL_INTENT_API_ON, '待入职池', '保存待入职')
  const empName = form.empName.trim()
  if (!empName) throw new Error('姓名为必填')
  if (form.sex === null) throw new Error('性别为必填')
  if (!form.hireDate) throw new Error('入职日期为必填')
  if (form.workType === null) throw new Error('用工性质为必填')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    empName,
    sex: form.sex,
    mobile: form.mobile.trim(),
    hireDate: form.hireDate,
    workType: form.workType,
    probationMonths: form.probationMonths,
    departmentId: form.departmentId || undefined,
    positionId: form.positionId || undefined,
    remark: form.remark.trim(),
  }
  unwrap(await post<Envelope<unknown>>('/personnel/intent/save', body), '保存待入职')
  await refreshAfterWrite()
}

function batchOutcome(raw: Record<string, unknown>): IntentBatchOutcome {
  return {
    successCount: intOr(raw.successCount, 0),
    errorCount: intOr(raw.errorCount, 0),
    errorList: (listOf<unknown>(raw.errorList) ?? []).map((e) => text(e)),
    tips: text(raw.tips),
  }
}

/** 批量口收口: 有失败行抛汇总错误 (列表已刷, 用户可继续对剩余行重试), 全成功安静返回 */
async function runBatch(path: string, ids: string[], action: string): Promise<void> {
  assertApiOn(PERSONNEL_INTENT_API_ON, '待入职池', action)
  if (!ids.length) throw new Error('请选择至少一条记录')
  const raw = unwrap(await post<Envelope<Record<string, unknown>>>(path, { ids }), action)
  const outcome = batchOutcome(raw)
  await refreshAfterWrite()
  if (outcome.errorCount > 0) {
    const detail = outcome.errorList.join('；')
    throw new Error(`${action}有 ${outcome.errorCount} 条未成功：${detail}`)
  }
}

/** 批量确认入职 (-1 → 1/2; 未来入职日由后端 PER-1006 逐条拒, 原句随汇总错误上屏) */
export async function bulkConfirmEntry(ids: string[]): Promise<void> {
  await runBatch('/personnel/employee/bulk-confirm-entry', ids, '确认入职')
}

/** 放弃入职 (-1 → -2) */
export async function giveUpIntents(ids: string[]): Promise<void> {
  await runBatch('/personnel/intent/give-up', ids, '放弃入职')
}

/** 删除池内记录 (-1/-2; 逻辑删, 不进员工回收站) */
export async function deleteIntents(ids: string[]): Promise<void> {
  await runBatch('/personnel/intent/delete', ids, '删除待入职记录')
}

// ──── P2 录用审批 (办理入职弹窗勾「提交审批」): 直调审批域 apply (form_type=1 录用), 不落确认 ────

/** 录用审批事由 (照 PersonnelFlowTexts.APPROVAL_REASON_HIRE 口径, 前端单源一份) */
function hireApprovalReason(empName: string, hireDate: string): string {
  return `${empName}录用审批，入职日期 ${hireDate}`
}

/** 发起录用审批 (员工保持待入职; 审批通过后 HR 回待入职池确认入职收口) */
export async function applyHireApproval(
  empName: string, hireDate: string, approverUserIds: string[],
): Promise<void> {
  if (!hireDate) throw new Error('入职日期为必填')
  if (!approverUserIds.length) throw new Error('提交审批须至少选择一名审批人')
  const env = await post<Envelope<unknown>>('/approval/form/apply', {
    formType: 1,
    approverUserIds,
    reason: hireApprovalReason(empName, hireDate),
    startDate: hireDate,
  })
  unwrapVoid(env, '发起录用审批')
}

// ──── 展示派生 (色档/文案单源; 列表控件统一刀2批2 自视图下沉, A3b 基线 -3) ────

/** 池内行状态色档 (待入职 warn / 放弃入职 mute) */
export function intentStatusBadge(row: Pick<IntentRow, 'giveUpDt'>): string {
  return row.giveUpDt ? 'mute' : 'warn'
}

/** 池内行状态文案 (随色档同口径) */
export function intentStatusText(row: Pick<IntentRow, 'giveUpDt'>): string {
  return row.giveUpDt ? '放弃入职' : '待入职'
}

/** 已入职行 (花名册行) 在职状态色档; 文案仍吃后端 workStatusText */
const HIRED_STATUS_BADGE: Record<number, string> = { 1: 'warn', 2: 'up', 3: 'down', 4: 'mute' }

export function hiredStatusBadge(code: number): string {
  return HIRED_STATUS_BADGE[code] ?? 'mute'
}
