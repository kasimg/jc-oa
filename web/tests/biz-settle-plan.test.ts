// 结算申请审批链规则层单测 (OPT-12) —— 借鉴 SRC/web/src/biz/__tests__/biz-project.test.js:1082-1135 的断言集。
// 钉的是「一条链怎么走」只有一份规则: 目标状态由 APPLY_STATE_AFTER + SETTLE_FLOW 查出来,
// 页面与数据层都不再自己推一遍。落库段(src/data/settles.ts)只写计划, 所以既测计划、也测计划==落库结果。
import { describe, expect, it, vi } from 'vitest'
// 落库段测的是 mock 轨语义: 缺省(未设置 VITE_API_DOMAINS)=全实 API, 须显式 stub 'mock'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  APPLY_NODES, APPLY_STATE_AFTER, NODE_ROLE, SETTLE_FLOW, SETTLE_RETURNED,
  applyFlow, applyNodeCands, applyNodeIdx, applyStepPlan, applyTone, checkSettleAction, payNodeText, supMonthApplies,
} from '@/biz/settle'
import { SETTLE_CHAIN, SETTLE_CHAIN_NODES } from '@/biz/state-texts.gen'
import { passApply, rejectApply, resubmitApply, submitDraft, withdrawApply } from '@/data/settles'
import type { SettleApply, SettleBill } from '@/data/settles'


const CTX = { by: '李四', at: '2026-09-26 10:00' }
const ACTS = ['submit', 'resubmit', 'pass', 'reject', 'withdraw'] as const

/** 会话存根: sessionName() 读 localStorage, node 环境没有 */
vi.stubGlobal('localStorage', {
  getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
  setItem: () => undefined,
  removeItem: () => undefined,
})

/** 最小假申请: 只给规则读到的键 */
function ap(state: string, over: Partial<SettleApply> = {}): SettleApply {
  return {
    id: 'SA-T-001', at: '2026-09-01 10:00', pm: '张三', sup: 'S001', proj: 'PRJ-D101',
    month: '2026-09', payMonth: '2026-09', payer: '镇江嘉创', way: '月末全付',
    state, ver: 1, note: '', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, bonus: 0, note: '' }],
    ...over,
  } as SettleApply
}

describe('审批链声明表与节点表自洽', () => {
  it('SETTLE_FLOW 链上每个在途态都有节点名与角色(草稿/终态除外)', () => {
    expect(SETTLE_FLOW.filter((s) => s !== '草稿' && s !== '已结算')).toEqual(Object.keys(NODE_ROLE))
  })

  it('★ C4 实序: 财务审批在链尾(server /pass status+1 即此序), 付款不占申请节点', () => {
    expect(SETTLE_FLOW).toEqual(['草稿', '待商务审批', '待供应商确认', '待总经办审批', '待财务审批', '已结算'])
    expect(APPLY_NODES.map((x) => x.n)).toEqual(['PM 提交', '商务审批', '供应商确认', '总经办审批', '财务审批'])
    expect(SETTLE_FLOW.join()).not.toContain('总经理')
    expect(NODE_ROLE['待总经办审批']).toEqual(['总经办审批', '总经办'])
    // 弹窗分组只读 APPLY_NODES.kind: 财务那一关标 财务, 其余业务
    expect(APPLY_NODES.filter((x) => x.kind === '财务').map((x) => x.state)).toEqual(['待财务审批'])
  })

  it('★ 链与 C2 生成物同源(防再漂): APPLY_NODES 即 SETTLE_CHAIN_NODES 派生, SETTLE_FLOW 就是 SETTLE_CHAIN', () => {
    expect([...SETTLE_FLOW]).toEqual([...SETTLE_CHAIN])
    expect(APPLY_NODES.map((x) => ({ n: x.n, state: x.state, role: x.role, code: x.code })))
      .toEqual(SETTLE_CHAIN_NODES.map((x) => ({ n: x.node, state: x.state, role: x.role, code: x.key })))
  })

  it('声明表的目标状态: 提交/重提落在链上, 驳回落在链外', () => {
    expect(SETTLE_FLOW).toContain(APPLY_STATE_AFTER.submit)
    expect(SETTLE_FLOW).toContain(APPLY_STATE_AFTER.resubmit)
    expect(SETTLE_FLOW).not.toContain(APPLY_STATE_AFTER.reject)
    expect(APPLY_STATE_AFTER.reject).toBe(SETTLE_RETURNED)
  })

  it('applyNodeIdx: 链上态给出序号, 链外的已回退给 -1, 已结算走完等于节点数', () => {
    expect(applyNodeIdx(ap('待商务审批'))).toBe(1)
    expect(applyNodeIdx(ap('待总经办审批'))).toBe(3)
    expect(applyNodeIdx(ap('待财务审批'))).toBe(4)
    expect(applyNodeIdx(ap('已结算'))).toBe(APPLY_NODES.length)
    expect(applyNodeIdx(ap(SETTLE_RETURNED))).toBe(-1)
  })
})

