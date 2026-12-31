// 审批域·流程树画布操作与展示派生 — 从 approvalFlowShape.ts 拆出控文件长
// 单向消费 approvalFlowShape 的词表与类型, 避免 data 值环。
import { LEAVE_TYPE_FALLBACKS } from '@/data/leave'
import { ORG_EMPLOYEE_LABELS } from '@/data/orgLabel'
import { PERSON_ACCOUNTS } from './personSource'
import {
  CONDITION_DIMS,
  DURATION_OP_BETWEEN,
  durationOpText,
  INITIATOR_KIND_OPTIONS,
  INITIATOR_KINDS,
  isSingleMode,
  NODE_KINDS,
  NODE_MODES,
  NODE_SOURCES,
  type ApprovalRouteNodeInput,
  type FlowBranchInput,
  type FlowConditionInput,
  type FlowNodeInput,
} from './approvalFlowShape'

// ──── 流程树画布操作 (纯函数单源, 画布/抽屉树编辑只在 ApprovalFlowDesigner 落) ────

/** 每个分支点的条件分支数上限 (后端 ApprovalConstants.FLOW_TREE_MAX_BRANCHES 同值) */
export const FLOW_TREE_BRANCH_MAX = 10

/** 空白成员节点 (指定成员 0 人; 画布插入与新分支列种子共用, 空成员由保存闸拦) */
export function newBlankNode(kind: string): ApprovalRouteNodeInput {
  return { kind, mode: NODE_MODES.sequence, source: NODE_SOURCES.members, userIds: [] }
}

/** 新分支列种子 = 空白审批 + 空白抄送 */
export function newBranchSeedNodes(): ApprovalRouteNodeInput[] {
  return [newBlankNode(NODE_KINDS.approver), newBlankNode(NODE_KINDS.cc)]
}

/** 发起申请节点种子 (树首固定卡; 默认部门含下级 + 空值集 = 全部人员可发起) */
export function newInitiatorNode(): FlowNodeInput {
  return {
    kind: NODE_KINDS.initiator,
    mode: NODE_MODES.sequence,
    source: NODE_SOURCES.members,
    userIds: [],
    initiatorKind: INITIATOR_KINDS.dept,
    values: [],
  }
}

/** 发起申请卡摘要词 (画布固定卡/抽屉回显; 空值集或缺型 = 全部, 有值按型拼个数) */
export function initiatorNodeText(nd: Pick<FlowNodeInput, 'initiatorKind' | 'values'>): string {
  const count = (nd.values ?? []).length
  if (!count) return '全部'
  if (nd.initiatorKind === INITIATOR_KINDS.dept) return `部门（含下级）${count} 个`
  if (nd.initiatorKind === INITIATOR_KINDS.tag) return `标签 ${count} 个`
  if (nd.initiatorKind === INITIATOR_KINDS.members) return `指定成员 ${count} 人`
  return '全部'
}

/** 新建分支行: 自动名「条件n」+ 优先级 = 位次 n + 空部门条件占位 + 空白审批/抄送种子列 */
export function newBranchRow(position: number): FlowBranchInput {
  return {
    name: `条件${position}`,
    priority: position,
    conditions: [{ dim: CONDITION_DIMS.dept, op: null, values: [], value: null, value2: null }],
    nodes: newBranchSeedNodes(),
  }
}

/** 新建分叉组节点: 单空臂「条件1」+ 空默认列 (尾巴由调用方搬入) */
export function newBranchNode(): FlowNodeInput {
  return {
    kind: NODE_KINDS.branch,
    mode: NODE_MODES.sequence,
    source: NODE_SOURCES.members,
    userIds: [],
    level: 1,
    tagIds: [],
    deptIds: [],
    branches: [newBranchRow(1)],
    defaultNodes: [],
  }
}

/** 吞尾巴插入: 序列 index 处换成新分叉组, index 起的旧尾巴整段搬进默认列 */
export function insertBranchWithTail(list: ApprovalRouteNodeInput[], index: number): void {
  const tail = list.slice(index)
  list.splice(index, list.length - index, newBranchNode())
  ;(list[index] as FlowNodeInput).defaultNodes = tail
}

/** 分支优先级重排 = 数组位次 (1..n; 默认列恒最后, 画布展示位次 n+1, 不落盘) */
export function renumberBranches(flow: FlowNodeInput): void {
  flow.branches?.forEach((b, i) => {
    b.priority = i + 1
  })
}

/** 删一条非默认分支并重排; 删到只剩默认列时解散并将默认列拼回 parentList。返回 true = 已解散 */
export function removeBranchAndMaybeDissolve(
  parentList: ApprovalRouteNodeInput[],
  forkIndex: number,
  branchIndex: number,
): boolean {
  const flow = parentList[forkIndex] as FlowNodeInput
  flow.branches?.splice(branchIndex, 1)
  if (flow.branches?.length) {
    renumberBranches(flow)
    return false
  }
  parentList.splice(forkIndex, 1, ...(flow.defaultNodes ?? []))
  return true
}

