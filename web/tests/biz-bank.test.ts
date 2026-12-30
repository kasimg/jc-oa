// 退款候选分桶口径单测 (OPT-13, 借 SRC/biz/bank.js:507-540):
// 核心钉死 = 分桶后的结果与「两两比较」的朴素实现逐笔一致 —— 优化只许减少比较量, 不许改变判定。
import { describe, expect, it } from 'vitest'
import { refundPairs, type RefundFlow } from '@/biz/bank'

const f = (id: string, date: string, amount: number, payer: string, summary = 's'): RefundFlow => ({ id, date, amount, payer, summary })

/** 配对序列的稳定签名: 剔除对象 + 两笔日期 + 金额户名 */
const sig = (olderId: string, olderDate: string, newerDate: string, amount: number, payer: string): string =>
  `${olderId}|${olderDate}|${newerDate}|${amount}|${payer}`

/** 朴素 O(n²) 参照实现: 与抽取前的 data/banks.ts refundCandidates 内层逻辑逐字对应 */
function naive(flows: RefundFlow[]): string[] {
  const pool = flows.slice().sort((a, b) => (a.date < b.date ? -1 : 1))
  const used = new Set<string>()
  const out: string[] = []
  for (let i = 0; i < pool.length; i++) {
    const a = pool[i]!
    if (used.has(a.id)) continue
    for (let j = i + 1; j < pool.length; j++) {
      const b = pool[j]!
      if (used.has(b.id)) continue
      if (a.payer === b.payer && Math.abs(a.amount - b.amount) < 0.01 && a.date.slice(0, 7) !== b.date.slice(0, 7)) {
        out.push(sig(a.id, a.date, b.date, a.amount, a.payer))
        used.add(a.id)
        used.add(b.id)
        break
      }
    }
  }
  return out
}

const viaBuckets = (flows: RefundFlow[]): string[] =>
  refundPairs(flows).map((p) => sig(p.olderId, p.olderDate, p.newerDate, p.amount, p.payer))

describe('refundPairs 判定条件', () => {
  it('同户名 + 同金额 + 跨月 → 命中, 较早那笔是剔除对象', () => {
    const r = refundPairs([f('BF-2', '2026-04-10', 5000, '张三'), f('BF-1', '2026-02-10', 5000, '张三')])
    expect(r).toEqual([{ olderId: 'BF-1', olderSummary: 's', olderDate: '2026-02-10', newerSummary: 's', newerDate: '2026-04-10', amount: 5000, payer: '张三' }])
  })
  it('同月两笔同额是重复支出不算退款', () => {
    expect(refundPairs([f('a', '2026-04-01', 5000, '张三'), f('b', '2026-04-20', 5000, '张三')])).toEqual([])
  })
  it('户名不同 / 金额差 1 分以上都不配对', () => {
    expect(refundPairs([f('a', '2026-02-01', 5000, '张三'), f('b', '2026-04-01', 5000, '李四')])).toEqual([])
    expect(refundPairs([f('a', '2026-02-01', 5000, '张三'), f('b', '2026-04-01', 4990, '张三')])).toEqual([])
  })
  it('每笔只用一次: 三笔同额只有最早两笔成对', () => {
    expect(refundPairs([f('a', '2026-01-01', 9, 'X'), f('b', '2026-02-01', 9, 'X'), f('c', '2026-03-01', 9, 'X')]).map((p) => `${p.olderId}-${p.newerDate}`)).toEqual(['a-2026-02-01'])
  })
})

describe('分桶与朴素实现等价 (随机流池对拍)', () => {
  it('200 笔杂流: 配对序列完全一致', () => {
    const payers = ['张三', '李四', '王五', '赵六']
    const amounts = [100, 100, 250.5, 250.5, 3000, 3000.004, 7, 8]
    let seed = 20260926
    const rnd = (): number => (seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648
    const flows: RefundFlow[] = Array.from({ length: 200 }, (_, i) => f(
      `BF-${i}`,
      `202${1 + Math.floor(rnd() * 4)}-${String(1 + Math.floor(rnd() * 12)).padStart(2, '0')}-${String(1 + Math.floor(rnd() * 28)).padStart(2, '0')}`,
      amounts[Math.floor(rnd() * amounts.length)]!,
      payers[Math.floor(rnd() * payers.length)]!,
    ))
    expect(viaBuckets(flows)).toEqual(naive(flows))
    expect(viaBuckets(flows).length).toBeGreaterThan(0)
  })
})
