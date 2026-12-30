// 可结算计价组合（发起 / 修改重提弹窗的明细行来源）—— F86 (diff-R13 §7 47)。
// settleCombos 住在数据层（要读 PROJECTS 与 SETTLE_APPLIES 两份单源），这里钉的是
// 「取价按结算周期月落区间」「已占量按组合行 id 扣、重提不扣自己」「无区间 = 长期有效而不是无价格」三条。
// 组合行 id（ProjItem.comboId, V297 三层模型）是组合的主键：同一 type|unit 下的两个组合行是两个组合，
// 不互相合并、也不互相扣已占量；历史投影行 / 未回填的老单行缺 comboId 时回退旧口径。
import { describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PROJECTS, type ProjItem } from '@/data/projects'
import { occupiedQty, SETTLE_APPLIES, settleCombos, type SettleApply, type SettleLine } from '@/data/settles'

const P = 'PRJ-D101'
const S = 'S001'
const MONTH = '2026-07'
/** 干净月份：PRJ-D101×S001 在该月没有种子申请，夹具量不被旧行干扰 */
const CLEAN = '2026-10'

function snap<T>(rows: T[]): T[] {
  return JSON.parse(JSON.stringify(rows))
}
function restore<T>(rows: T[], s: T[]): void {
  rows.splice(0, rows.length, ...s)
}
/** 该供应商在项目里的条目行（组合行 id 挂在这上面） */
function partyItems(): ProjItem[] {
  return PROJECTS.find((p) => p.id === P)!.parties.find((q) => q.sup === S)!.items
}
/** 夹具申请行: 只填已占量口径要看的列 */
function mkApply(id: string, state: string, lines: SettleLine[]): SettleApply {
  return {
    id, at: '', pm: '', sup: S, proj: P, month: CLEAN, payMonth: CLEAN,
    payer: '镇江嘉创', way: '月末全付', state, ver: 1, note: '', steps: [], lines,
  }
}
/** 夹具明细行: qty 是唯一关心的列 */
function mkLine(qty: number, p: Partial<SettleLine> = {}): SettleLine {
  return { type: '内容审核', unit: '条', stage: '标注', qty, price: 0.8, amount: 0, bonus: 0, note: '', ...p }
}

describe('settleCombos 组合来源与形状（BR-STL-9）', () => {
  it('该供应商每一条计价条目都列出来；key 认组合行 id，历史投影行缺键回退旧三键 type|unit|stage', () => {
    const rows = settleCombos(P, S, MONTH)
    expect(rows.map((c) => c.key)).toEqual(['内容审核|条|标注'])
    expect(rows[0]).toMatchObject({ comboId: '', type: '内容审核', unit: '条', stage: '标注' })
  })
  it('项目或供应商对不上就是空表（宁可不给行，也不给一行来路不明的组合）', () => {
    expect(settleCombos(P, 'S999', MONTH)).toEqual([])
    expect(settleCombos('PRJ-NOPE', S, MONTH)).toEqual([])
  })
})

describe('settleCombos 取价（按结算周期月落区间，不是今天的价）', () => {
  it('同一档位内：2026-07 带出 0.8，2026-09 起调价带出 0.9，并说清是哪一档', () => {
    expect(settleCombos(P, S, '2026-07')[0]).toMatchObject({ ap: 0.8, noPrice: false, split: false })
    expect(settleCombos(P, S, '2026-09')[0]).toMatchObject({ ap: 0.9, noPrice: false, rangeText: '2026-09-01 ~ 2099-12-31' })
  })
  it('该期没有任何区间覆盖 → 无价（null 而不是 0）并标 noPrice，让弹窗去说那句红字', () => {
    expect(settleCombos(P, S, '2026-06')[0]).toMatchObject({ ap: null, noPrice: true })
  })
  it('周期没填（门户那侧只要类型与单位）也不假装命中：noPrice 不判，价按当期取', () => {
    const c = settleCombos(P, S, '')[0]
    expect(c?.noPrice).toBe(false)
    expect(c?.ap).toBeNull()
    expect(c?.monthDaily).toBe(0)
  })
  it('没有区间列的 legacy 条目按长期有效读（有 flat 价就有价，不许判成「无生效价格区间」）', () => {
    const rows = settleCombos('PRJ-D102', 'S002', '2026-09')
    expect(rows[0]).toMatchObject({ key: '直播切片|段|标注', ap: 2.5, noPrice: false })
    expect(rows[0]?.rangeText).toBe('1970-01-01 ~ 2099-12-31')
  })
})

describe('settleCombos 已占量（默认结算数量 = 当月日报 − 已结 / 在途已占）', () => {
  it('同月已结算 / 在途的申请占掉的量要扣掉，草稿与已回退不占；历史行缺 comboId 按 type|unit 回退', () => {
    // 种子：SA-2607-001 (已结算, 186000) 占在 内容审核|条 上；SA-2612-013 (待商务审批, 1000) 是在途
    // 两边都没有 comboId（历史行）→ 按旧口径 type|unit 认
    const legacy = { comboId: '', type: '内容审核', unit: '条' }
    expect(occupiedQty(P, S, '2026-07', legacy)).toBe(186000)
    expect(occupiedQty(P, S, '2026-12', legacy)).toBe(1000)
    const c = settleCombos(P, S, '2026-07')[0]!
    expect(c.monthSettled).toBe(186000)
    expect(c.monthDone).toBe(Math.max(0, c.monthDaily - 186000))
    expect(occupiedQty(P, S, '2026-08', legacy)).toBe(0)
  })
  it('重提时排除正在改的那一张自己（否则默认量会把自己上一轮的量也算成别人占的）', () => {
    const legacy = { comboId: '', type: '内容审核', unit: '条' }
    expect(occupiedQty(P, S, '2026-07', legacy, 'SA-2607-001')).toBe(0)
    expect(settleCombos(P, S, '2026-07', 'SA-2607-001')[0]?.monthSettled).toBe(0)
  })
})