describe('结算申请审批链的执行（计划段）', () => {
  it('★ 出计划不改原行 —— 规则与落库分两段的前提', () => {
    const a = ap('待商务审批')
    const before = JSON.stringify(a)
    expect(applyStepPlan(a, 'pass', CTX)).not.toBeNull()
    expect(JSON.stringify(a)).toBe(before)
    expect(a.steps).toHaveLength(0)
  })

  it('提交草稿进商务审批, 留痕带单据原备注', () => {
    const p = applyStepPlan(ap('草稿', { note: '9 月结算' }), 'submit', { by: '张三', at: 'T' })!
    expect({ state: p.state, patch: p.patch, notify: p.notify }).toEqual({ state: '待商务审批', patch: {}, notify: '待商务审批' })
    expect(p.step).toMatchObject({ node: 'PM 提交', who: '张三', role: '项目经理', ok: true, note: '9 月结算' })
  })

  it('通过沿链往下走一格: 商务 → 供应商确认 → 总经办 → 财务(链尾)', () => {
    expect(applyStepPlan(ap('待商务审批'), 'pass', CTX)!.state).toBe('待供应商确认')
    expect(applyStepPlan(ap('待供应商确认'), 'pass', CTX)!.state).toBe('待总经办审批')
    const fin = applyStepPlan(ap('待总经办审批'), 'pass', CTX)!
    expect(fin.state).toBe('待财务审批')
    expect(fin.step).toMatchObject({ node: '总经办审批', role: '总经办', who: '李四', at: '2026-09-26 10:00' })
    expect(fin.notify).toBe('待财务审批')
    expect(fin.msg).toContain('财务审批')
  })

  it('★ 末节点通过是终态「已结算」, 通知对象就是终态本身, 不再往下走一格', () => {
    const f = applyStepPlan(ap('待财务审批'), 'pass', CTX)!
    expect(f.state).toBe('已结算')
    expect(f.step.node).toBe('财务审批')
    expect(f.notify).toBe('已结算')
    expect(f.msg).toContain('已结算')
  })

  it('★ 撤回只在商务审批前: 落回草稿、留痕「PM 撤回」、不通知任何人', () => {
    const p = applyStepPlan(ap('待商务审批'), 'withdraw', CTX)!
    expect({ state: p.state, patch: p.patch, notify: p.notify, msg: p.msg })
      .toEqual({ state: '草稿', patch: {}, notify: '', msg: '已撤回，明细已解锁' })
    expect(p.step).toMatchObject({ node: 'PM 撤回', role: '项目经理', ok: true, note: '商务审批前撤回修改' })
    // 过了商务再撤 / 还没提交 → 无事可做(后面几关核过的那一遍不能白核)
    expect(applyStepPlan(ap('待财务审批'), 'withdraw', CTX)).toBeNull()
    expect(applyStepPlan(ap('草稿'), 'withdraw', CTX)).toBeNull()
    expect(applyStepPlan(ap('已结算'), 'withdraw', CTX)).toBeNull()
  })

  it('链外态点通过 = 无事可做(草稿/已回退/已结算): 计划为 null, 由落库段静默', () => {
    expect(applyStepPlan(ap('草稿'), 'pass', CTX)).toBeNull()
    expect(applyStepPlan(ap(SETTLE_RETURNED), 'pass', CTX)).toBeNull()
    expect(applyStepPlan(ap('已结算'), 'pass', CTX)).toBeNull()
  })

  it('提交/重新提交各按窗口出计划: 在途态重提一张已提交过的单子 = 无事可做', () => {
    expect(applyStepPlan(ap('待商务审批'), 'submit', CTX)).toBeNull()
    expect(applyStepPlan(ap('待商务审批'), 'resubmit', CTX)).toBeNull()
    expect(applyStepPlan(ap(SETTLE_RETURNED), 'submit', CTX)).toBeNull()
    expect(applyStepPlan(ap('草稿'), 'resubmit', CTX)!.state).toBe('待商务审批')
  })

  it('★ 驳回一律回到发起人, 不退上一节点 —— 退一格的话中间几关谁也说不清重看过没有', () => {
    const r = applyStepPlan(ap('待财务审批'), 'reject', { ...CTX, note: '  单价对不上  ' })!
    expect(r.state).toBe(SETTLE_RETURNED)
    expect(r.patch).toEqual({ note: '单价对不上', ver: 2 })
    expect(r.step).toMatchObject({ node: '财务审批', role: '财务', ok: false, note: '单价对不上' })
    expect(r.notify).toBe('PM')
  })

  it('驳回时 ver 缺失按 1 起算(存量脏档不炸), 意见两侧空白不落库', () => {
    const r = applyStepPlan(ap('待商务审批', { ver: undefined as unknown as number }), 'reject', { by: 'a', at: 'b', note: '  改完再说 ' })!
    expect(r.patch).toEqual({ note: '改完再说', ver: 2 })
  })

  it('已结算之后的「财务驳回」链上已无当前节点, 留痕单独记节点名与角色', () => {
    const r = applyStepPlan(ap('已结算'), 'reject', { ...CTX, note: '与客户口径不一致' })!
    expect(r.state).toBe(SETTLE_RETURNED)
    expect(r.step).toMatchObject({ node: '财务驳回', role: '财务', ok: false })
    expect(r.patch).toEqual({ note: '与客户口径不一致', ver: 2 })
  })

  it('重新提交回商务审批并说明「修改后重新提交」(全链路重走, ver 不再 +1)', () => {
    const p = applyStepPlan(ap(SETTLE_RETURNED, { ver: 2 }), 'resubmit', CTX)!
    expect({ state: p.state, patch: p.patch, notify: p.notify, msg: p.msg })
      .toEqual({ state: '待商务审批', patch: {}, notify: '待商务审批', msg: '已重新提交，全链路重走' })
    expect(p.step).toMatchObject({ node: 'PM 提交', note: '修改后重新提交', ok: true })
  })
})

