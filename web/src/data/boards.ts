// 两张看板页 (/board /boardfin) 数据层：纯前端现算，唯一事实源仍是各业务 mock，本文件不落任何新数据
// 时间分段/分桶与合格率等**口径**住在 src/biz/board.ts (OPT-13)；图表行形状住 src/biz/chart.ts (域边界从严刀
// 2026-11-07: 图表族组件直接吃 biz/chart, 本文件不再转手导出任何口径/类型, 消费方直接引源头)
// B3 断奶 (Q-C): 客户**显示**一律吃项目行内 customerShort (服务端解析字段)；客户域规模统计两卡
// (新增客户量/历史客户总量) 已删卡退役 (用户裁决 2026-10-18, B4 数据钉后 pm 档拉不到客户主档),
// 本文件不再消费客户主档, arch-guard 白名单该条已删。
import { FIN_BASES, type Basis } from './finboard'
import { PROJECTS, PROJ_FLOW, TERMINATED, type DailyEntry, type Project } from './projects'
import { RECEIVABLES } from './receivables'
import { REIMBURSEMENTS, type Reimbursement } from './reimbursements'
import { PAYROLL_PAYMENTS, payrollPaid, SETTLE_APPLIES, SETTLE_BILLS, supName, type SettleApply, type SettleBill } from './settles'
import { BANK_FLOWS, FLOW_DIRS, type BankFlow } from './banks'
import { FLOW_EXPENSE_ROWS, finCashHydrated, flowMatchedOf } from './finCash'
import { bucketOf, dailyQty, headsOf, qualityOf, spanBuckets } from '@/biz/board'
import {
  billPaySplit, linesTotal,
} from '@/biz/settle';
import { round2 } from '@/biz/settleCustomer'
import { BILL_KEYS } from '@/biz/state-texts.gen';
import { dailyDoneMap, partyDoneItems } from '@/biz/daily'
import { AR_STATES } from '@/biz/state-texts.gen';
import { REIM_FEE_TYPES } from '@/biz/state-texts.gen';
import { REIM_STATES } from '@/biz/state-texts.gen';
import { RECON_STATES } from '@/biz/state-texts.gen';
import { itemApNow, projectDone, projectDoneByUnit, projectEst } from '@/biz/pricing'
import { centsAdd, centsSub, centsSum } from '@/biz/money'
import { projectUnifiedMonths, projectUnifiedStats } from './settleUnified'
import type { BarRow, BucketRow, FinProfitRow } from '@/biz/chart'

/** 业务筛选选项 = 项目 pm 拼接串去重（原站脏数据照抄） */
export function pmOptions(): string[] {
  return [...new Set(PROJECTS.map((p) => p.pm).filter(Boolean))]
}

/** 三组业务筛选（项目/客户/项目经理），空数组 = 不限；/board /boardfin 共用 */
export interface BoardSel { proj: string[], cust: string[], pm: string[] }

/** 筛选面板（BoardFilterPanel.vue）单组定义；note = 选项副注（UI7: 客户=项目数量 / PM=按状态分类数量），行内省略+悬浮 */
export interface FilterGroup {
  key: keyof BoardSel & string
  label: string
  searchPh: string
  options: string[]
  note?: (opt: string) => string
}

export function emptySel(): BoardSel {
  return { proj: [], cust: [], pm: [] }
}

/** 客户面板选项 = 项目行内客户简称（B3 断奶吃行字段, 无格显示「—」）；原「简称 (代号)」拼装退役 */
export function custLabel(p: Pick<Project, 'customerShort'>): string {
  return p.customerShort || '—'
}

export function custOptions(): string[] {
  return [...new Set(PROJECTS.map(custLabel))]
}

/** 客户筛选副注（UI7 问题汇总 :105-107）：每客户「项目数量:n」——全量项目现算，不随看板筛选/时间窗 */
export function custNote(opt: string): string {
  return `项目数量:${PROJECTS.filter((p) => custLabel(p) === opt).length}`
}

