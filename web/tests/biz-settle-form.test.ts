// 发起 / 修改重提表单的规则层单测 —— F86 (diff-R13 §7 47–48)。
// 这些口径全住 src/biz/settle.ts：弹窗（结算管理与项目详情两处入口同一份）、真表单（F91）
// 与单测共用一副判据。「手改过的格子换结算周期不能被自动值冲掉」是这张表最要紧的一条，
// 散回 .vue 里就会长成两副口径 —— 一处保住一处不保。
import { describe, expect, it } from 'vitest'
import {
  autoAmount,
  defaultPayMonth,
  expandRows,
  projSettleLocked,
  resubmitMismatch,
  retimeRows,
  splitBatch,
  splitBatchNote,
  touchRow,
  type SettleCombo,
} from '@/biz/settle'
import type { SettleApply, SettleLine } from '@/data/settles'

function mkCombo(p: Partial<SettleCombo> = {}): SettleCombo {
  return {
    key: '内容审核|条', type: '内容审核', unit: '条', stage: '标注',
    ap: 0.8, done: 186000, monthDaily: 1000, monthSettled: 0, monthDone: 1000,
    noPrice: false, split: false, rangeText: '2026-07-01 ~ 2026-08-31', ...p,
  } as SettleCombo
}
function mkLine(p: Partial<SettleLine> = {}): SettleLine {
  return { type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.8, amount: 80, bonus: 0, note: '', ...p } as SettleLine
}

describe('autoAmount 结算金额格子', () => {
  it('数量 × 定价，两位小数收', () => {
    expect(autoAmount({ qty: '3', price: '2.5' })).toBe('7.5')
    expect(autoAmount({ qty: '3', price: '0.333' })).toBe('1')
  })
  it('任一侧空着或不为正 → 空串而不是 0：空着才显得住「自动计算」那个 placeholder', () => {
    expect(autoAmount({ qty: '3', price: '' })).toBe('')
    expect(autoAmount({ qty: '', price: '5' })).toBe('')
    expect(autoAmount({ qty: '0', price: '5' })).toBe('')
    expect(autoAmount({ qty: 'abc', price: '5' })).toBe('')
  })
})

describe('expandRows 全量展开（BR-STL-9 / BR-STL-10）', () => {
  it('新建：每一条可结算组合都列出来，数量默认取当月日报 − 已占，金额随之算好', () => {
    const rows = expandRows([mkCombo(), mkCombo({ key: '违规归类|条', type: '违规归类', stage: '质检', ap: 1.2, monthDone: 30 })])
    expect(rows.map((r) => r.key)).toEqual(['内容审核|条', '违规归类|条'])
    expect(rows[0]!.qty).toBe('1000')
    expect(rows[0]!.price).toBe('0.8')
    expect(rows[0]!.amount).toBe('800')
    expect(rows[1]!.qty).toBe('30')
    // 不结算的那条把数量留 0 即可 —— 组合不能让人挑（挑就会漏），也不能让人敲（敲就三种写法）
    expect(rows.filter((r) => r.type).length).toBe(2)
  })
  it('新建：该期没有生效价的组合留空（价未定，不是 0），placeholder 判据落在行上的 ap', () => {
    const rows = expandRows([mkCombo({ ap: null, noPrice: true })])
    expect(rows[0]!.price).toBe('')
    expect(rows[0]!.amount).toBe('')
    expect(rows[0]!.ap).toBeNull()
  })
  it('重提：照旧用单子上原来的数 —— 那是审批人已经看过的数，不能悄悄换成日报的新值', () => {
    const rows = expandRows([mkCombo({ monthDone: 9999 })], [mkLine({ qty: 120, price: 0.8, amount: 96 })])
    expect(rows[0]!.qty).toBe('120')
    expect(rows[0]!.amount).toBe('96')
  })
  it('重提：单子上那格是空的（当时价未定）→ 回落当期带出价，但不算人手改过', () => {
    const rows = expandRows([mkCombo({ ap: 0.9 })], [mkLine({ price: '', amount: '' })])
    expect(rows[0]!.price).toBe('0.9')
    expect(rows[0]!.priceTouched).toBeFalsy()
  })
  it('重提：上一轮 PM 手改过的定价/金额，换结算周期也不许被自动值冲掉', () => {
    const rows = expandRows(
      [mkCombo({ ap: 0.8 })],
      [mkLine({ price: 0.85, amount: 999, amountEdited: true })],
    )
    expect(rows[0]!.priceTouched).toBe(true)
    expect(rows[0]!.manual).toBe(true)
  })
  it('重提：系数 100（全额）在格子里留空，别的值原样带出', () => {
    expect(expandRows([mkCombo()], [mkLine({ coef: 100 })])[0]!.coef).toBe('')
    expect(expandRows([mkCombo()], [mkLine({ coef: 80 })])[0]!.coef).toBe('80')
  })
})

