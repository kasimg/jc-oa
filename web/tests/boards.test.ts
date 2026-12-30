// /board 业务维度图卡区 + 时间维度 — 数据层口径单测 (F11, 依据 docs/sync/diff-R03-boards.md §1.3/1.5;
// 客户域规模统计两卡已删卡退役, 用例随之删除, 2026-10-18 用户裁决)
// F12 下钻三件套：boardDrillRows / boardSupRows；F13 收入口径改 AR + 图卡区 5 块 + 实付归集
// F134 成本构成全量历史 + 实付归集「流水核销 > 单据挂载」去重（依据 docs/sync/diff-R16-fallback-sweep.md §12）
import { describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API → 数组真轨初始空 (L23); 本文件测「种子形状/现算吃种子」,
// mock 轨语义, 须显式 stub (assets-wiring L21 先例)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  boardCustDoneRows, boardDrillRows, boardPmDualRows, boardPmHeadsRows, boardProjTableRows, boardStatusRows,
  boardSupRows, custLabel, custNote, custOptions, emptySel, expenseByProject, finCostRows, finCustIncomeRows,
  finInvariant, finPmProfitRows, finProfitTableRows, finProjExpenseRows, finStats, finTime, paidExpenseRows,
  pendingOut, pmNote, pmOptions, projArIncome, sortPmDual,
  type PaidDb, type PmDualRow,
} from '@/data/boards'
import { dailyDoneMap, partyDoneItems } from '@/biz/daily'
import { PROJECTS, PROJ_FLOW, TERMINATED } from '@/data/projects'
import { RECEIVABLES } from '@/data/receivables'
import { PAYROLL_PAYMENTS, SETTLE_BILLS, payrollPaid } from '@/data/settles'
import type { SettleBill } from '@/data/settles'
import type { BankFlow } from '@/data/banks'
import { REIMBURSEMENTS } from '@/data/reimbursements'

const ANY = emptySel()
const YEAR = { from: '2026-01-01', to: '2026-12-31' }

describe('boardStatusRows 状态分布', () => {
  it('只显示 >0 的状态', () => {
    const rows = boardStatusRows(YEAR.from, YEAR.to, ANY)
    expect(rows.every((r) => r.value > 0)).toBe(true)
    expect(rows.reduce((s, r) => s + r.value, 0)).toBeLessThanOrEqual(PROJECTS.length)
  })
})

describe('UI7 筛选副注（问题汇总 :105-109）', () => {
  it('custNote 每客户「项目数量:n」，各选项数量合计守恒 = 项目总数', () => {
    const opts = custOptions()
    expect(opts.length).toBeGreaterThan(0)
    expect(custNote(opts[0]!)).toMatch(/^项目数量:\d+$/)
    const total = opts.reduce((s, o) => s + Number(custNote(o).slice('项目数量:'.length)), 0)
    expect(total).toBe(PROJECTS.length)
  })
  it('pmNote 按状态分类、状态全称且顺序 = 状态机主链+已终止；7 态全量展示（含 0）', () => {
    const pm = pmOptions()[0]!
    const parts = pmNote(pm).split(' · ')
    expect(parts).toHaveLength(7)
    expect(parts.map((p) => p.slice(0, p.lastIndexOf(' ')))).toEqual([...PROJ_FLOW, TERMINATED])
    const sum = parts.reduce((s, p) => s + Number(p.slice(p.lastIndexOf(' ') + 1)), 0)
    expect(sum).toBe(PROJECTS.filter((p) => p.pm === pm).length)
  })
  it('pmNote 数量口径与看板 donut 同源（state 相等计数），不随筛选/时间窗', () => {
    const pm = pmOptions()[0]!
    const parts = pmNote(pm).split(' · ')
    const pmProj = PROJECTS.filter((p) => p.pm === pm)
    for (const s of [...PROJ_FLOW, TERMINATED]) {
      const part = parts.find((p) => p.startsWith(`${s} `))
      expect(part).toBe(`${s} ${pmProj.filter((p) => p.state === s).length}`)
    }
  })
})

