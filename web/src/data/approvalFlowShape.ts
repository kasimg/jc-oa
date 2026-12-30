// 审批域·流程树形状与画布数据层 (刀D1 自 approval.ts 拆出; 刀2 发起范围重构)
// 覆盖: 路由节点链词表 (V145, 形状单源后端 ApprovalNodeParser) + 流程树形状/条件维度词表
//   (刀A, 树 JSON 契约单源 ApprovalFlowTreeParser; 刀2 +发起人维) + 路由节点链/树 JSON 折转
//   (serialize/parse, 载荷闸与后端 APR-1079/1093 同口径) + 流程树画布纯函数 + 流程定义缓存
//   与保存 (每型恰一默认行, 写点 approval.flowdef.edit; 变体体系与发起范围已退役) + 画布
//   展示派生 (卡片摘要)。
// 域开关与三列表/读写端点留 hub approval.ts (APPROVAL_API_ON 下沉 approvalShared);
//   假种兜底词吃 leave.ts (leave 不反指 approval, 单向零环)。
import { reactive } from 'vue'
import { post } from '@/api/http'
import { assertApiOn, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { LEAVE_TYPE_FALLBACKS } from '@/data/leave'
import { ORG_EMPLOYEE_LABELS } from '@/data/orgLabel'
import { PERSON_ACCOUNTS } from './personSource'
import { APPROVAL_API_ON } from './approvalShared'
import { parseScopePayload, scopePayloadOf } from './approvalFlowScope'

// ──── 路由节点链词表 (V145; 形状单源后端 ApprovalNodeParser, 码/键值照 enums 抄) ────

/** 节点种类键 (nodes[].kind, ApprovalRouteKindEnum + 刀A branch + 刀3 initiator 发起申请节点) */
export const NODE_KINDS = { approver: 'approver', cc: 'cc', branch: 'branch', initiator: 'initiator' } as const

/** 节点种类键 → 中文 (与详情轨迹 nodeKind 码 1审批/2抄送 同词, branch 只在流程树里出现) */
export const NODE_KIND_TEXT: Record<string, string> = {
  approver: '审批', cc: '抄送', branch: '条件分支', initiator: '发起申请',
}

/** 详情轨迹节点种类码 (ApprovalNodeKindEnum: 1 审批 / 2 抄送) */
export const STEP_NODE_KINDS = { approver: 1, cc: 2 } as const

/** 节点审批方式 (nodes[].mode, ApprovalNodeModeEnum: sequence 依次 / any 或签 / all 会签 /
 *  single 单人; 抄送节点后端强制 sequence。存量三值节点一律显示「多人」) */
export const NODE_MODES = { sequence: 'sequence', any: 'any', all: 'all', single: 'single' } as const

/** 审批方式两段 (刀①): 单人 / 多人 (多人 = 依次/或签/会签三选一) */
export const NODE_APPROACHES = { multi: 'multi', single: 'single' } as const

/** 审批方式选项 (抽屉第一行; 多人 = 存量形态) */
export const NODE_APPROACH_OPTIONS: readonly { key: string; label: string }[] = [
  { key: NODE_APPROACHES.multi, label: '多人' },
  { key: NODE_APPROACHES.single, label: '单人' },
]
/** 节点方式选项 (编辑器下拉; 依次=逐级单签 / 或签=一人通过即过 / 会签=全员通过才过) */
export const NODE_MODE_OPTIONS: readonly { key: string; label: string }[] = [
  { key: NODE_MODES.sequence, label: '依次' },
  { key: NODE_MODES.any, label: '或签' },
  { key: NODE_MODES.all, label: '会签' },
]
/** 方式键 → 中文 (照后端 ApprovalSignModeEnum 文案裁剪; 轨迹 signModeText 由服务端下发, 此表只喂编辑器回显) */
export const NODE_MODE_TEXT: Record<string, string> = { sequence: '依次', any: '或签', all: '会签' }
/** 节点选人来源 (nodes[].source, ApprovalNodeSourceEnum; V158 扩三态; 刀A 加 dept_tag 第 7 种;
 *  本刀加 dept_subtree 第 8 种 = 勾选部门及其全部下级部门的员工, 载荷复用 deptIds 服务端展开子树) */
export const NODE_SOURCES = {
  members: 'members', deptLeader: 'dept_leader', applicantChoice: 'applicant_choice',
  deptLeaderChain: 'dept_leader_chain', tag: 'tag', applicantSelf: 'applicant_self',
  deptTag: 'dept_tag', deptSubtree: 'dept_subtree', role: 'role',
} as const
/** 节点来源选项 (文案照后端枚举 text; dept_tag = 部门∩标签交集仅直属, dept_subtree = 部门含下级全员) */
export const NODE_SOURCE_OPTIONS: readonly { key: string; label: string }[] = [
  { key: NODE_SOURCES.members, label: '指定成员' },
  { key: NODE_SOURCES.deptLeader, label: '部门负责人' },
  { key: NODE_SOURCES.deptLeaderChain, label: '连续多级负责人' },
  { key: NODE_SOURCES.tag, label: '指定标签' },
  { key: NODE_SOURCES.deptSubtree, label: '指定部门（含下级）' },
  { key: NODE_SOURCES.deptTag, label: '指定部门中带指定标签（仅直属）' },
  { key: NODE_SOURCES.applicantSelf, label: '申请人本人' },
  { key: NODE_SOURCES.applicantChoice, label: '申请人自选' },
  { key: NODE_SOURCES.role, label: '指定角色' },
]
/** 单人节点可用范围 (刀①: 成员 / 部门（含下级）/ 标签; 其余来源仅多人可选) */
export const SINGLE_SOURCE_KEYS: readonly string[] = [
  NODE_SOURCES.members, NODE_SOURCES.deptSubtree, NODE_SOURCES.tag,
]

/** 审批方式是否单人 (存量三值 = 多人) */
export function isSingleMode(mode: string): boolean {
  return mode === NODE_MODES.single
}

/** 来源下拉选项集 (单人 = 三型范围; 多人 = 存量全量八型) */
export function sourceOptionsForMode(mode: string): readonly { key: string; label: string }[] {
  return isSingleMode(mode)
    ? NODE_SOURCE_OPTIONS.filter((o) => SINGLE_SOURCE_KEYS.includes(o.key))
    : NODE_SOURCE_OPTIONS
}
export const NODE_CHAIN_LEVEL_OPTIONS: readonly number[] = [1, 2, 3, 4, 5]

/** 审批人去重方式 (route.dedupMode, ApprovalDedupModeEnum 1/2/3) */
export const DEDUP_MODE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '全部保留（重复审批人每次都要审）' },
  { code: 2, label: '自动通过重复（首个节点审，后续自动同意）' },
  { code: 3, label: '自动跳过重复（只保留首次出现）' },
]

