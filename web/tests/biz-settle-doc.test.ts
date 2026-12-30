// 结算单出单件（diff-R13 §4 34, F83 → 2026-11-25 服务端 .docx）：单据行合并口径与下载文件名。
// 界面上的单据行讲过程（全量、含数量 0 的行），出单件讲结论：同「项目 × 类型 × 单位 × 单价 × 系数」并成一行、
// 数量 0 不进单。抽屉与出单共用 billDocRows，所以这里钉的是两处共同的判据。
import { describe, expect, it, vi } from 'vitest'
// 落库段与种子都是 mock 轨语义: 缺省(未设置 VITE_API_DOMAINS)=全实 API, 须显式 stub 'mock'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { billContact, billDocName, billDocRows } from '@/biz/settle'
import { SETTLE_APPLIES, SETTLE_BILLS, supOf } from '@/data/settles'
import type { SettleApply, SettleBill, SettleLine } from '@/data/settles'

vi.stubGlobal('localStorage', {
  getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
  setItem: () => undefined,
  removeItem: () => undefined,
})

function mkLine(p: Partial<SettleLine>): SettleLine {
  return { type: '图像标注', unit: '张', stage: '标注', qty: 100, price: 2, amount: 200, bonus: 0, note: '', ...p }
}
function mkApply(p: Partial<SettleApply> & { id: string, lines: SettleLine[] }): SettleApply {
  return {
    at: '2026-08-01 10:00', pm: '张云', sup: 'S001', proj: 'PRJ-D101', month: '2026-07',
    payMonth: '2026-08', payer: '镇江嘉创', way: '月中月末各半', state: '已结算', ver: 1, note: '', steps: [],
    ...p,
  } as SettleApply
}
function mkBill(p: Partial<SettleBill>): SettleBill {
  return {
    id: 'SB-T-001', sup: 'S001', payer: '镇江嘉创', month: '2026-07', payMonth: '2026-08',
    amount: 1000, bonus: 0, state: '待财务审批', mid: 500, end: 500, bank: '工行', acct: '6222',
    applies: ['SA-T-001'], released: [], genAt: '2026-08-02', genBy: '张云', batchNote: '', payNote: '',
    payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-07'], supplement: false,
    ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [],
    ...p,
  } as SettleBill
}
/** 本仓的 project id → 名字：测试里就取掉前缀，够区分「同项目/跨项目」 */
const nameOf = (id: string): string => id.replace('PRJ-', '')

