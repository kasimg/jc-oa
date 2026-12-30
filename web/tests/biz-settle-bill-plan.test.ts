// 结算单成单与各环节动作计划单源 (diff-R13 §4, F78; 两段式见 src/biz/settle.ts 文件头 OPT-12/13)。
// 0924-01 把发起权从财务搬到供应商: 旧的「付款许可/齐套检查」(permitGroups/permitComplete) 整条删除,
// 这里钉的是新模型 —— 可发起分组(pendingGeneration)、一张申请只属一张单(checkBillApplies)、
// 成单时刻拆批(splitBatch/buildBill)、财务审批(billApprovePatch)、材料(uploadWhy/uploadPatch)、
// 财务确认(finConfirmPatch)、付款失败与重发(payFailPatch/repayPatch)、打款备注(payNotePatch)。
// 全部是纯函数: 数据由调用方注入, 规则层不 import 数据层。
import { describe, expect, it } from 'vitest'
import {
  BILL_FIRST, BILL_OFF, BILL_TRANSITIONS, MID_DAY,
  billApprovePatch, billPayNoteText, buildBill, checkBillApplies, checkBillApprove, checkFinConfirm,
  checkRepay, defaultAcct, finConfirmPatch, nonPdf, payFailPatch, payNotePatch, pendingGeneration,
  repayPatch, splitBatch, uploadPatch, uploadWhy,
} from '@/biz/settle'
import type { SettleApply, SettleBill, SettleLine } from '@/data/settles'

const line = (over: Partial<SettleLine>): SettleLine => ({
  type: '标注', unit: '条', stage: '', qty: 0, price: '', amount: 0, bonus: 0, note: '', ...over,
})
const ap = (id: string, over: Partial<SettleApply>): SettleApply => ({
  id, sup: 'S001', month: '2026-07', payMonth: '2026-07', payer: '镇江嘉创', state: '已结算',
  pm: '沈枭雄', proj: 'D101', way: '月中（15日）全付', note: '', ver: 1, steps: [],
  lines: [line({ qty: 1, price: 100, amount: '' })], ...over,
} as SettleApply)
const bill = (over: Partial<SettleBill>): SettleBill => ({
  id: 'SB-2607-S001', sup: 'S001', payer: '镇江嘉创', month: '2026-07', payMonth: '2026-07', periods: ['2026-07'],
  amount: 100, mid: 100, end: 0, batchNote: '', state: BILL_FIRST, applies: ['A1'], supplement: false,
  genAt: '2026-07-31', genBy: '供应商', bank: '', acct: '', stampFiles: [], invFiles: [],
  payNote: '', payNoteLogs: [], costAt: '', costNode: '', ver: 1, rejectNote: '', released: [], rounds: [], logs: [],
  ...over,
} as SettleBill)
const ctx = { by: '财务甲', at: '2026-08-03 10:00:00' }

describe('pendingGeneration 可发起分组', () => {
  const applies = [
    ap('A1', {}),
    ap('A2', { month: '2026-06', payMonth: '2026-07' }), // 同付款月跨周期月 → 合成一张
    ap('A3', { payMonth: '2026-08' }),
    ap('A4', { state: '待总经办审批' }), // 没结完的不参与
    ap('A5', { sup: 'S002' }), // 别家的不参与
  ]
  it('按「供应商 × 付款月 × 打款公司」成单, 跨周期月合并进 periods', () => {
    const gs = pendingGeneration(applies, [], 'S001')
    expect(gs.map((g) => `${g.payMonth}|${g.payer}`)).toEqual(['2026-08|镇江嘉创', '2026-07|镇江嘉创'])
    expect(gs[1]!.applies.map((a) => a.id)).toEqual(['A1', 'A2'])
    expect(gs[1]!.periods).toEqual(['2026-06', '2026-07'])
    expect(gs[1]!.amount).toBe(200)
  })
  it('已挂在单上的申请不再出现; 财务退回的单 applies 已清空 → 里面的申请回到这里', () => {
    expect(pendingGeneration(applies, [bill({ id: 'SB-X', applies: ['A1'] })], 'S001').flatMap((g) => g.applies.map((a) => a.id)))
      .toEqual(['A3', 'A2'])
    const released = bill({ id: 'SB-Y', sup: 'S001', state: BILL_OFF.back, applies: [], released: ['A1'] })
    expect(pendingGeneration(applies, [released], 'S001').flatMap((g) => g.applies.map((a) => a.id))).toEqual(['A3', 'A1', 'A2'])
  })
  it('同键已有在用的单 → 这张标 supplement(补结算); 作废单(已退回)不触发补结算', () => {
    const live = pendingGeneration([ap('A1', {})], [bill({ id: 'SB-2607-S001', state: '待付款', applies: ['AX'] })], 'S001')[0]!
    expect(live.supplement).toBe(true)
    const afterBack = pendingGeneration([ap('A1', {})], [bill({ id: 'SB-2607-S001', state: BILL_OFF.back, applies: [] })], 'S001')[0]!
    expect(afterBack.supplement).toBe(false)
  })
  it('奖惩另出一格(bonus), amount 含奖惩与本仓口径同源', () => {
    const g = pendingGeneration([ap('A1', { lines: [line({ qty: 1, price: 100, amount: '', bonus: -30 })] })], [], 'S001')[0]!
    expect(g).toMatchObject({ amount: 70, bonus: -30 })
  })
})

