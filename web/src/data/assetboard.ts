// 资产看板口径 (批次8 AB7) — /assetboard 独立页与 /assets 台账「看板」页签挂同一个
// AssetBoardPanel、吃同一支函数 (两处入口一套口径)。为什么独立成文件而不内聚进 assets.ts:
// 那边已 970+ 行 (G 章 >800 行软线只减不增), 看板是自带三条铁律的独立口径单元, 内聚会把
// 台账读写域和看板统计域搅在一起; data→data 依赖方向不变, 零模块环。
// 三条铁口径 (批次8 拷问定稿 2026-10-17, vitest 钉 tests/assetboard.test.ts):
//   ① 终态 (已报废/已丢失) 不数 —— 五数/待办/预警/分组全先剔, 唯独 byState 环图数终态;
//   ② 已使用 + 闲置 = 资产总数, 判据 = 有无持有人 (personHoldOf: 送修保留持有人, 维修中随人归边);
//   ③ 易耗品是交叉维度, 只作脚注不进总数 —— 谓词里不点名 consumable 切片就一律剔除。
// 卡片跳转与卡片计数共用同一支 boardFilterMatch —— 「卡片 3 件跳过去 8 条」从根上杜绝。
import {
  ASSET_RETIRED,
  REPAIR_STATES,
  assetDue,
  assetLease,
  catNameOf,
  dueState,
  loanOf,
  personHoldOf,
  statusOf,
  type AssetItem,
  type AssetLease,
  type AssetLog,
  type AssetRepairRow,
  type AssetWarnRow,
} from './assets'
import { ASSET_STATES_LIST } from '@/biz/state-texts.gen'
import { todayText } from '@/utils/format'

/** 待审核卡只数「固定资产」这一类业务分类的单 (AB5 七值词首值, 与 server FlowConstants.FORM_CATS 同源) */

// ============================== 卡片谓词 = 台账落地筛选 (同支函数) ==============================

/** 卡片筛选集 (BOARD_JUMP 每卡的 f): 每个键的判据都由本仓既有函数求值, 不另造第二套比较 */
export interface BoardFilter {
  holder?: boolean // 有无持有人 (personHoldOf: 送修/维修中仍挂在人名下)
  lease?: AssetLease // 购买 / 租赁
  loan?: boolean // 租借在外 (assetLoan 在借现算)
  due?: boolean // 落在 30 天窗内 (已过期+临期; 判据跟载体走: 租借在外看归还日期, 其余看到期时间)
  consumable?: boolean // 易耗品切片; 缺省 = 只数固定资产 (铁律③)
  ignoreConsumable?: boolean // 不分易耗与否 (D3, 2026-10-17): 「借出去要归还」两处口径 (待归还卡/内部租借到期窗)
  // 不分固定资产与否都欠着归还 —— 缺省不带 = 维持铁律③剔判, 其余调用点语义一格不动
}

/** 卡片与台账落地共用的同一支谓词。终态恒 false —— 铁律① 对落地筛选同样生效
 *  (跟「跳过去条数对得上」比, 「落地后还能看到报废件」让位; 不带筛选的台账不受影响)
 *  在借查表 loanOf(a, logs): 台账资产走派生信息表免全量扫, 表外资产回落显式 logs 直算 */
export function boardFilterMatch(a: AssetItem, f: BoardFilter, logs: AssetLog[], today: string): boolean {
  if (ASSET_RETIRED.includes(statusOf(a))) return false
  if (!f.ignoreConsumable && a.consumable !== (f.consumable ?? false)) return false
  if (f.lease !== undefined && assetLease(a) !== f.lease) return false
  if (f.holder !== undefined && (personHoldOf(a).holder !== '') !== f.holder) return false
  const loan = loanOf(a, logs)
  if (f.loan !== undefined && !!loan !== f.loan) return false
  if (f.due) {
    const st = dueState(f.loan ? loan?.dueOn ?? '' : assetDue(a), today)
    if (st !== 'overdue' && st !== 'soon') return false
  }
  return true
}

