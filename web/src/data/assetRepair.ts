// 资产域·维修记录 (刀D2 自 data/assets.ts 拆出, 纯搬移零行为变化; 批次8 AB2, V50 asset_repair)
// 只读面 + 一枚受限写入口: 资产维修记录一行 = 一次送修。唯一常规写入口 = 维修申请单批完的
// 钩子落账 (AB6); 完成闭环 = 受限「登记修复」POST /api/asset/repairClose (2026-10-20 手工流转
// 收口后维修闭环唯一手工入口, asset.repairClose 独立权限点暂仅 admin) —— 服务端同事务落
// 修复流转并把该资产在修记录置已完成 (closeRepairs), 前端吃「写后整键」+ 重读 assetRepairs。
// 维修申请入口走流程单 (D5 取消代提: 申请人恒=发起会话人; 入口恒显示, 类型放行由发起弹窗
// launchable 与后端停发闸兜底)。
// 审批定义缓存与资产五单码吃 approval 单源 (单向); 登记修复写口 repairCloseAsset 留 hub。
import { reactive } from 'vue'
import { seedRows } from '@/data/helpers'
import { ASSET_REPAIRS_SEED } from './assets.seed'

/** 维修申请流程单 code (AB2 常量单源): 「维修申请」入口按 flowTypes 有无此单显隐,
 *  AB6 seed 落同一常量的单后按钮自动亮 */
export const FLOW_CODE_ASSET_REPAIR = 'FM-ASSET-REPAIR'

/** 资产五单另四张 code (AB6 四单 + V70 归还单): 与 server FlowConstants.FORM_ASSET_* 同值双端注释互指;
 *  真轨 seed = V52/V70, mock 轨 flows.seed.ts 对称 (flows.seed 不反向 import 资产域 —— 模块环) */
export const FLOW_CODE_ASSET_ISSUE = 'FM-ASSET-ISSUE'
export const FLOW_CODE_ASSET_LOAN = 'FM-ASSET-LOAN'
export const FLOW_CODE_ASSET_SCRAP = 'FM-ASSET-SCRAP'
export const FLOW_CODE_ASSET_RETURN = 'FM-ASSET-RETURN'

/** 维修记录状态两档 (V50 库级 CHECK 值域单源; 组件比较引键不散字面量) */
export const REPAIR_STATES = { repairing: '维修中', done: '已完成' } as const

export interface AssetRepairRow {
  id: number
  assetCode: string // 资产编码 (asset_item.code); 资产名按此对台账现查, 不落副本
  sentOn: string // 送修日 YYYY-MM-DD
  vendor: string // 维修商
  fee: number | null // 费用 (元); null = 未登记 (不是 0 —— 只登记不对账, 未登记≠免费)
  state: string // 维修中 | 已完成 (REPAIR_STATES)
  doneOn: string // 完成日 YYYY-MM-DD, '' = 在修
  note: string
  srcInst: string // 来源审批单 code (FA-*); '' = 无来源
}

export const ASSET_REPAIRS = reactive<AssetRepairRow[]>(seedRows('asset', ASSET_REPAIRS_SEED))

/** 维修记录按送修日倒序 (后端同排序, 前端再保一次 = mock 轨与 API 轨共用展示口径单点) */
export function repairsNewestFirst(): AssetRepairRow[] {
  return [...ASSET_REPAIRS].sort((a, b) => b.sentOn.localeCompare(a.sentOn) || b.id - a.id)
}

/** 后端维修行按 unknown 收 (缺键出空串/null, 不把 undefined 写进数组) */
export interface AssetRepairDto {
  id?: unknown; assetCode?: unknown; sentOn?: unknown; vendor?: unknown; fee?: unknown
  state?: unknown; doneOn?: unknown; note?: unknown; srcInst?: unknown
}

function toAssetRepairRow(r: AssetRepairDto): AssetRepairRow {
  return {
    id: num(r.id),
    assetCode: text(r.assetCode),
    sentOn: text(r.sentOn),
    vendor: text(r.vendor),
    fee: r.fee == null ? null : num(r.fee),
    state: text(r.state),
    doneOn: text(r.doneOn),
    note: text(r.note),
    srcInst: text(r.srcInst),
  }
}

/** 维修记录整组覆写 (照 applyAssetWarn 先例: 非数组保留现值, [] 是合法真空态) */
export function applyAssetRepairs(raw: unknown): void {
  const rows = listOf<AssetRepairDto>(raw)
  if (!rows) return
  ASSET_REPAIRS.splice(0, ASSET_REPAIRS.length, ...rows.map(toAssetRepairRow))
}

// ──── 行归一化 (照仓内惯例本地一份) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}
