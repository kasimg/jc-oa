// 结算域·结算申请表单行与规格组合纯逻辑 — 从 biz/settle.ts 拆出控文件长
import type { SettleApply, SettleLine } from '@/data/settles'
import { decMul, decRound, decText, parseDec } from './decimal'

/** 可结算计价组合的形状（数据层 `settleCombos` 现算并返回，见 src/data/settles.ts） */
export interface SettleCombo {
  /** 挂载的二级组合行 id（V297 三层模型的引用键，= ProjItem.comboId）；
   *  '' = legacy 投影行没有组合行可挂，明细行只能按旧三键回退认（见 `comboKeyOf`） */
  comboId: string
  /** 草稿/回退单原明细对应计价明细已停用: 仅编辑表单展示核对用, 不是新结算候选 */
  unavailable?: boolean
  /** 组合键：有组合行 id 就是它（同一 type|unit 下不同组合行互不合并）；
   *  缺键（legacy 投影行）回退旧三键「类型|单位|环节」（与服务端 SettlePricingGate 的 legacy 回退同口径） */
  key: string
  type: string
  unit: string
  stage: string
  /** 队列与计价备注 (V307; comboId 命中项目计价组合行时带出, legacy 投影行空串) */
  queue?: string
  pricingRemark?: string
  /** 结算周期月落价格区间的带出价；未命中 = null（价未定，不是 0） */
  ap: number | null
  /** 条目累计完成量 */
  done: number
  /** 结算周期当月的日报量 */
  monthDaily: number
  /** 同月已结 / 在途申请在该组合已占掉的量（重提时不含本张） */
  monthSettled: number
  /** 新建申请时的默认结算数量 = max(0, 当月日报 − 已占) */
  monthDone: number
  /** 该期没有任何价格区间覆盖 */
  noPrice: boolean
  /** 该期跨两档及以上价格区间 */
  split: boolean
  /** 带出价那一档的日期范围，供「已按覆盖天数最多的那档带出」注用 */
  rangeText: string
}

/** 弹窗里的一行草稿（格子是字符串，落库前才转数值，同 ProjSettleInitModal 的 LineDraft） */
export interface FormLine {
  /** 组合键（`SettleCombo.key`）—— 与组合对位、重提回填用 */
  key: string
  /** 挂载的组合行 id（落库时随明细行走 /settle/create 的 lines.comboId）；'' = legacy 投影行 */
  comboId: string
  type: string
  unit: string
  stage: string
  qty: string
  price: string
  amount: string
  /** 该组合当期配置带出的价（placeholder「待定 / 定价」的判据，SRC 行上的 `ap` 同位） */
  ap: number | null
  coef: string | number
  reward: string
  note: string
  /** 人动过「结算数量」格子 → 换结算周期时不重铺这一格 */
  qtyTouched?: boolean
  /** 人动过「定价」格子 → 换结算周期时不重铺这一格 */
  priceTouched?: boolean
  /** 人动过「结算金额」格子（= 手填覆盖，SRC 的 `manual`）→ 数量与定价再怎么变都不重算金额 */
  manual?: boolean
}

/**
 * 批量发起的一条明细 (V236, ProjSettleInitModal 条目态; SettleBatchItemEditor 直写引用生效):
 * 每家供应商自带 周期/付款月/打款公司/付款方式 —— 同项目不同供应商打款主体可不同 (2026-11-11 拍板)。
 */
export interface SettleBatchItem {
  sup: string
  period: string
  payMonth: string
  company: string
  method: string
  /** 人动过付款月份 → 换结算周期不再跟着重铺 (原弹窗 pmTouched 同位, per 条目) */
  pmTouched: boolean
  lines: FormLine[]
}

/** 结算金额 = 数量 × 定价（两位小数）；任一侧没填/不为正记**空串**而不是 0 —— 空着才显得住
 *  「自动计算」placeholder，也让 lineEff 走「amount 空 → 现算」那条既有分支 */
