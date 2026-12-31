// 结算域·台账与后端双轨接线 (刀D2 自 data/settles.ts 拆出, 纯搬移零行为变化)
// 覆盖: 四台账 (SETTLE_APPLIES / SETTLE_BILLS / URGE_LOGS / 恒空 PAYROLL_PAYMENTS 在 settlePay) +
//   域开关 + envelope 收敛别名 (unwrapRow 定参) + bodyOf 可选字段收敛 + 后端回读行归一化 +
//   行重注 (applyApplyRow/applyBillRow) + mock 落库段 applyBillPatch + 跨台账名称解析
//   (supName/projName, 写侧 mock 留痕与演示件名消费) + 读端点换水 boot。
// 后端双轨接线 (D-settle) —— 契约 docs/api-contracts/settles.md §2/§3
// 三条硬约束: ① 读路径零 await (五页签/AP 页/看板/财务分析仍直接遍历台账数组, 派生全前端现算);
// ② 开关关闭时行为与纯 mock 完全一致 (写函数本地 mutate + 校验/留痕文案逐字保留);
// ③ 零共享文件: 预取在模块 import 时自发, 不改 main.ts / 路由守卫 / vite.config / portal。
// settles 不被 invoices/reimbursements 反向 import, 单向依赖安全 (契约 §3)
// 拆分缘由: 各子域 (settleUrge/settlePay) 与 hub 写动作都消费台账与接线件, 住 hub 即子模块回指环。
import { computed, reactive, shallowRef } from 'vue'
import { get } from '@/api/http'
import { BOOT_ERRORS, bootErrorText, logHydrate, makeBoot, seedRows, unwrapRow, withArrayKeys, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { sessionName, sessionUser } from '@/utils/format'
import { settleAppliesSeed, settleBillsSeed, urgeLogsSeed } from './settles.seed'
import { PROJECTS } from './projects'
import { SUPPLIERS } from './suppliers'
import { type BillPatch } from '@/biz/settle'
import { BILL_KEYS } from '@/biz/state-texts.gen'
import type { SettleApply, SettleBill } from './settles'

/** 域开关: 统一走 domainOn (缺省实 API / 'mock' 全 mock / 清单只开清单内域) */
export const SETTLE_API_ON = domainOn('settle')

/** 「谁批的记谁的账号」: 留痕人正是当前会话本人才带账号，否则留空显「—」 (U08)。
 *  门户供应商确认与草稿提交那一格留痕写的是对接人/发起人，点按钮的可能另有其人，
 *  拿会话账号顶上去就是往别人头上记一次审批 —— 那是假归属，比不写更糟。
 *  (V319 自 settles.ts 搬入共享接线件: 付款执行面 settlePay 同消费) */
export function sessionAcct(by: string): string {
  return by === sessionName() ? sessionUser() : ''
}

// reactive 包一层: 换水/写后回灌都是原地 mutate, 视图的 computed 自然重算 (projects.ts 同款)
export const SETTLE_APPLIES = reactive<SettleApply[]>(seedRows('settle', settleAppliesSeed()))

type BillApplySearchFields = Pick<SettleApply, 'proj' | 'pm'>
const readApplySearchFields = shallowRef<ReadonlyMap<string, BillApplySearchFields>>(new Map())
/** 结算单的关联搜索只使用读口裁过的申请，写响应和结算记录的各签缓存不参与。 */
export const billApplySearchFields = computed(() => SETTLE_API_ON
  ? readApplySearchFields.value
  : new Map(SETTLE_APPLIES.map((a) => [a.id, a])))

// —— 「结算记录」按发起人隔离读口 (GET /api/mySettleApplies, 2026-12-14 刀) ——
// 数据域页签权限刀 (2026-12-17): ?tab=mine|pending|biz|all 每签一份按签行缓存, 服务端裁行直渲染
// (前端不按人过滤); mine/pending/biz 是单号集合 (同一行可同时进多桶); allVisible = 管理员三签。
// mock 轨不吃这三件 (面板从 SETTLE_APPLIES 现算), API 轨才换水落这里。
type MySettleTab = 'mine' | 'pending' | 'biz' | 'all'
export const MY_SETTLE_TAB_ROWS = reactive<Record<MySettleTab, SettleApply[]>>({ mine: [], pending: [], biz: [], all: [] })
/** 兼容别名: 我发起的签行缓存 (旧单键读口调用方/测试同形) */
export const MY_SETTLE_APPLIES = MY_SETTLE_TAB_ROWS.mine
export const MY_SETTLE_MINE = reactive(new Set<string>())
export const MY_SETTLE_PENDING = reactive(new Set<string>())
/** 商务签单号桶 (我负责的(商务), 2026-12-23 刀): 服务端按项目商务负责人名单严格匹配 */
export const MY_SETTLE_BIZ = reactive(new Set<string>())
export const MY_SETTLE_ALL_VISIBLE = shallowRef(false)

export const SETTLE_BILLS = reactive<SettleBill[]>(seedRows('settle', settleBillsSeed()).map((b) => ({
  ...b,
  // V319: 演示档存量「支付成功」行回填已付合计 (新登记由 payRegisterPatch 累加; 待付读侧派生不存种子)
  paidAmount: b.paidAmount ?? (b.state === BILL_KEYS.paid ? b.amount : 0),
})))

type BillTabKey = 'biz' | 'all'
export const BILL_TAB_ROWS = reactive<Record<BillTabKey, SettleBill[]>>({ biz: [], all: [] })

/**
 * 催促记录: 每次「催促」的渠道与说明 (SRC urgeLogs 同式)。
 * F85 起 channel/text 两键换成 channels 数组 + note; 2026-11-07 起渠道恒为站内消息 (企业微信/邮件拍板不做),
 * 消息正文不在这里存 (SRC 也不存, 它当场渲染模板发出去)。
 */
export interface UrgeLog {
  pm: string
  month: string
  by: string
  at: string
  /** 新行恒 ['站内消息']; 历史行可能带当年选过的外部渠道 (页面不再展示) */
  channels: string[]
  /** 催促说明 (弹窗 textarea 的原值) */
  note: string
}
export const URGE_LOGS = reactive<UrgeLog[]>(seedRows('settle', urgeLogsSeed()))

/** 供应商显示名 (写侧 mock 轨演示件名/项目留痕消费; 显示链一律吃行内 supplierName) */
export function supName(id: string): string {
  return SUPPLIERS.find((s) => s.id === id)?.name ?? id
}
export function projName(id: string): string {
  return PROJECTS.find((p) => p.id === id)?.name ?? id
}

// envelope 形状收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变

/** mock 轨与后端错误码文案同源 (STL-0001), 开关一开一关提示语不变 */
const MSG_NOT_FOUND = '结算单/申请不存在'

// envelope 形状收 @/data/helpers 单源 (OPT-19); 本域所有写端点的 data 缺失都折「结算单/申请不存在」
// (mock 轨与后端 STL-0002 文案同源), 故以 unwrapRow 定参出本地别名, 调用点形状不变
export const unwrap = <T>(env: Envelope<T>, action: string): T => unwrapRow(env, action, MSG_NOT_FOUND)

/** 可选字段收敛: who/files/note 空值不携带 (契约 body 的 who?/files[]?/note?) */
export function bodyOf(b: Record<string, unknown>): Record<string, unknown> {
  const out: Record<string, unknown> = {}
  for (const [k, v] of Object.entries(b)) {
    if (v === undefined || v === null || v === '') continue
    out[k] = v
  }
  return out
}

/** 接口金额/数量/单价为十进制字符串 (ADR 0005): 台账内部统一转数值; 空值/非法兜底 0 */
function numOr(v: unknown, fallback = 0): number {
  if (v === '' || v === null || v === undefined) return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
function normalizeLine(raw: SettleApply['lines'][number]): SettleApply['lines'][number] {
  return {
    ...raw,
    qty: numOr(raw.qty),
    price: raw.price === '' ? '' : numOr(raw.price),
    amount: raw.amount === '' ? '' : numOr(raw.amount),
    bonus: numOr(raw.bonus),
    coef: raw.coef == null || (raw.coef as unknown) === '' ? raw.coef : numOr(raw.coef),
    listPrice: raw.listPrice === '' || raw.listPrice == null ? '' : numOr(raw.listPrice),
    finalAmount: raw.finalAmount == null || (raw.finalAmount as unknown) === '' ? undefined : numOr(raw.finalAmount),
  }
}
/** 后端回读申请行 = 契约 §1 聚合形状; 十进制字符串金额转数值, 数组键兜底。
 *  明细 coef/listPrice 已随 L12/批2·2 落列下发 —— coef 缺列(历史行为不可能, 库默认 100)仍按
 *  lineCoef 的 100 回落兜底, listPrice 缺失由 lineListPrice 返回 null 不拿现价补, 这里都不用另兜。 */
export function normalizeApply(raw: SettleApply): SettleApply {
  const base = withArrayKeys(raw, ['steps', 'lines', 'attachments'])
  return {
    ...base,
    lines: base.lines.map(normalizeLine),
    supplierConfirmed: !!raw.supplierConfirmed,
  }
}

/** 后端回读结算行 = 契约 §1 聚合形状; 数组键兜底; supplement 后端暂未出键(见 S 线), 缺键按首张单处理。
 *  0924-01 新列(bonus/ver/rejectNote/released/rounds)后端还没有(无 schema 改动, 登 S 线), 缺键按初值兜住,
 *  否则 API 轨的行一进视图就在 payNodeText/uploadPatch 里读 undefined 崩 */
export function normalizeBill(raw: Omit<SettleBill, 'bonus'> & { bonus?: number }): SettleBill {
  const b = withArrayKeys(raw, ['applies', 'periods', 'payNoteLogs', 'stampFiles', 'invFiles', 'logs', 'released', 'rounds', 'payments'])
  const amount = numOr(b.amount)
  return {
    ...b,
    supplement: !!b.supplement,
    amount,
    bonus: numOr(b.bonus),
    mid: numOr(b.mid),
    end: numOr(b.end),
    ver: b.ver || 1,
    rejectNote: b.rejectNote || '',
    flowMatched: b.flowMatched == null ? undefined : numOr(b.flowMatched),
    // V319 分次付款三键: 旧后端/演示档缺键兜底 (已付 0 / 待付整额 / 台账空)
    paidAmount: numOr(b.paidAmount),
    unpaidAmount: raw.unpaidAmount == null ? amount : numOr(raw.unpaidAmount),
    // V345 红冲: 台账条目 reversed 缺键兜底 false; 金额十进制字符串转数值
    payments: (b.payments ?? []).map((p) => ({ ...p, amount: numOr(p.amount), reversed: p.reversed === true })),
  }
}

/** 申请物理删后本地清理: 主台账与四签缓存同步移除, 防止 union 旧签残留已删行 */
export function removeApplyRows(ids: readonly string[]): void {
  const kill = new Set(ids)
  const drop = (arr: SettleApply[]): void => {
    for (let i = arr.length - 1; i >= 0; i--) if (kill.has(arr[i]!.id)) arr.splice(i, 1)
  }
  drop(SETTLE_APPLIES)
  for (const k of ['mine', 'pending', 'biz', 'all'] as const) drop(MY_SETTLE_TAB_ROWS[k])
  for (const b of SETTLE_BILLS) {
    b.applies = b.applies.filter((id) => !kill.has(id))
    b.released = b.released.filter((id) => !kill.has(id))
  }
}

/** 申请行重注: 键=id(code), 命中 splice 换行, 未命中(新单)unshift 到头部 —— /create data=新申请行。
 *  按签缓存里同一行也是旧状态, 一并替换 (union 会按 mine→pending→biz→all 首见取值, 漏换会被旧签盖住) */
export function applyApplyRow(row: SettleApply): SettleApply {
  const i = SETTLE_APPLIES.findIndex((a) => a.id === row.id)
  if (i >= 0) SETTLE_APPLIES.splice(i, 1, row)
  else SETTLE_APPLIES.unshift(row)
  for (const k of ['mine', 'pending', 'biz', 'all'] as const) {
    const arr = MY_SETTLE_TAB_ROWS[k]
    const j = arr.findIndex((a) => a.id === row.id)
    if (j >= 0) arr.splice(j, 1, row)
  }
  return row
}

/** 结算行重注: 键=id(code), 命中 splice 未命中 push (视图按 payMonth/id 降序现排); 同步更新分签缓存 */
export function applyBillRow(row: SettleBill): SettleBill {
  const i = SETTLE_BILLS.findIndex((b) => b.id === row.id)
  if (i >= 0) SETTLE_BILLS.splice(i, 1, row)
  else SETTLE_BILLS.push(row)
  for (const k of ['biz', 'all'] as const) {
    const arr = BILL_TAB_ROWS[k]
    const j = arr.findIndex((b) => b.id === row.id)
    if (j >= 0) arr.splice(j, 1, row)
  }
  return row
}

/** 落库段: 规则层(src/biz/settle.ts)出的 patch + 那一条留痕写进行。
 *  留痕一律追加在尾(与申请 steps 同向); rounds/payNoteLogs 这些"历史列表"同样按时间正序, 弹窗要倒序自己 reverse */
export function applyBillPatch(b: SettleBill, p: BillPatch): void {
  Object.assign(b, p.patch)
  b.logs.push(p.log)
}

// —— 读端点换水 (B6, bootstrap 退役): 三 GET /api/<键> 各自 splice 回灌; 幂等 + promise 去重,
// 失败挂 BOOT_ERRORS 可重试 (契约 §3-1, ar 同款) ——
/**
 * 触发一次换水 (已开启域开关才有意义)。
 * 模块 import 时自动跑一次; 视图 onMounted 再兜一次 —— 首屏未登录导致的失败在这里重试。
 * rows=null (mine 角色整键不发, 如 settleBills/urgeLogs×employee): 保持现值不清空; [] 合法真空态照常清空。
 */
export const { boot: ensureSettlesBoot, reset: resetSettlesBoot } = makeBoot(SETTLE_API_ON, async () => {
  const aps = await get<Envelope<{ rows?: SettleApply[] | null }>>('/settleApplies')
    .then((response) => unwrap(response, '读取结算申请'))
    .catch((error: unknown) => {
      // 重拉期间保留已有结果，读取失败后清掉无法重新确认权限的索引。
      readApplySearchFields.value = new Map()
      throw error
    })
  readApplySearchFields.value = new Map((aps.rows ?? []).map(({ id, proj, pm }) => [id, { proj, pm }]))
  if (aps.rows) SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...aps.rows.map(normalizeApply))
  const bls = unwrap(await get<Envelope<{ rows?: SettleBill[] | null }>>('/settleBills'), '读取结算单')
  if (bls.rows) SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...bls.rows.map(normalizeBill))
  const ugs = unwrap(await get<Envelope<{ rows?: UrgeLog[] | null }>>('/urgeLogs'), '读取催办留痕')
  if (ugs.rows) URGE_LOGS.splice(0, URGE_LOGS.length, ...ugs.rows)
}, 'settles')

