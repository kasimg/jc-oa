// @vitest-environment jsdom
// U08 · 结算域两链的「实际审批人 = 姓名 + 账号」(甲方需求 0924-2 第 4 条 / TASKS U08)
//
// 钉的是三条容易写歪的地方:
//  ① 账号与显示名**同时落**在两链上(申请 steps / 结算单 logs+genAcct)，展示层只是把它们拼出来；
//  ② 账号说不出就留空 —— 「谁批的记谁的账号」，留痕人不是会话本人时(门户代点供应商那一格、
//     别人替发起人提交草稿)宁可显「—」也不把会话账号顶上去，那是往别人头上记一次审批；
//  ③ 演示档/历史行**不回填不猜**(甲方原话)，所以种子里一步的 acct 恒为空。
// 涉权限与账号的**验收**固定真库链(浏览器那一步)，本文件只是机械回归，不替代它。
import { describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createApp } from 'vue'
import ApprovalFlow from '@/components/ApprovalFlow.vue'
import { applyFlow, applyStepPlan, billFlow, billSteps } from '@/biz/settle'
import type { ApplyFlowNode } from '@/biz/settle'
import { SETTLE_APPLIES, approveBill, passApply, rejectApply } from '@/data/settles'
import type { SettleApply, SettleBill, SettleStep } from '@/data/settles'
import { flushPromises } from './helpers/flushPromises'


/** 会话存根: 显示名「林川」/ 账号「linchuan」两个键分开, 正是 U08 要各自落的那两样 */
localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'linchuan', name: '林川', role: '商务专员' }))

function ap(state: string, over: Partial<SettleApply> = {}): SettleApply {
  return {
    id: 'SA-U08-001', at: '2026-09-01 10:00', pm: '沈枭雄', sup: 'S001', proj: 'PRJ-D101',
    month: '2026-09', payMonth: '2026-09', payer: '镇江嘉创', way: '月末全付',
    state, ver: 1, note: '', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, bonus: 0, note: '' }],
    ...over,
  } as SettleApply
}

/** 一条已完成的申请留痕: 默认账号空的(历史行形状), 用 over 补 acct 才是「本轮回写」 */
function step(over: Partial<SettleStep> = {}): SettleStep {
  return { node: '商务审批', ok: true, who: '林川', role: '商务专员', at: '2026-09-02 09:00', note: '', ...over }
}

function bill(over: Partial<SettleBill> = {}): SettleBill {
  return {
    id: 'SB-U08-S001', sup: 'S001', payer: '镇江嘉创', month: '2026-09', payMonth: '2026-09',
    amount: 100, bonus: 0, state: '待财务审批', mid: 0, end: 100, bank: '', acct: '6222****',
    applies: ['SA-U08-001'], released: [], genAt: '2026-09-02', genBy: '张云', genAcct: 's001',
    batchNote: '', payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '',
    periods: ['2026-09'], supplement: false, ver: 1, rejectNote: '', rounds: [],
    stampFiles: [], invFiles: [], logs: [],
    ...over,
  } as SettleBill
}

describe('规则层: 计划里的留痕同时带显示名与账号', () => {
  it('ctx.acct 落到 step.acct; 没给就是空串(展示层显「—」)', () => {
    const withAcct = applyStepPlan(ap('待商务审批'), 'pass', { by: '林川', acct: 'linchuan', at: '2026-09-26 10:00' })
    expect(withAcct?.step).toMatchObject({ node: '商务审批', who: '林川', acct: 'linchuan' })
    const without = applyStepPlan(ap('待商务审批'), 'pass', { by: '林川', at: '2026-09-26 10:00' })
    expect(without?.step.acct).toBe('')
  })
  it('驳回那一支也带 (同一份 ctx 走到底, 不留「只有通过才记账号」的缝)', () => {
    const p = applyStepPlan(ap('待财务审批'), 'reject', { by: '周敏', acct: 'zhoumin', note: '单价对不上', at: 'x' })
    expect(p?.step).toMatchObject({ node: '财务审批', who: '周敏', acct: 'zhoumin', ok: false })
  })
})

