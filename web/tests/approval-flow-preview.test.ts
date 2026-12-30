// 发起页链路预览解算单源 (审批解耦刀): resolveFlowPreview 按表单值解树 ——
// 假种/天数条件命中/兜底、申请人自选出手选信号 (确定 needsChoice + 摸糊 maybe 兜底)、
// 模板抄送节点收窄信号、部门/小时维判不了降级注明、spanDays 与后端同式 parity
import { describe, expect, it } from 'vitest'
import {
  APPROVAL_CUSTOM_TYPES, CONDITION_DIMS, DURATION_OP_BETWEEN, LEAVE_FORM_TYPE, NODE_KINDS,
  NODE_MODES, NODE_SOURCES, previewCondContext, resolveFlowPreview, spanDaysOf,
  type FlowConditionInput, type FlowNodeInput,
} from '@/data/approval'

const nameOf = (id: string): string => `用户${id}`

function leaf(kind: string, source: string, userIds: string[]): FlowNodeInput {
  return { kind, mode: NODE_MODES.sequence, source, userIds }
}

function cond(dim: string, values: string[]): FlowConditionInput {
  return { dim, op: null, values, value: null, value2: null }
}

/** 数值维条件 (op 码照后端 ApprovalDurationOpEnum: 6 = 介于) */
function numCond(dim: string, value: number, value2: number | null): FlowConditionInput {
  return { dim, op: value2 === null ? 2 : DURATION_OP_BETWEEN, values: [], value, value2 }
}

function branchNode(branches: FlowNodeInput['branches'], defaultNodes: FlowNodeInput[]): FlowNodeInput {
  return { ...leaf(NODE_KINDS.branch, NODE_SOURCES.members, []), branches, defaultNodes }
}