describe('已占量按组合行 id 扣（V297 三层模型）', () => {
  it('已占量按 comboId 认：同一 type|unit 的不同组合行互不扣、互不合并；重提只排除自己那一张', () => {
    const keepA = snap(SETTLE_APPLIES)
    const keepI = snap(partyItems())
    try {
      SETTLE_APPLIES.unshift(
        // 同一 type|unit 的两个组合行各挂一张单: 7001 已结算 300、7002 在途 70
        mkApply('SA-T-901', '已结算', [mkLine(300, { comboId: '7001' })]),
        mkApply('SA-T-902', '待商务审批', [mkLine(70, { comboId: '7002', stage: '质检' })]),
        mkApply('SA-T-903', '草稿', [mkLine(999, { comboId: '7001' })]),
      )
      expect(occupiedQty(P, S, CLEAN, { comboId: '7001', type: '内容审核', unit: '条' })).toBe(300)
      expect(occupiedQty(P, S, CLEAN, { comboId: '7002', type: '内容审核', unit: '条' })).toBe(70)
      expect(occupiedQty(P, S, CLEAN, { comboId: '7001', type: '内容审核', unit: '条' }, 'SA-T-901')).toBe(0)
      expect(occupiedQty(P, S, CLEAN, { comboId: '7002', type: '内容审核', unit: '条' }, 'SA-T-902')).toBe(0)
      // 两个组合行挂上 item 后各自成行、各扣各的（旧口径下会并成一行，第二行被吃掉）
      const items = partyItems()
      items[0].comboId = '7001'
      items.push({ ...items[0], comboId: '7002', stage: '质检' })
      const rows = settleCombos(P, S, CLEAN)
      expect(rows.map((c) => c.key)).toEqual(['7001', '7002'])
      expect(rows.map((c) => c.monthSettled)).toEqual([300, 70])
    } finally {
      restore(SETTLE_APPLIES, keepA)
      restore(partyItems(), keepI)
    }
  })
  it('历史行（缺 comboId 的老单明细）回退 type|unit：有 comboId 的组合照样认得出它占的量', () => {
    const keepA = snap(SETTLE_APPLIES)
    const keepI = snap(partyItems())
    try {
      SETTLE_APPLIES.unshift(mkApply('SA-T-911', '已结算', [mkLine(120)])) // 老单: 行上没有 comboId
      expect(occupiedQty(P, S, CLEAN, { comboId: '7001', type: '内容审核', unit: '条' })).toBe(120)
      const items = partyItems()
      items[0].comboId = '7001'
      expect(settleCombos(P, S, CLEAN)[0]).toMatchObject({ key: '7001', monthSettled: 120 })
    } finally {
      restore(SETTLE_APPLIES, keepA)
      restore(partyItems(), keepI)
    }
  })
})

describe('settleCombos 参考价优先级与停用候选 (ticket 03)', () => {
  it('供应商当期适用区间价优先, 其次项目执行参考价, 均无留空; 停用项不出候选', () => {
    const id = 'PRJ-REF-1'
    const sup = 'S-REF'
    const proj = {
      id, name: '参考价项目', pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['林川'], state: '执行中',
      customer: 'C101', started: '2026-12-01', deadline: '', accuracy: '', createdAt: '2026-12-01 10:00',
      tags: [], insiders: 0, stages: ['标注'], customerStageIds: ['1'], customerStageNames: ['标+检'],
      pricing: [], logs: [], daily: [],
      pricingRows: [{
        id: 'CP-R', customerPricingId: 'CP-R', customerStageId: '1', customerStageName: '标+检',
        type: '内容审核', unit: '条', queue: null, remark: null, ar: 10, est: 10, people: 1,
        keyLocked: false, keyLockReasons: [], deleteLocked: false, deleteLockReasons: [],
        disabled: false, available: true,
        stages: [{ stage: '标注', details: [
          { id: 'c1', comboId: 'c1', customerPricingId: 'CP-R', stage: '标注', type: '内容审核', unit: '条', ap: 6, done: 0, disabled: false, available: true },
          { id: 'c2', comboId: 'c2', customerPricingId: 'CP-R', stage: '标注', type: '内容审核', unit: '条', ap: 6, done: 0, disabled: false, available: true },
          { id: 'c3', comboId: 'c3', customerPricingId: 'CP-R', stage: '标注', type: '文本情感', unit: '张', ap: null, done: 0, disabled: true, available: false },
        ] }],
      }],
      parties: [{
        sup, items: [
          { comboId: 'c1', type: '内容审核', unit: '条', stage: '标注', ap: null, done: 0 },
          { comboId: 'c2', type: '内容审核', unit: '条', stage: '标注', ap: 3, done: 0, ranges: [{ ap: 3, ar: null, from: '2026-12-01', to: '2099-12-31' }] },
          { comboId: 'c3', type: '文本情感', unit: '张', stage: '标注', ap: 4, done: 0 },
        ],
      }],
    }
    PROJECTS.push(proj as never)
    try {
      const rows = settleCombos(id, sup, '2026-12')
      expect(rows.map((c) => c.comboId)).toEqual(['c1', 'c2'])
      expect(rows[0]).toMatchObject({ ap: 6, rangeText: '项目执行参考价' })
      expect(rows[1]).toMatchObject({ ap: 3, rangeText: '2026-12-01 ~ 2099-12-31' })
    } finally {
      const i = PROJECTS.findIndex((p) => p.id === id)
      if (i >= 0) PROJECTS.splice(i, 1)
    }
  })
})