describe('动作窗口校验（计划段的守门）', () => {
  it('★ 驳回意见必填 —— 拿着「驳回」两个字不知道要改什么', () => {
    expect(checkSettleAction(ap('待商务审批'), 'reject', { note: '  ' })).toContain('必填')
    expect(checkSettleAction(ap('待商务审批'), 'reject')).toContain('必填')
    expect(checkSettleAction(ap('待商务审批'), 'reject', { note: '改付款方式' })).toBe('')
  })

  it('链外态不能被通过; 没在审批中/已结算的也不能驳回', () => {
    expect(checkSettleAction(ap('草稿'), 'pass')).toContain('不在审批链上')
    expect(checkSettleAction(ap('已结算'), 'pass')).toContain('不在审批链上')
    expect(checkSettleAction(ap(SETTLE_RETURNED), 'pass')).toContain('不在审批链上')
    expect(checkSettleAction(ap(SETTLE_RETURNED), 'reject', { note: 'x' })).toContain('不能驳回')
    expect(checkSettleAction(ap('草稿'), 'reject', { note: 'x' })).toContain('不能驳回')
  })

  it('提交/重新提交各自只在自己的窗口里可用', () => {
    expect(checkSettleAction(ap('草稿'), 'submit')).toBe('')
    expect(checkSettleAction(ap('待商务审批'), 'submit')).toContain('不是草稿')
    expect(checkSettleAction(ap(SETTLE_RETURNED), 'resubmit')).toBe('')
    expect(checkSettleAction(ap('待财务审批'), 'resubmit')).toContain('重新提交')
  })

  it('★ 提交硬前置: 供应商没账号就不许发(结算确认与上传材料都要他本人操作)', () => {
    const a = ap('草稿')
    // 判据由调用方现算注入(本仓无服务端通讯录); 没算过的调用方(F80 接线前)不被误拦
    expect(checkSettleAction(a, 'submit', { supHasAccount: false }))
      .toContain('这家供应商还没有系统账号')
    expect(checkSettleAction(a, 'submit', { supHasAccount: true })).toBe('')
    expect(checkSettleAction(a, 'submit')).toBe('')
  })

  it('撤回窗口: 只有待商务审批且发起人本人能撤', () => {
    expect(checkSettleAction(ap('待商务审批'), 'withdraw', { by: '张三' })).toBe('')
    expect(checkSettleAction(ap('待财务审批'), 'withdraw')).toContain('不能撤回')
    expect(checkSettleAction(ap('草稿'), 'withdraw')).toContain('不能撤回')
    expect(checkSettleAction(ap('待商务审批', { pm: '张三' }), 'withdraw', { by: '李四' })).toContain('发起人本人')
  })

  it('校验放行 <=> 计划非空(两把尺子不能各说各话)', () => {
    for (const s of [...SETTLE_FLOW, SETTLE_RETURNED]) {
      for (const act of ACTS) {
        const ok = checkSettleAction(ap(s), act, { note: '意见' }) === ''
        expect(`${s}/${act}/${ok}`).toBe(`${s}/${act}/${applyStepPlan(ap(s), act, { note: '意见' }) !== null}`)
      }
    }
  })
})