describe('落库段 mock 轨: 账号只在留痕人确实是会话本人时才带', () => {
  it('会话本人点「通过」→ 姓名与账号一起落', async () => {
    const a = ap('待商务审批')
    await passApply(a)
    expect(a.steps[0]).toMatchObject({ node: '商务审批', who: '林川', acct: 'linchuan' })
  })
  it('代点供应商那一格(who=对接人)→ 记对接人名, 账号留空不猜', async () => {
    const a = ap('待供应商确认')
    await passApply(a, '张云')
    expect(a.steps[0]).toMatchObject({ node: '供应商确认', who: '张云', acct: '' })
  })
  it('驳回同一条规则', async () => {
    const a = ap('待财务审批')
    await rejectApply(a, '单价对不上')
    expect(a.steps[0]).toMatchObject({ node: '财务审批', who: '林川', acct: 'linchuan' })
  })
  it('结算单第一关: 留痕带账号, 且不占用行上「收款账号」那一格; 账户发起时已绑, 审批不改绑', async () => {
    const b = bill({ bank: '工行', acct: '6222****9108' })
    await approveBill(b, true)
    const l = b.logs[0]
    expect(l).toMatchObject({ act: '财务审批通过', who: '林川', acct: 'linchuan' })
    expect(b.acct).toBe('6222****9108')
    expect(l!.detail).toContain('6222****9108')
  })
})

describe('时间线: 两链各节点透传账号', () => {
  it('申请链: 已完成节点出 acct; 历史步没有这一键就出空串', () => {
    const nodes = applyFlow(ap('待财务审批', { steps: [step({ node: 'PM 提交', who: '沈枭雄', role: '项目经理', acct: 'shenxy' }), step({ acct: 'linchuan' })] }), [])
    expect(nodes[1]).toMatchObject({ n: '商务审批', who: '林川', acct: 'linchuan' })
    expect(nodes[0]).toMatchObject({ n: 'PM 提交', who: '沈枭雄', acct: 'shenxy' })
    expect(applyFlow(ap('待财务审批', { steps: [step()] }), [])[1].acct).toBe('')
  })
  it('未到/只读镜像节点不编造审批人', () => {
    const nodes = applyFlow(ap('已结算', { steps: [step()] }), [bill()])
    expect(nodes.find((x) => x.n === '财务审批')?.acct).toBe('')
    expect(nodes.find((x) => x.mirror)?.acct).toBe('')
  })
  it('结算单链: 「供应商发起」吃 genBy+genAcct, 其余节点吃 logs[].acct', () => {
    const b = bill({
      state: '待付款',
      logs: [
        { at: '2026-09-02 10:00', act: '发起结算单', who: '张云', acct: 's001', detail: '' },
        { at: '2026-09-03 10:00', act: '财务审批通过', who: '周敏', detail: '' },
        { at: '2026-09-04 10:00', act: '上传材料并确认', who: '张云', acct: 's001', detail: '' },
        { at: '2026-09-05 10:00', act: '财务确认', who: '周敏', acct: 'zhoumin', detail: '' },
      ],
    })
    const byName = (n: string): ApplyFlowNode => billFlow(b).find((x) => x.n === n)!
    expect(billSteps(b)[0]).toMatchObject({ node: '供应商发起', who: '张云', acct: 's001' })
    expect(byName('财务审批')).toMatchObject({ who: '周敏', acct: '' })
    expect(byName('财务确认')).toMatchObject({ who: '周敏', acct: 'zhoumin' })
    expect(byName('付款')).toMatchObject({ st: 'cur', who: '', acct: '' })
  })
})

describe('展示层: 节点条上「角色 · 姓名（账号）」', () => {
  async function render(flow: ApplyFlowNode[]): Promise<string> {
    const app = createApp(ApprovalFlow, { flow })
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await flushPromises()
    const text = el.textContent ?? ''
    app.unmount()
    el.remove()
    return text
  }

  it('有账号 → 姓名（账号）', async () => {
    const text = await render(applyFlow(ap('待财务审批', { steps: [step({ acct: 'linchuan' })] }), []))
    expect(text).toContain('商务')
    expect(text).toContain('林川（linchuan）')
  })
  it('无账号(历史行/演示档) → 纯姓名, 不回填不猜 (旧「（—）」占位 2026-10-19 退役)', async () => {
    const text = await render(applyFlow(ap('待财务审批', { steps: [step()] }), []))
    expect(text).toContain('林川')
    expect(text).not.toContain('（—）')
  })
  it('演示种子一步都没有账号 (账号那列只由真实点击或后端回读带进来)', () => {
    for (const a of SETTLE_APPLIES) {
      for (const s of a.steps) expect(s.acct || '', `${a.id}/${s.node}`).toBe('')
    }
  })
})