/** 节点无人兜底方式 (route.emptyNodeMode, ApprovalEmptyNodeModeEnum 1/2) */
export const EMPTY_NODE_MODE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '拒绝发起（配置了负责人但解析不到人时单据发不出去）' },
  { code: 2, label: '跳过空节点（顺延到下一节点）' },
]

/** 时长算子 (route.durationOp, ApprovalDurationOpEnum 1大于/2大于等于/3等于/4小于/5小于等于/6介于) */
export const DURATION_OP_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '大于' },
  { code: 2, label: '大于等于' },
  { code: 3, label: '等于' },
  { code: 4, label: '小于' },
  { code: 5, label: '小于等于' },
  { code: 6, label: '介于' },
]

/** 时长算子码 → 中文 (条件摘要拼词用; 未设算子折空串) */
export function durationOpText(code: number | null): string {
  if (code === null) return ''
  return DURATION_OP_OPTIONS.find((o) => o.code === code)?.label ?? ''
}

/** 时长算子「介于」码 (ApprovalDurationOpEnum.BETWEEN; 唯一消费双边界值的算子) */
export const DURATION_OP_BETWEEN = 6

/**
 * 路由/流程树共用的节点行 (编辑器结构态; 保存时经 serializeRouteNodes/serializeFlowTree
 * 折成 JSON 字符串)。形状单源后端 ApprovalNodeParser + ApprovalFlowTreeParser:
 * 叶 = {kind, mode, source, userIds, level?, tagIds?, deptIds?, allowAppend?, appendScopeKind?, appendScopeValues?};
 * deptIds 仅 source=dept_tag/dept_subtree 消费 (指定部门 id 集合, 与 tagIds 成对出现);
 * appendScope 两键仅 allowAppend=true 且配了范围时写。
 */
export interface ApprovalRouteNodeInput {
  kind: string
  mode: string
  source: string
  /** 仅 source=members 消费 (sys_user id 字符串); 其余来源恒空 */
  userIds: string[]
  /** 仅 source=dept_leader_chain 消费 (1~5 级) */
  level?: number
  /** 仅 source=tag 消费 (label id 字符串) */
  tagIds?: string[]
  /** 仅 source=dept_tag 消费 (部门 id 字符串, 与 tagIds 成对) */
  deptIds?: string[]
  /** 仅 source=role 消费 (角色 role_key 字符串, V327 主数据删除) */
  roleKeys?: string[]
  /** 允许发起人在此节点自选追加 (仅 true 时写, 缺键 = false; 独立于 source —— 配置成员在前,
   *  自选成员按序其后: sequence=链尾顺延 / any, all=并入同级集合; members 可空 = 纯自选节点) */
  allowAppend?: boolean
  /** 自选追加范围类型 (仅 allowAppend=true 且配了范围时写; INITIATOR_KINDS 码表:
   *  1 部门含下级 / 2 标签 / 3 指定成员; 缺键/null = 不限) */
  appendScopeKind?: number | null
  /** 自选追加范围值集 (id 域随型: 部门 id / 标签 id / sys_user id 字符串; 型值成对, 有型必非空) */
  appendScopeValues?: string[]
  /** 申请人自选范围类型 (仅 source=applicant_choice 且配了范围时写; 0 不限/1 部门含下级/2 标签/
   *  3 指定成员; 缺键/null = 不限) */
  choiceScopeKind?: number | null
  /** 申请人自选范围值集 (id 域随型: 部门 id / 标签 id / sys_user id 字符串; kind 1/2/3 必有值) */
  choiceScopeValues?: string[]
}

