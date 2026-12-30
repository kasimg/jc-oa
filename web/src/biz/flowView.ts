// 通用审批实例的「审批节点条」推导 — SRC biz/flow.js instFlow + biz/settle.js buildFlow 转写。
// 竖向节点条四态 done/cur/wait/no（通过/审批中/待审批/已驳回）；已办节点带具体审批人
// （姓名+账号，acct 是 U09 落的留痕账号）；未到节点 SRC 另有候选人段（nodePeople 按角色
// 反查通讯录）—— 本仓 mock 无通讯录数据源，候选段恒空、只显角色（落地后纠错记）。
// 只展示不判定：谁是当前审批人、能不能批，由数据层与视图算好。
import type { FlowInst, FlowNodeDef } from '@/data/flows'
import { FLOW_STATES } from '@/biz/state-texts.gen'

/** 角色 code → 显示名 — 活源空槽 (R1 死表退役): data 层吃水回填, biz 不 import data 值 (守卫①)。
 *  mock 轨 = data/sysadmin 种子初始化回填; 真轨 = 登录/刷新经 data/auth 吃 /sysadmin/me 的 roleNames,
 *  角色管理页改名 applyRoles 后跟随。查不到的兜底 (code 原样 / '—') 由各消费方自理。 */
export const ROLE_LABELS: Record<string, string> = {}

/** 节点角色显示名: 按角色查表、leader/指定人直译 (data/flows 的留痕行也吃它) */
export function nodeRole(n: FlowNodeDef): string {
  if (n.who.kind === 'role') return ROLE_LABELS[n.who.val ?? ''] ?? '—'
  return n.who.kind === 'leader' ? '发起人部门负责人' : '指定人'
}

/** 审批节点条一行的展示形状 —— ApprovalFlow 组件与各链 biz 层产物之间的约定（F149）。
 *  settle 的 ApplyFlowNode / 下面的 FlowNodeRow / reim 的 reimFlow 都满足这个结构子集，
 *  可选键缺省即不渲染；组件不再倒过来绑定某一链的类型。 */
/** 供应商确认节点逐家标记：名字 + 是否已确认 + 实际确认人（主站抽屉底部唯一时间轴用） */
export interface SupConfirmMark { name: string, ok: boolean, who?: string, acct?: string }

/** 供应商确认节点已回退时的驳回方标记：供应商名 + 操作人姓名/账号 + 时间 */
export interface SupRejectMark { supplier: string, who: string, acct: string, at: string }

export interface ApprovalFlowNode {
  n: string
  kind?: '业务' | '财务'
  role?: string
  st: 'done' | 'cur' | 'wait' | 'no' | 'read'
  who?: string
  acct?: string
  at?: string
  note?: string
  cands?: { name: string, acct?: string }[]
  candsNote?: string
  /** 节点动作说明（报销链）：有它就替代四态动作文字显示（SRC `nd.act || ACT[nd.st]` 同语义） */
  act?: string
  /** 只读镜像节点（付款）：不参与审批判定，只把另一侧进度摆在同一条时间线上 */
  mirror?: boolean
  /** 条件不满足被自动跳过的节点（通用流程链）：动作显「跳过」，经办人「系统」不带账号括号 */
  skip?: boolean
  /** 供应商确认节点的逐家确认标记（结算批次链）：有它就替代 role/who/cands 行 */
  sups?: SupConfirmMark[]
  /** 供应商确认节点已回退时的驳回方标记（仅供应商会话驳回时） */
  supReject?: SupRejectMark
}

export interface FlowNodeRow extends ApprovalFlowNode {
  kind: '业务' | '财务'
  role: string
  st: 'done' | 'cur' | 'wait' | 'no'
  who: string
  acct: string
  at: string
  note: string
  skip?: boolean
}

export function instFlow(inst: FlowInst): FlowNodeRow[] {
  const defs = [
    { n: '发起', kind: '业务' as const, role: inst.byName || inst.by },
    ...inst.nodes.map((n: FlowNodeDef) => ({ n: n.n, kind: '业务' as const, role: nodeRole(n) })),
  ]
  const steps = [
    { node: '发起', who: inst.byName || inst.by, acct: '', at: inst.at, ok: true, note: '', skip: false },
    ...inst.steps.map((s) => ({
      node: s.node, who: s.who, acct: s.acct ?? '', at: s.at, ok: s.ok, note: s.note, skip: !!s.skip,
    })),
  ]
  // 已驳回的意见：SRC 写在 inst.note，本仓 mock reject 已对齐写入；留痕侧同值兜底
  const rejected = inst.state === FLOW_STATES.rejected
    ? (inst.note || [...inst.steps].reverse().find((s) => s.ok === false)?.note || '已驳回，退回发起人')
    : inst.state === FLOW_STATES.withdrawn ? '发起人已撤回' : ''
  const cur = inst.state === FLOW_STATES.passed ? defs.length : (inst.cur || 0) + 1
  const done = steps.filter((x) => x.ok !== false)
  return defs.map((d, i) => {
    // 留痕按节点名对上，对不上按顺序兜底 —— SRC buildFlow 同款
    const log = done.find((x) => x.node === d.n) || done[i]
    const st: FlowNodeRow['st'] = rejected && i === cur ? 'no'
      : i < cur ? 'done' : i === cur ? 'cur' : 'wait'
    return {
      ...d, st,
      who: st === 'done' && log ? log.who : '',
      acct: st === 'done' && log ? log.acct : '',
      at: st === 'done' && log ? log.at : '',
      note: st === 'done' && log ? log.note : (rejected && i === cur ? rejected : ''),
      skip: st === 'done' && log ? log.skip : false,
    }
  })
}
