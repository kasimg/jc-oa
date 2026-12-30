// 资产域·留痕推演与派生表 (刀D2 自 data/assets.ts 拆出, 纯搬移零行为变化)
// 覆盖: 状态/持有人/挂名持有人日志推演纯判据 + 租借在外 (AB3, 前后端同判据) + 每资产派生信息表
//   (2026-11-05 看板切签卡顿刀: O(N+M) 建表进 computed 缓存, 台账/看板/统计/持有人下拉全部查表) +
//   日期档三函数 (AB7 看板待办/预警格共用件) + 删除护栏 + 统计与按人分组。
// 台账住 assetStore (单向消费); 状态码键面与「公共/在库」哨兵吃生成物 ASSET_STATES/ASSET_HOLDERS (直引不转发)。
import { computed, reactive } from 'vue'
import { ASSET_STATES, ASSET_HOLDERS } from '@/biz/state-texts.gen'
import { DIRECTORY } from '@/data/directory'
import { ASSET_ITEMS, ASSET_LOGS } from './assetStore'
import type { AssetItem, AssetLog } from './assets'

export type AssetStatus = (typeof ASSET_STATES)[keyof typeof ASSET_STATES]
/** 终态两兄弟(报废/丢失)多处同判, 收一份数组免得窄类型 includes 报错 */
export const ASSET_RETIRED: AssetStatus[] = [ASSET_STATES.scrapped, ASSET_STATES.lost]
export const ASSET_BADGE: Record<AssetStatus, string> = {
  [ASSET_STATES.idle]: 'mute', [ASSET_STATES.inUse]: 'info', [ASSET_STATES.repair]: 'warn',
  [ASSET_STATES.scrapped]: 'down', [ASSET_STATES.lost]: 'down',
}

// ============================== 状态现算 (日志只增不改) ==============================
// 纯判据在前 (输入该资产名下的日志切片, 不碰全局), 派生表与查表包装在后 —— 单测/看板/台账同吃一套语义。

/** 决定状态的最后一条判据 (盘点是核对动作, 不改状态, 跳过) */
function statusFromLogs(logs: AssetLog[]): AssetStatus {
  const l = logs.filter((x) => x.kind !== '盘点').at(-1)
  if (!l) return ASSET_STATES.idle
  if (l.kind === '领用' || l.kind === '调拨') return ASSET_STATES.inUse
  if (l.kind === '送修') return ASSET_STATES.repair
  if (l.kind === '报废') return ASSET_STATES.scrapped
  if (l.kind === '丢失') return ASSET_STATES.lost
  return ASSET_STATES.idle // 归还 / 修复 → 回在库
}

/** 当前持有人判据, '' = 在库 */
function holderFromLogs(logs: AssetLog[]): string {
  const l = logs.filter((x) => x.kind !== '盘点').at(-1)
  return l && (l.kind === '领用' || l.kind === '调拨') ? l.who : ''
}

/** 挂名持有人判据 (原 personHoldOf 状态机): 送修保留 holder、修复恢复送修前、报废清空、丢失保留 */
function holdFromLogs(logs: AssetLog[]): { holder: string; since: string } {
  let holder = '', since = '', prev: string | null = null
  for (const l of logs) {
    switch (l.kind) {
      case '领用': case '调拨': holder = l.who || ''; since = l.at; break
      case '归还': case '报废': holder = ''; since = l.at; break
      case '送修': prev = holder; since = l.at; break
      case '修复': if (prev !== null) { holder = prev; prev = null } since = l.at; break
      case '丢失': since = l.at; break
      default: break
    }
  }
  return { holder, since }
}

// ============================== 租借在外 (AB3, oa-src assetLoan 逻辑同型) ==============================
// 口径 (前后端同判据, server AssetMapping.loanOf 互为校验): 沿该资产流转日志按序扫 ——
// 「领用/调拨」带了 dueOn = 当前在借 (带出 {dueOn, 登记时间, 领用人}), 不带 = 长期配发清在借;
// 遇「归还/报废/丢失」清; 「送修/修复/盘点」不清 —— 修着也欠着 (租借关系不因送修中断,
// 送修期间资产仍在外面那家手里)。领用/租借一流转两语义 (批次8 裁决②): 填预计归还日期 =
// 租借在外, 不填 = 长期配发。资产状态恒由日志现算, 在借同样不落列。

