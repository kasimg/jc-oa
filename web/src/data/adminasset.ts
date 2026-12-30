// 行政资产数据层 — /adminasset 台账页单源 (契约照后端实装: server com.jc.oa.hros.adminass
//   AdminAssetReadController / AdminAssetWriteController + AdminAsset*/AdminAssets* dto 现读现抄)
//   读 GET /api/adminasset/assets (category/status/keyword 过滤 + 分页壳; keyword 编号/名称双列模糊,
//     筛选值非法同「未筛选」);
//   写 POST /api/adminasset/asset/save (登记/编辑合一, id 空 = 登记走库默认「闲置无领用人」,
//     save 不碰状态/领用人两列) + /scrap (报废终态清领用人) + /receive (闲置→在用挂员工)
//     + /return (在用→闲置清员工)。
//   HTTP 恒 200, 业务失败走信封 code (ADM-1xxx), 本层把 code≠OK 折成 Error(后端原句) ——
//     拒因文案单源在后端 AdminAssetErrorCode, 不在这层复写 (撞号 ADM-1002 / 类别闸 ADM-1003 /
//     员工查无 ADM-1004 / 前置状态不满足带出现态词面 ADM-1005 / 终态拒 ADM-1006 一律原句上屏)。
// 轨口径照 org/personnel/payroll/econtract/social 裁决 (红线 G): 只认真轨; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { queryServerFacets } from '@/data/tableFilterApi'
import {
  appendTableFilterParams,
  type ColumnFilterMap,
  type FacetResult,
  type TableSortState,
} from '@/biz/tableFilter'
import { domainOn } from '@/utils/apiDomains'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓 C7 口径一致) */
const ADM_API_ON: boolean = domainOn('adminasset')

// ──── 枚举与值域常量 (红线 A3: 状态/枚举标签映射只住 data 层; 码值照后端 AdminAssetCategoryEnum /
//      AdminAssetStatusEnum) ────

/** 类别码 (1 办公设备 / 2 办公用品 / 3 印章证照) */
const ASSET_CATEGORIES = { device: 1, supply: 2, seal: 3 } as const

export const ASSET_CATEGORY_OPTIONS: readonly { code: number; label: string }[] = [
  { code: ASSET_CATEGORIES.device, label: '办公设备' },
  { code: ASSET_CATEGORIES.supply, label: '办公用品' },
  { code: ASSET_CATEGORIES.seal, label: '印章证照' },
]

/** 状态码 (1 在用 / 2 闲置 (登记默认) / 3 报废 (终态); 状态只经三动作口流转, save 不碰) */
export const ASSET_STATUSES = { inUse: 1, idle: 2, scrapped: 3 } as const

export const ASSET_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: ASSET_STATUSES.inUse, label: '在用' },
  { code: ASSET_STATUSES.idle, label: '闲置' },
  { code: ASSET_STATUSES.scrapped, label: '报废' },
]

/** 状态 → 彩色标签色档 (在用绿 / 闲置信息 / 报废灰; 脏码退 mute) */
export function assetStatusTone(status: number): string {
  if (status === ASSET_STATUSES.inUse) return 'up'
  if (status === ASSET_STATUSES.idle) return 'info'
  return 'mute'
}

// ──── 行形状 (照 AdminAssetView 的 camelCase 实键; Long 键序列化成字符串) ────

/** 资产台账行 (holderName 闲置/报废 = 空串; 「闲置/报废 = 无领用人」是不变式, 服务端维持) */
interface AdminAssetRow {
  id: string
  assetNo: string
  assetName: string
  category: number
  categoryText: string
  status: number
  statusText: string
  holderEmployeeId: string
  holderName: string
  remark: string
}