describe('落库段只写计划（规则只有一份）', () => {
  it('passApply 落的行 = 计划原样, 不额外改状态、不另推一格', async () => {
    const a = ap('待商务审批')
    // ctx 两键都给全: 数据层落库前会往同一份 ctx 里补会话账号 (U08), 只喂 by 会比出「计划少一格」的假差异
    const plan = applyStepPlan(a, 'pass', { by: '管理员', acct: 'admin' })!
    await passApply(a, '管理员')
    expect(a.state).toBe(plan.state)
    expect(a.steps).toHaveLength(1)
    expect({ ...a.steps[0]!, at: '' }).toEqual({ ...plan.step, at: '' })
  })

  it('rejectApply 落的 patch 与计划一致（ver+1、意见落单）', async () => {
    const a = ap('待供应商确认', { ver: 3 })
    await rejectApply(a, '扣罚口径与合同不符', '张云')
    expect(a.state).toBe(SETTLE_RETURNED)
    expect(a.ver).toBe(4)
    expect(a.note).toBe('扣罚口径与合同不符')
    expect(a.steps.at(-1)).toMatchObject({ node: '供应商确认', who: '张云', ok: false })
  })

  it('链外态的通过动作静默不动(与既有 mock 轨语义一致)', async () => {
    const a = ap('已结算', { steps: [{ node: '财务审批', ok: true, who: '周敏', role: '财务', at: 'T', note: '' }] })
    await passApply(a, '管理员')
    expect(a.steps).toHaveLength(1)
    expect(a.state).toBe('已结算')
  })

  it('提交草稿: PM 提交落在链首, 留痕人是发起人本人而不是代点的会话人', async () => {
    const a = ap('草稿', { pm: '沈枭雄', note: '先存一版' })
    await submitDraft(a)
    expect(a.state).toBe('待商务审批')
    expect(a.steps).toHaveLength(1)
    expect(a.steps[0]).toMatchObject({ node: 'PM 提交', who: '沈枭雄', role: '项目经理', note: '先存一版' })
  })

  it('重新提交: 在既有留痕后追加, 不改历史 ver', async () => {
    const a = ap(SETTLE_RETURNED, {
      ver: 2,
      steps: [{ node: '商务审批', ok: false, who: '林川', role: '商务专员', at: 'T', note: '口径不符' }],
    })
    await resubmitApply(a)
    expect(a.state).toBe('待商务审批')
    expect(a.ver).toBe(2)
    expect(a.steps).toHaveLength(2)
    expect(a.steps[1]).toMatchObject({ node: 'PM 提交', note: '修改后重新提交' })
  })

  it('撤回: 待商务审批 → 草稿, 留痕 PM 撤回落在链尾(不抹历史)', async () => {
    const a = ap('待商务审批', { pm: '管理员' })
    await withdrawApply(a)
    expect(a.state).toBe('草稿')
    expect(a.steps).toHaveLength(1)
    expect(a.steps[0]).toMatchObject({ node: 'PM 撤回', who: '管理员', role: '项目经理' })
  })

  it('过了商务的单子撤回无事可做 —— 行不动', async () => {
    const a = ap('待财务审批')
    await withdrawApply(a)
    expect(a.state).toBe('待财务审批')
    expect(a.steps).toHaveLength(0)
  })
})