export interface AssetLoan {
  dueOn: string // 预计归还日期 YYYY-MM-DD (恒非空 —— 不带日期的在借不存在, 那是长期配发)
  at: string // 登记时间 (业务日期 YYYY-MM-DD, 即该笔领用/调拨的 at)
  who: string // 领用人/接收人
}

/** 在借判据纯函数: logs 传该资产名下日志切片按序扫, 未在借返回 null (assetLoan 外壳见下) */
function loanFromLogs(logs: AssetLog[], id: string): AssetLoan | null {
  let loan: AssetLoan | null = null
  for (const l of logs) {
    if (l.assetId !== id) continue
    if (l.kind === '领用' || l.kind === '调拨') {
      loan = l.dueOn ? { dueOn: l.dueOn, at: l.at, who: l.who } : null
    } else if (l.kind === '归还' || l.kind === '报废' || l.kind === '丢失') {
      loan = null
    }
  }
  return loan
}

/** 在借现算 (显式传全量日志的纯形态, 单测与「表外资产」兜底用; 台账/看板热路径走 loanOf 查表) */
export function assetLoan(logs: AssetLog[], id: string): AssetLoan | null {
  return loanFromLogs(logs, id)
}

// ============================== 每资产派生信息表 (2026-11-05 看板切签卡顿刀) ==============================
// 旧实现每问一件资产都把全量日志 filter 一遍 (logsOf/assetLoan O(全量日志)), 看板六统计在切签
// 重挂的瞬间对「全量资产 × 全量日志」做嵌套扫描, 主线程同步跑完 —— 每次切进看板签全额重付, 明显卡顿。
// 现按 assetId 分组日志一遍 + 状态/持有人/在借各算一次, O(N+M) 建表进 computed 缓存 (住数据层模块,
// 不随页签销毁): 台账/看板/统计/持有人下拉全部查表; 领用归还等写后 splice 触发失效自动重建。
// 表外资产 (单测注入的裸对象) 走原路直算兜底, 语义一格不动。

export interface AssetDerived {
  logs: AssetLog[]
  status: AssetStatus
  holder: string // 当前持有人 (holderOf 口径), '' = 在库
  loan: AssetLoan | null
  hold: { holder: string; since: string } // 挂名持有人 (personHoldOf 口径)
}

const derivedByAsset = computed<Map<string, AssetDerived>>(() => {
  const byId = new Map<string, AssetLog[]>()
  for (const l of ASSET_LOGS) {
    const arr = byId.get(l.assetId)
    if (arr) arr.push(l)
    else byId.set(l.assetId, [l])
  }
  const m = new Map<string, AssetDerived>()
  for (const a of ASSET_ITEMS) {
    const logs = byId.get(a.id) ?? []
    m.set(a.id, {
      logs,
      status: statusFromLogs(logs),
      holder: holderFromLogs(logs),
      loan: loanFromLogs(logs, a.id),
      hold: holdFromLogs(logs),
    })
  }
  return m
})

/** 该资产名下的日志切片 (表命中免全量扫; hub firstUseOf/exportLedgerCsv 消费) */
export function logsOf(a: AssetItem): AssetLog[] {
  return derivedByAsset.value.get(a.id)?.logs ?? ASSET_LOGS.filter((l) => l.assetId === a.id)
}

export function statusOf(a: AssetItem): AssetStatus {
  const d = derivedByAsset.value.get(a.id)
  return d ? d.status : statusFromLogs(ASSET_LOGS.filter((l) => l.assetId === a.id))
}

/** 当前持有人, '' = 在库 */
export function holderOf(a: AssetItem): string {
  const d = derivedByAsset.value.get(a.id)
  return d ? d.holder : holderFromLogs(ASSET_LOGS.filter((l) => l.assetId === a.id))
}