export function autoAmount(l: { qty: string | number, price: string | number }): string {
  if (String(l.qty).trim() === '' || String(l.price).trim() === '') return ''
  const q = parseDec(l.qty)
  const p = parseDec(l.price)
  if (!q || !p || q.int <= 0n || p.int <= 0n) return ''
  return decText(decRound(decMul(q, p), 2))
}

/** 定价格子的显示值：组合没价（区间未命中 / 无生效档）留空，不写 0 */
function priceOf(c: SettleCombo): string {
  return c.ap == null ? '' : String(c.ap)
}

/** 组合键：有组合行 id 就认 id（同一 type|unit 下不同组合行是两个组合，不合并）；
 *  缺键（legacy 投影行 / 未回填的老单明细行）回退旧三键「类型|单位|环节」
 *  —— 与服务端 SettlePricingGate 的 legacy 回退键同口径，两边对「同一组合」的判据不分家 */
export function comboKeyOf(x: { comboId?: string, type: string, unit: string, stage?: string }): string {
  return x.comboId || `${x.type}|${x.unit}|${x.stage || ''}`
}

/** 明细行与组合是不是同一组合：双方都有组合行 id 就认 id（不跨组合合并、不跨组合扣已占量）；
 *  任一侧缺键（legacy 投影行 / 未回填的老单行）回退 type|unit 两段（历史口径，兼容不改） */
export function sameCombo(
  l: { comboId?: string, type: string, unit: string },
  c: { comboId?: string, type: string, unit: string },
): boolean {
  if (l.comboId && c.comboId) return l.comboId === c.comboId
  return l.type === c.type && l.unit === c.unit
}

/** 草稿行与组合的对位：组合键（`key`）优先，对不上再按同一组合回退
 *  —— 老单明细行没回填 comboId、而计价行已经挂上组合行 id 时，重提不能把上一轮核过的数弄丢了 */
function pairRow<T extends { key: string, comboId?: string, type: string, unit: string }>(
  rows: T[], c: SettleCombo,
): T | undefined {
  return rows.find((x) => x.key === c.key) ?? rows.find((x) => sameCombo(x, c))
}

/**
 * 全量展开：该供应商每一条可结算计价组合都列出来，这次不结算的把数量留 0（BR-STL-10）。
 * **新建**时数量默认取当月日报量（`monthDone`）、金额随之算好 —— 让 PM 对着日报再抄一遍数，
 * 抄错一位就是一笔错账（默认值只是起点，可以改）。
 * **重提**时照旧用单子上原来的数：那是审批人已经看过的数，不能悄悄换成日报的新值。
 */
export function expandRows(combos: SettleCombo[], existLines?: (Pick<SettleLine, 'comboId' | 'type' | 'unit' | 'stage' | 'qty' | 'price' | 'amount' | 'note' | 'bonus' | 'priceEdited' | 'amountEdited'> & { coef?: number | '' })[] | null): FormLine[] {
  const old = (existLines ?? []).map((l) => ({ ...l, key: comboKeyOf(l) }))
  const editing = !!existLines
  return combos.map((c) => {
    // 先认组合键（组合行 id / 缺键三键），对不上再按同一组合回退
    const l = pairRow(old, c)
    const cfg = priceOf(c)
    const qty = editing ? String(l ? l.qty : 0) : String(c.monthDone || 0)
    const price = editing ? (l?.price == null || l.price === '' ? cfg : String(l.price)) : cfg
    return {
      key: c.key, comboId: c.comboId, type: c.type, unit: c.unit, stage: c.stage, ap: c.ap,
      qty, price,
      amount: editing ? String(l?.amount ?? '') : autoAmount({ qty, price }),
      coef: l?.coef == null || l.coef === 100 ? '' : String(l.coef),
      reward: l?.bonus ? String(l.bonus) : '',
      note: l?.note ?? '',
      // 单子上这格与配置带出的价不一样 = 上一轮 PM 就是手改过的，换结算周期也别把它冲掉
      priceTouched: !!l && price !== cfg,
      manual: !!l?.amountEdited,
    }
  })
}

