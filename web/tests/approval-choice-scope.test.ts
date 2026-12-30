// v4 切片 D 申请人自选范围·web 配置侧 (D12/A22) — 钉三件:
//   ① serializeFlowTree 仅 applicant_choice 节点写 choiceScopeKind/Values (kind 0 只写型;
//      1/2/3 有型必配值, 非法/缺值抛人话; 其他来源脏键不写 = range 清空语义);
//   ② parseFlowTree 仅该来源折两键 (缺键折 null/[]; 非该来源脏键不入结构态);
//   ③ toFlowDefRow 第 5 参折 choiceUserIds (数组 → 字符串 id, null/缺键 → null 不限)。
import { describe, expect, it } from 'vitest'
import {
  INITIATOR_KINDS, NODE_KINDS, NODE_SOURCES, parseFlowTree, serializeFlowTree, toFlowDefRow,
  type ApprovalRouteNodeInput, type FlowNodeInput,
} from '@/data/approvalFlowShape'

function choiceNode(over: Partial<ApprovalRouteNodeInput> = {}): ApprovalRouteNodeInput {
  return {
    kind: NODE_KINDS.approver, mode: 'sequence', source: NODE_SOURCES.applicantChoice,
    userIds: [], ...over,
  }
}

/** 单叶树序列化 → 叶对象 */
function nodeJson(nd: ApprovalRouteNodeInput): Record<string, unknown> {
  const tree = JSON.parse(serializeFlowTree([nd as FlowNodeInput])) as Record<string, unknown>[]
  return tree[0]
}

describe('申请人自选范围序列化 (仅 applicant_choice 写键)', () => {
  it('kind=3 + 值 → 两键都写 (空白项滤掉)', () => {
    const json = nodeJson(choiceNode({
      choiceScopeKind: INITIATOR_KINDS.members, choiceScopeValues: [' 2 ', '', '3'],
    }))
    expect(json.choiceScopeKind).toBe(INITIATOR_KINDS.members)
    expect(json.choiceScopeValues).toEqual(['2', '3'])
  })

  it('kind=0 显式不限 → 只写型不写值', () => {
    const json = nodeJson(choiceNode({ choiceScopeKind: 0, choiceScopeValues: ['2'] }))
    expect(json.choiceScopeKind).toBe(0)
    expect(json).not.toHaveProperty('choiceScopeValues')
  })

  it('kind=1 缺值 → 保存拒; 非法型码 → 保存拒', () => {
    expect(() => serializeFlowTree([choiceNode({
      choiceScopeKind: INITIATOR_KINDS.dept, choiceScopeValues: [],
    }) as FlowNodeInput])).toThrow('自选范围选定类型后须至少选择一项')
    expect(() => serializeFlowTree([choiceNode({
      choiceScopeKind: 9, choiceScopeValues: ['1'],
    }) as FlowNodeInput])).toThrow('自选范围类型非法（须为 0 不限 / 1 部门含下级 / 2 标签 / 3 指定成员）')
  })

  it('非 applicant_choice 节点带脏范围键 → 两键不写 (切来源清空语义)', () => {
    const json = nodeJson({
      kind: NODE_KINDS.approver, mode: 'sequence', source: NODE_SOURCES.members,
      userIds: ['1'], choiceScopeKind: 3, choiceScopeValues: ['2'],
    })
    expect(json).not.toHaveProperty('choiceScopeKind')
    expect(json).not.toHaveProperty('choiceScopeValues')
  })

  it('applicant_choice 缺键 = 不限 → 两键均不写 (存量树字节不变)', () => {
    const json = nodeJson(choiceNode())
    expect(json).not.toHaveProperty('choiceScopeKind')
    expect(json).not.toHaveProperty('choiceScopeValues')
  })
})

describe('申请人自选范围解析回显', () => {
  it('读两键还原 (数字 id 折字符串); 缺键折 null/[]', () => {
    const [scoped] = parseFlowTree(JSON.stringify([{
      kind: 'approver', mode: 'sequence', source: 'applicant_choice',
      choiceScopeKind: 1, choiceScopeValues: [3, 4],
    }]))
    expect(scoped.choiceScopeKind).toBe(INITIATOR_KINDS.dept)
    expect(scoped.choiceScopeValues).toEqual(['3', '4'])
    const [plain] = parseFlowTree(JSON.stringify([{
      kind: 'approver', mode: 'sequence', source: 'applicant_choice', userIds: [],
    }]))
    expect(plain.choiceScopeKind).toBeNull()
    expect(plain.choiceScopeValues).toEqual([])
  })

  it('非 applicant_choice 脏键 → 不入结构态', () => {
    const [nd] = parseFlowTree(JSON.stringify([{
      kind: 'approver', mode: 'sequence', source: 'members', userIds: ['1'],
      choiceScopeKind: 2, choiceScopeValues: ['9'],
    }]))
    expect(nd.choiceScopeKind).toBeUndefined()
    expect(nd.choiceScopeValues).toBeUndefined()
  })

  it('往返: parse → serialize 规范形状不变', () => {
    const json = JSON.stringify([{
      kind: 'approver', mode: 'sequence', source: 'applicant_choice', userIds: [],
      choiceScopeKind: 3, choiceScopeValues: ['7'],
    }])
    expect(serializeFlowTree(parseFlowTree(json))).toBe(json)
  })
})

describe('flowdef 读口 choiceUserIds 折行', () => {
  it('第 5 参数组 → 字符串 id 数组; null/缺键 → null (不限)', () => {
    expect(toFlowDefRow({ id: '1' }, null, null, null, ['2', '3']).choiceUserIds)
      .toEqual(['2', '3'])
    expect(toFlowDefRow({ id: '1' }, null, null, null, null).choiceUserIds).toBeNull()
    expect(toFlowDefRow({ id: '1' }).choiceUserIds).toBeNull()
  })
})