/**
 * 露面真重拉 (进页即拉治理刀 2026-11-11, 读模型 K1 / refreshProjects 同款):
 * 作废 boot 备忘再换水 —— ensure 是会话级单飞, 露面重拉必须真发 GET。
 * 失败不抛 (静默), 错误照 BOOT_ERRORS / DataLoadBanner 通道上屏; mock 轨直接 resolve。
 */
export async function refreshSettles(): Promise<void> {
  resetSettlesBoot()
  await ensureSettlesBoot()
}

/** 新读口响应壳 (契约 §mySettleApplies): rows = 可见行 (只出现一次), mine/pending/biz = 单号数组。
 *  hiddenColumns 由 policy 壳用, 行字段吃 settleApplies 键, 这里不消费。
 *  biz 键是 2026-12-23 新加的: 旧后端缺键/null 一律保持现值不崩 (W10)。 */
interface MySettleAppliesShell {
  rows?: SettleApply[] | null
  mine?: string[] | null
  pending?: string[] | null
  biz?: string[] | null
  allVisible?: boolean
}

/** 「结算记录」按签换水 (?tab=mine|pending|biz|all): 响应 rows 直入按签缓存; 失败清本签 +
 *  挂 mySettles 错误槽并抛原句; rows/mine/pending/biz 为 null 保持现值 (供应商会话), [] 照常清空。 */