describe('resolveFlowPreview 链路预览解算', () => {
  it('假种条件命中 → 走命中臂; 未命中 → 走兜底列', () => {
    const tree: FlowNodeInput[] = [branchNode(
      [{ name: '条件1', priority: 1, conditions: [cond(CONDITION_DIMS.leaveType, ['1'])], nodes: [leaf('approver', NODE_SOURCES.members, ['35'])] }],
      [leaf('approver', NODE_SOURCES.members, ['36'])],
    )]
    const hit = resolveFlowPreview(tree, { leaveType: '1', amount: null }, nameOf)
    expect(hit.segments).toEqual([{ kind: 'approver', names: ['用户35'] }])
    expect(hit.conditional).toBe(false)
    const miss = resolveFlowPreview(tree, { leaveType: '2', amount: null }, nameOf)
    expect(miss.segments).toEqual([{ kind: 'approver', names: ['用户36'] }])
  })

  it('天数维命中 → 走命中臂 (自选藏在命中分支也判得出); 未命中 → 走兜底列', () => {
    const tree: FlowNodeInput[] = [branchNode(
      [{ name: '3天及以内', priority: 1, conditions: [numCond(CONDITION_DIMS.durationDays, 1, 3)], nodes: [leaf('approver', NODE_SOURCES.applicantChoice, [])] }],
      [leaf('approver', NODE_SOURCES.members, ['36'])],
    )]
    const hit = resolveFlowPreview(
      tree, { leaveType: '', amount: null, spanDays: spanDaysOf('2026-11-10', '2026-11-10') }, nameOf)
    expect(hit.needsChoice).toBe(true)
    expect(hit.conditional).toBe(false)
    expect(hit.segments).toEqual([{ kind: 'approver', names: ['申请人自选'] }])
    const miss = resolveFlowPreview(
      tree, { leaveType: '', amount: null, spanDays: spanDaysOf('2026-11-10', '2026-11-15') }, nameOf)
    expect(miss.needsChoice).toBe(false)
    expect(miss.segments).toEqual([{ kind: 'approver', names: ['用户36'] }])
  })

  it('缺 spanDays 的天数维 → 判不了降级 conditional + 按兜底列展示', () => {
    const tree: FlowNodeInput[] = [branchNode(
      [{ name: '3天及以内', priority: 1, conditions: [numCond(CONDITION_DIMS.durationDays, 1, 3)], nodes: [leaf('approver', NODE_SOURCES.members, ['35'])] }],
      [leaf('approver', NODE_SOURCES.members, ['36'])],
    )]
    const out = resolveFlowPreview(tree, { leaveType: '', amount: null }, nameOf)
    expect(out.conditional).toBe(true)
    expect(out.segments).toEqual([{ kind: 'approver', names: ['用户36'] }])
  })

  it('摸糊态兜底: 判不了维 + 树含自选审批 → maybeChoice (选填语义, 不抬 needsChoice)', () => {
    const tree: FlowNodeInput[] = [branchNode(
      [{ name: '部门分支', priority: 1, conditions: [cond(CONDITION_DIMS.dept, ['9'])], nodes: [leaf('approver', NODE_SOURCES.applicantChoice, [])] }],
      [leaf('approver', NODE_SOURCES.members, ['36'])],
    )]
    const out = resolveFlowPreview(tree, { leaveType: '', amount: null }, nameOf)
    expect(out.conditional).toBe(true)
    expect(out.needsChoice).toBe(false)
    expect(out.maybeChoice).toBe(true)
    expect(out.maybeCcChoice).toBe(false)
  })

  it('摸糊态兜底: 树含自选抄送 → maybeCcChoice; 纯自动树不抬兜底信号 (精确不误伤)', () => {
    const ccTree: FlowNodeInput[] = [branchNode(
      [{ name: '部门分支', priority: 1, conditions: [cond(CONDITION_DIMS.dept, ['9'])], nodes: [leaf('cc', NODE_SOURCES.applicantChoice, [])] }],
      [leaf('approver', NODE_SOURCES.members, ['36'])],
    )]
    const ccOut = resolveFlowPreview(ccTree, { leaveType: '', amount: null }, nameOf)
    expect(ccOut.maybeCcChoice).toBe(true)
    expect(ccOut.maybeChoice).toBe(false)
    const autoTree: FlowNodeInput[] = [branchNode(
      [{ name: '部门分支', priority: 1, conditions: [cond(CONDITION_DIMS.dept, ['9'])], nodes: [leaf('approver', NODE_SOURCES.members, ['35'])] }],
      [leaf('cc', NODE_SOURCES.members, ['36'])],
    )]
    const autoOut = resolveFlowPreview(autoTree, { leaveType: '', amount: null }, nameOf)
    expect(autoOut.maybeChoice).toBe(false)
    expect(autoOut.maybeCcChoice).toBe(false)
  })

  it('部门/时长维判不了 → conditional 降级 + 按兜底列展示', () => {
    const tree: FlowNodeInput[] = [branchNode(
      [{ name: '条件1', priority: 1, conditions: [cond(CONDITION_DIMS.dept, ['9'])], nodes: [leaf('approver', NODE_SOURCES.members, ['35'])] }],
      [leaf('cc', NODE_SOURCES.members, ['36', '37'])],
    )]
    const out = resolveFlowPreview(tree, { leaveType: '', amount: null }, nameOf)
    expect(out.conditional).toBe(true)
    expect(out.hasCcNode).toBe(true)
    expect(out.segments).toEqual([{ kind: 'cc', names: ['用户36', '用户37'] }])
  })

  it('员工标签维判不了 (刀2: 申请人标签集在服务端, 前端不装懂) → conditional 降级', () => {
    const tree: FlowNodeInput[] = [branchNode(
      [{ name: '标签分支', priority: 1, conditions: [cond(CONDITION_DIMS.empTag, ['7'])], nodes: [leaf('approver', NODE_SOURCES.members, ['35'])] }],
      [leaf('approver', NODE_SOURCES.members, ['36'])],
    )]
    const out = resolveFlowPreview(tree, { leaveType: '', amount: null }, nameOf)
    expect(out.conditional).toBe(true)
    expect(out.segments).toEqual([{ kind: 'approver', names: ['用户36'] }])
  })

  it('申请人自选节点 → needsChoice 出手选链信号; 审批/抄送同 kind 相邻合并', () => {
    const tree: FlowNodeInput[] = [
      leaf('approver', NODE_SOURCES.applicantChoice, []),
      leaf('approver', NODE_SOURCES.members, ['35']),
      leaf('cc', NODE_SOURCES.members, ['36']),
      leaf('cc', NODE_SOURCES.members, ['37']),
    ]
    const out = resolveFlowPreview(tree, { leaveType: '', amount: null }, nameOf)
    expect(out.needsChoice).toBe(true)
    expect(out.segments).toEqual([
      { kind: 'approver', names: ['申请人自选', '用户35'] },
      { kind: 'cc', names: ['用户36', '用户37'] },
    ])
  })

  it('抄送节点申请人自选 → needsCcChoice 出抄送选择器信号 (严格跟随模板刀)', () => {
    const tree: FlowNodeInput[] = [
      leaf('approver', NODE_SOURCES.members, ['35']),
      leaf('cc', NODE_SOURCES.applicantChoice, []),
    ]
    const out = resolveFlowPreview(tree, { leaveType: '', amount: null }, nameOf)
    expect(out.hasCcNode).toBe(true)
    expect(out.needsCcChoice).toBe(true)
    expect(out.segments).toEqual([
      { kind: 'approver', names: ['用户35'] },
      { kind: 'cc', names: ['申请人自选'] },
    ])
  })
})