/** 在借查表 (台账行/看板预警热路径): 表命中免全量扫, 表外资产回落 assetLoan 直算 */
export function loanOf(a: AssetItem, fallbackLogs?: AssetLog[]): AssetLoan | null {
  const d = derivedByAsset.value.get(a.id)
  if (d) return d.loan
  return loanFromLogs(fallbackLogs ?? ASSET_LOGS, a.id)
}

/** 挂名持有人状态机 (按人分组口径): 送修保留、修复恢复、报废清空、丢失保留 */
export function personHoldOf(a: AssetItem): { holder: string; since: string } {
  const d = derivedByAsset.value.get(a.id)
  return d ? d.hold : holdFromLogs(ASSET_LOGS.filter((l) => l.assetId === a.id))
}

/** 「自 YYYY-MM-DD」= 最近一次领用/调拨日 */
export function heldSince(a: AssetItem): string {
  const logs = logsOf(a)
  for (let i = logs.length - 1; i >= 0; i--) {
    const l = logs[i]
    if (l && (l.kind === '领用' || l.kind === '调拨')) return l.at
  }
  return ''
}

// —— 申请单行级动作可行判据 (员工中心刀2「我的资产」行钮显隐; 与「写侧」两条服务端 allowedFrom 同表) ——

/** 送修申请可行: AssetKindEnum.REPAIR.allowedFrom = 闲置/在用 (与 ApprovalAssetFields 的送修下拉同判据) */
export function assetRepairAllowed(a: AssetItem): boolean {
  const st = statusOf(a)
  return st === ASSET_STATES.idle || st === ASSET_STATES.inUse
}

/** 归还申请可行: AssetKindEnum.RETURN.allowedFrom = 在用 */
export function assetReturnAllowed(a: AssetItem): boolean {
  return statusOf(a) === ASSET_STATES.inUse
}

// —— 日期档三函数 (AB7 看板待办/预警格共用件, 单源住 data 层): 30 天窗与看板同一判据 ——

export const DUE_STATES = {
  overdue: '已过期',
  soon: '临期',
  ok: '未到期',
  none: '未填',
  notRented: '未租借',
} as const
export type DueState = keyof typeof DUE_STATES

/** 距预计归还日期的天数 (d - today): 负 = 已过期, 日期缺失返回 null (换算式与 format.daysBetween 同式,
 *  不复用是语义差 —— 那边任一为空记 0, 这里缺失要显式暴露成「未填」档) */
export function daysToDue(d: string | null | undefined, today: string): number | null {
  if (!d) return null
  return Math.round((Date.parse(d) - Date.parse(today)) / 86400000)
}

/** 归还日期档: 已过期(负数天)或临期(正数天 ≤ days 窗, 默认 30) / 未到期 / 未填。
 *  「已过期或临期」在看板/台账同挂一格待办, overdue/soon 拆两键留给要分开展的场合 */
export function dueState(d: string | null | undefined, today: string, days = 30): DueState {
  const n = daysToDue(d, today)
  if (n === null) return 'none'
  return n < 0 ? 'overdue' : n <= days ? 'soon' : 'ok'
}

/** 在借 + 日期档合成: 不在借 = 「未租借」占位 (看板待办格与台账租借列共用) */
export function loanDueState(loan: AssetLoan | null, today: string): DueState {
  return loan ? dueState(loan.dueOn, today) : 'notRented'
}

/** 台账「租借状态」列/筛选两值 */
export const LOAN_STATES = { onLoan: '租借在外', notRented: '未租借' } as const

// ============================== 删除护栏 (SRC biz/assets.js:214-224; 领用护栏随手工流转弹窗退役 2026-10-20) ==============================

/** 能不能删。理由要说出口 —— 只把按钮灰掉，人只会以为是坏了 (审核腿已随 AS5 下线, 只剩流转一条硬闸) */
export function assetCanDelete(a: AssetItem): { ok: boolean; why?: string } {
  if (logsOf(a).length)
    return { ok: false,
      why: `「${a.name || a.id}」有 ${logsOf(a).length} 条流转记录，删掉之后这些记录会指向一件不存在的资产`
        + ' —— 报废请走「资产报废申请」，不要删台账' }
  return { ok: true }
}