const MY_SETTLE_TAG = 'mySettles'
const mySettleLoaded = new Set<MySettleTab>()
const mySettleInflight: Partial<Record<MySettleTab, Promise<void>>> = {}
const mySettleSeq: Record<MySettleTab, number> = { mine: 0, pending: 0, biz: 0, all: 0 }
let lastMySettleTab: MySettleTab = 'mine'

function fetchMySettleTab(tab: MySettleTab): Promise<void> {
  lastMySettleTab = tab
  if (!SETTLE_API_ON) {
    delete BOOT_ERRORS[MY_SETTLE_TAG]
    return Promise.resolve()
  }
  const rows = MY_SETTLE_TAB_ROWS[tab]
  const n = ++mySettleSeq[tab]
  const p = get<Envelope<MySettleAppliesShell>>(`/mySettleApplies?tab=${encodeURIComponent(tab)}`)
    .then((env) => {
      const res = unwrap(env, '读取我的结算申请')
      if (mySettleSeq[tab] !== n) return
      mySettleLoaded.add(tab)
      if (Array.isArray(res.rows)) rows.splice(0, rows.length, ...res.rows.map(normalizeApply))
      if (Array.isArray(res.mine)) {
        MY_SETTLE_MINE.clear()
        for (const id of res.mine) MY_SETTLE_MINE.add(id)
      }
      if (Array.isArray(res.pending)) {
        MY_SETTLE_PENDING.clear()
        for (const id of res.pending) MY_SETTLE_PENDING.add(id)
      }
      if (Array.isArray(res.biz)) {
        MY_SETTLE_BIZ.clear()
        for (const id of res.biz) MY_SETTLE_BIZ.add(id)
      }
      if (typeof res.allVisible === 'boolean') MY_SETTLE_ALL_VISIBLE.value = res.allVisible
      delete BOOT_ERRORS[MY_SETTLE_TAG]
    })
    .catch((e: unknown) => {
      const msg = bootErrorText(e)
      if (mySettleSeq[tab] === n) {
        rows.splice(0)
        BOOT_ERRORS[MY_SETTLE_TAG] = msg
        logHydrate(MY_SETTLE_TAG, e)
      }
      throw new Error(msg)
    })
    .finally(() => {
      if (mySettleInflight[tab] === p) delete mySettleInflight[tab]
    })
  mySettleInflight[tab] = p
  return p
}