/** PM 筛选副注（UI7 :108-109）：按状态分类显示项目数量，状态文案用全称；7 态全量展示（含 0，与 donut 仅计数>0 有意区分），悬浮出全串 */
export function pmNote(opt: string): string {
  return [...PROJ_FLOW, TERMINATED]
    .map((s) => `${s} ${PROJECTS.filter((p) => p.pm === opt && p.state === s).length}`)
    .join(' · ')
}

/** 业务维度过滤：项目开始时间落区间 + 项目/客户/项目经理三组多选（各空选 = 不限） */
export function boardProjects(from: string, to: string, sel: BoardSel): Project[] {
  return PROJECTS.filter((p) => {
    if (p.started < from || p.started > to) return false
    if (sel.proj.length && !sel.proj.includes(p.name)) return false
    if (sel.cust.length && !sel.cust.includes(custLabel(p))) return false
    if (sel.pm.length && !sel.pm.includes(p.pm)) return false
    return true
  })
}

/** 收入 / 合格率 / 投入人力 等口径见 src/biz/board.ts (顶部再导出), 本文件只做区间与聚合 */

// ———— /board 业务维度 ————

/** 业务维度统计: 客户预估量与分单位执行完成量 (取消完成率; 不同单位不混加) */
export function boardStats(from: string, to: string, sel: BoardSel): {
  projCount: number
  est: number
  doneByUnit: { label: string, value: number }[]
  heads: number
} {
  const ps = boardProjects(from, to, sel)
  const daily = ps.flatMap((p) => p.daily ?? [])
  const est = ps.reduce((s, p) => s + projectEst(p), 0)
  const byUnit = new Map<string, number>()
  for (const p of ps) {
    for (const r of projectDoneByUnit(p)) byUnit.set(r.unit, (byUnit.get(r.unit) ?? 0) + r.done)
  }
  return {
    projCount: ps.length,
    est,
    doneByUnit: [...byUnit].map(([label, value]) => ({ label, value })).sort((a, b) => b.value - a.value),
    heads: headsOf(daily),
  }
}

// ———— /board 业务维度图卡区（F11，5 区块） ————

/** 各状态项目量（只显示 >0 的状态，业务区卡 1 与时间维度区尾部 donut 同源） */
export function boardStatusRows(from: string, to: string, sel: BoardSel): BarRow[] {
  const ps = boardProjects(from, to, sel)
  return [...PROJ_FLOW, TERMINATED]
    .map((s) => ({ label: s, value: ps.filter((p) => p.state === s).length }))
    .filter((r) => r.value > 0)
}

/** 各客户完成量：按项目序客户去重求和（原站非纯降序，照抄首现序）；显示名截 10 字免得把条挤没（SRC Board.vue:188，key 用全名归集） */
export function boardCustDoneRows(from: string, to: string, sel: BoardSel): BarRow[] {
  const map = new Map<string, number>()
  for (const p of boardProjects(from, to, sel)) {
    const k = custLabel(p)
    map.set(k, (map.get(k) ?? 0) + projectDone(p))
  }
  return [...map].map(([label, value]) => ({ label: label.slice(0, 10), value }))
}

/** 各项目经理投入人力（日报现算，默认降序——原站「不支持自定义排序」） */
export function boardPmHeadsRows(from: string, to: string, sel: BoardSel): BarRow[] {
  const map = new Map<string, number>()
  for (const p of boardProjects(from, to, sel)) map.set(p.pm, (map.get(p.pm) ?? 0) + headsOf(p.daily ?? []))
  return [...map].map(([label, value]) => ({ label, value })).sort((a, b) => b.value - a.value)
}

/** PM 完成量行 (分单位展示; 无完成率) */
export interface PmDualRow { label: string, done: number, units: Array<{ unit: string, done: number }> }

export function boardPmDualRows(from: string, to: string, sel: BoardSel): PmDualRow[] {
  const agg = new Map<string, Map<string, number>>()
  for (const p of boardProjects(from, to, sel)) {
    const m = agg.get(p.pm) ?? new Map<string, number>()
    for (const r of projectDoneByUnit(p)) m.set(r.unit, (m.get(r.unit) ?? 0) + r.done)
    agg.set(p.pm, m)
  }
  return [...agg].map(([label, m]) => {
    const units = [...m].map(([unit, done]) => ({ unit, done })).sort((a, b) => b.done - a.done)
    return { label, done: units.reduce((s, u) => s + u.done, 0), units }
  })
}