// ──── 流程树形状 (刀A; 树 JSON 契约同形 ApprovalFlowTreeParser, 叶复用上面节点行) ────

/** 流程树条件行 (branch.conditions[]; dim 码见 CONDITION_DIMS, 数值维吃 op/value(/value2), 集合维吃 values;
 *  发起人维另吃 initiatorKind, 值域 = 部门 id/标签 id/sys_user id 随型别) */
export interface FlowConditionInput {
  dim: string
  op: number | null
  values: string[]
  value: number | null
  value2: number | null
  /** 仅 dim=initiator 消费 (INITIATOR_KINDS: 1 部门含下级/2 标签/3 指定成员) */
  initiatorKind?: number | null
}

/** 流程树分支行 (branch 节点的 branches[]; 优先级 1~999 同分支点内唯一, 条件 AND 组, 未命中走 defaultNodes) */
export interface FlowBranchInput {
  name: string
  priority: number | null
  conditions: FlowConditionInput[]
  nodes: ApprovalRouteNodeInput[]
}

/** 流程树节点 (叶形状同 ApprovalRouteNodeInput; kind=branch 时带 branches + defaultNodes) */
export interface FlowNodeInput extends ApprovalRouteNodeInput {
  branches?: FlowBranchInput[]
  defaultNodes?: ApprovalRouteNodeInput[]
  /** 仅 kind=initiator 消费 (INITIATOR_KINDS: 1 部门含下级/2 标签/3 指定成员) */
  initiatorKind?: number | null
  /** 仅 kind=initiator 消费 (发起准入值集: 部门 id/标签 id/sys_user id; 空 = 全部人员可发起) */
  values?: string[]
}

// ──── 流程树条件维度词表 (刀A; 键值照后端 ApprovalConditionDimEnum) ────

/** 条件维度键 (branch.conditions[].dim, ApprovalConditionDimEnum; 刀2 +initiator) */
export const CONDITION_DIMS = {
  dept: 'dept', duration: 'duration', durationDays: 'durationDays', leaveType: 'leaveType',
  amount: 'amount', empTag: 'empTag', initiator: 'initiator',
} as const

/** 条件维度选项 (文案照后端枚举 text) */
export const CONDITION_DIM_OPTIONS: readonly { key: string; label: string }[] = [
  { key: CONDITION_DIMS.dept, label: '发起人部门' },
  { key: CONDITION_DIMS.duration, label: '时长（小时）' },
  { key: CONDITION_DIMS.durationDays, label: '时长（天）' },
  { key: CONDITION_DIMS.leaveType, label: '请假类型' },
  { key: CONDITION_DIMS.amount, label: '金额' },
  { key: CONDITION_DIMS.empTag, label: '员工标签' },
  { key: CONDITION_DIMS.initiator, label: '发起人' },
]

/** 维度键 → 中文 (条件摘要拼词; 未知折空) */
export function conditionDimText(dim: string): string {
  return CONDITION_DIM_OPTIONS.find((o) => o.key === dim)?.label ?? ''
}

/** 发起人条件三型 (ApprovalInitiatorKindEnum; 值集 = 对应 id 多值 OR) */
export const INITIATOR_KINDS = { dept: 1, tag: 2, members: 3 } as const

/** 发起人三型选项 (文案照后端枚举 text) */
export const INITIATOR_KIND_OPTIONS: readonly { code: number; label: string }[] = [
  { code: INITIATOR_KINDS.dept, label: '部门（含下级）' },
  { code: INITIATOR_KINDS.tag, label: '标签' },
  { code: INITIATOR_KINDS.members, label: '指定成员' },
]

/** 集合维 (吃 values 多选) 与数值维 (吃 op/value(/value2)) 二分 */
export function dimIsSetValued(dim: string): boolean {
  return dim === CONDITION_DIMS.dept || dim === CONDITION_DIMS.leaveType
    || dim === CONDITION_DIMS.empTag || dim === CONDITION_DIMS.initiator
}