describe('billDocRows 出单合并', () => {
  it('同「项目 × 类型 × 单位 × 单价」并成一行，数量·结算金额·奖惩各自累加', () => {
    const b = mkBill({})
    const applies = [mkApply({
      id: 'SA-T-001',
      lines: [mkLine({ qty: 100, price: 2, amount: 200 }), mkLine({ qty: 50, price: 2, amount: 100, bonus: -30 })],
    })]
    const rows = billDocRows(b, applies, nameOf)
    expect(rows).toHaveLength(1)
    expect(rows[0]).toMatchObject({ proj: 'D101', type: '图像标注', unit: '张', price: 2, coef: 100, qty: 150, amount: 300, bonus: -30 })
    expect(rows[0].total).toBeCloseTo(270, 2)
  })

  it('单价不同不并、系数不同不并（并了之后「结算金额 × 系数」说不清是哪个系数）', () => {
    const b = mkBill({})
    const applies = [mkApply({
      id: 'SA-T-001',
      lines: [
        mkLine({ qty: 10, price: 2, amount: 20 }),
        mkLine({ qty: 10, price: 3, amount: 30 }),
        mkLine({ qty: 10, price: 2, amount: 20, coef: 80 }),
      ],
    })]
    const rows = billDocRows(b, applies, nameOf)
    expect(rows).toHaveLength(3)
    expect(rows.map((r) => `${r.price}/${r.coef}`)).toEqual(['2/100', '3/100', '2/80'])
    expect(rows[2].scaled).toBeCloseTo(16, 2)
  })

  it('跨项目的同类型同价不并（单据行第一列要落到具体项目上）', () => {
    const b = mkBill({ applies: ['SA-T-001', 'SA-T-002'] })
    const applies = [
      mkApply({ id: 'SA-T-001', proj: 'PRJ-D101', lines: [mkLine({})] }),
      mkApply({ id: 'SA-T-002', proj: 'PRJ-D102', lines: [mkLine({})] }),
    ]
    expect(billDocRows(b, applies, nameOf).map((r) => r.proj)).toEqual(['D101', 'D102'])
  })

  it('数量 0 的行不进单：「数量 0、金额 0、罚 500」在盖章件上读不通', () => {
    const b = mkBill({})
    const applies = [mkApply({
      id: 'SA-T-001',
      lines: [mkLine({ qty: 0, price: 2, amount: 0, bonus: -500 }), mkLine({ qty: 10, price: 2, amount: 20 })],
    })]
    const rows = billDocRows(b, applies, nameOf)
    expect(rows).toHaveLength(1)
    expect(rows[0].qty).toBe(10)
    expect(rows[0].bonus).toBe(0)
  })

  it('定价未填（本仓「待定」形态）记 null，两行待定并成一行 —— SRC 没有这一格，它把空价当 0', () => {
    const b = mkBill({})
    const applies = [mkApply({
      id: 'SA-T-001',
      lines: [mkLine({ qty: 10, price: '', amount: 88 }), mkLine({ qty: 5, price: '', amount: 44 })],
    })]
    const rows = billDocRows(b, applies, nameOf)
    expect(rows).toHaveLength(1)
    expect(rows[0].price).toBeNull()
    expect(rows[0].amount).toBeCloseTo(132, 2)
  })

  it('「金额按双方约定调整」只在手改金额真对不上 数量×定价 时出；有奖惩但没改价不出', () => {
    const b = mkBill({})
    const applies = [mkApply({
      id: 'SA-T-001',
      lines: [
        mkLine({ qty: 10, price: 2, amount: 35, amountEdited: true }),
        mkLine({ qty: 20, price: 5, amount: 100, amountEdited: true }),
        mkLine({ type: '文本清洗', unit: '条', qty: 8, price: 1, amount: 8, bonus: -200 }),
      ],
    })]
    const rows = billDocRows(b, applies, nameOf)
    expect(rows[0].note).toBe('金额按双方约定调整')
    expect(rows[1].note).toBe('')
    expect(rows[2].note).toBe('')
  })

  it('队列 / 计价备注 / 项目环节不同不并（V307 方案 B），并成行时带出这两字段', () => {
    const b = mkBill({})
    const applies = [mkApply({
      id: 'SA-T-001',
      lines: [
        mkLine({ qty: 10, price: 2, amount: 20, stage: '标注', queue: 'Q-01', pricingRemark: '含返工' }),
        mkLine({ qty: 10, price: 2, amount: 20, stage: '标注', queue: 'Q-01', pricingRemark: '含返工' }),
        mkLine({ qty: 10, price: 2, amount: 20, stage: '标注', queue: 'Q-02', pricingRemark: '含返工' }),
        mkLine({ qty: 10, price: 2, amount: 20, stage: '标注', queue: 'Q-01', pricingRemark: '其他' }),
        mkLine({ qty: 10, price: 2, amount: 20, stage: '质检', queue: 'Q-01', pricingRemark: '含返工' }),
      ],
    })]
    const rows = billDocRows(b, applies, nameOf)
    expect(rows).toHaveLength(4)
    expect(rows.map((r) => r.stage)).toEqual(['标注', '标注', '标注', '质检'])
    expect(rows[0]).toMatchObject({ queue: 'Q-01', pricingRemark: '含返工', qty: 20, amount: 40 })
    expect(rows[1]).toMatchObject({ queue: 'Q-02' })
    expect(rows[2]).toMatchObject({ pricingRemark: '其他' })
  })

  it('历史行无队列 / 计价备注快照时按空串并出', () => {
    const b = mkBill({})
    const applies = [mkApply({ id: 'SA-T-001', lines: [mkLine({ qty: 10, price: 2, amount: 20 })] })]
    const rows = billDocRows(b, applies, nameOf)
    expect(rows[0]).toMatchObject({ queue: '', pricingRemark: '' })
  })

  it('一行都没有也要出单：合计照账单金额走，不给盖章的人一张空表', () => {
    const rows = billDocRows(mkBill({ amount: 165000, applies: [] }), [], nameOf)
    expect(rows).toHaveLength(1)
    expect(rows[0]).toMatchObject({ proj: '—', type: '—', unit: '—', price: null, qty: 0, amount: 165000, total: 165000 })
  })

  it('种子档回归：挂了申请的单，出单行小计合计 = 账单金额（合并只是分组求和，不该改总数）', () => {
    for (const b of SETTLE_BILLS) {
      if (!b.applies.length) continue
      const sum = billDocRows(b, SETTLE_APPLIES, (id) => id).reduce((s, r) => s + r.total, 0)
      expect(sum, `${b.id} 出单行小计与账单金额对不上`).toBeCloseTo(b.amount, 2)
    }
  })
})

describe('billDocName 下载文件名', () => {
  it('单号 + 供应商（截 12 字）+ 付款月份，后缀 .docx（与后端 FMT_DOC_NAME 同规则）', () => {
    const b = mkBill({ id: 'SB-T-001' })
    expect(billDocName(b, { name: '一二三四五六七八九十十一十二' })).toBe('SB-T-001_一二三四五六七八九十十一_2026-08.docx')
    expect(billDocName(mkBill({ id: 'SB-T-002' }), undefined)).toBe('SB-T-002__2026-08.docx')
  })
})

describe('billContact 主对接人', () => {
  it('先认 role「主对接人」，再退 main 标记，都没有取第一个', () => {
    expect(billContact({ contacts: [{ role: '备用对接人', main: false, phone: 'A' }, { role: '主对接人', main: false, phone: 'B' }] as never }).phone).toBe('B')
    expect(billContact({ contacts: [{ role: '备用对接人', main: true, phone: 'C' }, { role: '主对接人', main: false, phone: 'D' }] as never }).phone).toBe('D')
    expect(billContact({ contacts: [{ role: '备用对接人', main: false, phone: 'E' }] as never }).phone).toBe('E')
    expect(billContact({ contacts: [] })).toEqual({})
    expect(billContact(undefined)).toEqual({})
  })

  it('种子供应商都说得出主对接人电话（单据上那一格要印人，印错人比留空更糟）', () => {
    for (const b of SETTLE_BILLS) {
      const sup = supOf(b.sup)
      if (!sup?.contacts.length) continue
      expect(billContact(sup).phone, `${b.id} 的供应商 ${sup.id} 说不出主对接人电话`).toBeTruthy()
    }
  })
})