describe('retimeRows 换结算周期就地换价', () => {
  it('新建：定价按新月份重取、数量换成新月份的日报量、金额跟着重算', () => {
    const rows = expandRows([mkCombo({ ap: 0.8, monthDone: 1000 })])
    const next = retimeRows(rows, [mkCombo({ ap: 0.9, monthDone: 1200 })])
    expect(next[0]!.price).toBe('0.9')
    expect(next[0]!.qty).toBe('1200')
    expect(next[0]!.amount).toBe('1080')
  })
  it('手改过的三枚格子各自保住：数量 / 定价 / 金额', () => {
    const combos = [mkCombo({ ap: 0.8, monthDone: 1000 })]
    const nextCombos = [mkCombo({ ap: 0.9, monthDone: 1200 })]
    let rows = retimeRows([touchRow(expandRows(combos)[0]!, 'qty', '12')], nextCombos)
    expect(rows[0]!.qty).toBe('12')
    rows = retimeRows([touchRow(rows[0]!, 'price', '0.85')], nextCombos)
    expect(rows[0]!.price).toBe('0.85')
    rows = retimeRows([touchRow(rows[0]!, 'amount', '777')], nextCombos)
    expect(rows[0]!.amount).toBe('777')
    // 金额一旦手填过，后面再怎么改数量都不回来
    expect(retimeRows([{ ...rows[0]!, qty: '1' }], [mkCombo({ ap: 0.9, monthDone: 5 })])[0]!.amount).toBe('777')
  })
  it('重提态：数量一律不动（编辑中不能把核过的量换成日报新值），价仍跟着新月份走', () => {
    const rows = expandRows([mkCombo({ ap: 0.8, monthDone: 1000 })], [mkLine({ qty: 120, price: 0.8, amount: 96 })])
    const next = retimeRows(rows, [mkCombo({ ap: 0.9, monthDone: 9999 })], { editing: true })
    expect(next[0]!.qty).toBe('120')
    expect(next[0]!.price).toBe('0.9')
    expect(next[0]!.amount).toBe('108')
  })
  it('按位对组合：同类型同单位、环节不同的两行不会都落到第一条（那样第二行会被换成第一行的量、合计翻倍）', () => {
    const combos = [mkCombo({ key: '内容审核|条', stage: '标注', monthDone: 10 }), mkCombo({ key: '内容审核|条', stage: '质检', monthDone: 20 })]
    const rows = expandRows(combos)
    expect(rows.map((r) => r.qty)).toEqual(['10', '20'])
    const next = retimeRows(rows, combos)
    expect(next.map((r) => [r.stage, r.qty])).toEqual([['标注', '10'], ['质检', '20']])
  })
  it('组合里已经没有这一行（该期条目被删）→ 原样留着，让「对不上」那句话去挡而不是静默抹掉', () => {
    const rows = expandRows([mkCombo()])
    expect(retimeRows(rows, [])[0]).toEqual(rows[0])
  })
})