// ──── 路由节点链折转 (编辑器结构态 ↔ nodes JSON 字符串; 形状闸照后端 ApprovalNodeParser 薄预检) ────

/**
 * 节点序列 → JSON 行数组 (流程树叶序列与旧 route 节点链共用一份折转; 载荷闸收编这里:
 * members 必选人 / tag 必选标签 / dept_tag 部门标签成对 / chain 必选级数, 与后端 APR-1079 同口径)。
 * 不做「至少一个审批节点」检查 —— route 顶层链要, 流程树分支子序列不要求 (全树层检查)。
 */
function serializeNodeList(nodes: ApprovalRouteNodeInput[]): Record<string, unknown>[] {
  const cleaned: Record<string, unknown>[] = []
  for (const nd of nodes) {
    const userIds = nd.source === NODE_SOURCES.members
      ? nd.userIds.map((s) => s.trim()).filter(Boolean)
      : []
    if (nd.source === NODE_SOURCES.members && !userIds.length && nd.allowAppend !== true) {
      throw new Error('「指定成员」节点须至少选择一名成员')
    }
    const tagIds = nd.source === NODE_SOURCES.tag || nd.source === NODE_SOURCES.deptTag
      ? (nd.tagIds ?? []).map((s) => s.trim()).filter(Boolean)
      : []
    const deptIds = nd.source === NODE_SOURCES.deptTag || nd.source === NODE_SOURCES.deptSubtree
      ? (nd.deptIds ?? []).map((s) => s.trim()).filter(Boolean)
      : []
    const roleKeys = nd.source === NODE_SOURCES.role
      ? (nd.roleKeys ?? []).map((s) => s.trim()).filter(Boolean)
      : []
    if (nd.source === NODE_SOURCES.tag && !tagIds.length) {
      throw new Error('「指定标签」节点须至少选择一个标签')
    }
    if (nd.source === NODE_SOURCES.deptTag && (!deptIds.length || !tagIds.length)) {
      throw new Error('「指定部门中带指定标签」节点须同时选择部门与标签')
    }
    if (nd.source === NODE_SOURCES.deptSubtree && !deptIds.length) {
      throw new Error('「指定部门（含下级）」节点须至少选择一个部门')
    }
    if (nd.source === NODE_SOURCES.role && !roleKeys.length) {
      throw new Error('「指定角色」节点须至少选择一个角色')
    }
    if (nd.source === NODE_SOURCES.deptLeaderChain && !(nd.level ?? 0)) {
      throw new Error('「连续多级负责人」节点须选择级数')
    }
    // 单人节点 (刀①): 范围只开放三型; 自选追加与单人语义互斥 (起草即拦, 存量数据不可能有)
    if (nd.kind === NODE_KINDS.approver && isSingleMode(nd.mode)) {
      if (!SINGLE_SOURCE_KEYS.includes(nd.source)) {
        throw new Error('「单人」节点只支持指定成员 / 部门（含下级）/ 标签三种范围')
      }
      if (nd.allowAppend === true) {
        throw new Error('「单人」节点不支持允许发起人自选追加')
      }
    }
    // 范围载荷 (自选追加 + 申请人自选; 折转与形状闸单源 approvalFlowScope, 未配置态不写键)
    cleaned.push({
      kind: nd.kind,
      mode: nd.kind === NODE_KINDS.cc ? NODE_MODES.sequence : nd.mode,
      source: nd.source,
      userIds,
      level: nd.source === NODE_SOURCES.deptLeaderChain ? nd.level : undefined,
      tagIds: tagIds.length ? tagIds : undefined,
      deptIds: deptIds.length ? deptIds : undefined,
      roleKeys: roleKeys.length ? roleKeys : undefined,
      allowAppend: nd.allowAppend === true ? true : undefined,
      ...scopePayloadOf(nd, NODE_SOURCES.applicantChoice, INITIATOR_KIND_OPTIONS),
    })
  }
  return cleaned
}

/**
 * 节点行 → nodes JSON 字符串 (旧 route 顶层链保存前调用; 折转单源 serializeNodeList)。
 * 形状非法 (空链/无审批节点/指定成员缺人) 显式抛人话, 与后端 APR-1079/1084 同口径前置。
 */
export function serializeRouteNodes(nodes: ApprovalRouteNodeInput[]): string {
  if (!nodes.length) throw new Error('节点链为必填（至少一个节点）')
  const cleaned = serializeNodeList(nodes)
  if (!cleaned.some((nd) => nd.kind === NODE_KINDS.approver)) {
    throw new Error('节点链至少要有一个审批节点（只抄送不审批的单据无法流转）')
  }
  return JSON.stringify(cleaned)
}