describe('checkBillApplies 一张申请只属一张单 (服务端 WriteGuard 同口径)', () => {
  const applies = [ap('A1', {}), ap('A2', { sup: 'S002' }), ap('A3', { state: '待财务审批' })]
  it('空挂 / 重复 / 别家 / 未结完 / 已挂在别的单上, 逐个出理由', () => {
    expect(checkBillApplies(bill({ applies: [] }), applies, [])).toBe('结算单至少要包含一张结算申请')
    expect(checkBillApplies(bill({ applies: ['A1', 'A1'] }), applies, [])).toContain('出现了两次')
    expect(checkBillApplies(bill({ applies: ['AZ'] }), applies, [])).toContain('不存在')
    expect(checkBillApplies(bill({ applies: ['A2'] }), applies, [])).toContain('不是这家供应商的')
    expect(checkBillApplies(bill({ applies: ['A3'] }), applies, [])).toContain('还没审批完（当前：待财务审批）')
    const others = [bill({ id: 'SB-A', applies: ['A1'] })]
    expect(checkBillApplies(bill({ id: 'SB-B', applies: ['A1'] }), applies, others)).toContain('已经在结算单 SB-A 里')
    expect(checkBillApplies(bill({ applies: ['A1'] }), applies, [])).toBe('')
  })
})

describe('splitBatch 成单时刻拆批 (BR-STL-16.4)', () => {
  it('三种付款方式: 月中全付 / 月末全付 / 各半(奇数分归月中批)', () => {
    expect(splitBatch(1000, '月中（15日）全付', '2026-08', '2026-08-01')).toEqual({ mid: 1000, end: 0, note: '月中全付（2026-08-15）' })
    expect(splitBatch(1000, '月末全付', '2026-08', '2026-08-01').mid).toBe(0)
    expect(splitBatch(1001, '月中月末各半', '2026-08', '2026-08-01')).toMatchObject({ mid: 500.5, end: 500.5 })
    expect(splitBatch(100.01, '月中月末各半', '2026-08', '2026-08-01')).toMatchObject({ mid: 50.01, end: 50 })
    expect(splitBatch(1.005, '月中月末各半', '2026-08', '2026-08-01')).toMatchObject({ mid: 0.51, end: 0.5 })
  })
  it('月中批并入只在「付款月就是当月且 15 号已过」时发生; 付款月是下个月则不动', () => {
    expect(splitBatch(1000, '月中（15日）全付', '2026-08', `2026-08-${String(MID_DAY + 1)}`)).toMatchObject({ mid: 0, end: 1000 })
    expect(splitBatch(1000, '月中（15日）全付', '2026-09', '2026-08-31')).toMatchObject({ mid: 1000, end: 0 })
    expect(splitBatch(1000, '月中月末各半', '2026-08', '2026-08-20').note).toContain('并入月末批')
  })
  it('月末批取付款月最后一天(含闰年 2 月)', () => {
    expect(splitBatch(100, '月末全付', '2026-02', '2026-02-01').note).toContain('2026-02-28')
    expect(splitBatch(100, '月末全付', '2028-02', '2028-02-01').note).toContain('2028-02-29')
  })
})

