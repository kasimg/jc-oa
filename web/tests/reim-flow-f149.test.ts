// F149 · 报销链审批节点条单源 reimFlow（甲方 0923-2#5「流程阶段流转展示统一放最下方，
// 节点展示方式照原 UI 还原」）
//
// 钉的形状:
//  ① 节点序照 SRC REIM_NODES 四格（报销人发起/财务审批/总经办审批/付款），四态由状态机推；
//  ② 留痕 what 是完整句子不是节点名，按前缀映射；ver+1 重提后「发起」取**最新**一条；
//  ③ 已驳回照本仓 settle/instFlow 先例：回发起那格标 no 并挂最新驳回意见的说明半句
//     （SRC 是停在发起格 cur —— 四态色语义两版一致，取全站统一，落地后纠错已记）;
//  ④ 产出满足 ApprovalFlowNode 结构子集（查看抽屉最下方的「审批节点」卡直接喂组件）。
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { REIMBURSEMENTS, type Reimbursement } from '@/data/reimbursements'
import { REIM_FLOW_NODES, reimFlow } from '@/biz/reim'

const byId = (id: string): Reimbursement => {
  const r = REIMBURSEMENTS.find((x) => x.id === id)
  if (!r) throw new Error(`种子缺 ${id}`)
  return r
}

describe('reimFlow: 节点四态由状态机推', () => {
  it('节点序/角色/动作说明照 SRC REIM_NODES', () => {
    expect(REIM_FLOW_NODES.map((n) => [n.n, n.kind, n.role, n.act])).toEqual([
      ['报销人发起', '业务', '报销人', '提交（必须上传发票）'],
      ['财务审批', '财务', '财务', '通过（定用途 + 打款备注）/ 驳回'],
      ['总经办审批', '业务', '总经理', '通过（生成付款待办）/ 驳回'],
      ['付款', '财务', '财务', '网银线下付款 + 流水回传匹配'],
    ])
  })

  it('待财务审批: 发起已过，财务审批是当前格', () => {
    const flow = reimFlow(byId('BXMU3YPI9Q'))
    expect(flow.map((n) => n.st)).toEqual(['done', 'cur', 'wait', 'wait'])
    expect(flow[0]).toMatchObject({ who: '演示助理乙', at: '2026-09-16 18:22:25' })
  })

  it('待付款: 前三格 done、付款是当前格（总经办通过那格取通过留痕）', () => {
    const flow = reimFlow(byId('BXMU9NHRQN'))
    expect(flow.map((n) => n.st)).toEqual(['done', 'done', 'done', 'cur'])
    expect(flow[1]).toMatchObject({ who: '管理员' })
    expect(flow[2]).toMatchObject({ who: '管理员', at: '2026-09-20 18:06:11' })
  })

  it('已付款: 四格全 done，付款格=支付成功那条', () => {
    const flow = reimFlow(byId('BXMU2K8FDR'))
    expect(flow.map((n) => n.st)).toEqual(['done', 'done', 'done', 'done'])
    expect(flow[3]).toMatchObject({ who: '周敏', at: '2026-09-15 16:32:08' })
  })

  it('已驳回 ver2: 发起格 no 挂最新驳回意见，其余格 wait（被驳的中间历程归留痕段管）', () => {
    const flow = reimFlow(byId('BXMUC5R1QZ'))
    expect(flow.map((n) => n.st)).toEqual(['no', 'wait', 'wait', 'wait'])
    expect(flow[0]).toMatchObject({ note: '非项目费用需事前报备，本笔不予报销' })
    expect(flow[1]!.note).toBe('')
  })

  it('已驳回格不挂经办人（与 settle buildFlow 先例一致：no 格只挂意见，人看留痕段）', () => {
    const rejected = reimFlow(byId('BXMUC5R1QZ'))
    expect(rejected[0]!.who).toBe('')
  })

  it('重提后「发起」格取最新一条（重提人），不是首个发起人', () => {
    const r: Reimbursement = {
      ...byId('BXMU3YPI9Q'),
      logs: [
        { at: '2026-09-01 10:00:00', who: '甲', what: '发起报销申请' },
        { at: '2026-09-02 10:00:00', who: '乙', what: '修改并重新提交（第 2 版）' },
      ],
    }
    expect(reimFlow(r)[0]).toMatchObject({ st: 'done', who: '乙', at: '2026-09-02 10:00:00' })
  })

  it('产出的每一格都满足 ApprovalFlowNode 结构（st 合法、n 非空）', () => {
    for (const r of REIMBURSEMENTS) {
      for (const nd of reimFlow(r)) {
        expect(['done', 'cur', 'wait', 'no']).toContain(nd.st)
        expect(nd.n).toBeTruthy()
      }
    }
  })
})
