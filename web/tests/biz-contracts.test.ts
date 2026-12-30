// 客户合同规则层单测 (OPT-09) —— 钉 src/biz/contracts.ts 的纯函数口径。
// 这一层的存在理由就是「脱离全局状态可测」: 全部喂本地假行, 不 import CONTRACTS/RECEIVABLES 真实档案。
// 规则源: 借鉴 SRC/web/src/biz/contracts.js (状态由日期算 / 要盯的三类 / 比例↔金额透传)。
// F130 起进度口径改 per-term: 已开票/已回款按 contractId+termKey 从 AR 现算, 不读条款上的登记字段。
import { describe, expect, it } from 'vitest'
import {
  WATCH_LEAD_DAYS, contractAlerts, contractAlertsFor, contractMismatch,
  contractProgress, contractStatus, contractTermsTotal, contractTermState,
  termAmountFromPct, termPctFromAmount,
} from '@/biz/contracts'
import { daysBetween } from '@/utils/format'
import type { Contract, ContractTerm } from '@/data/contracts'
import type { Receivable } from '@/data/receivables'

const T = '2026-09-26'

/** 最小假合同: 只给规则读到的键, 其余按 Contract 形状补齐 */
function con(over: Partial<Contract> = {}): Contract {
  return {
    id: 'c1', no: 'HT-T-1', name: '单测合同', kind: '单项合同', amount: '100000', taxRate: '6',
    from: '2026-06-01', to: '2026-12-31', signedOn: '2026-06-01', owner: '沈枭雄', customer: 'C101',
    note: '', terms: [], files: [], projectIds: [], endedOn: '', endedWhy: '', at: '', by: '',
    ...over,
  } as Contract
}

function term(over: Partial<ContractTerm> = {}): ContractTerm {
  return { k: 'T1', node: '进度款', due: '2026-09-10', plan: '100000', got: '0', ...over } as ContractTerm
}

/** 最小假 AR 行: 默认挂在 con() 的 c1/T1 上 */
function ar(over: Partial<Receivable> = {}): Receivable {
  return {
    id: 'AR-T-1', customer: 'C101', proj: 'P1', amount: 0, state: '已回款', due: '', gotAt: '',
    invoice: '', dunning: 0, contractId: 'c1', termKey: 'T1', logs: [], dunLogs: [], settleFiles: [],
    ...over,
  } as Receivable
}

describe('contractStatus 状态全由日期算', () => {
  it('终止优先于一切', () => {
    expect(contractStatus(con({ endedOn: '2026-08-01' }), T)).toBe('已终止')
  })

  it('没签或没录起始日 = 草稿', () => {
    expect(contractStatus(con({ signedOn: '' }), T)).toBe('草稿')
    expect(contractStatus(con({ from: '' }), T)).toBe('草稿')
  })

  it('过了履约止日 = 已到期; 签了但还没到生效日 = 仍是草稿 (还不产生义务)', () => {
    expect(contractStatus(con({ to: '2026-09-25' }), T)).toBe('已到期')
    expect(contractStatus(con({ from: '2026-10-01' }), T)).toBe('草稿')
  })

  it('起 ≤ 今天 ≤ 止 = 生效中', () => {
    expect(contractStatus(con({ from: T, to: T }), T)).toBe('生效中')
  })
})

describe('条款合计与对不上', () => {
  it('合计只加 plan, 十进制精确汇总', () => {
    expect(contractTermsTotal(con({ terms: [term({ plan: '60000' }), term({ plan: '40000' })] }))).toBe(100000)
    expect(contractTermsTotal(con({ terms: [term({ plan: '0.1' }), term({ plan: '0.2' })] }))).toBe(0.3)
  })

  it('0.01 以内的浮点差不算对不上', () => {
    expect(contractMismatch(con({ terms: [term({ plan: '33333.33' }), term({ plan: '33333.33' }), term({ plan: '33333.34' })] }))).toBe(false)
    expect(contractMismatch(con({ terms: [term({ plan: '99999' })] }))).toBe(true)
    expect(contractMismatch(con({ amount: '100000', terms: [term({ plan: '100000.01' })] }))).toBe(false)
    expect(contractMismatch(con({ amount: '100000', terms: [term({ plan: '100000.02' })] }))).toBe(true)
  })

  it('合同额为 0 没有比的对象, 不算对不上', () => {
    expect(contractMismatch(con({ amount: '0', terms: [term()] }))).toBe(false)
  })
})

