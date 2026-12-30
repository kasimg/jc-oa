// 人事花名册数据层 (企微人事口径) — /personnel 页单源
// 契约照后端实装 (server com.jc.oa.hros.personnel):
//   读 GET /api/personnel/roster (data.rows = {total,page,size,rows[]}; 27 键行 + 字典列 {id,name})
//     GET /api/personnel/roster/stats (在册口径七档计数, 与列表同账号数据范围)
//   写动作仍走 data/personnel.ts 的状态机函数 (确认入职/转正/离职/异动/删除; 该模块不落列表共享态);
//   写成功后本页自行 reload 列表与统计卡。
// 筛选全 AND; 日期区间闭区间 (yyyy-MM-dd); workStatus 逗号多值。
import { reactive } from 'vue'
import { fetchBlob, get, post, upload } from '@/api/http'
import type { Envelope } from '@/data/helpers'
import { stringsOf, unwrap } from '@/data/helpers'
import { PERSONNEL_API_ON, WORK_TYPE_OPTIONS, type PersonnelRow } from '@/data/personnel'
import { queryServerFacets } from '@/data/tableFilterApi'
import {
  appendTableFilterParams,
  tableFilterPayload,
  type ColumnFilterMap,
  type FacetResult,
  type TableSortState,
} from '@/biz/tableFilter'
import { downloadBlob } from '@/utils/csv'
import { reqSeq } from '@/utils/reqSeq'

interface RosterDict {
  id: string
  name: string
}

export interface RosterRow {
  id: string
  empName: string
  empNo: string
  mobile: string
  departmentId: string
  departmentName: string
  departmentPath: string
  positionId: string
  positionName: string
  workType: number | null
  workTypeText: string
  workStatus: number | null
  workStatusText: string
  probationText: string
  hireDate: string
  leaveDate: string
  leaveTypeText: string
  credentialsTypeText: string
  credentialsNo: string
  isIncorrect: boolean
  isSecrecy: boolean
  updatedAt: string
}

/** 员工统计卡 (后端 roster/stats 七档; 均在册口径) */
interface RosterStats {
  onDuty: number
  fullTime: number
  intern: number
  other: number
  formal: number
  probation: number
  preLeave: number
}

/** 花名册统一表头筛选查询条件（严格所见即可筛：范围开关 + 全局关键词 + 表头列筛选 + 单列排序） */
export interface RosterQuery {
  type?: string
  keyword?: string
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

// ──── 枚举与值域常量 (红线 A3: 标签映射只住 data 层; 码值照后端 enums) ────

/** 档案范围 (tab type; 空 = 在册 1/2/3) */
export const ROSTER_SCOPE_OPTIONS: readonly { value: string; label: string }[] = [
  { value: '', label: '在册员工' },
  { value: '-1', label: '待入职' },
  { value: '4', label: '已离职' },
]

/** 在职状态筛选项 (放弃入职不入花名册) */
export const ROSTER_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: -1, label: '未填写' },
  { code: 1, label: '试用' },
  { code: 2, label: '正式' },
  { code: 3, label: '待离职' },
  { code: 4, label: '已离职' },
]

/** 学历选项 (EducationEnum 全 7 档) */
export const EDUCATION_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '初中及以下' },
  { code: 2, label: '高中/中专' },
  { code: 3, label: '大专' },
  { code: 4, label: '本科' },
  { code: 5, label: '硕士' },
  { code: 6, label: '博士' },
  { code: 7, label: '其他' },
]

export const ROSTER_STATS = reactive<RosterStats>({
  onDuty: 0, fullTime: 0, intern: 0, other: 0, formal: 0, probation: 0, preLeave: 0,
})

export const ROSTER_LIST = reactive<{
  rows: RosterRow[]
  total: number
  page: number
  size: number
  hiddenColumns: string[]
}>({
  rows: [], total: 0, page: 1, size: 20, hiddenColumns: [],
})

const WORK_TYPE_LABEL_MAP = new Map(WORK_TYPE_OPTIONS.map((w) => [String(w.code), w.label]))
const STATUS_LABEL_MAP = new Map(ROSTER_STATUS_OPTIONS.map((s) => [String(s.code), s.label]))

export function workTypeLabel(value: string): string {
  return WORK_TYPE_LABEL_MAP.get(value) ?? value
}