/** PM 完成量排序 toggle（降序/升序），同值保持原序 */
export function sortPmDual(rows: PmDualRow[], dir: 'desc' | 'asc'): PmDualRow[] {
  const s = rows.slice().sort((a, b) => a.done - b.done)
  return dir === 'desc' ? s.reverse() : s
}

/** 各项目行: 分单位执行完成量 + 合格率 + 投入人力 (取消完成率) */
interface ProjBoardRow { id: string, name: string, pm: string, done: number, doneUnits: Array<{ unit: string, done: number }>, quality: number | '', heads: number }

export function boardProjTableRows(from: string, to: string, sel: BoardSel): ProjBoardRow[] {
  return boardProjects(from, to, sel)
    .map((p) => {
      const doneUnits = projectDoneByUnit(p)
      return {
        id: p.id, name: p.name, pm: p.pm,
        done: doneUnits.reduce((s, u) => s + u.done, 0), doneUnits,
        quality: qualityOf(p.daily ?? []), heads: headsOf(p.daily ?? []),
      }
    })
    .sort((a, b) => b.done - a.done)
}

// ———— /board 时间维度（只按时间，不带业务筛选） ————

export function boardTime(from: string, to: string): {
  newProj: number
  done: number
  quality: number | ''
  heads: number
  doneRows: BucketRow[]
  qualityRows: BucketRow[]
  headsRows: BucketRow[]
  newProjRows: BucketRow[]
  statusRows: { label: string; value: number }[]
} {
  const sp = spanBuckets(from, to)
  const inc = new Map<string, number>()
  const qEntries = new Map<string, DailyEntry[]>()
  const heads = new Map<string, number>()
  const newProj = new Map<string, number>()
  const inRange = PROJECTS.filter((p) => p.started >= from && p.started <= to)
  for (const p of inRange) {
    const kb = bucketOf(p.started, sp.by)
    newProj.set(kb, (newProj.get(kb) ?? 0) + 1)
    // 完成量归桶：日报量按日期归桶；日报未覆盖的存量 done（种子/维护直填）归项目开始月
    let dailySum = 0
    for (const d of p.daily ?? []) {
      const k = bucketOf(d.date, sp.by)
      const q = dailyQty(d)
      dailySum += q
      inc.set(k, (inc.get(k) ?? 0) + q)
      if (!qEntries.has(k)) qEntries.set(k, [])
      qEntries.get(k)?.push(d)
      heads.set(k, (heads.get(k) ?? 0) + headsOf([d]))
    }
    const rem = projectDone(p) - dailySum
    if (rem > 0) inc.set(kb, (inc.get(kb) ?? 0) + rem)
  }
  const statusRows = [...PROJ_FLOW, TERMINATED]
    .map((s) => ({ label: s, value: inRange.filter((p) => p.state === s).length }))
    .filter((r) => r.value > 0)
  return {
    newProj: inRange.length,
    done: [...inc.values()].reduce((s, v) => s + v, 0),
    quality: qualityOf(inRange.flatMap((p) => p.daily ?? [])),
    heads: [...heads.values()].reduce((s, v) => s + v, 0),
    doneRows: sp.keys.map((k): BucketRow => ({ label: k, value: inc.get(k) ?? 0 })),
    qualityRows: sp.keys.map((k): BucketRow => {
      const es = qEntries.get(k)
      const q = es ? qualityOf(es) : ''
      return { label: k, value: typeof q === 'number' ? q : 0, note: es ? '' : '无日报' }
    }),
    headsRows: sp.keys.map((k): BucketRow => ({ label: k, value: heads.get(k) ?? 0 })),
    newProjRows: sp.keys.map((k): BucketRow => ({ label: k, value: newProj.get(k) ?? 0 })),
    statusRows,
  }
}