describe('contractProgress 按条款挂接 AR 现算 (per-term, SRC biz/contracts.js:31-55)', () => {
  it('AR 按 contractId+termKey 挂到条款: billed=带票行、got=已回款行, 合同或条款对不上的行不算', () => {
    const c = con({ projectIds: ['P1'], terms: [term({ plan: '60000' })] })
    const ars = [
      ar({ amount: 40000, state: '已回款', invoice: 'INV-1' }),
      ar({ amount: 20000, state: '已录入', termKey: 'T2' }), // 条款键对不上
      ar({ amount: 500000, state: '已回款', contractId: 'other' }), // 合同对不上
    ]
    const p = contractProgress(c, ars, T)
    expect(p.terms[0].billed).toBe(40000)
    expect(p.terms[0].got).toBe(40000)
    expect(p.terms[0].plan).toBe(60000)
    expect([p.plan, p.got, p.billed]).toEqual([60000, 40000, 40000])
  })

  it('没挂 AR 的条款 untouched —— 「还没走到财务」与「开了票没收到钱」是两回事', () => {
    const p = contractProgress(con({ terms: [term()] }), [], T)
    expect(p.terms[0].untouched).toBe(true)
    expect(p.terms[0].billed).toBe(0)
    expect(p.got).toBe(0)
  })

  it('late = 过了应收日且实收没到计划; 收满或未到期都不算', () => {
    expect(contractProgress(con({ terms: [term()] }), [ar({ amount: 30000 })], T).terms[0].late).toBe(true)
    expect(contractProgress(con({ terms: [term()] }), [ar({ amount: 100000 })], T).terms[0].late).toBe(false)
    expect(contractProgress(con({ terms: [term({ due: '2026-12-10' })] }), [], T).terms[0].late).toBe(false)
  })

  it('late 清单只收过期未收满的条款', () => {
    const c = con({
      terms: [term({ plan: '60000' }), term({ k: 'T2', node: '尾款', plan: '40000', due: '2026-12-10' })],
    })
    const p = contractProgress(c, [ar({ termKey: 'T1', amount: 30000 })], T)
    expect(p.late.map((t) => t.node)).toEqual(['进度款'])
  })
})

describe('contractTermState 节点四态 (SRC Contracts.vue:220-223 判序: 未启动→逾期→已收→进行中)', () => {
  it('无 AR = 未启动, 哪怕应收日已过 —— 没走到财务不是欠钱', () => {
    expect(contractTermState({ untouched: true, late: true, got: 0, plan: 100000 })).toBe('未启动')
  })

  it('有 AR、过期没收满 = 逾期 (哪怕已部分回款)', () => {
    expect(contractTermState({ untouched: false, late: true, got: 30000, plan: 100000 })).toBe('逾期')
  })

  it('有 AR、收满 = 已收', () => {
    expect(contractTermState({ untouched: false, late: false, got: 100000, plan: 100000 })).toBe('已收')
  })

  it('有 AR、没到期没收满 = 进行中', () => {
    expect(contractTermState({ untouched: false, late: false, got: 1000, plan: 100000 })).toBe('进行中')
  })
})

