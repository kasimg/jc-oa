// 审批域·发起页链路预览解算 (刀D1 自 approval.ts 拆出, 纯搬移零行为变化)
// 按当前表单值解流程树, 判得了才给链, 判不了降级注明: 假种/天数/金额维本地判定, 部门/小时维
// 前端不装懂 (折 conditional 兜底)。申请人自选节点出 needsChoice/maybe 确定与摸糊信号,
// 抄送自选同口径 (2026-11-09 自选预览盲区刀)。纯解树模块: 只消费 approvalFlowShape 的
// 词表与树类型, 求值上下文 (previewCondContext/spanDaysOf) 留 hub —— 吃 core 值域与
// custom 台账, 下沉会造成回指环。
import {
  CONDITION_DIMS, DURATION_OP_BETWEEN, NODE_KINDS, NODE_SOURCES,
  type ApprovalRouteNodeInput, type FlowBranchInput, type FlowConditionInput, type FlowNodeInput,
} from './approvalFlowShape'

// ──── 发起页链路预览 (审批解耦刀): 按当前表单值解树, 判得了才给链, 判不了降级注明 ────

/** 链路预览段 (同 kind 相邻合并; names 能解出人名, 派生来源给摘要词) */
export interface ApprovalFlowSegment {
  kind: 'approver' | 'cc'
  names: string[]
}

/** 链路预览结果: needsChoice=走过路径含申请人自选节点 (出手选链确定条件, 必填+提交硬拦);
 *  conditional=含判不了维的条件 (部门/小时维, 前端无申请人部门与班次工时折算 → 按兜底列
 *  展示并注明, 真命中在服务端); maybeChoice=conditional 且全树任一分支含自选审批节点 /
 *  maybeCcChoice=同口径的自选抄送节点 (2026-11-09 自选预览盲区刀: 摸糊态保守出手选链/
 *  抄送选择器, 选填不强拦, 真命中自选而未选由后端 APR-1072 兜住); hasCcNode=模板配了
 *  抄送节点; needsCcChoice=走过路径含自选抄送节点 (抄送选择器确定显示条件, 2026-11-05
 *  严格跟随模板刀: 未配自选抄送 = 发起页不出现抄送选择器, 自由抄送取消);
 *  needsAppend=走过路径含 allowAppend 节点 (选择器出现, 追加选填不强拦) /
 *  maybeAppend=conditional 且全树任一分支含 allowAppend 节点 (同摸糊口径) */
export interface ApprovalFlowPreview {
  needsChoice: boolean
  maybeChoice: boolean
  conditional: boolean
  hasCcNode: boolean
  needsCcChoice: boolean
  maybeCcChoice: boolean
  needsAppend: boolean
  maybeAppend: boolean
  segments: ApprovalFlowSegment[]
}

/** 金额比较算子表 (码值照后端 ApprovalDurationOpEnum: 1> 2>= 3= 4< 5<= 6介于) */
const PREVIEW_AMOUNT_OPS: Record<number, (v: number, t: number) => boolean> = {
  1: (v, t) => v > t,
  2: (v, t) => v >= t,
  3: (v, t) => v === t,
  4: (v, t) => v < t,
  5: (v, t) => v <= t,
}

/** 数值维单条判定 (金额/天数共用六算子; 值缺 = null 判不了)。「介于」不走算子表
 *  (表只装 1-5, 2026-11-09 刀修存量暗病: 原金额维介于在算子查表处折 undefined 误判判不了) */
function previewNumericMatches(v: number | null | undefined, c: FlowConditionInput): boolean | null {
  if (v == null || c.value === null) return null
  if (c.op === DURATION_OP_BETWEEN) {
    return c.value2 !== null && v >= c.value && v <= c.value2
  }
  const op = c.op === null ? null : PREVIEW_AMOUNT_OPS[c.op]
  return op ? op(v, c.value) : null
}

/** 单条条件判定 (真 = 命中 / 假 = 未命中 / null = 前端判不了) */
function previewConditionMatches(
  c: FlowConditionInput,
  ctx: { leaveType: string; amount: number | null; spanDays?: number | null },
): boolean | null {
  if (c.dim === CONDITION_DIMS.leaveType) return c.values.includes(ctx.leaveType)
  if (c.dim === CONDITION_DIMS.amount) return previewNumericMatches(ctx.amount, c)
  if (c.dim === CONDITION_DIMS.durationDays) return previewNumericMatches(ctx.spanDays ?? null, c)
  return null // 部门/小时/标签维: 申请人部门与班次工时/标签集折算在服务端, 前端不装懂
}

