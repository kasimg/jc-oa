// 刀① 单人节点形状 + 员工标签条件摘要钉:
// 单人 = mode 单值 (不加新键) / 单人只开放三型范围 / 单人禁自选追加 / 存量三值往返字节等价;
// 员工标签条件摘要恒非空 (台账有名拼名、无名拼个数), 不再落「未设置条件」。
import { afterEach, describe, expect, it } from 'vitest'
import { NODE_APPROACHES, isSingleMode, parseFlowTree, serializeFlowTree, sourceOptionsForMode, type FlowNodeInput } from '@/data/approvalFlowShape'
import { branchSummary, conditionText, nodeSummaryWithSingle } from '@/data/approvalFlowCanvas'
import { ORG_EMPLOYEE_LABELS } from '@/data/orgLabel'

function node(over: Partial<FlowNodeInput> = {}): FlowNodeInput {
  return { kind: 'approver', mode: 'single', source: 'members', userIds: ['7'], ...over }
}

afterEach(() => {
  ORG_EMPLOYEE_LABELS.splice(0, ORG_EMPLOYEE_LABELS.length)
})

describe('单人节点形状', () => {
  it('mode=single 原样落 JSON (不加新键); parse 往返一致', () => {
    const json = serializeFlowTree([node()])
    expect(JSON.parse(json)).toEqual([{
      kind: 'approver', mode: 'single', source: 'members', userIds: ['7'],
    }])
    expect(parseFlowTree(json)[0]?.mode).toBe('single')
  })

  it('存量 sequence 节点往返字节等价 (mode 不受单人枚举影响)', () => {
    const json = serializeFlowTree([node({ mode: 'sequence', userIds: ['7', '8'] })])
    expect(JSON.parse(json)[0].mode).toBe('sequence')
  })

  it('单人 + 自选追加 → 序列化拒', () => {
    expect(() => serializeFlowTree([node({ allowAppend: true })])).toThrow('不支持')
  })

  it('单人 + 非三型范围 → 序列化拒', () => {
    expect(() => serializeFlowTree([node({ source: 'dept_leader', userIds: [] })])).toThrow('只支持')
  })

  it('单人部门（含下级）合法落 mode 单值 + deptIds', () => {
    const json = serializeFlowTree([node({ source: 'dept_subtree', userIds: [], deptIds: ['5'] })])
    expect(JSON.parse(json)[0]).toMatchObject({ mode: 'single', source: 'dept_subtree', deptIds: ['5'] })
  })

  it('方式/范围词表: 单人只出三型范围, 多人出全量九型 (V327 加指定角色)', () => {
    expect(sourceOptionsForMode('single').map((o) => o.key)).toEqual(['members', 'tag', 'dept_subtree'])
    expect(sourceOptionsForMode('sequence').length).toBe(9)
    expect(isSingleMode('single')).toBe(true)
    expect(isSingleMode('any')).toBe(false)
    expect(NODE_APPROACHES.single).toBe('single')
  })

  it('画布摘要: 单人成员显「单人 · 人名」, 单人部门/标签显「发起人从范围内选」', () => {
    expect(nodeSummaryWithSingle({ mode: 'single', kind: 'approver', source: 'members', userIds: ['7'] }))
      .toContain('单人 · ')
    expect(nodeSummaryWithSingle({ mode: 'single', kind: 'approver', source: 'dept_subtree', userIds: [], deptIds: ['5'] }))
      .toBe('单人 · 发起人从范围内选')
    expect(nodeSummaryWithSingle({ mode: 'sequence', kind: 'approver', source: 'members', userIds: ['7'] }))
      .not.toContain('单人')
  })
})

describe('员工标签条件摘要', () => {
  it('台账有名 → 按名顿号连; 无名 → 拼个数, 恒非空', () => {
    ORG_EMPLOYEE_LABELS.push(
      { id: '11', labelName: '财务负责', disabled: false, employeeNumber: 2, sort: 1, addDt: null },
      { id: '12', labelName: '运营组长', disabled: false, employeeNumber: 1, sort: 2, addDt: null },
    )
    const text = conditionText({
      dim: 'empTag', op: null, values: ['11', '12'], value: null, value2: null,
    })
    expect(text).toBe('员工标签 财务负责、运营组长')
    expect(conditionText({ dim: 'empTag', op: null, values: ['99'], value: null, value2: null }))
      .toBe('员工标签 1 个')
  })

  it('分支只有一条员工标签条件时不再落「未设置条件」', () => {
    const summary = branchSummary([{
      name: '条件1', priority: 1, nodes: [],
      conditions: [{ dim: 'empTag', op: null, values: ['99'], value: null, value2: null }],
    }])
    expect(summary).toContain('员工标签')
    expect(summary).not.toContain('未设置条件')
  })
})