describe('要盯的三类告警', () => {
  it('临期: 窗口内出「到期」并带剩余天数, 窗口外不出', () => {
    const paid = [term({ due: '2026-12-10', plan: '100000', got: '100000' })] // 条款与合同额对得上、节点收满 → 只剩临期一项
    const soon = con({ terms: paid, to: '2026-11-20' })
    expect(daysBetween(T, '2026-11-20')).toBe(WATCH_LEAD_DAYS - 5)
    expect(contractAlertsFor(soon, [], T).map((a) => a.kind)).toEqual(['到期'])
    expect(contractAlertsFor(soon, [], T)[0].what).toBe('55 天后到期')
    expect(contractAlertsFor(con({ terms: paid, to: '2026-12-31' }), [], T)).toEqual([])
  })

  it('窗口可调: leadDays 放宽后远处到期也出来', () => {
    const rows = contractAlertsFor(con({ terms: [term({ plan: '100000' })], to: '2026-12-31' }), [ar({ amount: 100000 })], T, 100)
    expect(rows.map((a) => a.kind)).toEqual(['到期'])
    expect(rows[0].days).toBe(96)
  })

  it('逾期未收按 AR 实收缺口判 (per-term), 并带已逾期天数', () => {
    const a = contractAlertsFor(con({ terms: [term({ node: '尾款', plan: '100000' })] }), [ar({ amount: 40000 })], T)[0]
    expect(a.kind).toBe('逾期未收')
    expect(a.days).toBe(16)
    expect(a.what).toBe('「尾款」应于 2026-09-10 收 100,000.00，实收 40,000.00')
  })

  it('草稿/已终止仍盯账与钱: 对不上/逾期未收照出, 只是不盯到期', () => {
    const bad = { terms: [term()], to: '2026-10-01', amount: '1' }
    expect(contractAlertsFor(con({ ...bad, signedOn: '' }), [], T).map((a) => a.kind)).toEqual(['对不上', '逾期未收'])
    expect(contractAlertsFor(con({ ...bad, endedOn: '2026-08-01' }), [], T).map((a) => a.kind)).toEqual(['对不上', '逾期未收'])
  })

  it('已到期仍盯钱: 合同到期不等于款已收清, 且不再出「到期」', () => {
    const kinds = contractAlertsFor(con({ to: '2026-09-01', terms: [term({ due: '2026-08-20', plan: '100000' })] }), [], T).map((a) => a.kind)
    expect(kinds).toEqual(['逾期未收'])
  })

  it('一份合同可同时踩三类, 列表按 days 倒序 (逾期天数 > 剩余天数 > 对不上无时间维度当 0)', () => {
    const rows = contractAlerts([
      con({ id: 'far', amount: '1', terms: [] }),
      con({ id: 'late', terms: [term({ due: '2026-08-01' })] }),
      con({ id: 'soon', to: '2026-11-20', terms: [term({ due: '2026-08-20' })] }),
    ], [], T)
    expect(rows.map((r) => `${r.c.id}:${r.kind}`)).toEqual([
      'late:逾期未收', 'soon:到期', 'soon:逾期未收', 'far:对不上',
    ])
  })

  it('daysBetween 缺日期记 0', () => {
    expect(daysBetween('', T)).toBe(0)
  })
})

describe('比例 ↔ 金额互算 (合同额≤0 透传)', () => {
  it('填比例算金额, 两位; 填金额算比例, 四位', () => {
    expect(termAmountFromPct('30', '100000')).toBe('30000')
    expect(termAmountFromPct('33.3333', '100000')).toBe('33333.3')
    expect(termAmountFromPct('50', '1.01')).toBe('0.51')
    expect(termPctFromAmount('30000', '100000')).toBe('30')
    expect(termPctFromAmount('33333.33', '100000')).toBe('33.3333')
  })

  it('合同额为 0 / 空 / 负: 算不出来 → 空串, 调用方据此不动人填的值 (不把框架协议填 0 的清成 0)', () => {
    expect(termAmountFromPct('30', '0')).toBe('')
    expect(termAmountFromPct('30', '')).toBe('')
    expect(termAmountFromPct('30', '-1')).toBe('')
    expect(termPctFromAmount('30000', '0')).toBe('')
  })

  it('来源框清空 → 返回空串, 另一边跟着清空而不是留旧值', () => {
    expect(termAmountFromPct('', '100000')).toBe('')
    expect(termPctFromAmount('  ', '100000')).toBe('')
    expect(termAmountFromPct('abc', '100000')).toBe('')
  })
})