describe('boardCustDoneRows 各客户完成量', () => {
  it('客户去重求和，保持项目首现序（原站非纯降序）', () => {
    const rows = boardCustDoneRows(YEAR.from, YEAR.to, ANY)
    const labels = rows.map((r) => r.label)
    expect(new Set(labels).size).toBe(labels.length)
    for (const r of rows) expect(labels.indexOf(r.label)).toBeGreaterThanOrEqual(0)
    // 客户行 = 行内简称 (B3 断奶), 悬空显示「—」
    expect(rows.every((r) => r.label === '—' || r.label.length > 0)).toBe(true)
  })
  it('显示名截 10 字免得把条挤没 (F132, SRC Board.vue:188 slice(0,10))', () => {
    const rows = boardCustDoneRows(YEAR.from, YEAR.to, ANY)
    for (const r of rows) expect(r.label.length).toBeLessThanOrEqual(10)
  })
})

describe('boardPmHeadsRows / boardPmDualRows', () => {
  it('投入人力降序、值来自日报现算', () => {
    const rows = boardPmHeadsRows(YEAR.from, YEAR.to, ANY)
    for (let i = 1; i < rows.length; i++) expect(rows[i - 1]!.value).toBeGreaterThanOrEqual(rows[i]!.value)
  })
  it('PM 完成量按单位分列, 不再提供完成率', () => {
    const rows = boardPmDualRows(YEAR.from, YEAR.to, ANY)
    for (const r of rows) {
      expect(r.done).toBeGreaterThanOrEqual(0)
      expect(Array.isArray(r.units)).toBe(true)
      expect('rate' in r).toBe(false)
    }
  })
})

describe('sortPmDual 排序 toggle', () => {
  const rows: PmDualRow[] = [
    { label: 'a', done: 10, units: [] },
    { label: 'b', done: 0, units: [] },
    { label: 'c', done: 5, units: [] },
  ]
  it('按完成量降序', () => {
    expect(sortPmDual(rows, 'desc').map((r) => r.label)).toEqual(['a', 'c', 'b'])
  })
  it('按完成量升序', () => {
    expect(sortPmDual(rows, 'asc').map((r) => r.label)).toEqual(['b', 'c', 'a'])
  })
  it('不改原数组', () => {
    sortPmDual(rows, 'desc')
    expect(rows.map((r) => r.label)).toEqual(['a', 'b', 'c'])
  })
})

describe('boardProjTableRows 各项目行', () => {
  it('按完成量降序；无日报合格率为空串不补 0', () => {
    const rows = boardProjTableRows(YEAR.from, YEAR.to, ANY)
    for (let i = 1; i < rows.length; i++) expect(rows[i - 1]!.done).toBeGreaterThanOrEqual(rows[i]!.done)
    for (const r of rows) {
      expect(r.quality === '' || (r.quality >= 0 && r.quality <= 100)).toBe(true)
      expect(r.pm.length).toBeGreaterThan(0)
    }
  })
})

describe('看板客户列 (B3 断奶)', () => {
  it('custLabel 吃行内客户简称, 无格显示「—」', () => {
    expect(custLabel({ customerShort: undefined })).toBe('—')
    expect(custLabel({ customerShort: '快手' })).toBe('快手')
  })
})

describe('boardDrillRows 下钻弹窗行（F12）', () => {
  it('code 副行 = 项目 id，分单位完成量，客户名与看板口径同源', () => {
    const rows = boardDrillRows(YEAR.from, YEAR.to, ANY)
    expect(rows.length).toBeLessThanOrEqual(PROJECTS.length)
    for (const r of rows) {
      expect(r.code).toBe(r.id)
      expect(Array.isArray(r.doneUnits)).toBe(true)
      expect('rate' in r).toBe(false)
      expect(r.est).toBeGreaterThanOrEqual(0)
      expect(r.cust === '—' || r.cust.length > 0).toBe(true) // B3 断奶: 客户列=行内简称 (原「简称 (代号)」拼装退役)
    }
  })
  it('pm 过滤只留该 PM 的项目', () => {
    const all = boardDrillRows(YEAR.from, YEAR.to, ANY)
    const pm = all[0]!.pm
    const filtered = boardDrillRows(YEAR.from, YEAR.to, ANY, pm)
    expect(filtered.every((r) => r.pm === pm)).toBe(true)
    expect(filtered.length).toBeLessThanOrEqual(all.length)
  })
})