/** nodes JSON 字符串 → 节点行 (编辑回显; 脏值折结构态默认, 保存时会再过 serialize 形状闸) */
export function parseRouteNodes(json: string): ApprovalRouteNodeInput[] {
  let raw: unknown
  try {
    raw = JSON.parse(json)
  } catch {
    return []
  }
  if (!Array.isArray(raw)) return []
  return (raw as Record<string, unknown>[]).map(parseFlowNode)
}

// ──── 流程树画布操作 (刀B 条件分支重塑; 纯函数单源, 画布/抽屉树编辑只在 ApprovalFlowDesigner 落) ────

/** 每个分支点的条件分支数上限 (后端 ApprovalConstants.FLOW_TREE_MAX_BRANCHES 同值) */
export const FLOW_TREE_BRANCH_MAX = 10

/** 空白成员节点 (指定成员 0 人; 画布插入与新分支列种子共用, 空成员由保存闸拦) */
export function newBlankNode(kind: string): ApprovalRouteNodeInput {
  return { kind, mode: NODE_MODES.sequence, source: NODE_SOURCES.members, userIds: [] }
}

/** 新分支列种子 = 空白审批 + 空白抄送 (企微同款 2026-10-29 拍板; 落位后改人/删减随意) */
export function newBranchSeedNodes(): ApprovalRouteNodeInput[] {
  return [newBlankNode(NODE_KINDS.approver), newBlankNode(NODE_KINDS.cc)]
}

/** 发起申请节点种子 (刀3: 树首固定卡; 默认部门含下级 + 空值集 = 全部人员可发起) */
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

/** 空白成员节点占位文案 (「请选择审批人/抄送人」; 已配置或允许自选追加返回 null ——
 *  allowAppend=true 时纯自选节点不算「请选择审批人」) */
export function nodePlaceholderText(
  nd: Pick<ApprovalRouteNodeInput, 'kind' | 'source' | 'userIds' | 'allowAppend'>,
): string | null {
  if (nd.allowAppend === true) return null
  if (nd.source !== NODE_SOURCES.members || nd.userIds.length) return null
  if (nd.kind === NODE_KINDS.approver) return '请选择审批人'
  if (nd.kind === NODE_KINDS.cc) return '请选择抄送人'
  return null
}

/** 新建分支行: 自动名「条件n」+ 优先级 = 位次 n + 空部门条件占位 + 空白审批/抄送种子列 (空条件/空成员由保存闸拦) */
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

/**
 * 吞尾巴插入 (2026-10-28 grilling 定稿, 企微实测语义): 序列 index 处换成新分叉组,
 * index 起的旧尾巴整段搬进默认列。尾巴为空 / 普通节点串 / 一整个分叉组(包裹) 同一规则;
 * 分叉组下方的 + 是公共尾段, 不经此函数。
 */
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

/**
 * 删一条非默认分支并重排; 删到只剩默认列时解散 —— 默认列内容拼回 parentList 的 forkIndex 位
 * (吞尾巴逆操作, 不丢节点), 分叉组移除。返回 true = 已解散。
 */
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

// ──── 流程定义 (每型恰一默认行; 缓存字典型台账, 保存口唯一写点) ────

/** 单人节点选人候选行 (刀① flowdef 读口 singleNodes; 每项 = 一个候选多人的单人审批节点) */
export interface SingleChoiceNodeRow {
  /** 来源键 (ApprovalNodeSourceEnum: members / dept_subtree / tag) */
  source: string
  /** 候选 sys_user id 字符串 (服务端已按物化同源展开) */
  userIds: string[]
}

/** 流程定义行 (ApprovalFlowDefView; tree 为树 JSON 原文, 结构化往返走 parseFlowTree/serializeFlowTree)。
 *  刀2 变体体系与流程级发起范围双退役; 发起单源化刀去 canApply (发起全员, initiator 条件只做路由)。
 *  允许集两键与 singleNodes 随 flowdef 读侧下发 (不在 def 行内, 见 toFlowDefRow 后四参)。 */
export interface ApprovalFlowDefRow {
  id: string
  formType: number
  name: string
  tree: string
  dedupMode: number
  emptyNodeMode: number
  enabled: boolean
  /** 自选追加·审批队列允许集 (后端已按整树 allowAppend 审批节点范围展开并集): sys_user id 字符串;
   *  null = 不限 (未配范围/无该类节点/旧服务端缺键) */
  approverUserIds: string[] | null
  /** 自选追加·抄送队列允许集 (同上, 抄送节点独立算) */
  ccUserIds: string[] | null
  /** 申请人自选范围允许集 (后端已按整树带范围节点交集展开): sys_user id 字符串; null = 不限 */
  choiceUserIds: string[] | null
  /** 单人节点发起选人候选 (刀①: 空数组 = 无待发起选人的节点) */
  singleNodes: SingleChoiceNodeRow[]
}

