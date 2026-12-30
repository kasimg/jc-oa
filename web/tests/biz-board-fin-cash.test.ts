// 看板后台化 (2026-11-07, D3②b 消费承接) · 等价性钉: 同一份数据, 后台行集 (finCashExpense 键的
// ①③ 两腿 + 核销合计行) 喂 paidExpenseRows 的结果必须与原前端本地扫 BANK_FLOWS 的算法逐项相等 ——
// 财务/管理员/三总监收紧后看到的数字不变, 非名单角色看板照常出数 (mine 裁在服务端链上)。
// applyFinCashRows 会置全局换水标记, 本文件先取 legacy 再换水 (模块顶层的两个 legacy 引用在换水前固化);
// vitest 每文件独立环境, 标记外溢不跨文件。
import { describe, expect, it } from 'vitest'
import { expenseByProject, paidExpenseRows, type PaidDb } from '@/data/boards'
import { applyFinCashRows, FLOW_EXPENSE_ROWS, FLOW_MATCHED } from '@/data/finCash'
import type { BankFlow } from '@/data/banks'
import type { Reimbursement } from '@/data/reimbursements'

const mkFlow = (over: Partial<BankFlow>): BankFlow =>
  ({ id: 'F', date: '2026-06-01', dir: '支出', summary: '货款', state: '已核销', amount: 0,
    payer: '甲', account: '对公', proj: '', writeOffTo: '', ...over } as unknown as BankFlow)

const reim: Reimbursement =
  { id: 'BX-T1', state: '已付款', amount: 30, payAt: '2026-06-05 10:00:00', feeType: '项目', proj: 'PRJ-X',
    month: '2026-06' } as unknown as Reimbursement

// 同一份数据 (boards.test.ts 去重例的形状 + 无单据/工资/收入三腿扩展):
//   F1 已核销支出挂 SB-T1 (proj PRJ-X) 400 → ① 流水核销 + 合计 400
//   F2 已核销支出未挂单 250 → ③ 无单据补认
//   F3 已核销支出未挂单但工资类 90 → 两腿剔除 (isSalaryFlow)
//   F4 已核销收入挂 BX-T1 30 → 只进合计不进两腿 (docMatchedAmt 方向不限, 与前端判据同)
const db: PaidDb = {
  bankFlows: [
    mkFlow({ id: 'F1', amount: 400, proj: 'PRJ-X', writeOffTo: 'SB-T1' }),
    mkFlow({ id: 'F2', date: '2026-06-02', amount: 250, summary: '杂费' }),
    mkFlow({ id: 'F3', date: '2026-06-03', amount: 90, summary: '工资代发' }),
    mkFlow({ id: 'F4', date: '2026-06-04', dir: '收入', amount: 30, writeOffTo: 'BX-T1' }),
  ],
  reimbursements: [reim],
  settleBills: [], settleApplies: [], payrollPays: [],
}

const bill = {
  id: 'SB-T1', amount: 1000, state: '支付成功', month: '2026-06', costAt: '2026-06-10', applies: [],
} as unknown as PaidDb['settleBills'][number]

// —— legacy (换水前固化): ①③ 走本地扫 BANK_FLOWS, docMatchedAmt 走本地扫 ——
const legacy = paidExpenseRows(db)
const legacyBill = paidExpenseRows({ ...db, settleBills: [bill] })

// 聚合比较面与顺序无关: 按字节序排 (不用 localeCompare —— zh 排序对同集不同子集的相对序不稳)
const agg = (rows: ReturnType<typeof paidExpenseRows>): Array<[string, string, number]> =>
  rows.map((r): [string, string, number] => [r.src, r.proj, Math.round(r.amount * 100) / 100]).sort((a, b) =>
    (a[0] + '|' + a[1] < b[0] + '|' + b[1] ? -1 : a[0] + '|' + a[1] > b[0] + '|' + b[1] ? 1 : a[2] - b[2]))

describe('paidExpenseRows 后台行集与本地算法等价 (同一份数据)', () => {
  it('legacy 本地算法手算镜像 (未换水): ①③ 两腿 + 单据挂载去重', () => {
    // agg 已按 (src, proj, amount) 排序 —— 比较面与顺序无关, 只钉来源/归属/金额三元组
    expect(agg(legacy)).toEqual([
      ['无单据补认', '', 250],       // F2 (F3 工资类剔除)
      ['流水核销', 'PRJ-X', 400],    // F1
    ])
    // BX-T1 被 F4 全额核销 → ② 腿 left=0 不出; 手工镜像与去重例 (boards.test.ts 同款) 对得上
    expect(agg(legacyBill)).toEqual([
      ['单据挂载', '', 600],         // SB-T1 left = 1000-400 (F1 核销), costAt 2026-06-10
      ['无单据补认', '', 250],       // F2 (F3 工资类剔除)
      ['流水核销', 'PRJ-X', 400],    // F1
    ])
  })

  it('换水后 (①③ 吃后台行, docMatchedAmt 优先吃 map): 两个消费面与 legacy 逐项相等', () => {
    applyFinCashRows([
      { date: '2026-06-01', amount: 400, proj: 'PRJ-X', src: '流水核销' },
      { date: '2026-06-02', amount: 250, proj: '', src: '无单据补认' },
      { amount: 30, proj: '', src: '核销合计', doc: 'BX-T1' },
      { amount: 400, proj: '', src: '核销合计', doc: 'SB-T1' },
    ])
    expect(FLOW_EXPENSE_ROWS).toHaveLength(2)
    expect(FLOW_MATCHED).toEqual({ 'BX-T1': 30, 'SB-T1': 400 })
    const backend = paidExpenseRows(db)
    expect(agg(backend)).toEqual(agg(legacy))
    expect(expenseByProject(backend, '2026-01-01', '2026-12-31'))
      .toEqual(expenseByProject(legacy, '2026-01-01', '2026-12-31'))
    // 含日期窗的小窗也等 (现金流卡按月归桶的底层输入)
    expect(expenseByProject(backend, '2026-06-02', '2026-06-02'))
      .toEqual(expenseByProject(legacy, '2026-06-02', '2026-06-02'))
  })

  it('去重腿同源 (有结算单): map 路径与本地扫路径同值 —— 单据挂载不重复计被核销部分', () => {
    const backendBill = paidExpenseRows({ ...db, settleBills: [bill] })
    expect(backendBill).toEqual(legacyBill)
  })
})