describe('buildBill 发起即落首态', () => {
  const g = pendingGeneration([ap('A1', { lines: [line({ qty: 2, price: 50, amount: '' })] }), ap('A2', { month: '2026-06' })], [], 'S001')[0]!
  it('id 由调用方发号, 补结算带 -B 尾巴; 状态落「待财务审批」且带一条发起留痕', () => {
    const b = buildBill(g, { ...ctx, id: 'SB-2607-S001' })
    expect(b.id).toBe('SB-2607-S001')
    expect(b.state).toBe(BILL_FIRST)
    expect(b.applies).toEqual(['A1', 'A2'])
    expect(b.ver).toBe(1)
    expect(b.logs.map((l) => l.act)).toEqual(['发起结算单'])
    expect(b.supplement).toBe(false)
    // -B 尾巴归发号器(本仓 nextBillCode 连 -B2 一起判重), buildBill 原样收下 ctx.id 不再拼一次
    const sup = buildBill({ ...g, supplement: true }, { ...ctx, id: 'SB-2607-S001-B' })
    expect(sup.id).toBe('SB-2607-S001-B')
    expect(sup.logs[0]!.detail).toContain('补结算')
  })
  it('账户取默认收款账户(主账户优先, 没有主账户用第一条, 空档案给 null)', () => {
    const accounts = [{ bank: 'BDO', acct: '0023****1190' }, { bank: '工行', acct: '4402****9981', def: true }]
    expect(defaultAcct(accounts)).toEqual({ bank: '工行', acct: '4402****9981', def: true })
    expect(defaultAcct([accounts[0]!])).toEqual(accounts[0])
    expect(defaultAcct([])).toBeNull()
    const b = buildBill(g, { ...ctx, id: 'SB-1', acct: defaultAcct(accounts) })
    expect({ bank: b.bank, acct: b.acct }).toEqual({ bank: '工行', acct: '4402****9981' })
  })
})

describe('billApprovePatch 财务审批(第一关)', () => {
  it('通过 → 待供应商上传确认, 账户发起时已绑不改绑 (留痕用单上快照)', () => {
    const p = billApprovePatch(bill({ bank: 'BDO', acct: '0023' }), true, '', ctx)
    expect(p.patch).toMatchObject({ state: BILL_TRANSITIONS.approve.to })
    expect(p.patch.acct).toBeUndefined()
    expect(p.patch.bank).toBeUndefined()
    expect(p.log.act).toBe('财务审批通过')
    expect(p.log.detail).toContain('BDO · 0023')
  })
  it('退回 → 已退回: 单子作废、申请释放(applies 清空、原单号记进 released)', () => {
    const p = billApprovePatch(bill({ applies: ['A1', 'A2'] }), false, '扣罚依据缺附件', ctx)
    expect(p.patch).toMatchObject({ state: BILL_OFF.back, rejectNote: '扣罚依据缺附件', applies: [], released: ['A1', 'A2'] })
    expect(p.log.detail).toContain('2 张申请已释放')
  })
  it('通过要单上有账户 (空 = 历史占位单只能退回)、退回要写意见', () => {
    expect(checkBillApprove(true, '', '')).toContain('没有绑定收款账户')
    expect(checkBillApprove(false, '', '工行 4402')).toContain('退回意见必填')
    expect(checkBillApprove(true, '', '4402')).toBe('')
    expect(checkBillApprove(false, '缺附件', '')).toBe('')
  })
})