/** 分页查询参数 (category/status/keyword 传空串 = 未筛选; 页码 1 起) */
export interface AdminAssetQuery {
  category: string
  status: string
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 登记/编辑表单 (照 AdminAssetSaveRequest 实有键; 状态与领用人不经本口) */
export interface AdminAssetForm {
  id: string
  assetNo: string
  assetName: string
  /** null = 下拉被 ❌ 清空 (未选, 保存时薄预检拦) */
  category: number | null
  remark: string
}

/** 分页列表容器 */
interface AdminAssetPage {
  rows: AdminAssetRow[]
  total: number
  page: number
  size: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4) ────

export const ADM_ROWS = reactive<AdminAssetPage>({ rows: [], total: 0, page: 1, size: 20 })

let lastQuery: AdminAssetQuery = { category: '', status: '', keyword: '', page: 1, size: 20 }

// ──── 行归一化 (照 econtract/social 口径: 后端行按 Record 收, 逐键落形状, 缺键出默认) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toRow(r: Record<string, unknown>): AdminAssetRow {
  return {
    id: text(r.id),
    assetNo: text(r.assetNo),
    assetName: text(r.assetName),
    category: intOr(r.category, 0),
    categoryText: text(r.categoryText),
    status: intOr(r.status, ASSET_STATUSES.idle),
    statusText: text(r.statusText),
    holderEmployeeId: text(r.holderEmployeeId),
    holderName: text(r.holderName),
    remark: text(r.remark),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 写反馈走 submitWithToast, 读面失败由视图 toast) ────

/** 拉资产台账分页并落 ADM_ROWS (id 倒序 = 新登记在前; 记住 query 供写后重拉) */
const adminAssetsSeq = reqSeq()

export async function loadAdminAssets(q: AdminAssetQuery): Promise<void> {
  lastQuery = { ...q }
  const my = adminAssetsSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.category) params.set('category', q.category)
  if (q.status) params.set('status', q.status)
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/adminasset/assets?${params}`), '读取行政资产台账')
  if (!adminAssetsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  ADM_ROWS.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toRow)
  ADM_ROWS.total = intOr(pageShell.total, 0)
  ADM_ROWS.page = intOr(pageShell.page, q.page)
  ADM_ROWS.size = intOr(pageShell.size, q.size)
}

export async function queryAdminAssetFacets(
  q: { keyword?: string; category?: string; status?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/adminasset/assets/facets', colKey, kw, activeFilters, {
    keyword: q.keyword?.trim() || undefined,
    category: q.category || undefined,
    status: q.status || undefined,
  }, { actionLabel: '读取行政资产筛选项' })
}

/** 按「最近一次查询」重拉 (写动作成功后回列表用) */
async function reloadAdminAssets(): Promise<void> {
  await loadAdminAssets(lastQuery)
}

/** 列表行回查 (编辑/领用弹窗打开时取当前行; 翻页后旧行不在当前页 = null) */
export function findAdminAsset(id: string): AdminAssetRow | null {
  return ADM_ROWS.rows.find((r) => r.id === id) ?? null
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/**
 * 登记/编辑资产 (id 空 = 登记, 落库默认「闲置、无领用人」)。
 * 前端只做必填薄预检; 撞号 ADM-1002 / 类别闸 ADM-1003 / 报废终态拒改 ADM-1006 以后端原句为准。
 */
export async function saveAdminAsset(form: AdminAssetForm): Promise<void> {
  assertApiOn(ADM_API_ON, '行政资产', '登记资产')
  const draft: AdminAssetForm = { ...form, assetNo: form.assetNo.trim(), assetName: form.assetName.trim() }
  if (!draft.assetNo) throw new Error('资产编号为必填')
  if (!draft.assetName) throw new Error('资产名称为必填')
  // 下拉 ❌ 清空落 null 的必填件 (后端 ADM-1003 类别闸兜底; 前端先拦, 免得静默提交脏值)
  if (draft.category === null) throw new Error('资产类别为必填')
  unwrap(await post<Envelope<Record<string, unknown>>>('/adminasset/asset/save', {
    id: draft.id || undefined,
    assetNo: draft.assetNo,
    assetName: draft.assetName,
    category: draft.category,
    remark: draft.remark,
  }), draft.id ? '编辑资产' : '登记资产')
  await reloadAdminAssets()
}

/** 报废 (在用/闲置 → 报废终态, 服务端同时清领用人; 重复报废与报废后编辑/流转 ADM-1006 原句上屏) */
export async function scrapAdminAsset(id: string): Promise<void> {
  assertApiOn(ADM_API_ON, '行政资产', '报废资产')
  if (!id) throw new Error('缺少资产 id')
  unwrap(await post<Envelope<Record<string, unknown>>>('/adminasset/asset/scrap', { id }), '报废资产')
  await reloadAdminAssets()
}

/** 领用 (闲置 → 在用并挂领用员工; 非闲置拒 ADM-1005 带出现态词面, 缺员工 ADM-1007, 员工查无 ADM-1004) */
export async function receiveAdminAsset(id: string, employeeId: string): Promise<void> {
  assertApiOn(ADM_API_ON, '行政资产', '领用资产')
  if (!id) throw new Error('缺少资产 id')
  if (!employeeId) throw new Error('领用必须指定员工')
  unwrap(await post<Envelope<Record<string, unknown>>>('/adminasset/asset/receive', { id, employeeId }), '领用资产')
  await reloadAdminAssets()
}

/** 归还 (在用 → 闲置并清领用人; 非在用拒 ADM-1005, 报废终态拒 ADM-1006; 台账桩无删除口, 行保留可查) */
export async function returnAdminAsset(id: string): Promise<void> {
  assertApiOn(ADM_API_ON, '行政资产', '归还资产')
  if (!id) throw new Error('缺少资产 id')
  unwrap(await post<Envelope<Record<string, unknown>>>('/adminasset/asset/return', { id }), '归还资产')
  await reloadAdminAssets()
}
