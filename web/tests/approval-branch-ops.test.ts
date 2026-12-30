// 刀B 条件分支画布重塑: 吞尾巴/重排/解散纯函数钉行为 (设计器此前零测试)。
// 语义 2026-10-28 grilling 定稿: 任意 + 上加条件分支 = 下方尾巴整段进默认列 (尾巴是
// 分叉组即「包裹」特例); 删到只剩默认列 = 默认列拼回主线; 优先级 = 位置自动编号;
// 每分支点分支数 ≤10 (后端 FLOW_TREE_MAX_BRANCHES 同值)。
// 刀3: nodeSummary 指定成员人名摘要 (台账注入三态) + 分支头词面钉。
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import { PERSON_ACCOUNTS } from '../src/data/personSource'
import {
  FLOW_TREE_BRANCH_MAX, NODE_KINDS, branchSummary, conditionText, initiatorNodeText,
  insertBranchWithTail, newBranchNode, newBranchRow, newBranchSeedNodes, newInitiatorNode,
  nodePlaceholderText, nodeSummary, parseFlowTree,
  renumberBranches, removeBranchAndMaybeDissolve, serializeFlowTree,
  type ApprovalRouteNodeInput, type FlowConditionInput, type FlowNodeInput,
} from '../src/data/approval'

function leaf(tag: string): ApprovalRouteNodeInput {
  return { kind: NODE_KINDS.approver, mode: 'sequence', source: 'members', userIds: [tag] }
}

function fork(): FlowNodeInput {
  return newBranchNode()
}

describe('newBranchRow / newBranchNode', () => {
  it('分支行自动名「条件n」+ 优先级 = 位次 + 空部门条件占位 + 空白审批/抄送种子列', () => {
    const row = newBranchRow(2)
    expect(row.name).toBe('条件2')
    expect(row.priority).toBe(2)
    expect(row.conditions).toHaveLength(1)
    expect(row.conditions[0].dim).toBe('dept')
    expect(row.conditions[0].values).toEqual([])
    expect(row.nodes.map((n) => n.kind)).toEqual([NODE_KINDS.approver, NODE_KINDS.cc])
    expect(row.nodes.every((n) => n.source === 'members' && !n.userIds.length)).toBe(true)
  })

  it('新分支列种子 = 空白审批 + 空白抄送 (企微同款占位)', () => {
    const seed = newBranchSeedNodes()
    expect(nodePlaceholderText(seed[0])).toBe('请选择审批人')
    expect(nodePlaceholderText(seed[1])).toBe('请选择抄送人')
  })

  it('分叉组节点自带「条件1」种子臂 + 空默认列', () => {
    const nd = fork()
    expect(nd.kind).toBe(NODE_KINDS.branch)
    expect(nd.branches).toHaveLength(1)
    expect(nd.branches?.[0].name).toBe('条件1')
    expect(nd.branches?.[0].nodes.map((n) => n.kind)).toEqual([NODE_KINDS.approver, NODE_KINDS.cc])
    expect(nd.defaultNodes).toEqual([])
  })

  it('占位文案: 已配置/非成员源返回 null', () => {
    expect(nodePlaceholderText(leaf('a'))).toBeNull()
    expect(nodePlaceholderText({ ...leaf('a'), userIds: [] })).toBe('请选择审批人')
  })
})

describe('insertBranchWithTail (吞尾巴)', () => {
  it('中间插入: 尾巴整段搬进默认列, 主线只剩分叉组, 新臂自带种子列', () => {
    const list = [leaf('a'), leaf('b'), leaf('c')]
    insertBranchWithTail(list, 1)
    expect(list).toHaveLength(2)
    const nd = list[1] as FlowNodeInput
    expect(nd.kind).toBe(NODE_KINDS.branch)
    expect(nd.defaultNodes?.map((n) => n.userIds?.[0])).toEqual(['b', 'c'])
    expect(nd.branches?.[0].name).toBe('条件1')
    expect(nd.branches?.[0].nodes.map((n) => n.kind)).toEqual([NODE_KINDS.approver, NODE_KINDS.cc])
  })

  it('尾部插入: 尾巴为空, 默认列空链', () => {
    const list = [leaf('a')]
    insertBranchWithTail(list, 1)
    const nd = list[1] as FlowNodeInput
    expect(nd.kind).toBe(NODE_KINDS.branch)
    expect(nd.defaultNodes).toEqual([])
  })

  it('尾巴是分叉组 = 包裹特例: 旧组整组进新组默认列', () => {
    const old = fork()
    old.defaultNodes = [leaf('x')]
    const list: ApprovalRouteNodeInput[] = [old]
    insertBranchWithTail(list, 0)
    expect(list).toHaveLength(1)
    const fresh = list[0] as FlowNodeInput
    expect(fresh).not.toBe(old)
    expect(fresh.defaultNodes).toEqual([old])
  })
})