/** 结算记录按签换水 (缺省续用上一签/mine, 兼容无参调用; 同签在飞单飞去重) */
export function ensureMySettlesBoot(tab: MySettleTab = lastMySettleTab): Promise<void> {
  return mySettleInflight[tab] ?? fetchMySettleTab(tab)
}

/** 作废在飞槽 (测试/会话复位用; 行缓存不清, rows=null 保持现值语义靠外部不重注) */
export function resetMySettlesBoot(): void {
  for (const k of ['mine', 'pending', 'biz', 'all'] as const) {
    delete mySettleInflight[k]
    mySettleSeq[k] = 0
  }
  mySettleLoaded.clear()
  lastMySettleTab = 'mine'
}

/** 新读口露面真重拉 (同 refreshSettles 口径: 作废在飞槽真发一次, 失败抛由调用方 toast)。 */
export async function refreshMySettles(tab: MySettleTab = lastMySettleTab): Promise<void> {
  lastMySettleTab = tab
  await fetchMySettleTab(tab)
}

/** 刷新所有加载过的签: 其它签缓存里同一行可能还是旧状态 (写后/露面重拉) */
export async function refreshLoadedMySettles(): Promise<void> {
  const tabs = [...mySettleLoaded]
  if (!tabs.length) return refreshMySettles()
  const keep = lastMySettleTab
  await Promise.allSettled(tabs.map((t) => refreshMySettles(t)))
  lastMySettleTab = keep
}