describe('材料环节 uploadWhy / uploadPatch', () => {
  const pdf = { name: 'a.pdf' }
  it('缺什么说什么(SRC 返回理由, 不是布尔)', () => {
    expect(uploadWhy([], [])).toBe('盖章件与发票都还没上传')
    expect(uploadWhy([pdf], [])).toBe('还差发票')
    expect(uploadWhy([], [pdf])).toBe('还差盖章件')
    expect(uploadWhy([{ name: 'a.png' }], [pdf])).toContain('盖章件只能是 PDF')
    expect(uploadWhy([pdf], [{ name: 'b.docx' }])).toContain('发票只能是 PDF')
    expect(uploadWhy([pdf], [pdf])).toBe('')
    expect(nonPdf([{ name: 'A.PDF' }, { name: 'b.txt' }])).toEqual([{ name: 'b.txt' }])
  })
  it('上传 → 待财务确认; 驳回后重传才算新一轮(首次上传不该显示 v2)', () => {
    const f = [{ id: 'f1', name: 'a.pdf', size: 1, type: 'application/pdf', at: '', by: '' }]
    const p = uploadPatch(bill({ state: BILL_TRANSITIONS.upload.from, ver: 1 }), f, f, ctx)
    expect(p.patch).toMatchObject({ state: BILL_TRANSITIONS.upload.to, ver: 1, rejectNote: '' })
    expect(uploadPatch(bill({ state: BILL_OFF.reject, ver: 1 }), f, f, ctx).patch.ver).toBe(2)
  })
})

describe('finConfirmPatch 财务确认 / 驳回归档', () => {
  it('通过 → 待付款, 批次沿用成单时算好的值; 带 note 顺手写打款备注留痕', () => {
    const p = finConfirmPatch(bill({ mid: 600, end: 400 }), true, '工资代发', ctx)
    expect(p.patch).toMatchObject({ state: BILL_TRANSITIONS.confirm.to })
    expect(p.patch.mid).toBeUndefined()
    expect(p.log.detail).toContain('月中 600 / 月末 400')
    expect(p.patch.payNoteLogs).toHaveLength(1)
  })
  it('驳回 → 已驳回并归档本轮材料快照(文件不删, 记下财务当时看的那一轮)', () => {
    const b = bill({ state: BILL_TRANSITIONS.confirm.from, ver: 2, stampFiles: [{ id: 's1', name: 'a.pdf', size: 1, type: '', at: '', by: '' }], invFiles: [] })
    const p = finConfirmPatch(b, false, '发票不对', ctx)
    expect(p.patch).toMatchObject({ state: BILL_OFF.reject, rejectNote: '发票不对', stampFiles: [], invFiles: [] })
    expect(p.patch.rounds).toEqual([{ ver: 1, at: ctx.at, by: ctx.by, result: '已驳回', note: '发票不对', stampFiles: b.stampFiles, invFiles: [] }])
    expect(p.log.detail).toBe('发票不对（第 1 轮材料已归档）')
    expect(checkFinConfirm(false, '')).toBe('驳回意见必填')
    expect(checkFinConfirm(true, '')).toBe('')
  })
})

describe('付款环节 payFailPatch / repayPatch / payNotePatch', () => {
  it('失败只落态, 不留成本快照(没打出去就不算成本)', () => {
    const p = payFailPatch(bill({ state: BILL_TRANSITIONS.pay.from, costAt: '', costNode: '' }), '账户冻结', ctx)
    expect(p.patch).toEqual({ state: BILL_OFF.fail })
    expect(p.log.detail).toBe('支付失败：账户冻结')
  })
  it('重新发起付款回「待付款」, 原因必填', () => {
    const b = bill({ state: BILL_OFF.fail })
    expect(checkRepay('')).toBe('请写明失败原因或处理动作，便于对账追溯')
    expect(repayPatch(b, '换卡重发', ctx).patch).toEqual({ state: BILL_TRANSITIONS.pay.from })
  })
  it('打款备注: 没改动回 null, 清空记成「—」', () => {
    expect(payNotePatch(bill({ payNote: 'A' }), 'A', ctx)).toBeNull()
    expect(payNotePatch(bill({ payNote: '' }), '', ctx)).toBeNull()
    const p = payNotePatch(bill({ payNote: 'A' }), '', ctx)!
    expect(p).toEqual({ payNote: '', payNoteLogs: [{ at: ctx.at, who: ctx.by, from: 'A', to: '—' }] })
  })
  it('备注必须带结算单号(流水反查结算链靠它)', () => {
    expect(billPayNoteText({ id: 'SB-2607-S001', payNote: '外协' })).toBe('外协 SB-2607-S001')
    expect(billPayNoteText({ id: 'SB-2607-S001', payNote: '' })).toBe('SB-2607-S001')
  })
})