/** 不变区 · 历史总量：全历史，不随筛选/时间分段变化 */
export function boardInvariant(): {
  proj: number
  done: number
  quality: number | ''
  heads: number
} {
  const daily = PROJECTS.flatMap((p) => p.daily ?? [])
  return {
    proj: PROJECTS.length,
    done: PROJECTS.reduce((s, p) => s + projectDone(p), 0),
    quality: qualityOf(daily),
    heads: headsOf(daily),
  }
}

// ———— /board 下钻三件套（F12）：项目列表弹窗 + 二级供应商明细弹窗 ————

/** 项目列表弹窗行: 客户预估量 + 分单位执行完成量 (取消完成率); code 副行 = 项目 id */
export interface BoardDrillRow {
  id: string, name: string, code: string, cust: string, pm: string, state: string,
  est: number, done: number, doneUnits: Array<{ unit: string, done: number }>, heads: number,
}

/** 弹窗行 = 当前口径（区间+三组筛选）项目，可再按 PM 叠加过滤；客户行点击弹全量不加过滤（原站如此） */
export function boardDrillRows(from: string, to: string, sel: BoardSel, pm = ''): BoardDrillRow[] {
  return boardProjects(from, to, sel)
    .filter((p) => !pm || p.pm === pm)
    .map((p) => {
      const doneUnits = projectDoneByUnit(p)
      return {
        id: p.id, name: p.name, code: p.id, cust: custLabel(p), pm: p.pm, state: p.state,
        est: projectEst(p), done: doneUnits.reduce((s, u) => s + u.done, 0), doneUnits,
        heads: headsOf(p.daily ?? []),
      }
    })
}

/** 供应商明细弹窗行：每条计价明细一行（供应商 × 数据类型·计价单位） */
export interface BoardSupRow { sup: string, name: string, type: string, unit: string, stage: string, done: number, ap: number }

/** 完成量=日报派生（biz/daily partyDoneItems 单源，同(类型×单位)重复行只记第一行）；应付 = done × 现行区间价（itemApNow） */
export function boardSupRows(p: Project): BoardSupRow[] {
  const sums = dailyDoneMap(p)
  return p.parties.flatMap((party) =>
    partyDoneItems(party, sums).map((i) => ({
      sup: party.sup, name: supName(party.sup), type: i.type, unit: i.unit, stage: i.stage,
      done: i.done, ap: i.done * (itemApNow(i) ?? 0),
    })),
  )
}

// ———— /boardfin 业务维度 (统一口径 ADR 0003: 项目应收=客户结算, 项目应付=已结算申请+其他应付0) ————

/** 结算月区间 (YYYY-MM-DD -> YYYY-MM); 空串 = 不限 */
function monthRange(from: string, to: string): [string, string] {
  return [(from || '').slice(0, 7), (to || '').slice(0, 7)]
}

/** 项目应收 = 已保存客户结算合计 (未录入/受限保留 null, 不折叠成 0.00) */
export function projArIncome(p: Project): number | null {
  return projectUnifiedStats(p.id).receivable
}

/** 区间内项目统一统计 (看板时间筛选落到结算月) */
function rangedStats(p: Project, from: string, to: string): ReturnType<typeof projectUnifiedStats> {
  const [fm, tm] = monthRange(from, to)
  return projectUnifiedStats(p.id, '', fm, tm)
}

export function finStats(from: string, to: string, sel: BoardSel): {
  projCount: number
  income: number | null
  incomeEntered: boolean
  expense: number
  profit: number | null
  supplierPayable: number
  pendingTotal: number
  otherPayable: number
  payable: number
  internalBaseCost: number
  dualDiff: number | null
  balance: number | null
} {
  const ps = boardProjects(from, to, sel)
  const stats = ps.map((p) => rangedStats(p, from, to))
  const incomeEntered = stats.some((u) => u.customerEntered)
  const income = stats.length === 0 ? 0
    : stats.some((u) => u.receivable === null) ? null
      : centsSum(stats.map((u) => u.receivable ?? 0))
  const supplierPayable = centsSum(stats.map((s) => s.supplierPayable))
  const pendingTotal = centsSum(stats.map((s) => s.pendingTotal))
  const otherPayable = centsSum(stats.map((s) => s.otherPayable))
  const payable = centsSum(stats.map((s) => s.payable))
  const internalBaseCost = centsSum(stats.map((s) => s.internalBaseCost))
  const totalCost = centsAdd(payable, internalBaseCost)
  const balance = income === null ? null : centsSub(centsSub(income, payable), internalBaseCost)
  return {
    projCount: ps.length,
    income,
    incomeEntered,
    expense: totalCost,
    profit: balance,
    supplierPayable,
    pendingTotal,
    otherPayable,
    payable,
    internalBaseCost,
    dualDiff: income === null ? null : centsSub(income, supplierPayable),
    balance,
  }
}