/** 允许集 id 归一 (后端 List<Long> → 字符串 id; 缺键/null 折 null = 不限, 空数组保持空 = 无人可选) */
function allowIdsOf(v: unknown): string[] | null {
  const ids = listOf<unknown>(v)
  return ids ? ids.map((x) => text(x)).filter(Boolean) : null
}

export function toFlowDefRow(
  r: Record<string, unknown>,
  allowApprover: unknown = null,
  allowCc: unknown = null,
  singleNodes: unknown = null,
  choiceUserIds: unknown = null,
): ApprovalFlowDefRow {
  return {
    id: text(r.id),
    formType: intOr(r.formType, 0),
    name: text(r.name),
    tree: text(r.tree),
    dedupMode: numOpt(r.dedupMode) ?? 1,
    emptyNodeMode: numOpt(r.emptyNodeMode) ?? 1,
    enabled: r.enabled !== false,
    approverUserIds: allowIdsOf(allowApprover),
    ccUserIds: allowIdsOf(allowCc),
    choiceUserIds: allowIdsOf(choiceUserIds),
    singleNodes: singleNodesOf(singleNodes),
  }
}

/** 单人选人节点候选归一 (缺键/脏行折空表; userIds 逐项字符串化) */
function singleNodesOf(v: unknown): SingleChoiceNodeRow[] {
  const rows = listOf<Record<string, unknown>>(v)
  if (!rows) return []
  return rows.map((row) => ({
    source: text(row.source),
    userIds: (listOf<unknown>(row.userIds) ?? []).map((x) => text(x)).filter(Boolean),
  })).filter((row) => row.source && row.userIds.length)
}

/** 树节点 JSON → 结构态 (递归; 脏值折默认, 保存时 serializeFlowTree 会再过形状闸) */
function parseFlowNode(item: Record<string, unknown>): FlowNodeInput {
  const branches = listOf<Record<string, unknown>>(item.branches) ?? []
  const defaultNodes = listOf<Record<string, unknown>>(item.defaultNodes) ?? []
  const kind = text(item.kind) || NODE_KINDS.approver
  const source = text(item.source) || NODE_SOURCES.members
  const allowAppend = item.allowAppend === true
  return {
    kind,
    mode: text(item.mode) || NODE_MODES.sequence,
    source,
    userIds: (listOf<unknown>(item.userIds) ?? []).map((v) => text(v)),
    level: item.level === null || item.level === undefined ? undefined : Number(item.level),
    tagIds: (listOf<unknown>(item.tagIds) ?? []).map((v) => text(v)),
    deptIds: (listOf<unknown>(item.deptIds) ?? []).map((v) => text(v)),
    roleKeys: (listOf<unknown>(item.roleKeys) ?? []).map((v) => text(v)),
    allowAppend,
    // 范围载荷两键 (自选追加仅 allowAppend 节点 / 申请人自选仅该来源; 折转单源 approvalFlowScope)
    ...parseScopePayload(item, source, NODE_SOURCES.applicantChoice, allowAppend),
    // 刀3 发起申请节点两键只在该 kind 落结构态 (其余 kind 形状与存量一致)
    ...(kind === NODE_KINDS.initiator
      ? { initiatorKind: numOpt(item.initiatorKind), values: (listOf<unknown>(item.values) ?? []).map((v) => text(v)) }
      : {}),
    branches: branches.map((b) => ({
      name: text(b.name),
      priority: numOpt(b.priority),
      conditions: (listOf<Record<string, unknown>>(b.conditions) ?? []).map((c) => ({
        dim: text(c.dim) || CONDITION_DIMS.dept,
        op: numOpt(c.op),
        values: (listOf<unknown>(c.values) ?? []).map((v) => text(v)),
        value: numOpt(c.value),
        value2: numOpt(c.value2),
        initiatorKind: numOpt(c.initiatorKind),
      })),
      nodes: (listOf<Record<string, unknown>>(b.nodes) ?? []).map(parseFlowNode),
    })),
    defaultNodes: defaultNodes.map(parseFlowNode),
  }
}

/** 树内全审批节点计数 (含分支子序列; 「流程树不含审批节点」闸用) */
function countApprovers(nodes: FlowNodeInput[]): number {
  let n = 0
  for (const nd of nodes) {
    if (nd.kind === NODE_KINDS.branch) {
      n += (nd.branches ?? []).reduce((m, b) => m + countApprovers(b.nodes as FlowNodeInput[]), 0)
        + countApprovers((nd.defaultNodes ?? []) as FlowNodeInput[])
    } else if (nd.kind === NODE_KINDS.approver) {
      n++
    }
  }
  return n
}