export function rosterStatusLabel(value: string): string {
  return STATUS_LABEL_MAP.get(value) ?? value
}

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

function dict(v: unknown): RosterDict | null {
  if (!v || typeof v !== 'object') return null
  const row = v as Record<string, unknown>
  return { id: text(row.id), name: text(row.name) }
}

function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toRow(r: Record<string, unknown>): RosterRow {
  const department = dict(r.depName)
  const position = dict(r.jobTitleName)
  const workType = dict(r.workType)
  const workStatus = dict(r.workStatus)
  const credentialsType = dict(r.credentialsType)
  const probation = r.probation && typeof r.probation === 'object'
    ? r.probation as Record<string, unknown> : {}
  return {
    id: text(r.id),
    empName: text(r.empName),
    empNo: text(r.empNo),
    mobile: text(r.mobile),
    departmentId: department?.id ?? text(r.depId),
    departmentName: department?.name ?? '',
    departmentPath: [text(r.depName1), text(r.depName2), text(r.depName3)]
      .filter(Boolean).join(' / '),
    positionId: position?.id ?? '',
    positionName: position?.name ?? '',
    workType: workType ? num(workType.id) : null,
    workTypeText: workType?.name ?? '',
    workStatus: workStatus ? num(workStatus.id) : null,
    workStatusText: workStatus?.name ?? '',
    probationText: text(probation.name),
    hireDate: text(r.hireDate),
    leaveDate: text(r.leaveDate),
    leaveTypeText: text(r.leaveTypeText),
    credentialsTypeText: credentialsType?.name ?? '',
    credentialsNo: text(r.credentialsNo),
    isIncorrect: r.isIncorrect === true,
    isSecrecy: r.isSecrecy === true,
    updatedAt: text(r.updateDt),
  }
}

function queryString(filter: RosterQuery, page: number, size: number): string {
  const params = new URLSearchParams({ page: String(page), size: String(size) })
  if (filter.type) params.set('type', filter.type)
  const kw = filter.keyword?.trim()
  if (kw) params.set('keyword', kw)
  appendTableFilterParams(params, filter.colFilters ?? {}, filter.sort)
  return params.toString()
}

/** 拉一页花名册 (不落共享态) */
async function fetchRosterPage(
  filter: RosterQuery, page: number, size: number,
): Promise<{ rows: RosterRow[]; total: number; page: number; size: number; hiddenColumns: string[] }> {
  const shell = unwrap(
    await get<Envelope<{ rows?: Record<string, unknown>; hiddenColumns?: Record<string, string[]> }>>(
      `/personnel/roster?${queryString(filter, page, size)}`,
    ),
    '读取花名册',
  )
  const pageShell = shell.rows ?? {}
  return {
    rows: (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toRow),
    total: intOr(pageShell.total, 0),
    page: intOr(pageShell.page, page),
    size: intOr(pageShell.size, size),
    hiddenColumns: stringsOf((shell.hiddenColumns ?? {}).personnelEmployees),
  }
}

const rosterPageSeq = reqSeq()