describe('serializeFlowTree 空白成员节点闸', () => {
  it('种子未配置即保存: 原句拦 (同后端 TEXT_MEMBERS_EMPTY)', () => {
    const nd = newBranchNode()
    const arm = newBranchRow(1)
    arm.conditions = [{ dim: 'dept', op: null, values: ['1'], value: null, value2: null }]
    nd.branches = [arm]
    nd.defaultNodes = [leaf('d')]
    expect(() => serializeFlowTree([nd])).toThrow('指定成员节点不能为空')
  })

  it('全树配齐成员: 放行', () => {
    const nd = newBranchNode()
    const arm = newBranchRow(1)
    arm.nodes = [leaf('a'), { kind: NODE_KINDS.cc, mode: 'sequence', source: 'members', userIds: ['b'] }]
    arm.conditions = [{ dim: 'dept', op: null, values: ['1'], value: null, value2: null }]
    nd.branches = [arm]
    nd.defaultNodes = [leaf('d')]
    expect(() => serializeFlowTree([nd])).not.toThrow()
  })
})

describe('conditionText / branchSummary 空值跳过 (刀3 金额 null 根治)', () => {
  const emptyAmount: FlowConditionInput = { dim: 'amount', op: 1, values: [], value: null, value2: null }
  const validDept: FlowConditionInput = { dim: 'dept', op: null, values: ['1', '2'], value: null, value2: null }

  it('数值维空值条件: conditionText 折空串整条跳过 (金额/时长/时长天)', () => {
    expect(conditionText(emptyAmount)).toBe('')
    expect(conditionText({ ...emptyAmount, dim: 'duration' })).toBe('')
    expect(conditionText({ ...emptyAmount, dim: 'durationDays' })).toBe('')
  })

  it('数值维有值: 摘要照拼 (口径不变)', () => {
    expect(conditionText({ ...emptyAmount, value: 100 })).toBe('金额 大于100')
  })

  it('branchSummary: 空值条件滤段, 只出有效条件词', () => {
    expect(branchSummary([{ name: '条件1', priority: 1, conditions: [emptyAmount, validDept], nodes: [] }]))
      .toBe('条件1(部门 2 个)')
  })

  it('branchSummary: 分支条件全空折「未配条件」(分支头文案承接)', () => {
    expect(branchSummary([{ name: '条件1', priority: 1, conditions: [emptyAmount], nodes: [] }]))
      .toBe('条件1(未配条件)')
  })

  it('serializeFlowTree 保存闸: 分支含空值数值维条件原句拦 (前后端双闸的前端半)', () => {
    const nd = newBranchNode()
    const arm = newBranchRow(1)
    arm.nodes = [leaf('a')]
    arm.conditions = [emptyAmount]
    nd.branches = [arm]
    nd.defaultNodes = [leaf('d')]
    expect(() => serializeFlowTree([nd])).toThrow('「金额」条件缺少比较值')
  })
})

describe('conditionText 时长（天）维 (durationDays 不再落金额兜底)', () => {
  function row(dim: string, op: number, value: number | null, value2: number | null): FlowConditionInput {
    return { dim, op, values: [], value, value2 }
  }

  const CASES: [string, string, number, number | null, number | null, string][] = [
    ['duration 大于', 'duration', 1, 2, null, '时长 大于2h'],
    ['duration 介于', 'duration', 6, 2, 5, '时长 介于2~5h'],
    ['durationDays 大于', 'durationDays', 1, 3, null, '时长（天） 大于3'],
    ['durationDays 介于', 'durationDays', 6, 3, 7, '时长（天） 介于3~7'],
    ['amount 大于', 'amount', 1, 100, null, '金额 大于100'],
  ]

  it.each(CASES)('%s → 用户可见词面照拼', (_name, dim, op, value, value2, expected) => {
    expect(conditionText(row(dim, op, value, value2))).toBe(expected)
  })

  it('durationDays 有值不出「金额」字样', () => {
    expect(conditionText(row('durationDays', 1, 3, null))).not.toContain('金额')
    expect(conditionText(row('durationDays', 6, 3, 7))).not.toContain('金额')
  })

  it('durationDays 空值仍返空串 (既有空值跳过行为不回归)', () => {
    expect(conditionText(row('durationDays', 1, null, null))).toBe('')
  })
})