/**
 * 流程树结构态 → 树 JSON 字符串 (画布保存前调用; 递归折转单源 serializeNodeList)。
 * 薄预检与后端 APR-1093 同口径前置: 分支点必配条件分支+默认分支、分支名/条件行完整、
 * 同分支点优先级唯一、全树至少一个审批节点、空白成员节点 (新分支列种子未配置) 拦;
 * 深度/节点数上限以后端原句上屏。
 */
export function serializeFlowTree(nodes: FlowNodeInput[]): string {
  const walk = (list: FlowNodeInput[], root: boolean): Record<string, unknown>[] => {
    return list.map((nd, i) => {
      // 发起申请节点 (刀3): 只落 kind + initiatorKind + values 三键 (非叶形状, 不走 serializeNodeList;
      //  存量无该节点的树输出字节完全不变); 位置闸与后端同口径 = 至多一个且必须树首
      if (nd.kind === NODE_KINDS.initiator) {
        if (!root || i !== 0) throw new Error('发起申请节点必须位于流程首位')
        if (!INITIATOR_KIND_OPTIONS.some((o) => o.code === (nd.initiatorKind ?? 0))) {
          throw new Error('发起申请节点须选择类型')
        }
        return {
          kind: NODE_KINDS.initiator,
          initiatorKind: nd.initiatorKind,
          values: (nd.values ?? []).map((s) => s.trim()).filter(Boolean),
        }
      }
      if (nd.kind !== NODE_KINDS.branch) {
        // 空白成员节点前置拦 (新分支列种子未配置即保存; 原句同后端 TEXT_MEMBERS_EMPTY)
        if (nodePlaceholderText(nd)) throw new Error('指定成员节点不能为空')
        return serializeNodeList([nd])[0] ?? {}
      }
      const branches = nd.branches ?? []
      if (!branches.length) throw new Error('分支点必须至少配一个条件分支')
      if (!(nd.defaultNodes ?? []).length) throw new Error('分支点必须配默认分支')
      const seen = new Set<number>()
      const cleanBranches = branches.map((b) => {
        const name = b.name.trim()
        if (!name) throw new Error('分支名不能为空')
        if (b.priority === null || b.priority < 1 || b.priority > 999) {
          throw new Error('分支优先级须为 1~999')
        }
        if (seen.has(b.priority)) throw new Error('同分支点下分支优先级重复')
        seen.add(b.priority)
        const conditions = b.conditions.filter((c) => c.dim)
        if (!conditions.length) throw new Error(`分支「${name}」必须至少配一条条件`)
        for (const c of conditions) {
          if (dimIsSetValued(c.dim)) {
            if (!c.values.filter(Boolean).length) {
              throw new Error(`分支「${name}」的「${conditionDimText(c.dim)}」条件须选择值`)
            }
          } else if (c.op === null || c.value === null) {
            throw new Error(`分支「${name}」的「${conditionDimText(c.dim)}」条件缺少比较值`)
          } else if (c.op === DURATION_OP_BETWEEN && c.value2 === null) {
            throw new Error(`分支「${name}」的「${conditionDimText(c.dim)}」介于条件缺少上界`)
          }
          if (c.dim === CONDITION_DIMS.initiator && !INITIATOR_KIND_OPTIONS.some(
            (o) => o.code === (c.initiatorKind ?? 0))) {
            throw new Error(`分支「${name}」的「发起人」条件须选择类型`)
          }
        }
        return {
          name,
          priority: b.priority,
          conditions: conditions.map((c) => ({
            dim: c.dim,
            op: dimIsSetValued(c.dim) ? undefined : c.op,
            values: dimIsSetValued(c.dim) ? c.values.filter(Boolean) : undefined,
            value: dimIsSetValued(c.dim) ? undefined : c.value,
            value2: !dimIsSetValued(c.dim) && c.op === DURATION_OP_BETWEEN ? c.value2 : undefined,
            initiatorKind: c.dim === CONDITION_DIMS.initiator ? c.initiatorKind : undefined,
          })),
          nodes: walk(b.nodes as FlowNodeInput[], false),
        }
      })
      return {
        kind: NODE_KINDS.branch,
        branches: cleanBranches,
        defaultNodes: walk((nd.defaultNodes ?? []) as FlowNodeInput[], false),
      }
    })
  }
  if (countApprovers(nodes) < 1) throw new Error('流程树不含任何审批节点')
  return JSON.stringify(walk(nodes, true))
}

/** 树 JSON 字符串 → 结构态 (画布回显; 脏树折空 = 空白画布重建) */
export function parseFlowTree(json: string): FlowNodeInput[] {
  let raw: unknown
  try {
    raw = JSON.parse(json)
  } catch {
    return []
  }
  if (!Array.isArray(raw)) return []
  return (raw as Record<string, unknown>[]).map(parseFlowNode)
}