describe('spanDaysOf 与后端 ApprovalDurationUtils.spanDays 同式 (parity 钉死)', () => {
  it('同日=1 / 跨日=止−起+1 / 止空=单日 / 缺起=null / 倒挂=-1 (照后端口径不修正)', () => {
    expect(spanDaysOf('2026-11-10', '2026-11-10')).toBe(1)
    expect(spanDaysOf('2026-11-10', '2026-11-12')).toBe(3)
    expect(spanDaysOf('2026-11-10', '')).toBe(1)
    expect(spanDaysOf(null, '2026-11-10')).toBe(null)
    expect(spanDaysOf('2026-11-12', '2026-11-10')).toBe(-1)
  })
})

describe('previewCondContext 控件值装配', () => {
  it('内置假种走假期类型下拉; 金额不挂控件折 null; spanDays 吃起止日期', () => {
    const ctx = previewCondContext({
      formType: LEAVE_FORM_TYPE, leaveType: 1, amount: '', startDate: '2026-11-10',
      endDate: '2026-11-12', ctrlValues: {},
    })
    expect(ctx).toEqual({ leaveType: '1', amount: null, spanDays: 3 })
  })

  it('明细金额列型 (报销 2100 形状) 金额同样数值化: 合计回填的 amount 进预览', () => {
    APPROVAL_CUSTOM_TYPES['2002'] = {
      id: '2002', formType: 2002, name: '明细型', remark: '', enabled: true,
      controls: ['lines'], component: null, preset: false, fields: [], controlsFirst: false,
      launchable: true, retired: false, endRequired: false,
      meta: { lines: { name: '明细', required: true, hint: '', content: '',
        children: [{ t: 'amount', name: '金额', required: true }] } },
    }
    expect(previewCondContext({
      formType: 2002, leaveType: null, amount: '680', startDate: '', endDate: '',
      ctrlValues: {},
    }).amount).toBe(680)
    expect(previewCondContext({
      formType: 2002, leaveType: null, amount: '', startDate: '', endDate: '',
      ctrlValues: {},
    }).amount).toBe(null)
    // 明细不含金额列 = 维不提供, 填了也不数值化
    APPROVAL_CUSTOM_TYPES['2002']!.meta.lines!.children = [
      { t: 'text', name: '事项', required: false },
    ]
    expect(previewCondContext({
      formType: 2002, leaveType: null, amount: '680', startDate: '', endDate: '',
      ctrlValues: {},
    }).amount).toBe(null)
    delete APPROVAL_CUSTOM_TYPES['2002']
  })
})

describe('发起申请节点不参与链路求值 (刀3)', () => {
  it('树首 initiator 节点不产生预览段 (后端同样不落 step)', () => {
    const tree: FlowNodeInput[] = [
      { ...leaf(NODE_KINDS.initiator, NODE_SOURCES.members, []), initiatorKind: 3, values: ['7'] },
      leaf(NODE_KINDS.approver, NODE_SOURCES.members, ['35']),
    ]
    const pv = resolveFlowPreview(tree, { leaveType: '', amount: null }, nameOf)
    expect(pv.segments).toEqual([{ kind: 'approver', names: ['用户35'] }])
    expect(pv.needsChoice).toBe(false)
    expect(pv.needsAppend).toBe(false)
  })
})