// ============================== 卡片跳转映射 (每卡 = 页签 + 筛选集) ==============================

export type BoardCardKey =
  | 'total' | 'fixed' | 'inUse' | 'idle' // 五数四卡 (易耗品/终态是脚注, 不可点)
  | 'repair' | 'returning' // 待办两格 (audit 待审核卡随 flow 退役, V169 — 资产审批在审批中心看)
  | 'buyDue' | 'leaseDue' | 'loanDue' | 'lowstock' // 预警四格

/** 跳转目标三形: tab=台账第几页签 (带 f 筛选集落地) / path=跨页 / warn=开库存预警配置。
 *  label = 台账落地后筛选条上的人话 (只有带筛选集的卡需要) */
interface BoardJump { tab?: number; path?: string; warn?: boolean; f?: BoardFilter; label?: string }

export const BOARD_JUMP: Record<BoardCardKey, BoardJump> = {
  total: { tab: 0, f: {}, label: '在册固定资产' },
  fixed: { tab: 0, f: { lease: '购买' }, label: '购买取得' },
  inUse: { tab: 0, f: { holder: true }, label: '已使用（有人领着）' },
  idle: { tab: 0, f: { holder: false }, label: '闲置（在库）' },
  repair: { tab: 3 }, // 维修记录页签 (无筛选 —— 卡片数的是在修条数, 页签列表带状态列自辨)
  returning: { tab: 0, f: { loan: true, ignoreConsumable: true }, label: '租借在外' },
  buyDue: { tab: 0, f: { lease: '购买', due: true }, label: '购买 · 到期 30 天窗' },
  leaseDue: { tab: 0, f: { lease: '租赁', due: true }, label: '外部租赁 · 到期 30 天窗' },
  loanDue: { tab: 0, f: { loan: true, due: true, ignoreConsumable: true }, label: '内部租借 · 到期 30 天窗' },
  lowstock: { warn: true }, // 预警配置区 = 台账页头「库存预警设置」弹窗 (asset.edit 闸后); 无权限落台账页签
}

// ============================== 五数 ==============================

interface BoardCounts {
  total: number // 在册固定资产 = 已使用 + 闲置 (终态与易耗品不进)
  fixed: number // 固定资产 = 购买取得 (租赁取得的是外部资产, 在册但不是自家购的)
  consumable: number // 易耗品脚注 (在册, 交叉维度不进总数)
  inUse: number // 已使用 = 有持有人
  idle: number // 闲置 = 无持有人
  retired: number // 终态脚注 (已报废+已丢失, 不进任何数只单列)
}

export function boardCounts(items: AssetItem[], logs: AssetLog[], today = todayText()): BoardCounts {
  const n = (f: BoardFilter): number => items.filter((a) => boardFilterMatch(a, f, logs, today)).length
  let consumable = 0
  let retired = 0
  for (const a of items) {
    if (ASSET_RETIRED.includes(statusOf(a))) { retired++; continue }
    if (a.consumable) consumable++
  }
  return { total: n({}), fixed: n({ lease: '购买' }), consumable, inUse: n({ holder: true }), idle: n({ holder: false }), retired }
}

// ============================== 待办三格 ==============================

interface BoardTodos { repair: number; returning: number }

/** 待办两格 (V169 flow 退役后): repair/returning 见各自键注 */
export function boardTodos(
  repairs: AssetRepairRow[], items: AssetItem[], logs: AssetLog[], today = todayText(),
): BoardTodos {
  return {
    repair: repairs.filter((r) => r.state !== REPAIR_STATES.done).length,
    returning: items.filter((a) => boardFilterMatch(a, { loan: true, ignoreConsumable: true }, logs, today)).length,
  }
}

// ============================== 预警四格 (共用 30 天窗) ==============================

interface BoardWarnRow {
  key: 'buyDue' | 'leaseDue' | 'loanDue' | 'lowstock'
  label: string
  n: number // 窗内总数 (已过期 + 临期); lowstock = 低于阈值的类别数
  overdue: number // 其中已过期的半截 (卡片标红; lowstock 恒 0)
}