/** F134 各类成本构成 = 全量历史三拆，不随业务筛选与时间窗（SRC BoardFin.vue:142-144 supCost/salCost/reimCost 同式）：
 *  供应商结算 = 各结算单净已付合计（billPaySplit：支付成功全额、支付中按净已付、已退回不计；SRC 视为旧全额口径）；
 *  人员工资 = 打款成功代付记录（payrollPaid 双词兼容旧档「支付成功」，F135；本仓 amount 即应计总额，无 SRC 的实发+五险一金拆分）；
 *  项目报销 = 挂项目已过审报销（待付款/已付款），与 projReimb 同判据、全项目。 */
export function finCostRows(): BarRow[] {
  const sup = round2(SETTLE_BILLS.reduce((s, b) => s + billPaySplit(b).paid, 0))
  const sal = PAYROLL_PAYMENTS.filter((x) => payrollPaid(x.state)).reduce((s, x) => s + x.amount, 0)
  const reim = REIMBURSEMENTS.filter((r) => r.feeType === REIM_FEE_TYPES.proj && r.proj && (r.state === REIM_STATES.pay || r.state === REIM_STATES.paid)).reduce((s, r) => s + r.amount, 0)
  return [
    { label: '供应商结算', value: sup },
    { label: '人员工资', value: sal },
    { label: '项目报销', value: reim },
  ]
}

/** 按客户：收入（AR 口径，累计后非零才显示，降序） */
export function finCustIncomeRows(from: string, to: string, sel: BoardSel): BarRow[] {
  const map = new Map<string, number>()
  for (const p of boardProjects(from, to, sel)) {
    const receivable = rangedStats(p, from, to).receivable
    if (receivable === null) continue
    const k = custLabel(p)
    map.set(k, (map.get(k) ?? 0) + receivable)
  }
  return [...map].map(([label, value]) => ({ label, value })).filter((r) => r.value !== 0).sort((a, b) => b.value - a.value)
}

/** 按项目：支出（权责 · 执行价 × 完成量 + 挂项目报销；非零才显示，降序） */
export function finProjExpenseRows(from: string, to: string, sel: BoardSel): BarRow[] {
  return boardProjects(from, to, sel)
    .map((p) => ({ label: p.name, value: rangedStats(p, from, to).payable }))
    .filter((r) => r.value !== 0)
    .sort((a, b) => b.value - a.value)
}

/** 按项目经理：利润（= 项目 AR 收入 − 项目支出；累计后非零才显示，降序，负值排末尾） */
export function finPmProfitRows(from: string, to: string, sel: BoardSel): BarRow[] {
  const map = new Map<string, number>()
  for (const p of boardProjects(from, to, sel)) {
    const u = rangedStats(p, from, to)
    if (u.receivable === null) continue
    const k = p.pm
    const bal = centsSub(centsSub(u.receivable, u.payable), u.internalBaseCost)
    map.set(k, centsAdd(map.get(k) ?? 0, bal))
  }
  return [...map].map(([label, value]) => ({ label, value })).filter((r) => r.value !== 0).sort((a, b) => b.value - a.value)
}