describe('boardSupRows 供应商明细行（F12）', () => {
  it('每条计价明细一行，应付 = done × 现行价 ≥ 0', () => {
    const p = PROJECTS.find((x) => x.parties.length > 0)!
    const rows = boardSupRows(p)
    expect(rows.length).toBe(p.parties.reduce((s, q) => s + q.items.length, 0))
    for (const r of rows) {
      expect(r.ap).toBeGreaterThanOrEqual(0)
      expect(r.name.length).toBeGreaterThan(0)
      expect(typeof r.stage).toBe('string')
    }
  })
  it('无供应商的项目返回空数组', () => {
    const p = PROJECTS.find((x) => x.parties.length === 0)
    if (p) expect(boardSupRows(p)).toEqual([])
  })
  it('完成量=日报派生（baseDone + Σ日报，F133 对齐 SRC biz/board.js partyItems 单源）', () => {
    for (const p of PROJECTS.filter((x) => x.parties.length > 0)) {
      const sums = dailyDoneMap(p)
      for (const party of p.parties) {
        const derived = partyDoneItems(party, sums)
        const rows = boardSupRows(p).filter((r) => r.sup === party.sup)
        expect(rows.map((r) => r.done)).toEqual(derived.map((i) => i.done))
      }
    }
  })
})