/** 叶节点 → 预览段人名 (members 反查候选全集; 派生来源给摘要词, 照 nodeSummary 词面) */
function previewNodeNames(nd: ApprovalRouteNodeInput, nameOf: (id: string) => string): string[] {
  switch (nd.source) {
    case NODE_SOURCES.members: return nd.userIds.map(nameOf)
    case NODE_SOURCES.applicantSelf: return ['申请人本人']
    case NODE_SOURCES.deptLeader: return ['部门负责人']
    case NODE_SOURCES.deptLeaderChain: return [`连续 ${nd.level ?? 1} 级负责人`]
    case NODE_SOURCES.tag: return ['指定标签成员']
    case NODE_SOURCES.deptTag: return ['指定部门∩标签成员']
    case NODE_SOURCES.deptSubtree: return ['部门（含下级）成员']
    case NODE_SOURCES.applicantChoice: return ['申请人自选']
    case NODE_SOURCES.role: return ['指定角色成员']
    default: return [nd.source]
  }
}

/** 全树扫描: 任一分支臂含指定 kind 的申请人自选节点 (摸糊态兜底出选择器用) */
function treeHasChoice(list: FlowNodeInput[], kind: string): boolean {
  for (const nd of list) {
    if (nd.kind === NODE_KINDS.branch) {
      if ((nd.branches ?? []).some((b) => treeHasChoice(b.nodes as FlowNodeInput[], kind))) {
        return true
      }
      if (treeHasChoice((nd.defaultNodes ?? []) as FlowNodeInput[], kind)) return true
      continue
    }
    if (nd.kind === kind && nd.source === NODE_SOURCES.applicantChoice) return true
  }
  return false
}

/** 全树扫描: 任一分支臂含 allowAppend 叶 (审批/抄送两 kind 同规; 摸糊态兜底出选择器用) */
function treeHasAppend(list: FlowNodeInput[]): boolean {
  for (const nd of list) {
    if (nd.kind === NODE_KINDS.branch) {
      if ((nd.branches ?? []).some((b) => treeHasAppend(b.nodes as FlowNodeInput[]))) return true
      if (treeHasAppend((nd.defaultNodes ?? []) as FlowNodeInput[])) return true
      continue
    }
    if (nd.allowAppend === true) return true
  }
  return false
}

/** 手选区提示词 (发起页手选链下方灰字): 必填自选未选 = 硬拦说明; 否则 allowAppend 给
 *  追加选填说明 (追加不选则只走模板配置的人); 无提示折空串 */
export function chainHintText(pv: ApprovalFlowPreview | null, chainEmpty: boolean): string {
  if (pv?.needsChoice && chainEmpty) {
    return '该流程要求申请人自选审批人：在下拉选中即入链，未选人提交会被拦下'
  }
  if (pv?.needsAppend || pv?.maybeAppend) {
    return '该流程允许申请人在节点上自选追加审批人（选填）：不选则只走模板配置的人'
  }
  return ''
}

/** 按当前表单值解树出预览 (分支按优先级取第一条全判定命中的, 全判不了走默认列并注明;
 *  摸糊态按全树自选节点扫描出 maybe 兜底信号) */
export function resolveFlowPreview(
  nodes: FlowNodeInput[],
  ctx: { leaveType: string; amount: number | null; spanDays?: number | null },
  nameOf: (id: string) => string,
): ApprovalFlowPreview {
  const out: ApprovalFlowPreview = { needsChoice: false, maybeChoice: false, conditional: false, hasCcNode: false, needsCcChoice: false, maybeCcChoice: false, needsAppend: false, maybeAppend: false, segments: [] }
  const push = (kind: ApprovalFlowSegment['kind'], names: string[]): void => {
    const last = out.segments[out.segments.length - 1]
    if (last && last.kind === kind) last.names.push(...names)
    else out.segments.push({ kind, names })
  }
  const walk = (list: FlowNodeInput[]): void => {
    for (const nd of list) {
      // 发起申请节点 (刀3): 只做发起准入, 不参与链路求值 (后端同口径不落 step)
      if (nd.kind === NODE_KINDS.initiator) continue
      if (nd.kind === NODE_KINDS.branch) {
        let matched: FlowBranchInput | null = null
        for (const b of nd.branches ?? []) {
          const results = b.conditions.map((c) => previewConditionMatches(c, ctx))
          if (results.includes(null)) {
            out.conditional = true
            continue
          }
          if (results.every(Boolean)) {
            matched = b
            break
          }
        }
        walk((matched ? matched.nodes : nd.defaultNodes ?? []) as FlowNodeInput[])
        continue
      }
      if (nd.kind === NODE_KINDS.cc) {
        out.hasCcNode = true
        if (nd.source === NODE_SOURCES.applicantChoice) out.needsCcChoice = true
        if (nd.allowAppend === true) out.needsAppend = true
        push('cc', previewNodeNames(nd, nameOf))
        continue
      }
      if (nd.source === NODE_SOURCES.applicantChoice) out.needsChoice = true
      if (nd.allowAppend === true) out.needsAppend = true
      push('approver', previewNodeNames(nd, nameOf))
    }
  }
  walk(nodes)
  out.maybeChoice = out.conditional && treeHasChoice(nodes, NODE_KINDS.approver)
  out.maybeCcChoice = out.conditional && treeHasChoice(nodes, NODE_KINDS.cc)
  out.maybeAppend = out.conditional && treeHasAppend(nodes)
  return out
}