/** 申请侧写后闭环 (D4①): 重拉 settleApplies / 已加载各签, 再把本次响应行回灌锚行; 重拉失败不推翻本次写入 */
export async function syncAppliesAfterWrite(row: SettleApply): Promise<void> {
  await Promise.all([refreshSettles().catch(() => {}), refreshLoadedMySettles().catch(() => {})])
  applyApplyRow(row)
}

/** 批量写后闭环 (返回 {updated} 无行回读): 重拉 settleApplies / 已加载各签, 失败不推翻本次写入 */
export async function syncAppliesAfterBatchWrite(): Promise<void> {
  await Promise.all([refreshSettles().catch(() => {}), refreshLoadedMySettles().catch(() => {})])
}

/** 结算单分签换水 (?tab=biz|all, 不设 mine 签) */
const BILL_TAB_TAG = 'settleBillTabs'
const billTabLoaded = new Set<BillTabKey>()
const billTabInflight: Partial<Record<BillTabKey, Promise<void>>> = {}
const billTabSeq: Record<BillTabKey, number> = { biz: 0, all: 0 }

function fetchBillTab(tab: BillTabKey): Promise<void> {
  if (!SETTLE_API_ON) {
    delete BOOT_ERRORS[BILL_TAB_TAG]
    return Promise.resolve()
  }
  const rows = BILL_TAB_ROWS[tab]
  const n = ++billTabSeq[tab]
  const p = get<Envelope<{ rows?: SettleBill[] | null }>>(`/settleBillTabs?tab=${encodeURIComponent(tab)}`)
    .then((env) => {
      const res = unwrap(env, '读取结算单')
      if (billTabSeq[tab] !== n) return
      billTabLoaded.add(tab)
      if (Array.isArray(res.rows)) rows.splice(0, rows.length, ...res.rows.map(normalizeBill))
      delete BOOT_ERRORS[BILL_TAB_TAG]
    })
    .catch((e: unknown) => {
      const msg = bootErrorText(e)
      if (billTabSeq[tab] === n) {
        rows.splice(0)
        BOOT_ERRORS[BILL_TAB_TAG] = msg
        logHydrate(BILL_TAB_TAG, e)
      }
      throw new Error(msg)
    })
    .finally(() => {
      if (billTabInflight[tab] === p) delete billTabInflight[tab]
    })
  billTabInflight[tab] = p
  return p
}

export function ensureBillTabBoot(tab: BillTabKey): Promise<void> {
  return billTabInflight[tab] ?? fetchBillTab(tab)
}

export async function refreshLoadedBillTabs(): Promise<void> {
  const tabs = [...billTabLoaded]
  if (!tabs.length) return
  await Promise.allSettled(tabs.map((t) => fetchBillTab(t)))
}

void ensureSettlesBoot()