/**
 * 换了结算周期：定价按新月份落区间重取，新建时数量也换成新月份的日报量。
 * **人手改过的格子一律不动**（`qtyTouched` / `priceTouched` / `manual`）—— 自动值把人
 * 手填的数悄悄冲掉，是这种表格最招人恨的行为（SRC `retimeLines` 同义）。
 * 组合按位对，位上没有再按 key 找（同 SRC：按 key 先找会在「同类型同单位、环节不同」的两行
 * 都落到第一条，第二行被换成第一行的量、合计翻倍，所以先按位）。
 */
export function retimeRows(rows: FormLine[], combos: SettleCombo[], opts: { editing?: boolean } = {}): FormLine[] {
  return rows.map((l, i) => {
    const c = (combos[i]?.key === l.key ? combos[i] : combos.find((x) => x.key === l.key)) ?? combos.find((x) => sameCombo(l, x))
    if (!c || c.unavailable) return l
    const next: FormLine = { ...l, comboId: c.comboId, type: c.type, unit: c.unit, stage: c.stage, ap: c.ap }
    if (!opts.editing && !l.qtyTouched) next.qty = String(c.monthDone || 0)
    if (!l.priceTouched) next.price = priceOf(c)
    if (!l.manual) next.amount = autoAmount({ qty: next.qty, price: next.price })
    return next
  })
}

/** 手改标记：视图每次格子改动时调一次，把三枚 touched 位打上去并顺手重算金额（SRC `onLine` 同位） */
export function touchRow(l: FormLine, k: 'qty' | 'price' | 'amount', value: string): FormLine {
  const next: FormLine = { ...l, [k]: value }
  if (k === 'qty') next.qtyTouched = true
  if (k === 'price') next.priceTouched = true
  if (k !== 'amount') next.amount = l.manual ? l.amount : autoAmount({ qty: next.qty, price: next.price })
  else next.manual = true
  return next
}

/** 默认付款月份 = 当月，但不能早于结算周期月（SRC biz/settle.js `defaultPayMonth` 同位，F86） */
export function defaultPayMonth(month: string, today: string): string {
  const cur = String(today || '').slice(0, 7)
  return (month && month > cur) ? month : cur
}

/**
 * 重提时的两类「对不上」，**都必须显式挡住**（SRC `resubmitMismatch` 同位，F86）：
 *   ① 原供应商已不在本项目的供应商列表里 —— 下拉里没有它，浏览器会默默选中第一项，
 *      于是明细组合跟着换成别人的，写回去就是一张供应商与明细不匹配的单；
 *   ② 原明细的某个组合已被从计价明细里删掉 —— 同样不能默默换成别的。
 * 弹窗带着这张单打开时就要看见这句话（改不动也别提），而不是提交时才报。
 * 组合对位认组合行 id（`sameCombo`）：同一 type|unit 下的两个组合行不再盯成同一个。
 */
export function resubmitMismatch(
  exist: Pick<SettleApply, 'sup' | 'proj' | 'lines'> | null | undefined,
  parties: readonly { sup: string }[],
  combos: readonly Pick<SettleCombo, 'comboId' | 'type' | 'unit'>[],
  supplierName: string,
): string {
  if (!exist) return ''
  if (!parties.some((x) => x.sup === exist.sup)) {
    const nm = supplierName || exist.sup
    return `原供应商「${nm}」已不在本项目的供应商列表里，无法在此修改重提。`
      + '请先到项目详情把该供应商与计价明细补回，或联系商务处理。'
  }
  const gone = exist.lines.filter((l) => !combos.some((c) => sameCombo(l, c)))
  if (gone.length) {
    return `原明细的 ${gone.map((l) => `「${l.type} · ${l.unit}」`).join('、')} `
      + '已不在该供应商的计价明细里，不能直接重提。'
      + '请先到项目详情把这些组合补回，或改用现有组合重新录入。'
  }
  return ''
}