describe('审批流节点与付款进度（F77, 时间线单源）', () => {
  /** 最小假结算单: payNodeText 只读 id/state/applies 三键 */
  const bill = (id: string, state: string, applies: string[]): SettleBill =>
    ({ id, state, applies }) as SettleBill

  it('payNodeText: 没挂单 = 待结算单生成, 挂上后跟着结算单状态走', () => {
    const a = ap('已结算')
    const bills = [bill('SB-1', '支付成功', [a.id]), bill('SB-2', '待付款', ['SA-OTHER'])]
    expect(payNodeText(bills, a)).toBe('已付款')
    expect(payNodeText([bill('SB-1', '待财务审批', [a.id])], a)).toBe('结算单待财务审批')
    expect(payNodeText([bill('SB-1', '待供应商上传确认', [a.id])], a)).toBe('待结算单确认')
    expect(payNodeText([bill('SB-1', '支付失败', [a.id])], a)).toBe('付款失败')
    expect(payNodeText([], a)).toBe('待结算单生成')
    // 已退回的单 applies 清空: 申请自然不再算在它名下
    expect(payNodeText([bill('SB-1', '已退回', [])], a)).toBe('待结算单生成')
  })

  it('★ applyFlow: 五节点 + 已结算尾部只读付款镜像, 中间不插付款节点', () => {
    const a = ap('已结算', {
      steps: ['PM 提交', '商务审批', '供应商确认', '总经办审批', '财务审批'].map((node, i) =>
        ({ node, ok: true, who: `经手${i}`, role: '—', at: `T${i}`, note: '' })),
    })
    const f = applyFlow(a, [bill('SB-1', '待付款', [a.id])])
    expect(f.map((x) => x.n)).toEqual(['PM 提交', '商务审批', '供应商确认', '总经办审批', '财务审批', '付款'])
    expect(f.slice(0, 5).every((x) => x.st === 'done')).toBe(true)
    const tail = f[5]!
    expect(tail).toMatchObject({ mirror: true, st: 'read', kind: '财务', note: '待付款', who: '', at: '' })
    // 在途单没有付款进度可看: 不挂尾节点
    expect(applyFlow(ap('待财务审批'), [])).toHaveLength(5)
  })

  it('在途单的当前节点标在链上, 已过节点带实际经办人', () => {
    const a = ap('待总经办审批', {
      steps: [
        { node: 'PM 提交', ok: true, who: '沈枭雄', role: '项目经理', at: 'T0', note: '9 月量' },
        { node: '商务审批', ok: true, who: '林川', role: '商务专员', at: 'T1', note: '通过' },
        { node: '供应商确认', ok: true, who: 'Ramon', role: '供应商', at: 'T2', note: '确认' },
      ],
    })
    const f = applyFlow(a, [])
    expect(f.map((x) => x.st)).toEqual(['done', 'done', 'done', 'cur', 'wait'])
    expect(f[1]).toMatchObject({ who: '林川', at: 'T1', note: '通过' })
    expect(f[3].who).toBe('')
  })

  it('★ 回退的单: 驳回标在实际驳回的那一关并带实际驳回人; 之前已过节点照常带审批人', () => {
    const a = ap(SETTLE_RETURNED, {
      note: '付款方式改月末全付',
      steps: [
        { node: 'PM 提交', ok: true, who: '白慧娟', role: '项目经理', at: 'T0', note: '9 月量' },
        { node: '商务审批', ok: false, who: '林川', acct: 'linchuan', role: '商务专员', at: 'T1', note: '付款方式与合同不符' },
      ],
    })
    const f = applyFlow(a, [])
    expect(f.map((x) => x.st)).toEqual(['done', 'no', 'wait', 'wait', 'wait'])
    expect(f[0]).toMatchObject({ who: '白慧娟', at: 'T0' })
    expect(f[1]).toMatchObject({ who: '林川', acct: 'linchuan', at: 'T1', note: '付款方式与合同不符' })
    expect(f[2]!.who).toBe('')
    // 没给意见/没有驳回留痕的老单也有兜底文案：落首个审批关，PM 提交仍是已过
    expect(applyFlow(ap(SETTLE_RETURNED), [])[1]!.note).toBe('已驳回，退回发起人')
    const legacy = applyFlow(ap(SETTLE_RETURNED, {
      steps: [{ node: 'PM 提交', ok: true, who: '白慧娟', role: '项目经理', at: 'T0', note: '' }],
    }), [])
    expect(legacy.map((x) => x.st)).toEqual(['done', 'no', 'wait', 'wait', 'wait'])
    expect(legacy[0]!.who).toBe('白慧娟')
  })

  it('回退在后段节点: 之前节点按各自留痕带审批人, 驳回关之后的格子是 wait', () => {
    const a = ap(SETTLE_RETURNED, {
      note: '金额与合同不符',
      steps: [
        { node: 'PM 提交', ok: true, who: '张云', acct: 'zhangyun', role: '项目经理', at: 'T0', note: '' },
        { node: '商务审批', ok: true, who: '李敏', acct: 'limin', role: '商务专员', at: 'T1', note: '' },
        { node: '供应商确认', ok: true, who: '王强', acct: 's0012', role: '供应商', at: 'T2', note: '' },
        { node: '总经办审批', ok: false, who: '周敏', acct: 'zhoumin', role: '总经办', at: 'T3', note: '金额与合同不符' },
      ],
    })
    const f = applyFlow(a, [])
    expect(f.map((x) => x.st)).toEqual(['done', 'done', 'done', 'no', 'wait'])
    expect(f[1]).toMatchObject({ who: '李敏', acct: 'limin' })
    expect(f[2]).toMatchObject({ who: '王强', acct: 's0012' })
    expect(f[3]).toMatchObject({ who: '周敏', acct: 'zhoumin', at: 'T3', note: '金额与合同不符' })
  })

  it('多轮重走: 每个节点只显示最新一轮的实际审批人', () => {
    const a = ap('待财务审批', {
      steps: [
        { node: 'PM 提交', ok: true, who: '白慧娟', role: '项目经理', at: 'T0', note: '' },
        { node: '商务审批', ok: true, who: '林川', acct: 'linchuan', role: '商务专员', at: 'T1', note: '' },
        { node: '供应商确认', ok: true, who: 'Ramon', acct: 's0004', role: '供应商', at: 'T2', note: '' },
        { node: '总经办审批', ok: true, who: '周敏', acct: 'zhoumin', role: '总经办', at: 'T3', note: '' },
        { node: '财务审批', ok: false, who: '林川', acct: 'linchuan', role: '财务', at: 'T4', note: '退回修改' },
        { node: 'PM 提交', ok: true, who: '白慧娟', role: '项目经理', at: 'T5', note: '修改后重新提交' },
        { node: '商务审批', ok: true, who: '李强', acct: 'liqiang', role: '商务专员', at: 'T6', note: '' },
        { node: '供应商确认', ok: true, who: 'Ramon', acct: 's0004', role: '供应商', at: 'T7', note: '' },
        { node: '总经办审批', ok: true, who: '周敏', acct: 'zhoumin', role: '总经办', at: 'T8', note: '' },
      ],
    })
    const f = applyFlow(a, [])
    expect(f.map((x) => x.st)).toEqual(['done', 'done', 'done', 'done', 'cur'])
    expect(f[0]).toMatchObject({ who: '白慧娟', at: 'T5' })
    expect(f[1]).toMatchObject({ who: '李强', acct: 'liqiang', at: 'T6' })
    expect(f[4]!.who).toBe('')
  })

  it('候选人按注入的档案现算: 商务那关只认项目商务负责人, 没指定就说清原因', () => {
    const a = ap('待财务审批')
    expect(applyNodeCands(a, '待商务审批', { bizOwners: ['林川', '李强'] }))
      .toEqual([{ name: '林川' }, { name: '李强' }])
    expect(applyNodeCands(a, '待财务审批', { finance: [{ name: '周敏', acct: 'zhoumin' }] }))
      .toEqual([{ name: '周敏', acct: 'zhoumin' }])
    expect(applyNodeCands(a, '待总经办审批', { gm: [{ name: '王建国' }] })).toEqual([{ name: '王建国' }])
    expect(applyNodeCands(a, '待供应商确认', { supplier: [{ name: '张云' }] })).toEqual([{ name: '张云' }])
    expect(applyNodeCands(a, '草稿', { supplier: [] })).toEqual([{ name: '张三' }])
    // 不注入上下文 = 说不出候选人, 节点上只留角色名(视图接线随 F81)
    expect(applyNodeCands(a, '待财务审批')).toEqual([])
    expect(applyFlow(a, [])[1]!.candsNote).toBe('')
    expect(applyFlow(a, [], { bizOwners: [] })[1]!.candsNote).toBe('项目未指定商务负责人')
  })
})