// ============================== 折旧现算族已随 AS2 折旧计提整体下线删除 (oa-src 25dd267) ==============================

// ============================== 统计与分组 ==============================

export interface AssetStats {
  onBook: number // 在册 (不含报废/丢失)
  retired: number // 已报废/丢失
  inUse: number
  idle: number
  repair: number
  bookValue: number // 在册价格合计 (AS2 折旧下线后即台账唯一金额)
}

export function ledgerStats(): AssetStats {
  const s: AssetStats = { onBook: 0, retired: 0, inUse: 0, idle: 0, repair: 0, bookValue: 0 }
  for (const a of ASSET_ITEMS) {
    const st = statusOf(a)
    if (ASSET_RETIRED.includes(st)) {
      s.retired++
      continue
    }
    s.onBook++
    s.bookValue += a.price
    if (st === ASSET_STATES.inUse) s.inUse++
    else if (st === ASSET_STATES.repair) s.repair++
    else s.idle++
  }
  return s
}

export interface HolderGroup {
  who: string
  count: number
  value: number
  entries: { a: AssetItem; since: string }[]
  left: boolean
  unknown: boolean
}

/** 花名册中已离职者名单 —— 按人查看离职判定用 (SRC assetByPerson 的 employees.state==='离职')。
 *  人事域裁剪后本仓无员工档案单源, 花名册 = directory 全员显示名 (AS1 换真) + 此名单; 空 = 无离职持有人 */
export const ASSET_LEFT_EMPLOYEES = reactive<string[]>([])

/** 按人查看组标: left=花名册标记离职 / unknown=花名册查无此人 (SRC biz/assets.js assetByPerson);
 *  「公共」哨兵不是人, 两标恒假 (groupByHolder 已先行排除, 此处兜其他调用方) */
export function holderFlagOf(name: string): { left: boolean; unknown: boolean } {
  if (name === ASSET_HOLDERS.public) return { left: false, unknown: false }
  if (ASSET_LEFT_EMPLOYEES.includes(name)) return { left: true, unknown: false }
  return { left: false, unknown: !DIRECTORY.some((d) => d.displayName === name) }
}

/** 持有人写入口归一 (后端 AssetHolderUtils.normalize 同判): 去空白后等于「在库」按空收、等于「公共」落常量;
 *  其余 trim 原样当人名 —— 变体词 (共用/公供) 不猜, 落成一个"人"在按人查看标「查无此人」显形 */
export function normalizeHolder(raw: string): string {
  const s = raw.trim()
  const squashed = s.replace(/\s/g, '')
  if (squashed === ASSET_HOLDERS.inStock) return ''
  if (squashed === ASSET_HOLDERS.public) return ASSET_HOLDERS.public
  return s
}

/** 按人分组口径 personHoldOf 已上提至「状态现算」节 (2026-11-05 随派生信息表收编, 查表实现) */

/** 按人查看: 只看持有人不看状态 (维修中在人名下不再消失; SRC biz/assets.js:57-70),
 *  离职者排最前、同组按件数降序; 「公共」哨兵不是人, 不进分组 (2026-11-02; 台账「持有」筛选可筛出) */
export function groupByHolder(): HolderGroup[] {
  const out: HolderGroup[] = []
  for (const a of ASSET_ITEMS) {
    const { holder: who, since } = personHoldOf(a)
    if (!who || who === ASSET_HOLDERS.public) continue
    let g = out.find((x) => x.who === who)
    if (!g) out.push((g = { who, count: 0, value: 0, entries: [], ...holderFlagOf(who) }))
    g.count++
    g.value += a.price
    g.entries.push({ a, since })
  }
  return out.sort((x, y) => Number(y.left) - Number(x.left) || y.count - x.count)
}

// ============================== 编号生成 (AS3) 已随编号人工化整体退役 (2026-10-20, 后端同批删发号链) ==============================
// 编号建档必填手输、判重 (含软删占号)、建档后锁定不可改 —— 错了删了重录; 存量 AS3 自动号原样保留。