describe('touchRow 手改标记', () => {
  it('改数量打标并顺手重算金额；改金额打 manual 且之后不再自动重算', () => {
    const r = expandRows([mkCombo({ ap: 2, monthDone: 1000 })])[0]!
    const q = touchRow(r, 'qty', '5')
    expect(q.qtyTouched).toBe(true)
    expect(q.amount).toBe('10')
    const m = touchRow(q, 'amount', '9')
    expect(m.manual).toBe(true)
    expect(touchRow(m, 'price', '3').amount).toBe('9')
  })
  it('定价改动打 priceTouched（换结算周期时这一格不再被带出价覆盖）', () => {
    expect(touchRow(expandRows([mkCombo()])[0]!, 'price', '0.7').priceTouched).toBe(true)
  })
})

describe('defaultPayMonth 付款月份缺省', () => {
  it('缺省取当月；结算周期在未来则不能早于它', () => {
    expect(defaultPayMonth('2026-05', '2026-09-29')).toBe('2026-09')
    expect(defaultPayMonth('2026-12', '2026-09-29')).toBe('2026-12')
    expect(defaultPayMonth('', '2026-09-29')).toBe('2026-09')
  })
})

describe('splitBatchNote 付款日预显（BR-STL-16）', () => {
  it('付款月份没填就不预显（空格子比一句「付款日：」更诚实）', () => {
    expect(splitBatchNote('月中月末各半', '', '2026-09-29')).toBe('')
    expect(splitBatchNote('月中月末各半', '2026/09', '2026-09-29')).toBe('')
  })
  it('预显与成单走同一份 splitBatch：金额对文案没有影响', () => {
    const pm = '2026-11'
    expect(splitBatchNote('月末全付', pm, '2026-09-29')).toBe('月末全付（2026-11-30）')
    expect(splitBatchNote('月中月末各半', pm, '2026-09-29')).toBe('月中月末各半 · 月中批 2026-11-15 · 月末批 2026-11-30')
    expect(splitBatchNote('月中（15日）全付', pm, '2026-09-29')).toBe(splitBatch(9_999_999, '月中（15日）全付', pm, '2026-09-29').note)
  })
  it('付款月 15 号已过 → 那一半并入月末批，这句话当场说给 PM 看', () => {
    expect(splitBatchNote('月中月末各半', '2026-09', '2026-09-20')).toContain('并入月末批')
  })
})

describe('projSettleLocked 项目下拉（BR-STL-11）', () => {
  it('已终止 / 已收款（钱收齐=已完结）挡新发起；在途与正常终态放行', () => {
    expect(projSettleLocked({ state: '已终止' })).toBe(true)
    expect(projSettleLocked({ state: '已收款' })).toBe(true)
    for (const s of ['执行中', '试标中', '已验收', '已对账', '已开票']) {
      expect(projSettleLocked({ state: s }), s).toBe(false)
    }
    expect(projSettleLocked(null)).toBe(false)
    expect(projSettleLocked(undefined)).toBe(false)
  })
})

describe('resubmitMismatch 重提对不上必须显式挡住', () => {
  const exist = { id: 'SA-X', proj: 'P1', sup: 'S001', lines: [mkLine()] } as SettleApply
  const combos = [mkCombo()]
  it('供应商与组合都对得上 → 空串（不挡正常的重提）', () => {
    expect(resubmitMismatch(exist, [{ sup: 'S001' }], combos, '成都云标')).toBe('')
  })
  it('原供应商已不在本项目里：说得出是谁，并让人去项目详情补', () => {
    const msg = resubmitMismatch(exist, [{ sup: 'S002' }], combos, '成都云标')
    expect(msg).toContain('原供应商「成都云标」已不在本项目的供应商列表里')
    expect(msg).toContain('无法在此修改重提')
  })
  it('原明细的某个组合已被删：点名是哪一条，不默默换成别的组合', () => {
    const msg = resubmitMismatch(exist, [{ sup: 'S001' }], [mkCombo({ key: '别的|条', type: '别的' })], '成都云标')
    expect(msg).toContain('「内容审核 · 条」')
    expect(msg).toContain('不能直接重提')
  })
  it('新建态（没有 exist）不判', () => {
    expect(resubmitMismatch(null, [], [], '')).toBe('')
  })
})