/** 利润总量 · 按项目汇总行（左表格与右双向条形图同源）—— 行形状 FinProfitRow 住 biz/chart (图表族单源) */
export function finProfitTableRows(from: string, to: string, sel: BoardSel): FinProfitRow[] {
  return boardProjects(from, to, sel)
    .map((p) => {
      const u = rangedStats(p, from, to)
      const income = u.receivable
      const expense = centsAdd(u.payable, u.internalBaseCost)
      const profit = income === null ? null : centsSub(income, expense)
      return {
        id: p.id, name: p.name, income, expense, profit,
        rate: income !== null && income > 0 && profit !== null
          ? Math.round((profit / income) * 100) : ('' as number | ''),
        receivable: u.receivable, customerEntered: u.customerEntered,
        supplierPayable: u.supplierPayable, pendingTotal: u.pendingTotal,
        otherPayable: u.otherPayable, payable: u.payable,
        internalBaseCost: u.internalBaseCost, dualDiff: u.dualDiff, balance: u.balance,
      }
    })
    .sort((a, b) => (b.profit ?? Number.NEGATIVE_INFINITY) - (a.profit ?? Number.NEGATIVE_INFINITY))
}

// ———— F134 实付归集（现金流口径的支出）：优先级「流水核销 > 单据挂载」并去重 ————
// SRC BoardFin.vue 头注：计入时点是「打款完成」，已被核销吃掉的部分不再按单据数第二遍，
// 否则同一笔钱在图上计两次，而重复的那一份看不出来。审批通过但没打款的在途支出不进图（pendingOut）。

/** 实付支出行：date 归桶/筛区间用（纯 YYYY-MM-DD），proj='' = 非项目支出，src 供测试与溯源 */
export interface PaidExpRow { date: string, amount: number, proj: string, src: '流水核销' | '单据挂载' | '无单据补认' | '工资代付' }

/** 实付归集数据源（SRC BoardFin.vue cdb 同形状）；缺省 = 本仓 mock 单源，测试注入构造数据钉优先级 */
export interface PaidDb {
  bankFlows: BankFlow[]
  reimbursements: Reimbursement[]
  settleBills: SettleBill[]
  settleApplies: SettleApply[]
  payrollPays: { id: string, amount: number, state: string, month: string }[]
}

/** 一张单已被流水核销的金额合计。本仓核销模型 = 流水行 writeOffTo 单向指向单据（可多笔指向同一单），
 *  与 SRC flowMatches 核销记录表的 matchesOfDoc 等价 */
function docMatchedAmt(db: PaidDb, docId: string): number {
  // 看板后台化 (2026-11-07): 后台聚合已换水时优先吃按单核销合计 map (原始 bankFlows 对
  // 非名单角色整键不发); 未换水/缺条目回落本地扫 (mock 轨与 finance 早渲染同路)
  const hit = flowMatchedOf(docId)
  if (hit != null) return hit
  return db.bankFlows.filter((f) => f.state === RECON_STATES.written && f.writeOffTo === docId).reduce((s, f) => s + f.amount, 0)
}

/** 工资类流水只作事后核对参考、不进核销池 —— 工资成本已由代付记录计入，再计即重复（SRC bank.js isSalaryFlow 同判据） */
function isSalaryFlow(f: BankFlow): boolean {
  return /工资|代发/.test(f.summary) || f.detailNode === 'E1-1'
}

/** 结算单的项目归属：一张单横跨多项目时按各申请金额占比拆（SRC bank.js billAlloc 同式）——
 *  取第一个会让另一个项目的成本凭空消失，而且消失得很安静 */
function billAlloc(db: PaidDb, b: SettleBill): { proj: string, amount: number }[] {
  const list = b.applies.map((id) => db.settleApplies.find((a) => a.id === id)).filter((x): x is SettleApply => !!x)
  const amount = +b.amount || 0
  const tot = list.reduce((s, a) => s + linesTotal(a.lines), 0)
  if (!list.length || !tot) return []
  const m = new Map<string, number>()
  for (const a of list) m.set(a.proj, (m.get(a.proj) ?? 0) + (linesTotal(a.lines) / tot) * amount)
  return [...m].map(([proj, v]) => ({ proj, amount: v }))
}

/** 实付支出全量行。四个来源各有各的日期口径，这一点不能统一（SRC biz/cost.js paidExpenseRows 同序）：
 *  · 流水核销 —— 流水日期（钱真的出去那天）
 *  · 单据挂载 —— 报销按打款日、结算按成本计入日（本仓支付成功时点快照，空则回落结算月的 15 号）
 *  · 无单据补认 —— 流水日期。没有单据也不能让钱消失
 *  · 工资代付 —— 月度记录无打款日，按月内 15 号（SRC 同款月内约定） */
