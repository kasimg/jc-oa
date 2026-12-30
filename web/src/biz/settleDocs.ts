// 结算域·结算单单据数据层 (刀D1 自 biz/settle.ts 拆出; 2026-11-25 下载件改服务端 .docx 生成,
// 本文件只留单据行口径与下载文件名)
// 详情抽屉里的单据行讲**过程**（全量列，数量 0 的也在）；出单件（服务端 .docx）按
// 「项目 × 数据类型 × 计价单位 × 单价」合并、数量 0 的行不进单 —— 「数量 0、金额 0、罚 500」
// 在盖章件上读不通，那种奖惩该挂在有量的那一行上。两处共用同一份 rows，
// 抽屉与下载两个数，审的人不知道该信哪一份。
// 金额口径吃 settleAmounts (叶模块单向); 供应商档案形状由调用方注入 (规则层不 import)。
import type { SettleApply, SettleBill } from '@/data/settles'
import type { Supplier, SupplierContact } from '@/data/suppliers'
import { COEF_DEFAULT, lineBonus, lineCoef, lineEff, lineScaled, lineTotal } from './settleAmounts'

/** 合并后的一行单据 */
export interface BillDocRow {
  /** 项目编号 (内部跳转用; 空回退行为空串) */
  projId: string
  proj: string
  stage: string
  type: string
  unit: string
  /** 队列与计价备注快照 (V307; 历史行缺省/空串) */
  queue: string
  pricingRemark: string
  /** 定价；'' / 非数字 = 未定价（本仓「待定」形态），出单显「—」 */
  price: number | null
  coef: number
  qty: number
  amount: number
  scaled: number
  bonus: number
  total: number
  note: string
  /** 本轮里有没有手改过结算金额 —— note 的判据之一 */
  adjusted: boolean
}

/**
 * 供应商主对接人（SRC billContact 同位）—— 单据上要印电话，印错人比留空更糟。
 * 先认 `role === '主对接人'`（档案里 role 才是人话），再退到 `main` 标记，最后取第一个。
 */
export function billContact(sup?: Pick<Supplier, 'contacts'> | null): Partial<SupplierContact> {
  const cs = sup?.contacts ?? []
  return cs.find((c) => c.role === '主对接人') ?? cs.find((c) => c.main) ?? cs[0] ?? {}
}

export function billDocRows(
  b: Pick<SettleBill, 'applies' | 'amount'>,
  applies: readonly SettleApply[],
  projNameOf: (id: string) => string,
): BillDocRow[] {
  const byId = new Map(applies.map((a) => [a.id, a]))
  const rows = new Map<string, BillDocRow>()
  for (const id of b.applies) {
    const a = byId.get(id)
    if (!a) continue
    const name = projNameOf(a.proj)
    for (const l of a.lines) {
      if ((Number(l.qty) || 0) <= 0) continue
      const p = Number(l.price)
      const price = l.price === '' || !Number.isFinite(p) ? null : p
      const coef = lineCoef(l)
      // 只有同一执行计价明细 + 同一执行结算单价 + 同一系数才合并; 不同明细即使文案相同也分行
      const detail = l.comboId || `${l.type}|${l.unit}|${l.stage || ''}|${l.queue ?? ''}|${l.pricingRemark ?? ''}`
      const k = `${a.proj}|${detail}|${price ?? '待定'}|${coef}`
      const r = rows.get(k) ?? {
        projId: a.proj, proj: name, stage: l.stage, type: l.type, unit: l.unit, queue: l.queue ?? '',
        pricingRemark: l.pricingRemark ?? '', price, coef,
        qty: 0, amount: 0, scaled: 0, bonus: 0, total: 0, note: '', adjusted: false,
      }
      r.qty += Number(l.qty) || 0
      r.amount += lineEff(l)
      r.scaled += lineScaled(l)
      r.bonus += lineBonus(l)
      r.total += lineTotal(l)
      if (l.amountEdited) r.adjusted = true
      rows.set(k, r)
    }
  }
  const list = [...rows.values()]
  for (const r of list) {
    /* 只有真对不上才写备注。判据用「结算金额」而不是含奖惩的小计 ——
       奖惩本来就不等于数量 × 单价，算进去会让每条有奖惩的行都误报成「算错了」 */
    r.note = r.adjusted && Math.abs(r.qty * (r.price ?? 0) - r.amount) > 0.01 ? '金额按双方约定调整' : ''
  }
  // 一行都没有也要出单：合计照 b.amount 走，不能给出一张空表
  return list.length ? list : [{
    projId: '', proj: '—', stage: '', type: '—', unit: '—', queue: '', pricingRemark: '', price: null, coef: COEF_DEFAULT,
    qty: 0, amount: +b.amount || 0, scaled: +b.amount || 0, bonus: 0, total: +b.amount || 0, note: '', adjusted: false,
  }]
}

/** 下载文件名：单号 + 供应商 + 付款月份，供应商名截断以免文件名过长（与后端 FMT_DOC_NAME 同规则） */
export function billDocName(b: Pick<SettleBill, 'id' | 'payMonth'>, sup?: Pick<Supplier, 'name'> | null): string {
  return `${b.id}_${String(sup?.name ?? '').slice(0, 12)}_${b.payMonth}.docx`
}