describe('F13 /boardfin 收入口径改 AR + 图卡区', () => {
  const ANY = emptySel()
  const YEAR = { from: '2026-01-01', to: '2026-12-31' }

  it('projArIncome = 项目应收 (客户结算已保存金额; 未录入/受限保留 null 不折叠 0)', () => {
    const p = PROJECTS.find((x) => RECEIVABLES.some((r) => r.proj === x.id))!
    expect(projArIncome(p)).toBeNull()
  })

  it('finStats：未结算项目应收保留空值占位，不折叠成 0.00', () => {
    const f = finStats(YEAR.from, YEAR.to, ANY)
    expect(f.projCount).toBeGreaterThan(0)
    expect(f.income).toBeNull()
    expect(f.incomeEntered).toBe(false)
    expect(f.profit).toBeNull()
    expect(f.expense).toBe(f.payable)
  })

  it('finCostRows：全量历史三拆，不随业务筛选与时间窗（F134）', () => {
    const rows = finCostRows()
    expect(rows.map((r) => r.label)).toEqual(['供应商结算', '人员工资', '项目报销'])
    expect(rows[0]!.value).toBe(SETTLE_BILLS.filter((b) => b.state === '支付成功').reduce((s, b) => s + b.amount, 0))
    expect(rows[1]!.value).toBe(PAYROLL_PAYMENTS.filter((x) => payrollPaid(x.state)).reduce((s, x) => s + x.amount, 0))
    expect(rows[2]!.value).toBe(REIMBURSEMENTS.filter((r) => r.feeType === '项目费用' && r.proj && (r.state === '待付款' || r.state === '已付款')).reduce((s, r) => s + r.amount, 0))
  })

  it('图卡三组 hbar：非零行、降序', () => {
    for (const rows of [finCustIncomeRows(YEAR.from, YEAR.to, ANY), finProjExpenseRows(YEAR.from, YEAR.to, ANY), finPmProfitRows(YEAR.from, YEAR.to, ANY)]) {
      expect(rows.every((r) => r.value !== 0)).toBe(true)
      for (let i = 1; i < rows.length; i++) expect(rows[i - 1]!.value).toBeGreaterThanOrEqual(rows[i]!.value)
    }
    expect(finCustIncomeRows(YEAR.from, YEAR.to, ANY).every((r) => r.label === '—' || r.label.length > 0)).toBe(true) // B3 断奶: 行内简称
  })

  it('finProfitTableRows：按利润降序；未结算/受限收入与利润保留空值；行数 = 区间项目数', () => {
    const rows = finProfitTableRows(YEAR.from, YEAR.to, ANY)
    for (let i = 2; i < rows.length; i++) {
      const a = rows[i - 2]!.profit
      const b = rows[i - 1]!.profit
      if (a !== null && b !== null) expect(a).toBeGreaterThanOrEqual(b)
    }
    for (const r of rows) {
      expect(r.rate === '' || (r.income !== null && r.income > 0)).toBe(true)
      if (r.income === null) {
        expect(r.profit).toBeNull()
        expect(r.receivable).toBeNull()
      } else {
        expect(r.profit).toBe(r.income - r.expense)
      }
    }
    expect(rows.length).toBe(PROJECTS.filter((p) => p.started >= YEAR.from && p.started <= YEAR.to).length)
  })

  it('paidExpenseRows 种子：工资行随打款成功代付记录逐笔同源，挂载侧不高于支付成功结算单合计（去重只减不增）', () => {
    const all = paidExpenseRows()
    expect(all.filter((r) => r.src === '工资代付')).toHaveLength(PAYROLL_PAYMENTS.filter((x) => payrollPaid(x.state)).length)
    const billMount = all.filter((r) => r.src === '单据挂载').reduce((s, r) => s + r.amount, 0)
    const reimMount = REIMBURSEMENTS.filter((r) => r.state === '已付款').reduce((s, r) => s + r.amount, 0)
    expect(billMount).toBeLessThanOrEqual(
      SETTLE_BILLS.filter((b) => b.state === '支付成功').reduce((s, b) => s + b.amount, 0) + reimMount + 0.01,
    )
  })

  it('paidExpenseRows：去重 —— 结算单被流水核销的部分不再按单据挂载计第二遍', () => {
    const bill = {
      id: 'SB-T1', amount: 1000, state: '支付成功', month: '2026-05', costAt: '2026-05-20', applies: [],
    } as unknown as SettleBill
    const base: PaidDb = { bankFlows: [], reimbursements: [], settleBills: [bill], settleApplies: [], payrollPays: [] }
    expect(paidExpenseRows(base)).toEqual([{ date: '2026-05-20', amount: 1000, proj: '', src: '单据挂载' }])
    const matched: PaidDb = {
      ...base,
      bankFlows: [{
        id: 'F1', date: '2026-05-21', dir: '支出', summary: '货款', state: '已核销', amount: 400,
        payer: '甲', account: '对公', proj: 'PRJ-X', writeOffTo: 'SB-T1',
      } as unknown as BankFlow],
    }
    expect(paidExpenseRows(matched)).toEqual([
      { date: '2026-05-21', amount: 400, proj: 'PRJ-X', src: '流水核销' },
      { date: '2026-05-20', amount: 600, proj: '', src: '单据挂载' },
    ])
  })

  it('paidExpenseRows：横跨多项目的结算单按申请金额占比拆（billAlloc）', () => {
    const bill = {
      id: 'SB-T2', amount: 1000, state: '支付成功', month: '2026-06', costAt: '',
      applies: ['SA-A', 'SA-B'],
    } as unknown as SettleBill
    const mkApply = (id: string, proj: string, qty: number): { id: string, proj: string, lines: Array<{ type: string, unit: string, qty: number, price: number, amount: string, coef: string, bonus: number }> } => ({
      id, proj,
      lines: [{ type: '数据清洗', unit: '条', qty, price: 1, amount: '', coef: '', bonus: 0 }],
    })
    const rows = paidExpenseRows({
      bankFlows: [], reimbursements: [], settleBills: [bill],
      settleApplies: [mkApply('SA-A', 'PRJ-A', 300), mkApply('SA-B', 'PRJ-B', 100)] as PaidDb['settleApplies'],
      payrollPays: [],
    })
    // 300:100 → 750/250；costAt 空回落结算月 15 号
    expect(rows.map((r) => [r.proj, Math.round(r.amount), r.date]))
      .toEqual([['PRJ-A', 750, '2026-06-15'], ['PRJ-B', 250, '2026-06-15']])
  })

  it('paidExpenseRows：无单据补认流水计入、工资类流水排除、已剔除/收入/待核销不计', () => {
    const mkFlow = (over: Partial<BankFlow>): BankFlow => ({
      id: 'F', date: '2026-07-01', dir: '支出', summary: '', state: '已核销', amount: 100,
      payer: '', account: '', proj: '', writeOffTo: '', ...over,
    } as BankFlow)
    const rows = paidExpenseRows({
      bankFlows: [
        mkFlow({ id: 'F1', summary: '办公室房租' }),
        mkFlow({ id: 'F2', summary: '代发工资 7 月' }),
        mkFlow({ id: 'F3', summary: '水费', state: '待核销' }),
        mkFlow({ id: 'F4', summary: '话费', dir: '收入' }),
        mkFlow({ id: 'F5', summary: '货款', writeOffTo: 'SB-X' }),
      ],
      reimbursements: [], settleBills: [], settleApplies: [], payrollPays: [],
    })
    expect(rows).toEqual([
      { date: '2026-07-01', amount: 100, proj: '', src: '流水核销' },
      { date: '2026-07-01', amount: 100, proj: '', src: '无单据补认' },
    ])
  })

  it('expenseByProject：byProj+none=total，区间外与空日期行不计', () => {
    const rows = [
      { date: '2026-05-01', amount: 300, proj: 'PRJ-A', src: '单据挂载' as const },
      { date: '2026-05-02', amount: 100, proj: '', src: '工资代付' as const },
      { date: '2026-09-01', amount: 999, proj: 'PRJ-A', src: '单据挂载' as const },
      { date: '', amount: 50, proj: '', src: '单据挂载' as const },
    ]
    const agg = expenseByProject(rows, '2026-05-01', '2026-05-31')
    expect(agg.byProj).toEqual({ 'PRJ-A': 300 })
    expect(agg.none).toBe(100)
    expect(agg.total).toBe(400)
  })

  it('finInvariant：历史收入遇未结算项目保留空值占位', () => {
    const inv = finInvariant()
    expect(inv.income).toBeNull()
    expect(inv.incomeEntered).toBe(false)
    expect(inv.profit).toBeNull()
    expect(inv.expense).toBeGreaterThanOrEqual(0)
  })
})