// ──── 流程画布展示派生 (卡片摘要) ────

/** 节点来源摘要词 (画布卡片副行; 指定成员显「前 2 个 + 等 N 人」) */
export function nodeSummary(nd: Pick<ApprovalRouteNodeInput, 'source' | 'userIds' | 'level' | 'tagIds' | 'deptIds' | 'roleKeys'>): string {
  switch (nd.source) {
    case NODE_SOURCES.members: {
      const names = nd.userIds
        .map((id) => PERSON_ACCOUNTS.find((p) => p.userId === id)?.nickname ?? '')
        .filter(Boolean)
      if (!names.length) return `指定成员 · ${nd.userIds.length} 人`
      if (names.length >= nd.userIds.length && nd.userIds.length <= 2) return names.join('、')
      return `${names.slice(0, 2).join('、')} 等 ${nd.userIds.length} 人`
    }
    case NODE_SOURCES.deptLeader:
      return '申请人部门负责人'
    case NODE_SOURCES.deptLeaderChain:
      return `连续 ${nd.level ?? 1} 级负责人`
    case NODE_SOURCES.tag:
      return `指定标签 · ${(nd.tagIds ?? []).length} 个`
    case NODE_SOURCES.deptTag:
      return `部门 ${(nd.deptIds ?? []).length} 个 ∩ 标签 ${(nd.tagIds ?? []).length} 个`
    case NODE_SOURCES.deptSubtree:
      return `部门（含下级）· ${(nd.deptIds ?? []).length} 个`
    case NODE_SOURCES.role:
      return `指定角色 · ${(nd.roleKeys ?? []).length} 个`
    case NODE_SOURCES.applicantSelf:
      return '申请人本人'
    case NODE_SOURCES.applicantChoice:
      return '申请人自选'
    default:
      return nd.source
  }
}

/** 画布卡片摘要 (单人节点冠「单人 · 」, 部门/标签范围显「发起人从范围内选」) */
export function nodeSummaryWithSingle(nd: Parameters<typeof nodeSummary>[0] & { mode?: string; kind?: string }): string {
  const base = nodeSummary(nd)
  if (nd.kind !== NODE_KINDS.approver || !isSingleMode(nd.mode ?? '')) return base
  if (nd.source === NODE_SOURCES.deptSubtree || nd.source === NODE_SOURCES.tag) {
    return '单人 · 发起人从范围内选'
  }
  return `单人 · ${base}`
}

/** 单条条件拼词 (分支头摘要; 数值维空值条件返回 '' 整条跳过) */
export function conditionText(c: Pick<FlowConditionInput, 'dim' | 'op' | 'values' | 'value' | 'value2' | 'initiatorKind'>): string {
  if (c.dim === CONDITION_DIMS.dept) return `部门 ${c.values.length} 个`
  if (c.dim === CONDITION_DIMS.empTag) {
    const names = c.values
      .map((id) => ORG_EMPLOYEE_LABELS.find((t) => String(t.id) === id)?.labelName ?? '')
      .filter(Boolean)
    return names.length ? `员工标签 ${names.join('、')}` : `员工标签 ${c.values.length} 个`
  }
  if (c.dim === CONDITION_DIMS.leaveType) {
    return `假种 ${c.values.map(leaveTypeFallbackText).join(',')}`
  }
  if (c.dim === CONDITION_DIMS.initiator) {
    const kind = INITIATOR_KIND_OPTIONS.find((o) => o.code === (c.initiatorKind ?? 0))?.label ?? ''
    const unit = c.initiatorKind === INITIATOR_KINDS.members ? '人' : '个'
    return `发起人·${kind} ${c.values.length} ${unit}`
  }
  if (c.value === null) return ''
  const op = durationOpText(c.op)
  if (c.dim === CONDITION_DIMS.duration) {
    return c.op === DURATION_OP_BETWEEN && c.value2 !== null
      ? `时长 ${op}${c.value}~${c.value2}h` : `时长 ${op}${c.value}h`
  }
  if (c.dim === CONDITION_DIMS.durationDays) {
    return c.op === DURATION_OP_BETWEEN && c.value2 !== null
      ? `时长（天） ${op}${c.value}~${c.value2}` : `时长（天） ${op}${c.value}`
  }
  return c.op === DURATION_OP_BETWEEN && c.value2 !== null
    ? `金额 ${op}${c.value}~${c.value2}` : `金额 ${op}${c.value}`
}

/** 假种码 → 名 (兜底表单源; 摘要拼词用) */
function leaveTypeFallbackText(code: string): string {
  return LEAVE_TYPE_FALLBACKS.find((o) => o.code === Number(code))?.label ?? code
}

/** 分支组摘要词 (branch 卡片/分支头共用) */
export function branchSummary(branches: FlowBranchInput[]): string {
  if (!branches.length) return '未配分支'
  return branches.map((b) => {
    const conds = b.conditions.map(conditionText).filter(Boolean).join('·')
    return conds ? `${b.name}(${conds})` : `${b.name}(未配条件)`
  }).join(' / ')
}