describe('renumberBranches', () => {
  it('优先级重排 = 数组位次 1..n', () => {
    const nd = fork()
    nd.branches = [
      { name: 'x', priority: 7, conditions: [], nodes: [] },
      { name: 'y', priority: 3, conditions: [], nodes: [] },
      newBranchRow(3),
    ]
    renumberBranches(nd)
    expect(nd.branches.map((b) => b.priority)).toEqual([1, 2, 3])
  })
})

describe('removeBranchAndMaybeDissolve', () => {
  it('还剩非默认分支: 只删重排, 不解散', () => {
    const nd = fork()
    nd.branches?.push(newBranchRow(2))
    nd.defaultNodes = [leaf('d')]
    const list: ApprovalRouteNodeInput[] = [leaf('a'), nd]
    const dissolved = removeBranchAndMaybeDissolve(list, 1, 0)
    expect(dissolved).toBe(false)
    expect(list).toHaveLength(2)
    expect((list[1] as FlowNodeInput).branches?.map((b) => b.priority)).toEqual([1])
    expect((list[1] as FlowNodeInput).defaultNodes?.[0].userIds?.[0]).toBe('d')
  })

  it('删到只剩默认列: 默认列内容拼回主线原位 (吞尾巴逆操作)', () => {
    const nd = fork()
    nd.defaultNodes = [leaf('d1'), leaf('d2')]
    const list: ApprovalRouteNodeInput[] = [leaf('a'), nd]
    const dissolved = removeBranchAndMaybeDissolve(list, 1, 0)
    expect(dissolved).toBe(true)
    expect(list.map((n) => n.userIds?.[0])).toEqual(['a', 'd1', 'd2'])
  })

  it('默认列为空时解散 = 分叉组直接移除', () => {
    const list: ApprovalRouteNodeInput[] = [fork()]
    const dissolved = removeBranchAndMaybeDissolve(list, 0, 0)
    expect(dissolved).toBe(true)
    expect(list).toEqual([])
  })
})

describe('分支数上限', () => {
  it('每组 ≤10, 与后端 FLOW_TREE_MAX_BRANCHES 同值', () => {
    expect(FLOW_TREE_BRANCH_MAX).toBe(10)
  })
})

describe('nodeSummary 指定成员人名 (刀3: 惰性查 PERSON_ACCOUNTS 台账)', () => {
  afterEach(() => {
    PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length)
  })

  function putAccount(id: string, nickname: string): void {
    PERSON_ACCOUNTS.push({
      employeeId: id, empName: nickname, departmentId: '1', departmentName: '',
      userId: id, nickname, workStatus: 1, jobPositionId: '', jobPositionName: '',
    })
  }

  it.each([
    [['a', 'b', 'c'], '张三、李四 等 3 人'],
    [['a', 'b'], '张三、李四'],
    [['a'], '张三'],
  ])('台账全解析 members=%j → %s (前 2 名 + 等 N 人; ≤2 全显; 1 人单显)', (ids, expected) => {
    putAccount('a', '张三')
    putAccount('b', '李四')
    putAccount('c', '王五')
    expect(nodeSummary({ ...leaf(ids[0]!), userIds: ids })).toBe(expected)
  })

  it('台账未拉/全解析不到 → 折回「指定成员 · N 人」(人数恒准)', () => {
    expect(nodeSummary({ ...leaf('a'), userIds: ['x', 'y'] })).toBe('指定成员 · 2 人')
  })

  it('部分解析 (离职行不在台账) → 前 2 名 + 等 N 人, 总数按 userIds 计', () => {
    putAccount('a', '张三')
    expect(nodeSummary({ ...leaf('a'), userIds: ['a', 'x', 'y'] })).toBe('张三 等 3 人')
  })
})