export function paidExpenseRows(db: PaidDb = {
  bankFlows: BANK_FLOWS,
  reimbursements: REIMBURSEMENTS,
  settleBills: SETTLE_BILLS,
  settleApplies: SETTLE_APPLIES,
  payrollPays: PAYROLL_PAYMENTS,
}): PaidExpRow[] {
  const rows: PaidExpRow[] = []
  // ① 流水核销：已核销支出流水各计一次，归属 proj 由核销落定，无归属落「非项目」。
  // 看板后台化 (2026-11-07): ①③ 两腿改吃 finCashExpense 后台行 (与本地算法逐项等价,
  // 原始 bankFlows 已收 [finance,admin,三总监]); 未换水 (mock 轨/首屏前) 走本地扫老路
  if (finCashHydrated()) {
    rows.push(...FLOW_EXPENSE_ROWS)
  } else {
    for (const f of db.bankFlows) {
      if (f.state !== RECON_STATES.written || f.dir !== FLOW_DIRS.expense || !f.writeOffTo) continue
      rows.push({ date: f.date, amount: f.amount, proj: f.proj, src: '流水核销' })
    }
  }
  // ② 报销已付款：已被核销吃掉的部分扣掉（去重），剩下的按单据挂载计入
  for (const r of db.reimbursements) {
    if (r.state !== REIM_STATES.paid) continue
    const left = r.amount - docMatchedAmt(db, r.id)
    if (left <= 0.005) continue
    rows.push({ date: r.payAt.slice(0, 10), amount: left, src: '单据挂载', proj: r.feeType === REIM_FEE_TYPES.proj ? r.proj : '' })
  }
  // ③ 无单据补认：已核销但不指向任何单据的支出流水（工资类除外）；换水后随 ① 同批吃后台行
  if (!finCashHydrated()) {
    for (const f of db.bankFlows) {
      if (f.state !== RECON_STATES.written || f.dir !== FLOW_DIRS.expense || f.writeOffTo) continue
      if (isSalaryFlow(f)) continue
      rows.push({ date: f.date, amount: f.amount, proj: f.proj, src: '无单据补认' })
    }
  }
  // ④ 工资代付（打款成功；payrollPaid 双词兼容旧档「支付成功」，F135）
  for (const x of db.payrollPays) {
    if (!payrollPaid(x.state)) continue
    rows.push({ date: `${x.month}-15`, amount: x.amount, proj: '', src: '工资代付' })
  }
  // ⑤ 结算单已付部分（支付成功全额 / 支付中净已付）：去重后按申请金额占比摊到项目；摊不出去的落「非项目」
  for (const b of db.settleBills) {
    const paid = billPaySplit(b).paid
    if (!(paid > 0.005)) continue
    const left = paid - docMatchedAmt(db, b.id)
    if (!(left > 0.005)) continue
    const date = b.costAt || `${b.month}-15`
    const alloc = b.amount > 0 ? billAlloc(db, b) : []
    if (!alloc.length) {
      rows.push({ date, amount: left, proj: '', src: '单据挂载' })
      continue
    }
    for (const x of alloc) rows.push({ date, amount: (x.amount * left) / b.amount, proj: x.proj, src: '单据挂载' })
  }
  return rows
}

/** 支出按项目归集：`{ byProj（项目 id → 金额）, none（非项目支出）, total }`，只收 date 落 [from,to] 的行 */
export function expenseByProject(rows: PaidExpRow[], from: string, to: string): { byProj: Record<string, number>, none: number, total: number } {
  const out = { byProj: {} as Record<string, number>, none: 0, total: 0 }
  for (const r of rows) {
    if (!r.date || r.date < from || r.date > to) continue
    out.total += r.amount
    if (r.proj) out.byProj[r.proj] = (out.byProj[r.proj] ?? 0) + r.amount
    else out.none += r.amount
  }
  return out
}

/** F14 现金流警示条 · 在途支出 = 已审批通过、归属已确认但款未打出去（本期不进现金流图）：
 *  报销「待付款」按单据月 / 结算单「待付款/支付中/支付失败」剩余未付按付款月 / 工资代付未支付按月 */