describe('F14 组合图与现金流卡', () => {
  const YEAR = { from: '2026-01-01', to: '2026-12-31' }

  it('finTime 两口径返回同长三组桶，当期利润 = 当期收入 − 当期支出', () => {
    for (const basis of ['权责发生', '现金流'] as const) {
      const t = finTime(YEAR.from, YEAR.to, basis)
      expect(t.incRows.length).toBe(t.expRows.length)
      expect(t.incRows.length).toBe(t.profitRows.length)
      t.incRows.forEach((r, i) => {
        expect(t.profitRows[i]!.value).toBe(r.value - t.expRows[i]!.value)
      })
    }
  })

  it('F134 权责口径：收入统一走 AR（= Σ 窗口项目 projArIncome），不再按承接价×完成量', () => {
    const t = finTime(YEAR.from, YEAR.to, '权责发生')
    expect(t.income).toBe(
      PROJECTS.filter((p) => p.started >= YEAR.from && p.started <= YEAR.to)
        .reduce((s, p) => s + (projArIncome(p) ?? 0), 0),
    )
    // 现金流口径支出 = 实付归集行落区间合计（流水核销 > 单据挂载去重后）
    const cash = finTime(YEAR.from, YEAR.to, '现金流')
    expect(cash.expense).toBeCloseTo(
      paidExpenseRows().filter((r) => r.date >= YEAR.from && r.date <= YEAR.to).reduce((s, r) => s + r.amount, 0),
      2,
    )
  })

  it('pendingOut：只计已审批通过未打款（报销/结算单待付款 + 工资代付未支付），金额笔数同源', () => {
    const p = pendingOut(YEAR.from, YEAR.to)
    const reim = REIMBURSEMENTS.filter((r) => r.state === '待付款' && r.month >= '2026-01' && r.month <= '2026-12')
    const bills = SETTLE_BILLS.filter((b) => b.state === '待付款' && b.payMonth >= '2026-01' && b.payMonth <= '2026-12')
    const payroll = PAYROLL_PAYMENTS.filter((x) => !payrollPaid(x.state) && x.month >= '2026-01' && x.month <= '2026-12')
    expect(p.reimN).toBe(reim.length)
    expect(p.billN).toBe(bills.length)
    expect(p.payrollN).toBe(payroll.length)
    expect(p.amount).toBe([...reim, ...bills, ...payroll].reduce((s, x) => s + x.amount, 0))
    // 区间外不进：窄区间（仅 2026-01）在宽区间基础上不增
    expect(pendingOut('2026-01-01', '2026-01-31').amount).toBeLessThanOrEqual(p.amount)
    // 支付成功的部分不算在途
    expect(pendingOut(YEAR.from, YEAR.to).amount).toBeLessThan(
      SETTLE_BILLS.filter((b) => b.payMonth >= '2026-01' && b.payMonth <= '2026-12').reduce((s, b) => s + b.amount, 0) + 1,
    )
  })
})