describe('分支头摘要词面 (FlowCanvasList branchCondText, 刀3)', () => {
  it('空值条件滤段防尾随「·」+ 全空折「未设置条件」(源码文本钉, 防回潮)', () => {
    const src = readFileSync(
      resolve(import.meta.dirname, '../src/components/FlowCanvasList.vue'), 'utf8')
    expect(src).toContain(".filter(Boolean).join('·') || '未设置条件'")
    expect(src).not.toContain('请设置条件')
  })
})

// ──── 刀3 发起申请节点 (§3.1 树往返/存量字节/摘要) ────

describe('发起申请节点树往返 (kind=initiator)', () => {
  it('三型 + values 逐字节保真 (serialize → parse)', () => {
    for (const kind of [1, 2, 3]) {
      const tree: FlowNodeInput[] = [
        { ...newInitiatorNode(), initiatorKind: kind, values: ['7'] },
        leaf('a') as FlowNodeInput,
      ]
      const parsed = parseFlowTree(serializeFlowTree(tree))
      expect(parsed[0]).toMatchObject({ kind: 'initiator', initiatorKind: kind, values: ['7'] })
      expect(parsed[1]).toMatchObject({ kind: 'approver', userIds: ['a'] })
    }
  })

  it('values 空 = 全部 (序列化落空数组, 解析回来空数组)', () => {
    const node: FlowNodeInput = { ...newInitiatorNode(), values: [] }
    const [parsed] = parseFlowTree(serializeFlowTree([node, leaf('a') as FlowNodeInput]))
    expect(parsed.values).toEqual([])
  })

  it('initiatorKind 缺省/越界 → 序列化拒 (后端同口径前置)', () => {
    const [approver] = [leaf('a') as FlowNodeInput]
    expect(() => serializeFlowTree([
      { ...newInitiatorNode(), initiatorKind: null }, approver,
    ])).toThrow('发起申请节点须选择类型')
    expect(() => serializeFlowTree([
      { ...newInitiatorNode(), initiatorKind: 4 }, approver,
    ])).toThrow('发起申请节点须选择类型')
  })

  it('存量树 (无 initiator 节点) 序列化输出逐字节不变', () => {
    const tree: FlowNodeInput[] = [
      leaf('7') as FlowNodeInput,
      { kind: NODE_KINDS.cc, mode: 'sequence', source: 'members', userIds: ['8'] } as FlowNodeInput,
    ]
    expect(serializeFlowTree(tree)).toBe(
      '[{"kind":"approver","mode":"sequence","source":"members","userIds":["7"]},'
      + '{"kind":"cc","mode":"sequence","source":"members","userIds":["8"]}]')
  })

  it('initiator 不计入审批人计数 (纯 initiator 树仍拦「不含审批节点」)', () => {
    expect(() => serializeFlowTree([newInitiatorNode()])).toThrow('流程树不含任何审批节点')
  })

  it('位置闸: 第 2 位 initiator / 分支列里的 initiator 一律拒保存', () => {
    expect(() => serializeFlowTree([
      leaf('a') as FlowNodeInput, newInitiatorNode(),
    ])).toThrow('发起申请节点必须位于流程首位')
    const branch: FlowNodeInput = {
      kind: NODE_KINDS.branch, mode: 'sequence', source: 'members', userIds: [],
      branches: [{
        name: '条件1', priority: 1,
        conditions: [{ dim: 'dept', op: null, values: ['11'], value: null, value2: null }],
        nodes: [newInitiatorNode()],
      }],
      defaultNodes: [leaf('d') as FlowNodeInput],
    }
    expect(() => serializeFlowTree([branch])).toThrow('发起申请节点必须位于流程首位')
  })
})

describe('newInitiatorNode / initiatorNodeText', () => {
  it('种子 = 部门含下级 + 空值集 (空值集 = 全部人员可发起)', () => {
    const nd = newInitiatorNode()
    expect(nd.kind).toBe('initiator')
    expect(nd.initiatorKind).toBe(1)
    expect(nd.values).toEqual([])
  })

  it.each([
    [1, [], '全部'],
    [1, ['11'], '部门（含下级）1 个'],
    [2, ['21', '22'], '标签 2 个'],
    [3, ['7'], '指定成员 1 人'],
    [null, ['7'], '全部'],
  ] as const)('摘要 kind=%j values=%j → %s', (kind, values, expected) => {
    expect(initiatorNodeText({ initiatorKind: kind, values: [...values] })).toBe(expected)
  })
})