describe('supMonthApplies / applyTone (F73, 项目详情「供应商与量」副行口径)', () => {
  /** 收到时间 = 第一条「PM 提交」留痕, 无留痕退回发起时间 at (SRC biz/settle.js:292) */
  const sent = (a: SettleApply): string => a.steps.find((x) => x.node === 'PM 提交' && x.at)?.at || a.at
  it('草稿不算收到; 按提交时间落月, 不按结算周期月', () => {
    const submittedInAug = ap('待商务审批', { at: '2026-09-02 10:00', steps: [{ node: 'PM 提交', ok: true, who: '甲', role: '项目经理', at: '2026-08-30 09:00', note: '' }] })
    expect(sent(submittedInAug)).toBe('2026-08-30 09:00')
    const list = [submittedInAug, ap('草稿'), ap('已结算', { sup: 'S999' })]
    const r = supMonthApplies(list, 'PRJ-D101', 'S001', '2026-08')
    expect(r.total).toBe(1)
    expect(r.byState).toEqual([{ state: '待商务审批', n: 1 }])
    // 9 月视角: 该单已在 8 月发出, 9 月没收到新单
    expect(supMonthApplies(list, 'PRJ-D101', 'S001', '2026-09').total).toBe(0)
  })
  it('passed=已结算; byState 按本仓链序、回退排最后、0 张不出现', () => {
    const list = [
      ap('已结算', { at: '2026-09-03 10:00' }),
      ap('已结算', { at: '2026-09-04 10:00' }),
      ap('待财务审批', { at: '2026-09-05 10:00' }),
      ap(SETTLE_RETURNED, { at: '2026-09-06 10:00' }),
    ]
    const r = supMonthApplies(list, 'PRJ-D101', 'S001', '2026-09')
    expect(r.total).toBe(4)
    expect(r.passed).toBe(2)
    expect(r.byState.map((x) => x.state)).toEqual(SETTLE_FLOW.concat(SETTLE_RETURNED)
      .filter((s) => list.some((a) => a.state === s)))
    expect(r.byState[r.byState.length - 1]).toEqual({ state: SETTLE_RETURNED, n: 1 })
    expect(r.byState).not.toContainEqual({ state: '草稿', n: 0 })
  })
  it('applyTone: 已结算 up / 已回退 down / 草稿 mute / 在途 warn', () => {
    expect(applyTone('已结算')).toBe('up')
    expect(applyTone(SETTLE_RETURNED)).toBe('down')
    expect(applyTone('草稿')).toBe('mute')
    expect(applyTone('待财务审批')).toBe('warn')
  })
})