/** 拉分页列表并落到 ROSTER_LIST */
export async function loadRosterPage(
  filter: RosterQuery, page: number, size: number,
): Promise<void> {
  const my = rosterPageSeq.next()
  const result = await fetchRosterPage(filter, page, size)
  if (!rosterPageSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  ROSTER_LIST.rows = result.rows
  ROSTER_LIST.total = result.total
  ROSTER_LIST.page = result.page
  ROSTER_LIST.size = result.size
  ROSTER_LIST.hiddenColumns = result.hiddenColumns
}

/** 懒加载花名册列交叉分面候选项（跳过目标列自身筛选，共享范围、关键词与行级权限） */
export async function queryRosterFacets(
  filter: { type?: string; keyword?: string },
  colKey: string,
  keyword: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets(
    '/personnel/roster/facets',
    colKey,
    keyword,
    activeFilters,
    {
      type: filter.type,
      keyword: filter.keyword?.trim(),
    },
    { actionLabel: '读取花名册列筛选项' },
  )
}

/**
 * 花名册行 → 旧状态机行 (PersonnelRow)。
 * 27 键行不含 sex/email/备注等档案字段; 仅用于动作可用性与详情抽屉的初始回显,
 * 抽屉/详情页会按 id 再拉完整主档。
 */
export function toPersonnelRow(row: RosterRow): PersonnelRow {
  return {
    id: row.id,
    empNo: row.empNo,
    empName: row.empName,
    sex: null,
    sexText: '',
    mobile: row.mobile,
    email: '',
    departmentId: row.departmentId,
    departmentName: row.departmentName,
    positionId: row.positionId,
    positionName: row.positionName,
    workType: row.workType,
    workTypeText: row.workTypeText,
    workStatus: row.workStatus ?? -1,
    workStatusText: row.workStatusText,
    hireDate: row.hireDate,
    probationMonths: null,
    formalDate: '',
    birthday: '',
    leaveDate: row.leaveDate,
    leaveTypeText: row.leaveTypeText,
    remark: '',
  }
}

// ──── 导入导出 (动作式 POST; 二进制下载走 fetchBlob 单源) ────

export interface RosterImportResult {
  success: number
  errorCount: number
  errorExcelUrl: string | null
}

/** 后端导出 url 形如 /api/personnel/export/download?path=<encoded>; 取出解码后的相对路径 */
function exportPath(url: string): string {
  try {
    return new URL(url, window.location.origin).searchParams.get('path') ?? ''
  } catch {
    return ''
  }
}

/** 按后端返回的受控 url 下载 xlsx (导出/错误明细共用) */
export async function downloadRosterFile(url: string): Promise<void> {
  const path = exportPath(url)
  if (!path) throw new Error('下载地址不合法')
  const blob = await fetchBlob(
    `/personnel/export/download?path=${encodeURIComponent(path)}`,
    { method: 'POST' },
  )
  const name = decodeURIComponent(path.split('/').pop() ?? '花名册.xlsx')
  downloadBlob(name, blob)
}

/** 导出花名册 (导入同构模板, 跟随当前生效的顶栏与表头筛选排序) */
export async function exportRosterWorkbook(filter?: RosterQuery): Promise<void> {
  if (!PERSONNEL_API_ON) throw new Error('人事花名册未开启真实接口轨，无法导出')
  const body: Record<string, unknown> = {
    ...tableFilterPayload(filter?.colFilters ?? {}, filter?.sort),
  }
  const typeText = filter?.type?.trim()
  if (typeText) body.type = Number(typeText)
  const kw = filter?.keyword?.trim()
  if (kw) body.keyword = kw
  const env = await post<Envelope<{ url: string }>>('/personnel/employee/roster/export', body)
  const data = unwrap(env, '导出花名册')
  if (!data.url) throw new Error('导出失败：服务端没有返回下载地址')
  await downloadRosterFile(data.url)
}

/** 导入花名册: mode 1 新增 (落待入职) / 2 按工号更新 (只改非空列) */
export async function importRosterWorkbook(
  file: File, mode: 1 | 2,
): Promise<RosterImportResult> {
  if (!PERSONNEL_API_ON) throw new Error('人事花名册未开启真实接口轨，无法导入')
  const form = new FormData()
  form.append('file', file)
  form.append('mode', String(mode))
  const env = await upload<Envelope<RosterImportResult>>('/personnel/employee/import', form)
  return unwrap(env, '导入花名册')
}

/** 状态徽标色档 (展示派生: -1/4 灰, 1 黄, 2 绿, 3 红; 花名册与员工详情共用单源) */
const STATUS_BADGE_CLASS: Record<number, string> = { [-1]: 'mute', 1: 'warn', 2: 'up', 3: 'down', 4: 'mute' }
export function statusBadgeClass(code: number | null): string {
  return code == null ? 'mute' : (STATUS_BADGE_CLASS[code] ?? 'mute')
}

/** 状态分布图条/图例底色 (bg-* 形态; 与徽标色档同一把钟派生, 灰档落 bg-ink-3):
 *  /report 与 /statdistribution 两分布图共用 (刀3批5 顺修: 原两视图各持一份逐字重复 STATUS_TONE
 *  且 4 档着 info 蓝, 按徽标口径对齐成灰 —— 拍板「按 roster 对齐」) */
const BAR_CLASS_OF_TONE: Record<string, string> = { mute: 'bg-ink-3', warn: 'bg-warn', up: 'bg-up', down: 'bg-down' }
export function statusBarClass(code: number | null): string {
  return BAR_CLASS_OF_TONE[statusBadgeClass(code)] ?? 'bg-ink-3'
}
