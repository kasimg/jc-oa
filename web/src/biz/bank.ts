// 银行流水口径层 —— 借鉴 SRC/web/src/biz/bank.js:507-540 的「金额分桶」(OPT-13)。
//
// 退款候选原来是「待核销支出两两配对」的 O(n²)。分桶后只在同额桶(含相邻 1 分)内比较,
// 比较量从 n² 降到 Σ 桶² —— SRC 的那句注释同样适用于本仓: 核销池只会越长越长,
// 每次打开解析弹窗都要重跑一遍, 平方级的那份迟早变成点下去的那一下卡顿。
// 避坑(分析 §2 S1): 这里只**认候选**, 不改流水状态; 「已剔除」仍只存在流水行上 (data/banks.ts excludeRefund)。
// 纯函数: 流水由调用方传进来, 不读 reactive, 因此全局可测 (tests/biz-bank.test.ts 钉死等价性)。

/** 分桶只看这几个字段, 故用结构化类型而不 import data/banks.ts 的 BankFlow (免数据层↔口径层反向依赖) */
export interface RefundFlow {
  id: string
  date: string
  summary: string
  payer: string
  amount: number
}

/** 一笔疑似退款: 较早那笔是确认后剔除的对象 */
interface RefundPair {
  olderId: string
  olderSummary: string
  olderDate: string
  newerSummary: string
  newerDate: string
  amount: number
  payer: string
}

/** 金额桶键: 以「分」为粒度。|a-b| < 0.01 成立时两笔的分数差至多 1, 所以查桶只需看 c-1, c, c+1 */
function centsKey(amount: number): number {
  return Math.round(amount * 100)
}

/** 疑似退款配对: 同对方户名 + 同金额 + 跨月, 按交易日升序贪心(每笔只用一次)。
 *  与分桶前的两两扫一致 —— 桶只缩小候选集, 判定谓词和取「较早未用那笔」的顺序都不变。 */
export function refundPairs(flows: RefundFlow[]): RefundPair[] {
  const pool = flows.slice().sort((a, b) => (a.date < b.date ? -1 : 1))
  const idx = new Map(pool.map((f, i) => [f.id, i]))
  const buckets = new Map<number, RefundFlow[]>()
  for (const f of pool) {
    const k = centsKey(f.amount)
    const arr = buckets.get(k)
    if (arr) arr.push(f)
    else buckets.set(k, [f])
  }
  const used = new Set<string>()
  const out: RefundPair[] = []
  pool.forEach((a, i) => {
    if (used.has(a.id)) return
    const c = centsKey(a.amount)
    let best = -1
    for (const dk of [c - 1, c, c + 1]) {
      for (const x of buckets.get(dk) ?? []) {
        const j = idx.get(x.id)
        if (j === undefined || j <= i || used.has(x.id) || !refundMatch(a, x)) continue
        if (best < 0 || j < best) best = j
      }
    }
    if (best < 0) return
    const b = pool[best]
    if (!b) return
    used.add(a.id)
    used.add(b.id)
    out.push({ olderId: a.id, olderSummary: a.summary, olderDate: a.date, newerSummary: b.summary, newerDate: b.date, amount: a.amount, payer: a.payer })
  })
  return out
}

/** 成对条件: 户名一致 + 金额一致(分以下容差) + 不同月(同月内两笔同额是重复支出, 不是退款) */
function refundMatch(a: RefundFlow, b: RefundFlow): boolean {
  return a.payer === b.payer && Math.abs(a.amount - b.amount) < 0.01 && a.date.slice(0, 7) !== b.date.slice(0, 7)
}

/** 对账时限 (天): 未归类池压过这个天数、或单据打款后超这个天数没核销上, 都算拖过了头
 *  (SRC biz/bank.js RECON_DAYS; 2026-10 自 data/banks 上提 —— 口径常量归 biz, data 侧告警消费它) */
export const RECON_DAYS = 30

/** 银行流水状态机 (待确认=导入批未落表 → 已落表 → 待核销 → 已核销; 已剔除=清洗掉的重复/退款) ——
 *  词面收编 C2 生成链 (state-texts.gen.ts), re-export 保原名, 比较一律引键, 不散字面量 (Q25 二期) */