/**
 * 保存流程模板 (每型恰一默认行按型 upsert; 写点 approval.flowdef.edit, 非法后端
 * APR-1093 族原句上屏)。成功后回显行灌缓存 (定义不影响列表数据, 无需重拉三表)。
 */
export async function saveApprovalFlowDef(input: ApprovalFlowDefForm): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '保存流程定义')
  if (!input.name.trim()) throw new Error('流程定义名不能为空')
  const view = unwrap(await post<Envelope<Record<string, unknown>>>('/approval/flowdef/save', {
    formType: input.formType,
    name: input.name.trim(),
    tree: input.tree,
    dedupMode: input.dedupMode || undefined,
    emptyNodeMode: input.emptyNodeMode || undefined,
    enabled: input.enabled,
  }), '保存流程定义')
  APPROVAL_FLOW_DEFS[String(input.formType)] = toFlowDefRow(view)
}

/** 流程模板保存入参 (照 ApprovalFlowDefSaveRequest; tree 为 serializeFlowTree 产物) */
export interface ApprovalFlowDefForm {
  formType: number
  name: string
  tree: string
  /** null = 下拉被 ❌ 清空; 后端空折默认码 (ApprovalFlowDefSaveRequest 非 @NotNull) */
  dedupMode: number | null
  emptyNodeMode: number | null
  enabled: boolean
}

/**
 * 流程模板缓存 (刀A): formType 字符串码 → 该型「默认流程」行; null = 未建
 * 默认 (无闸, 画布空白); 缺键 = 还没拉过。字典型台账 (D4②): 消费点打开即重拉, 这里只存最近一次全量。
 */
export const APPROVAL_FLOW_DEFS = reactive<Record<string, ApprovalFlowDefRow | null>>({})

// ──── 流程画布展示派生 (卡片摘要; 照 actionBadge 先例住 data 层, 视图不重复造) ────

/**
 * 节点来源摘要词 (画布卡片副行; 部门/标签只报个数不反查名)。指定成员显人名
 * 「前 2 个 + 等 N 人」(≤2 全显/1 人单显), 人名惰性查 PERSON_ACCOUNTS 台账
 * (nickname = displayName 单源, 刀1 统一; 台账未拉/离职行解析不到折回「指定成员 · N 人」,
 * 人数恒准)。
 */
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

/** 画布卡片摘要 (刀①: 单人节点冠「单人 · 」, 部门/标签范围显「发起人从范围内选」;
 *  其余沿用 nodeSummary) */
export function nodeSummaryWithSingle(nd: Parameters<typeof nodeSummary>[0] & { mode?: string; kind?: string }): string {
  const base = nodeSummary(nd)
  if (nd.kind !== NODE_KINDS.approver || !isSingleMode(nd.mode ?? '')) return base
  if (nd.source === NODE_SOURCES.deptSubtree || nd.source === NODE_SOURCES.tag) {
    return '单人 · 发起人从范围内选'
  }
  return `单人 · ${base}`
}

/** 单条条件拼词 (分支头摘要; 部门只报个数, 假种拼名, 数值维拼「算子+值」;
 *  发起人拼「类型+个数」, 第一层分支 = 发起准入口径一眼可辨;
 *  数值维空值条件返回 '' 整条跳过 (金额 null 根治: 摘要不出「大于null」残词,
 *  消费方拼词须 filter(Boolean), 分支全空由兜底文案承接) */
export function conditionText(c: Pick<FlowConditionInput, 'dim' | 'op' | 'values' | 'value' | 'value2' | 'initiatorKind'>): string {
  if (c.dim === CONDITION_DIMS.dept) return `部门 ${c.values.length} 个`
  if (c.dim === CONDITION_DIMS.empTag) {
    // 刀①: 标签维不得落到空串 (整条分支会被兜底成「未设置条件」); 名字吃标签台账,
    // 台账未拉/未知 id 折个数, 摘要恒非空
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

/** 假种码 → 名 (兜底表单源; 摘要拼词用, 字典化下拉不在这层) */
function leaveTypeFallbackText(code: string): string {
  return LEAVE_TYPE_FALLBACKS.find((o) => o.code === Number(code))?.label ?? code
}

/** 分支组摘要词 (branch 卡片/分支头共用; 每分支拼「名(条件·条件)」, 空值条件滤段, 全空折「未配条件」) */
export function branchSummary(branches: FlowBranchInput[]): string {
  if (!branches.length) return '未配分支'
  return branches.map((b) => {
    const conds = b.conditions.map(conditionText).filter(Boolean).join('·')
    return conds ? `${b.name}(${conds})` : `${b.name}(未配条件)`
  }).join(' / ')
}

// ──── 行归一化 (照 org/personnel 先例: 后端行按 unknown 收, 逐键落形状, 缺键出空串/null) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function numOpt(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function intOr(v: unknown, fallback: number): number {
  return numOpt(v) ?? fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}