/** 购买到期 = lease=购买 看使用到期 / 外部租赁到期 = lease=租赁 看租赁到期 /
 *  内部租借到期 = 租借在外看归还日期 / 低于安全库存 = assetWarn 阈值 vs 该类别**在册**件数
 *  (空阈值 = 不预警不是 0; 在册含易耗品 —— 要补货的恰恰多是易耗品) */
export function boardWarns(items: AssetItem[], logs: AssetLog[], warn: AssetWarnRow[], today = todayText()): BoardWarnRow[] {
  const win = (f: BoardFilter): { n: number; overdue: number } => {
    let n = 0
    let overdue = 0
    for (const a of items) {
      if (!boardFilterMatch(a, f, logs, today)) continue
      n++
      if (dueState(f.loan ? loanOf(a, logs)?.dueOn ?? '' : assetDue(a), today) === 'overdue') overdue++
    }
    return { n, overdue }
  }
  const buy = win({ lease: '购买', due: true })
  const lease = win({ lease: '租赁', due: true })
  const loan = win({ loan: true, due: true, ignoreConsumable: true })
  const lowstock = warn.reduce((s, r) => {
    if (r.minQty == null) return s // 空值 = 不预警 (不是 0)
    // 双边都是字典行 id (asset_item.cat S3 V62 刷轨 / asset_warn_cfg.asset_cat S3 归一落 id);
    // 未命中存量 (中文名留原值) 不参与计数 —— 与后端读兼容同语义, 不新增风险
    const onBook = items.filter((a) => !ASSET_RETIRED.includes(statusOf(a)) && a.cat === r.assetCat).length
    return onBook < r.minQty ? s + 1 : s
  }, 0)
  return [
    { key: 'buyDue', label: '购买到期', n: buy.n, overdue: buy.overdue },
    { key: 'leaseDue', label: '外部租赁到期', n: lease.n, overdue: lease.overdue },
    { key: 'loanDue', label: '内部租借到期', n: loan.n, overdue: loan.overdue },
    { key: 'lowstock', label: '低于安全库存', n: lowstock, overdue: 0 },
  ]
}

// ============================== 分组与环图 ==============================

interface BoardGroupRow { label: string; value: number }

/** 同数按名中文序、件数多在前 (分组全先剔终态; 区域 (dept, 原「使用部门」2026-11-02 改词) 按手打原值分组**不清洗** ——
 *  「研发中心」「研发」两根柱是已知代价, 空 = 未填区域) */
function groupRows(items: AssetItem[], pick: (a: AssetItem) => string): BoardGroupRow[] {
  const m = new Map<string, number>()
  for (const a of items) {
    if (ASSET_RETIRED.includes(statusOf(a))) continue
    const k = pick(a)
    m.set(k, (m.get(k) ?? 0) + 1)
  }
  return [...m].map(([label, value]) => ({ label, value }))
    .sort((x, y) => y.value - x.value || x.label.localeCompare(y.label, 'zh'))
}

/** 按类别: 混存编码与中文名归并到字典名再分组 (catNameOf 对不上字典原样回显, 不猜) */
export function boardByCat(items: AssetItem[]): BoardGroupRow[] {
  return groupRows(items, (a) => catNameOf(a.cat))
}

export function boardByDept(items: AssetItem[]): BoardGroupRow[] {
  return groupRows(items, (a) => a.dept || '未填区域')
}

/** 环图五态: **唯独环图数终态** (全量资产按状态分布), 顺序钉死 ASSET_STATES_LIST 不随件数变 */
export function boardByState(items: AssetItem[]): BoardGroupRow[] {
  const m = new Map<string, number>()
  for (const a of items) {
    const st = statusOf(a)
    m.set(st, (m.get(st) ?? 0) + 1)
  }
  return ASSET_STATES_LIST.filter((s) => (m.get(s) ?? 0) > 0).map((s) => ({ label: s, value: m.get(s) ?? 0 }))
}