export function pendingOut(from: string, to: string): { amount: number, reimN: number, billN: number, payrollN: number } {
  const inM = (m: string): boolean => m >= from.slice(0, 7) && m <= to.slice(0, 7)
  const reim = REIMBURSEMENTS.filter((r) => r.state === REIM_STATES.pay && inM(r.month))
  const billStates: string[] = [BILL_KEYS.pay, BILL_KEYS.paying, BILL_KEYS.fail]
  const bills = SETTLE_BILLS.filter((b) => billStates.includes(b.state) && inM(b.payMonth))
  const payroll = PAYROLL_PAYMENTS.filter((x) => !payrollPaid(x.state) && inM(x.month))
  const amount = [...reim, ...payroll].reduce((s, x) => s + x.amount, 0)
    + bills.reduce((s, b) => s + billPaySplit(b).inFlight, 0)
  return {
    amount: round2(amount),
    reimN: reim.length,
    billN: bills.length,
    payrollN: payroll.length,
  }
}

// ———— /boardfin 时间维度：权责发生 / 现金流两口径 ————

export function finTime(from: string, to: string, basis: Basis): {
  income: number
  expense: number
  incRows: BucketRow[]
  expRows: BucketRow[]
  profitRows: BucketRow[]
} {
  const sp = spanBuckets(from, to)
  const inc = new Map<string, number>()
  const exp = new Map<string, number>()
  const add = (m: Map<string, number>, k: string, v: number): Map<string, number> => m.set(k, (m.get(k) ?? 0) + v)
  if (basis === FIN_BASES.accrual) {
    // 权责口径: 按结算周期月归集项目应收 (客户结算) 与项目应付 (全部已结算供应商申请 + 其他应付0)
    for (const p of PROJECTS) {
      for (const { month, stats } of projectUnifiedMonths(p.id)) {
        const date = `${month}-01`
        if (date < from || date > to) continue
        const k = bucketOf(date, sp.by)
        if (stats.receivable !== null) add(inc, k, stats.receivable)
        add(exp, k, centsAdd(stats.payable, stats.internalBaseCost))
      }
    }
  } else {
    // 现金流：收入按 AR 回款日；支出 = 实付归集（流水核销 > 单据挂载去重后按各自日期归桶）
    for (const ar of RECEIVABLES) {
      const d = ar.gotAt.slice(0, 10)
      if (ar.state === AR_STATES.paid && d >= from && d <= to) add(inc, bucketOf(d, sp.by), ar.amount)
    }
    for (const r of paidExpenseRows()) {
      if (!r.date || r.date < from || r.date > to) continue
      add(exp, bucketOf(r.date, sp.by), r.amount)
    }
  }
  const incRows = sp.keys.map((k): BucketRow => ({ label: k, value: inc.get(k) ?? 0 }))
  const expRows = sp.keys.map((k): BucketRow => ({ label: k, value: exp.get(k) ?? 0 }))
  const profitRows = sp.keys.map((k): BucketRow => ({ label: k, value: (inc.get(k) ?? 0) - (exp.get(k) ?? 0) }))
  return {
    income: [...inc.values()].reduce((s, v) => s + v, 0),
    expense: [...exp.values()].reduce((s, v) => s + v, 0),
    incRows,
    expRows,
    profitRows,
  }
}

/** /boardfin 不变区 · 历史总量（F13：收入改 AR 挂项目应收全历史合计；支出=执行价×完成量+项目报销） */
export function finInvariant(): { income: number | null, incomeEntered: boolean, expense: number, profit: number | null } {
  const stats = PROJECTS.map((p) => projectUnifiedStats(p.id))
  const incomeEntered = stats.some((u) => u.customerEntered)
  const income = stats.length > 0 && stats.some((u) => u.receivable === null)
    ? null : centsSum(stats.map((u) => u.receivable ?? 0))
  const expense = centsSum(stats.map((u) => centsAdd(u.payable, u.internalBaseCost)))
  return { income, incomeEntered, expense, profit: income === null ? null : centsSub(income, expense) }
}
