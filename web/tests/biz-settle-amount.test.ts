// 结算金额口径层单测 (OPT-13): 求和/在途判定都在 @/biz/settle, 数据由调用方传。
// 0924-01 (diff-R13 §4 F78) 删掉「付款许可/齐套检查」整条模型后, 这里只留金额与在途口径;
// 成单分组/拆批/各环节动作计划的原测在 tests/biz-settle-bill-plan.test.ts
// 0924-2 第 8 条 (F79) 加系数: 最终金额 = Σ(结算金额 × 系数% + 奖惩), 本文件同时钉住
// 「同一张单在看板/详情/月报/结算单四处是同一个数」—— 金额是本域最硬口径, 漏一处就是两个页面两个数。
import { describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API → 数组真轨初始空 (L23); 本文件测「种子形状/现算吃种子」,
// mock 轨语义, 须显式 stub (assets-wiring L21 先例)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  applyBonus,
  applyNetAmount,
  applyQty,
  applyScaled,
  applyTotal,
  coefBad,
  isPending,
  lineCoef,
  lineEff,
  lineScaled,
  lineTotal,
  linesTotal,
} from '@/biz/settle'
import type { SettleApply, SettleLine } from '@/data/settles'

const line = (over: Partial<SettleLine>): SettleLine => ({
  type: '标注', unit: '条', stage: '', qty: 0, price: '', amount: 0, bonus: 0, note: '', ...over,
})
const ap = (id: string, sup: string, month: string, state: string, lines: SettleLine[]): SettleApply =>
  ({ id, sup, month, state, pm: '沈枭雄', lines } as SettleApply)

describe('lineEff / applyTotal 明细行金额', () => {
  it('amount 为空串才按 qty × price 现算', () => {
    expect(lineEff(line({ qty: 10, price: 2, amount: '' }))).toBe(20)
    expect(lineEff(line({ qty: 10, price: 2, amount: 15 }))).toBe(15)
  })
  it('amount 与 price 双空 → 0 而不是 NaN', () => {
    expect(lineEff(line({ qty: 10, price: '', amount: '' }))).toBe(0)
  })
  it('合计 = Σ(有效金额 + 奖惩), 罚为负数 (系数缺省 = 100 不改旧口径)', () => {
    const a = ap('A1', 'S001', '2026-08', '已结算', [line({ qty: 2, price: 5, amount: '' }), line({ qty: 1, price: 1, amount: 100, bonus: -30 })])
    expect(applyQty(a)).toBe(3)
    expect(applyBonus(a)).toBe(-30)
    expect(applyTotal(a)).toBe(10 + 70)
  })
})

describe('coef 系数 (0924-2 第 8 条)', () => {
  it('缺省 / 空串 / null 都按 100 = 全额；按 0 会把整行抹掉所以不能当缺省', () => {
    expect(lineCoef(line({}))).toBe(100)
    expect(lineCoef(line({ coef: '' }))).toBe(100)
    expect(lineCoef(line({ coef: undefined }))).toBe(100)
    expect(lineCoef(null)).toBe(100)
    expect(lineCoef(line({ coef: 0 }))).toBe(0)
    expect(lineCoef({ coef: 'abc' as unknown as number })).toBe(100)
  })
  it('乘过系数逐行取整到分，合计才和明细表里看到的数一致', () => {
    expect(lineScaled(line({ amount: 50400, coef: 80 }))).toBe(40320)
    expect(lineScaled(line({ amount: 55200, coef: 95 }))).toBe(52440)
    expect(lineScaled(line({ amount: 33, coef: 33 }))).toBe(10.89)
    expect(lineScaled(line({ amount: 33 }))).toBe(33)
  })
  it('小计 = 结算金额 × 系数% + 奖惩（奖惩不打折，在系数之后）', () => {
    expect(lineTotal(line({ amount: 50400, coef: 80, bonus: -400 }))).toBe(40320 - 400)
    expect(lineTotal(line({ amount: 100, coef: 50, bonus: 30 }))).toBe(80)
    expect(lineTotal(line({ qty: 10, price: 2, amount: '', coef: 50 }))).toBe(10)
  })
  it('coefBad 只收 0~100，空 = 未填不算错', () => {
    expect(coefBad('')).toBe(false)
    expect(coefBad(undefined)).toBe(false)
    expect(coefBad(0)).toBe(false)
    expect(coefBad(100)).toBe(false)
    expect(coefBad(100.1)).toBe(true)
    expect(coefBad(-1)).toBe(true)
    expect(coefBad('abc' as unknown as number)).toBe(true)
  })
  it('四格分列：结算金额 / × 后 / 奖惩 / 最终金额', () => {
    const a = ap('A2', 'S001', '2026-09', '已结算', [
      line({ amount: 1000, coef: 90, bonus: 50 }),
      line({ amount: 500, coef: '', bonus: -100 }),
    ])
    expect(applyNetAmount(a)).toBe(1500)
    expect(applyScaled(a)).toBe(900 + 500)
    expect(applyBonus(a)).toBe(-50)
    expect(applyTotal(a)).toBe(900 + 500 - 50)
    expect(linesTotal(a.lines)).toBe(applyTotal(a))
  })
})

describe('同一张单在看板/详情/月报/结算单四处一个数', () => {
  it('详情弹窗那一格 = Σ 明细小计（弹窗自算 sumAmount+sumBonus 的旧写法不再成立）', async () => {
    const { SETTLE_APPLIES } = await import('@/data/settles')
    for (const a of SETTLE_APPLIES) {
      const asLines = a.lines.reduce((s, l) => s + lineTotal(l), 0)
      expect(asLines, `${a.id} 明细小计与申请合计对不上`).toBe(applyTotal(a))
      expect(applyScaled(a) + applyBonus(a)).toBe(applyTotal(a))
    }
  })
  it('种子演示档里确实有非 100 系数的档，且乘过系数后不等于旧口径', async () => {
    const { SETTLE_APPLIES } = await import('@/data/settles')
    const coefed = SETTLE_APPLIES.filter((a) => a.lines.some((l) => lineCoef(l) !== 100))
    expect(coefed.length).toBeGreaterThan(0)
    for (const a of coefed) {
      const raw = a.lines.reduce((s, l) => s + lineEff(l) + l.bonus, 0)
      expect(applyTotal(a)).not.toBe(raw)
    }
  })
  it('结算单单据行 = 挂进来的申请合计（单据行小计与账单金额同源，种子档系数都是 100 故应严格相等）', async () => {
    const mod = await import('@/data/settles')
    const { SETTLE_APPLIES, SETTLE_BILLS } = mod
    for (const b of SETTLE_BILLS) {
      if (!b.applies.length) continue
      const rows = b.applies.flatMap((id) => SETTLE_APPLIES.find((a) => a.id === id)?.lines ?? [])
      expect(linesTotal(rows), `${b.id} 单据行小计与账单金额对不上`).toBeCloseTo(b.amount, 2)
    }
  })
})

describe('isPending 待处理', () => {
  it('已结算/已回退之外都算在途 (含草稿)', () => {
    expect(isPending({ state: '草稿' } as SettleApply)).toBe(true)
    expect(isPending({ state: '待财务审批' } as SettleApply)).toBe(true)
    expect(isPending({ state: '已结算' } as SettleApply)).toBe(false)
    expect(isPending({ state: '已回退' } as SettleApply)).toBe(false)
  })
})
