// 结算域规则层 —— 借鉴 SRC/web/src/biz/settle.js 的「计划返回」两段式 (OPT-12)。
//
// 本文件只**出计划**: 一个审批动作要把状态改成什么、留哪一条痕、通知谁 —— 不碰 reactive 数组。
// 落库段在 src/data/settles.ts: 拿计划 mutate 行(mock 轨) / 按端点上行走留痕(API 轨)。
// 覆盖两条链: 结算**申请**链(PM→商务→供应商确认→总经办→财务, C4 起与 server 实序同源) 与结算**单**链
// (供应商发起→财务审批→供应商上传材料→财务确认→付款, 0924-01 起发起权在供应商)。
// 为什么值这点绕: 状态推进的规则一旦散进页面或数据层, 页面就会为了「下一格是谁」再抄一遍,
// 抄的那份迟早和规则这份对不上 —— 对不上的那天, 同一张申请在列表和详情里会显示两个状态
// (SRC/pages/Settle.vue:200-204 的戒律)。计划同时是后端事务化的形状: {state, patch, step} 一次上行即一个事务。
// 避坑(分析 §2 S1): 这里不产生第二份真相 —— 状态仍只存在申请行上, 计划是动作的产物, 不落库。
// 刀D1 拆分 (2026-11-09): 结算单状态机与动作 (settleBill) 金额口径 (settleAmounts) Word 单据
//   (settleDocs) 各住子模块 —— 本文件保留申请链计划 + 付款进度派生 + 审批流时间线 + 发起表单口径
//   + 文尾汇总转发 (引用方 import 不变; 时间线工厂 buildFlow 随单域下沉, 本文件 applyFlow 单向 import)。
import type { SettleApply, SettleBill, SettleLine, SettleStep } from '@/data/settles'
import type { DictRow } from '@/data/system'
import type { SupConfirmMark, SupRejectMark } from '@/biz/flowView'
import { dictEntries } from '@/biz/dict'
import { PROJECT_STATES, APPLY_STATES, BILL_KEYS, SETTLE_CHAIN_NODES } from '@/biz/state-texts.gen'
import { applyTotal } from './settleAmounts'
import { decMul, decRound, decSum, decText, parseDec } from './decimal'
import { buildFlow } from './settleBill'
import { PT } from '@/permPoints'

/* ── 申请链（C4 收口：链序与 server 实序同源，节点表从生成物派生）──
 * 草稿 → 商务审批 → 供应商确认 → 总经办审批 → 财务审批 → 已结算。
 * 两处与旧链的实质差别：
 *   · **付款节点不在申请上了**：付款是结算单的事（一张结算单合并多张申请一起付），
 *     申请上再挂一个付款镜像，同一笔钱就在两处各显示一次进度，看单的人要对两边
 *     —— 付款进度改由 payNodeText 从结算单现算。
 *   · 财务审批在链尾：server 推进（/pass status+1）一直是这个序；web 旧稿把财务提到
 *     供应商确认之前是抄原站 0924-01 的漂移（C1 探明），C4 起节点表直接从生成物派生，
 *     手抄链表退役，两序并存不可能再发生。
 * 「总经理」一律写作「总经办」（0924-2），改名以本行为准，其余模块由 R14 兜。 */

/** 审批链节点定义单源（SRC APPLY_NODES 同位）：`kind` 给弹窗分组（业务/财务，判据 = 该关是不是财务口径），
 *  `code` 是角色码（取 server 键；本仓无配置驱动链，SYS_FLOWS 仍是展示常量，见 diff-R13 §1.3）。
 *  链序与词面均从 C2 生成物派生（SETTLE_CHAIN_NODES = server 实序），不再手抄第二份 */
export interface ApplyNodeDef { n: string, state: string, kind: '业务' | '财务', code: string, role: string }
export const APPLY_NODES: ApplyNodeDef[] = SETTLE_CHAIN_NODES.map((x) => ({
  n: x.node, state: x.state, kind: x.role === '财务' ? '财务' : '业务', code: x.key, role: x.role,
}))
/** 状态序列（含首尾两态）：链上的「下一格」由它给出，节点名/角色只认 APPLY_NODES。
 *  从 APPLY_NODES 派生 ⇒ 与生成物 SETTLE_CHAIN 同源，同源钉在 tests/biz-settle-plan.test.ts */
export const SETTLE_FLOW: string[] = ['草稿', ...APPLY_NODES.slice(1).map((x) => x.state), '已结算']
/** 链外态: 任一节点驳回都回发起人, 改完重走全链 (词面单源 = C2 生成链生成物) */
export const SETTLE_RETURNED = APPLY_STATES.returned
/** 链首态: 草稿 (宿主页判「编辑草稿批保存后才删旧批」用; 已回退批走整批重提不删旧行) */
export const SETTLE_DRAFT = APPLY_STATES.draft

/** 结算申请链键值 / 结算单链键值 —— 词面收编 C2 生成链 (state-texts.gen.ts, server state-texts.json 单源),
 *  本文件 re-export 保持原导出名, 消费方引键零改动; 状态比较一律引键、不散字面量 (Q25)。
 *  APPLY_NODES/SETTLE_FLOW 链序已同源 (C4): APPLY_NODES 从 SETTLE_CHAIN_NODES 派生, SETTLE_FLOW 随之。 */
/** 工资代付状态 (待打款 ⇄ 打款失败 → 打款成功, BR-SAL-17/18) */
export const PAYROLL_STATES = { pending: '待打款', paid: '打款成功', failed: '打款失败' } as const
/** AP 行状态色档 (up=已付绿 / down=失败红 / warn=在途橙): SRC Ap.vue stateTone 单源,
 *  付款待办表/应付排期/报销一览三处共用 (2026-10-14 拆组件后不再各抄一份) */
const AP_PAID_STATES = ['支付成功', '已付款', '打款成功']
const AP_FAIL_STATES = ['支付失败', '打款失败', '已驳回']
export function apStateTone(s: string): 'up' | 'down' | 'warn' {
  if (AP_PAID_STATES.includes(s)) return 'up'
  if (AP_FAIL_STATES.includes(s)) return 'down'
  return 'warn'
}

/** AP 付款待办的分组标签 —— 是组名不是状态; 三域词汇并集的映射单源在 payGroupOf */
export const PAY_GROUPS = { pending: '待付款', paid: '已付款' } as const
/** 各状态对应的审批节点名与角色(本仓 mock 由当前登录人代点) —— 由 APPLY_NODES 派生, 不再第二份手抄 */
export const NODE_ROLE: Record<string, [string, string]> = Object.fromEntries(
  APPLY_NODES.filter((x) => x.state !== APPLY_STATES.draft).map((x) => [x.state, [x.n, x.role] as [string, string]]))

/** 一次动作要落成什么状态 —— 声明表(SRC APPLY_STATE_AFTER): 状态由表查出来, 不在 if/else 里散落赋值。
 *  pass 不在表里: 它沿 SETTLE_FLOW 走一格, 见 applyStepPlan */
export const APPLY_STATE_AFTER: Record<'submit' | 'resubmit' | 'withdraw' | 'reject', string> = {
  submit: '待商务审批',
  resubmit: '待商务审批',
  withdraw: '草稿',
  reject: SETTLE_RETURNED,
}

type SettleAct = 'submit' | 'resubmit' | 'pass' | 'reject' | 'withdraw'

export interface SettleActionCtx {
  /** 操作人显示名(留痕 who) */
  by?: string
  /** 操作人的登录账号(留痕 acct, U08 / 0924-2 第 4 条)。只由数据层从本地会话带入 mock 轨;
   *  API 轨一律由后端按会话主体反查 (`created_by` → `sys_user.username`), **不接受调用方/请求体上报** ——
   *  自报等于让点按钮的人自己说「这次算我批的」。 */
  acct?: string
  /** 留痕时间 */
  at?: string
  /** 驳回意见 */
  note?: string
  /** 提交硬前置：这家供应商在系统里有没有账号。**由调用方现算注入**（本仓无服务端通讯录，
   *  判据口径见 diff-R13 §1.7；视图接线随 F80/F86）。`undefined` = 调用方没算这条，放行。 */
  supHasAccount?: boolean
}

/** 动作计划: 目标状态 + 随行 patch + 要追加的留痕 + 通知对象 + 回显文案 */
export interface SettleStepPlan {
  state: string
  patch: Partial<SettleApply>
  step: SettleStep
  /** 通知对象: 下一节点状态名 / '已结算' / 'PM'。本仓 mock 轨的消息由域状态现算(messages.ts),
   *  该键是给后端事务(和将来的消息模板)留的出口, 规则在此定死「该通知谁」 */
  notify: string
  msg: string
}

/** 申请停在链上第几个节点 (-1 = 链外「已回退」；已结算 = 全部走完，等于节点数) */
export function applyNodeIdx(a: Pick<SettleApply, 'state'>): number {
  if (a.state === SETTLE_RETURNED) return -1
  if (a.state === APPLY_STATES.done) return APPLY_NODES.length
  return Math.max(0, APPLY_NODES.findIndex((x) => x.state === a.state))
}

/** 「当前节点（后续：X → Y）」里的那串后续节点 —— 从**当前节点之后**开始，不含自己。
 *  SRC 是 `applyPending(a).slice(1)`（biz/settle.js:43 + ApplyDetail.vue:46），两件事一起办：
 *  链外「已回退」没有后续（它停在发起人手上、全链重走，说「后续：商务审批 → …」会让人以为还能往前批），
 *  已结算 slice 到底也是空。
 *  差别只有一条：SRC 那份 applyPending 先滤掉了「PM 提交」，再 slice(1) 就顺手多吃掉一格 ——
 *  草稿档的后续因此从「财务审批」开始，而它下一步恰恰是商务审批。本仓按语义取，草稿从商务审批起。 */
export function applyPendingAfter(a: Pick<SettleApply, 'state'>): ApplyNodeDef[] {
  if (a.state === SETTLE_RETURNED) return []
  const i = SETTLE_FLOW.indexOf(a.state)
  if (i < 0) return []
  return APPLY_NODES.filter((x) => SETTLE_FLOW.indexOf(x.state) > i)
}

function mkStep(node: string, role: string, ctx: SettleActionCtx, note: string, ok = true): SettleStep {
  return { node, ok, who: ctx.by ?? '', acct: ctx.acct ?? '', role, at: ctx.at ?? '', note }
}

/** 留痕行工厂: `acct` 只有数据层当场写的那一条会有 (U08)，演示档一律留空 —— 演示档从来没有过真实点击。
 *  域边界从严刀 (2026-11-07) 自 data/settles.ts 下沉: 结算种子 (settles.seed) 与数据层写路径同吃这一份,
 *  拆 settles⇄settles.seed 模块环 (种子不再反向 import 宿主的值) */
export function step(node: string, who: string, role: string, at: string, note: string, ok = true, acct = ''): SettleStep {
  return { node, ok, who, acct, role, at, note }
}

/**
 * 动作前置校验: 出文案 = 拦, 空串 = 放。四条口径写死在这里(SRC checkApplyAction 同位) ——
 *   · 驳回一律回到发起人, 不退回上一节点: 需要改什么写在意见里, 他改完重新提交, 全链路重走;
 *     退一格的话, 中间那几关谁也说不清有没有重看过。
 *   · 驳回意见必填: 发起人拿着「驳回」两个字不知道要改什么, 改完还得再被驳一次。
 *   · 提交/重新提交只在链首的两个态可用: 在途单子改不了明细, 也就不存在「提交」第二遍。
 *   · 提交硬前置: 供应商没有系统账号就不许发 —— 结算确认、上传盖章件与发票都要他本人操作,
 *     发出去就是一张谁也批不动的单 (判据由调用方注入, 见 SettleActionCtx.supHasAccount)。
 */
export function checkSettleAction(
  a: Pick<SettleApply, 'state' | 'pm'>,
  act: SettleAct,
  ctx: SettleActionCtx = {},
): string {
  if (act === 'submit' && a.state !== APPLY_STATES.draft) return `「${a.state}」不是草稿，无需提交审批`
  if (act === 'submit' && ctx.supHasAccount === false)
    return '这家供应商还没有系统账号（门户账号） —— 结算确认、上传盖章件与发票都要他本人操作'
  if (act === 'resubmit' && a.state !== SETTLE_RETURNED && a.state !== APPLY_STATES.draft)
    return `只有「${SETTLE_RETURNED}」的单子才需要重新提交`
  if (act === 'pass' && !NODE_ROLE[a.state]) return `当前状态「${a.state}」不在审批链上，没有可通过的节点`
  if (act === 'withdraw') {
    if (a.state !== APPLY_STATE_AFTER.submit)
      return `「${a.state}」不能撤回 —— 过了商务审批再撤，后面几关核过的那一遍就白核了`
    if (ctx.by && a.pm && ctx.by !== a.pm) return '只有发起人本人能撤回自己的申请'
  }
  if (act === 'reject') {
    if (!NODE_ROLE[a.state] && a.state !== APPLY_STATES.done) return `当前状态「${a.state}」不能驳回 —— 只有审批中或已结算之后的单子才有这一步`
    if (!String(ctx.note ?? '').trim()) return '驳回意见为必填 — 发起人要照着改'
  }
  return ''
}

/**
 * 一次审批动作要改什么 —— 返回**计划**, 不 mutate。
 * 返回 null = 这个动作在当前状态下无事可做(链外态点「通过」): mock 轨静默不动, API 轨由后端 STL-0002 上抛。
 */
export function applyStepPlan(a: SettleApply, act: SettleAct, ctx: SettleActionCtx): SettleStepPlan | null {
  const note = String(ctx.note ?? '').trim()

  if (act === 'submit' || act === 'resubmit') {
    const isDraft = act === 'submit'
    // 窗口: 「提交」只给草稿, 「重新提交」给已回退(草稿也认, 与校验同一条判据); 链上在途态两张都点不动
    const inWindow = isDraft ? a.state === APPLY_STATES.draft : (a.state === SETTLE_RETURNED || a.state === APPLY_STATES.draft)
    if (!inWindow) return null
    return {
      state: APPLY_STATE_AFTER[act],
      patch: {},
      step: mkStep('PM 提交', '项目经理', ctx, isDraft ? a.note || '' : '修改后重新提交'),
      notify: APPLY_STATE_AFTER[act],
      msg: isDraft ? '已提交，进入商务审批' : '已重新提交，全链路重走',
    }
  }

  // 撤回: 只在商务审批前, 落回草稿并解锁明细 (SRC applyStepPlan withdraw)
  if (act === 'withdraw') {
    if (a.state !== APPLY_STATE_AFTER.submit) return null
    return {
      state: APPLY_STATE_AFTER.withdraw,
      patch: {},
      step: mkStep('PM 撤回', '项目经理', ctx, '商务审批前撤回修改'),
      notify: '',
      msg: '已撤回，明细已解锁',
    }
  }

  if (act === 'pass') {
    const cur = NODE_ROLE[a.state]
    if (!cur) return null
    const next = SETTLE_FLOW[applyNodeIdx(a) + 1] ?? a.state
    const nextNode = NODE_ROLE[next]?.[0] ?? ''
    const done = next === APPLY_STATES.done
    return {
      state: next,
      patch: {},
      step: mkStep(cur[0], cur[1], ctx, note),
      notify: done ? '已结算' : next,
      msg: done ? '已通过，状态：已结算' : `已通过，转「${nextNode}」`,
    }
  }

  // reject: 链上节点驳回记当前节点; 已结算之后的「财务驳回」链上已无当前节点, 单独记(照 SRC finReject)
  const cur = NODE_ROLE[a.state]
  const isFin = a.state === APPLY_STATES.done
  if (!cur && !isFin) return null
  const nodeName = isFin ? '财务驳回' : cur?.[0]
  const nodeRole = isFin ? '财务' : cur?.[1]
  if (nodeName == null || nodeRole == null) return null
  return {
    state: APPLY_STATE_AFTER.reject,
    patch: { note, ver: (+a.ver || 1) + 1 },
    step: mkStep(nodeName, nodeRole, { ...ctx, note }, note, false),
    notify: 'PM',
    msg: '已回退给发起人，意见已留痕',
  }
}

/* ── 付款进度：从结算单现算，申请上不另记 (diff-R13 §1.4) ──
 * 申请里再存一份付款状态就会出现「申请说已付款、结算单说付款失败」—— 两处都对不上是迟早的。 */

/** 这张申请挂在哪张结算单上。已退回的单 applies 已清空，申请自然不再算在它名下 */
export function billOfApply(bills: readonly SettleBill[] | null | undefined, id: string): SettleBill | null {
  return (bills ?? []).find((b) => b.applies.includes(id)) ?? null
}

/** 付款进度文案（只在结算单那一侧有；申请明细的「结算单」一行引用它） */
export function payNodeText(bills: SettleBill[] | null | undefined, a: Pick<SettleApply, 'id'>): string {
  const b = billOfApply(bills, a.id)
  if (!b) return '待结算单生成'
  if (b.state === BILL_KEYS.fin) return '结算单待财务审批'
  if (['待供应商上传确认', '待财务确认', '已驳回'].includes(b.state)) return '待结算单确认'
  if (b.state === BILL_KEYS.pay) return '待付款'
  if (b.state === BILL_KEYS.paid) return '已付款'
  if (b.state === BILL_KEYS.fail) return '付款失败'
  return '待结算单生成'
}

/** 申请的付款月份：老档没有 payMonth 时回落结算周期月（SRC payMonthOf 同式；月报口径吃它,
 *  已付/在途谓词在 settleBill.billPaid/billOnWay） */
export function payMonthOf(a: Pick<SettleApply, 'month' | 'payMonth'> | null | undefined): string {
  return (a && (a.payMonth || a.month)) || ''
}

/* ── 审批流节点（时间线单源，diff-R13 §1.4 + 0924-2 第 4 条）──
 * 原先只给角色（「商务」「财务」），看单的人真正要问的是「现在卡在谁手上、找谁」——
 * 角色答不了这个问题，所以未到的节点也带候选人。本仓无服务端功能点目录，
 * 候选一律由调用方按档案现算后注入（口径的家在 src/biz/people.ts，视图接线随 F81）。 */

/** 节点上的人：姓名给人看，账号用来区分重名 */
export interface ApplyFlowPerson { name: string, acct?: string }
/** applyNodeCands 的现算上下文（缺项 = 该关说不出候选人，节点上留角色名） */
export interface ApplyFlowCtx {
  /** 该项目商务负责人显示名（视图传 projBizOwners(p) 的结果） */
  bizOwners?: string[]
  /** 财务审批那关的候选人 */
  finance?: ApplyFlowPerson[]
  /** 总经办审批那关的候选人 */
  gm?: ApplyFlowPerson[]
  /** 供应商确认那关的对接人 */
  supplier?: ApplyFlowPerson[]
}
export type ApplyFlowSt = 'done' | 'cur' | 'wait' | 'no' | 'read'
export interface ApplyFlowNode extends ApplyNodeDef {
  st: ApplyFlowSt
  who: string
  /** 已完成那一格的登录账号 (U08); '' = 说不出 (历史行/演示档/没有真实点击) → 展示层显「—」，不回填不猜 */
  acct: string
  at: string
  note: string
  cands?: ApplyFlowPerson[]
  candsNote: string
  /** 节点动作说明（报销链同款）：有它就替代四态文字（结算单链的已退回/已撤回/支付失败） */
  act?: string
  /** 只读镜像节点（付款）：不参与审批判定，只把结算单侧的进度摆在同一条时间线上 */
  mirror?: boolean
  /** 供应商确认节点的逐家确认标记（批级时间轴用，见 biz/settleBatch.batchApplyFlow） */
  sups?: SupConfirmMark[]
  /** 供应商确认节点已回退时的驳回方标记（批级时间轴用，见 biz/settleBatch.batchApplyFlow） */
  supReject?: SupRejectMark
}

/** 结算申请某个节点应当由谁处理 —— 通知收件人和审批流展示都走这里，
 *  分两处写就会出现「消息发给了 A、流程上写着待 B 审批」 */
export function applyNodeCands(a: Pick<SettleApply, 'pm'>, state: string, ctx?: ApplyFlowCtx): ApplyFlowPerson[] {
  if (!ctx) return []
  if (state === APPLY_STATES.draft) return a.pm ? [{ name: a.pm }] : []
  if (state === APPLY_STATES.biz)
    return (ctx.bizOwners ?? []).filter(Boolean).map((name) => ({ name }))
  if (state === APPLY_STATES.fin) return ctx.finance ?? []
  if (state === APPLY_STATES.sup) return ctx.supplier ?? []
  if (state === APPLY_STATES.gm) return ctx.gm ?? []
  return []
}

/**
 * 结算申请审批流：PM 提交 → 商务 → 供应商确认 → 总经办 → 财务（付款在结算单上，不在这里）。
 * 已结算的单据在尾部挂一个**只读**付款镜像节点（`mirror`），它不是审批节点、不参与推进判定；
 * 明细抽屉 kv 那一行仍直接用 payNodeText（SRC ApplyDetail 的喂法，F81 二选一渲染）。
 * 时间线工厂 buildFlow 申请链/结算单链共用一份, 随结算单域住 settleBill (本文件单向 import)。
 */
/** 最新一轮留痕：在途/终态只看最后一次驳回之后的新一轮；回退态看刚被驳回的那一轮（含驳回步） */
export function latestRoundSteps(steps: readonly SettleStep[], state: string): SettleStep[] {
  let last = -1
  let prev = -1
  steps.forEach((s, i) => {
    if (s.ok === false) {
      prev = last
      last = i
    }
  })
  if (last < 0) return [...steps]
  return state === SETTLE_RETURNED ? steps.slice(prev + 1) : steps.slice(last + 1)
}

export function applyFlow(a: SettleApply, bills: SettleBill[] | null | undefined, ctx?: ApplyFlowCtx): ApplyFlowNode[] {
  const back = a.state === SETTLE_RETURNED
  // 回退: 标在实际驳回的那一关（链上节点名；历史「财务驳回」落财务审批那一格）；
  // 无驳回留痕的老单兜底落在首个审批关，PM 提交仍是已过、显示提交人
  const failStep = back ? [...a.steps].reverse().find((s) => s.ok === false) : undefined
  const failNode = failStep?.node === '财务驳回' ? '财务审批' : failStep?.node
  const failIdx = failNode ? APPLY_NODES.findIndex((d) => d.n === failNode) : -1
  const cur = back ? (failIdx >= 0 ? failIdx : 1) : applyNodeIdx(a)
  const steps = latestRoundSteps(a.steps, a.state).map((s) => (failNode && failStep && s === failStep && failNode !== s.node ? { ...s, node: failNode } : s))
  const nodes = buildFlow(
    APPLY_NODES, cur, steps, back ? (a.note || '已驳回，退回发起人') : null,
    (d) => applyNodeCands(a, d.state, ctx),
    (d) => (ctx && d.state === APPLY_STATES.biz && !(ctx.bizOwners ?? []).length ? '项目未指定商务负责人' : ''),
  )
  if (a.state === APPLY_STATES.done) {
    nodes.push({
      n: '付款', state: '', kind: '财务', code: 'pay', role: '财务',
      st: 'read', who: '', acct: '', at: '', note: payNodeText(bills, a), candsNote: '', mirror: true,
    })
  }
  return nodes
}

/** 按计价单位归集数量 (SRC biz/project.js byUnit 同位): { 条: 12000, 张: 800 } */
export function byUnit(pairs: readonly (readonly [string, number])[]): Record<string, number> {
  const m: Record<string, number> = {}
  for (const [unit, v] of pairs) {
    if (!unit) continue
    m[unit] = (m[unit] || 0) + (Number(v) || 0)
  }
  return m
}
/** 分单位数量的文字 (0924-01): 先数量后单位「1,000 条 / 200 帧」，一个都没有写「—」 */
export function unitText(m: Record<string, number> | null | undefined): string {
  const list = Object.entries(m || {}).filter(([, v]) => v)
  if (!list.length) return '—'
  return list.map(([u, v]) => `${Number(v).toLocaleString('en-US')} ${u}`).join(' / ')
}

/**
 * 明细行申请时落库的参考价快照 (list_price): 后续调价不追溯, 缺失的历史快照返回 null,
 * 不用项目当前计价冒充当时参考价 (只写「已改价」不带配置价)。
 */
export function lineListPrice(l: Pick<SettleLine, 'listPrice'>): number | null {
  if (l.listPrice === undefined || l.listPrice === '') return null
  const v = Number(l.listPrice)
  return Number.isFinite(v) ? v : null
}
/** 待处理 = 链上在途 + 草稿(原站口径: 非已结算/已回退) */
export function isPending(a: Pick<SettleApply, 'state'>): boolean {
  return a.state !== APPLY_STATES.done && a.state !== SETTLE_RETURNED
}

/* ── 列表顺序、待办判据与动作按钮文案（diff-R13 §1.6 / §1.8 / §2 16）──
 * 这三组也收在规则层：顶部横幅、行上「待你处理」标、行尾按钮、审批弹窗标题问的是同一件事
 * （这张单要不要人处理、按钮该叫什么）。SRC/pages/Settle.vue:199-204 的戒律在这儿同样成立 ——
 * 分四处各写一遍，就会出现「标了待你处理、点进去没有主按钮」和「按钮写通过、弹窗写确认」。 */

/**
 * 申请按**入库先后**倒序（SRC appliesNewestFirst 同位）。**不按行上的 `at` 排**：
 * `at` 是写入方自己填的字段，本仓 seed 与原站演示档里都有一批写着未来月份的单（本仓的
 * SA-2612-011~013），按 `at` 排就把还没发生的单永远顶在最上面，看着像排序坏了。
 *
 * F108 起按**单号降序**取，不再 `.reverse()` 数组：SRC 那句的前提是「存储里旧在前」，本仓两轨
 * 都不成立 —— mock 种子按单号升序排但新建走 unshift（新在前，一反转就把刚发起的那张翻到末位），
 * API 轨后端读侧本就按单号降序下发（一反转就成了最旧在前）。`SA-YYMM-NNN` 即创建序，
 * 按它降序在两条轨上都等于「新建的在前」；供应商详情「承接与结算」页签要同一份判据，
 * 这里再留第二套「最新优先」迟早两页给出两个序。
 */
export function appliesNewestFirst(applies: readonly SettleApply[]): SettleApply[] {
  return [...applies].sort((a, b) => String(b.id).localeCompare(String(a.id)))
}

/** 「有主操作」= 这张单当前状态下有一个能推进它的主按钮（SRC actionable 同位），
 *  顶部横幅与行标共用它，不再用 isPending —— isPending 把「已回退」排除在外，
 *  而已回退的单恰恰在等发起人改，是最该打标的态。
 *  取「态」维度（diff-R13 §2 16）：草稿=提交、四个在途态=通过、已回退=重新提交，已结算只剩非主的财务驳回；
 *  「人」维度（角色点）不在本判定 —— 待你处理标/横幅是全量提醒，按钮级显隐在 applyRowActs(holds, 刀5-F1)。 */
export function applyActionable(a: Pick<SettleApply, 'state'>): boolean {
  return a.state !== APPLY_STATES.done
}

/** 审批动作三处文案（SRC applyActions + actTitle/actOk 同位）。
 *  供应商那一关不叫「通过」—— 他确认的是自己的明细数字，不是批一道流程（0924-2 第 3 条）。 */
export function applyPassLabels(state: string): { row: string, title: string, ok: string } {
  if (state === APPLY_STATES.sup) return { row: '确认无误', title: '确认结算明细', ok: '确认无误' }
  const n = NODE_ROLE[state]?.[0] ?? '审批'
  const short: Record<string, string> = { 商务审批: '商务通过', 财务审批: '财务通过', 总经办审批: '总经办通过' }
  return { row: short[n] ?? `${n}通过`, title: `${n}通过`, ok: '通过' }
}

/** 驳回弹窗标题（SRC actTitle 的 reject / finReject 两支）：已结算之后链上没有当前节点，
 *  那一支叫「财务驳回（已结算后）」而不是「审批 · 驳回」 */
export function rejectModalTitle(state: string): string {
  if (state === APPLY_STATES.done) return '财务驳回（已结算后）'
  return `${NODE_ROLE[state]?.[0] ?? '审批'} · 驳回`
}

/** 行尾按钮的 key：五枚是数据层的写动作，`edit` 不是动作而是**打开「修改重提」表单**
 *  （SRC applyActions 的 `{k:'edit',t:'修改重提'}` 同位，F86）—— 已回退的单要改的是明细和付款月份，
 *  点一下就地重提等于把驳回意见原样再提交一遍。 */
type SettleRowActKey = SettleAct | 'edit'
interface SettleRowAct { k: SettleRowActKey, t: string, primary: boolean }

/** 「通过」钮的节点×点矩阵（按钮权限刀5-F1，2026-10-18）：与后端 SettleApplyService.gateNode 逐格收点
 *  同构（写闸四点任一在先，此处逐格对号）—— 商务格 settle.bizApprove（名单维度的 SettleBizApproveGate
 *  在后端细闸，前端只对点）、总经办格 settle.approve、财务格 settle.finApprove。供应商格（待供应商确认）
 *  归门户：s00xx 无角色点集，主站只认管理员（canApplyPass 的 admin 参数，非点判定），故不出键
 *  （后端 case 2 走归属闸，前端不做归属推理）。 */
export const APPLY_PASS_NODE_POINT: Partial<Record<string, string>> = {
  [APPLY_STATES.biz]: PT['settle.bizApprove'],
  [APPLY_STATES.gm]: PT['settle.approve'],
  [APPLY_STATES.fin]: PT['settle.finApprove'],
}

/** 「通过」钮的节点×点判定（holds 注入，biz 不摸会话）：当前格在矩阵里则按点判，链外态无键恒过；
 *  供应商格只认管理员（admin 由调用方从会话注入，缺省 false = 人人不显）。
 *  态维度（哪些格有「通过」钮）由 applyRowActs / 明细弹窗的既有条件管，本函数只回答「持点吗」。 */
export function canApplyPass(state: string, holds: (point: string) => boolean, admin = false): boolean {
  if (state === APPLY_STATES.sup) return admin
  const pt = APPLY_PASS_NODE_POINT[state]
  return pt === undefined || holds(pt)
}

/** 行尾按钮集（SRC applyActions 同位）：按钮集、待办判据、弹窗标题都从这一份出。
 *  撤回只在待商务审批那一格给 —— 过了商务再撤，后面几关核过的那一遍就白核了（§1.5）；
 *  V236 刀③ 起再收紧**发起人本人**（`by` 传会话人；缺省不判 —— mock 轨/既有测试形态不变）。
 *  holds 注入（刀5-F1）：按钮按后端写闸同款权限点过滤 —— 提交/重提/撤回/修改=settle.apply、
 *  通过=APPLY_PASS_NODE_POINT 逐节点（供应商格只认 admin 第四参，缺省 false 不显）、驳回=settle.reject（驳回不逐格：后端 gateNode 驳回不设闸，
 *  SettleBizApproveGate 注释同论证——收紧会把链锁死）。holds 缺省 = 不闸（mock 轨/既有测试形态不变）。 */
export function applyRowActs(a: Pick<SettleApply, 'state'> & { pm?: string }, holds?: (point: string) => boolean, by?: string, admin = false): SettleRowAct[] {
  const ok = (pt: string): boolean => holds === undefined || holds(pt)
  const mine = by === undefined || a.pm === undefined || by === a.pm
  if (a.state === APPLY_STATES.draft) return ok('settle.apply') ? [{ k: 'submit', t: '提交', primary: true }] : []
  if (a.state === SETTLE_RETURNED) return ok('settle.apply') ? [{ k: 'edit', t: '修改重提', primary: true }] : []
  if (NODE_ROLE[a.state]) {
    const out: SettleRowAct[] = []
    if (holds === undefined || canApplyPass(a.state, holds, admin)) out.push({ k: 'pass', t: applyPassLabels(a.state).row, primary: true })
    if (ok('settle.reject')) out.push({ k: 'reject', t: '驳回', primary: false })
    if (a.state === APPLY_STATE_AFTER.submit && mine && ok('settle.apply')) out.push({ k: 'withdraw', t: '撤回', primary: false })
    return out
  }
  if (a.state === APPLY_STATES.done) return ok('settle.reject') ? [{ k: 'reject', t: '财务驳回', primary: false }] : []
  return []
}

/** BR-STL-11（SRC biz/settle.js:250 `projSettleLocked` 同位，F86 发起表单的项目下拉用）：
 *  已终止 / 已收款（钱收齐=已完结）的项目不再**新发起**结算申请 —— 在途的重提不受限，
 *  那张单的明细早就核过了，挡在它前面只会逼人去别的项目下重录一遍。 */
export function projSettleLocked(p: { state?: string } | null | undefined): boolean {
  return !!p && (p.state === PROJECT_STATES.done || p.state === PROJECT_STATES.paid)
}

/** 终态提示文案（ADR 0011: 已终止/已完结不再硬禁新发起, 改作横幅提醒与二次确认） */
export function settleLockReason(p: { name?: string, state?: string } | null | undefined): string {
  if (!p || !projSettleLocked(p)) return ''
  return `项目「${p.name}」已${p.state === '已终止' ? '终止' : '完结（已收款）'}，如需补结尾款仍可发起结算申请（点击发起时将二次确认）。`
}

/** 已结算合计 —— 只算真正结掉的，在途的不能进这个数（SRC biz/settle.js `settledTotal` 同位，
 *  F145 项目详情结算页签 tfoot 用；金额口径走 applyTotal，与结算页同一份奖惩/系数口径） */
export function settledTotal(list: readonly SettleApply[]): number {
  return decSum(list.filter((a) => a.state === APPLY_STATES.done).map(applyTotal))
}

/** 付款方式文案（SRC biz/settle.js `payWayText` 同位）：字典缺条目时回落成原值，而不是显示空白。
 *  本仓字典是 values×keys 双列并行（system.ts DictRow），单据 way 的 mock 种子存名称、
 *  真库轨存编码（「只改叫法型」keys=代码认的编码）—— 走 dictEntries 按码对查译名（T3 换口），
 *  查不到（way 已是名称文本）原样回落，两轨通吃。 */
export function payWayText(
  dict: Pick<DictRow, 'values' | 'keys'> | null | undefined,
  v: string | null | undefined,
): string {
  const way = v ?? ''
  return dictEntries(dict ?? undefined).find((e) => e.code === way)?.label || way || '—'
}

/** 提交硬前置的判据（SRC supHasAccount 同位）：账号表里有这家供应商的启用账号才算开过号。
 *  账号表由调用方注入（规则层不 import 数据层，见 §13.1 第 3 条）；空数组 = 一家都没有，照常拦。 */
export function supHasAccountOf(accounts: readonly { type?: string, supplierId?: string | null, enabled?: boolean }[], supId: string): boolean {
  return accounts.some((u) => u.type === 'supplier' && u.supplierId === supId && u.enabled !== false)
}

/* ── 发起 / 修改重提表单的纯口径（F86，SRC biz/settle.js `expandLines` / `retimeLines` / `autoAmount` 同位）──
 * 为什么在规则层：弹窗（全局与项目详情两处入口同一份）、单测、以及后面 F91 真表单都要用同一套
 * 「换月重取价、手改的格子不覆盖」的判据，散在 .vue 里就会长成两副口径。 */

/** 可结算计价组合的形状（数据层 `settleCombos` 现算并返回，见 src/data/settles.ts） */
export interface SettleCombo {
  /** 挂载的二级组合行 id（V297 三层模型的引用键，= ProjItem.comboId）；
   *  '' = legacy 投影行没有组合行可挂，明细行只能按旧三键回退认（见 `comboKeyOf`） */
  comboId: string
  /** 草稿/回退单原明细对应计价明细已停用: 仅编辑表单展示核对用, 不是新结算候选 */
  unavailable?: boolean
  /** 组合键：有组合行 id 就是它（同一 type|unit 下不同组合行互不合并）；
   *  缺键（legacy 投影行）回退旧三键「类型|单位|环节」（与服务端 SettlePricingGate 的 legacy 回退同口径） */
  key: string
  type: string
  unit: string
  stage: string
  /** 队列与计价备注 (V307; comboId 命中项目计价组合行时带出, legacy 投影行空串) */
  queue?: string
  pricingRemark?: string
  /** 结算周期月落价格区间的带出价；未命中 = null（价未定，不是 0） */
  ap: number | null
  /** 条目累计完成量 */
  done: number
  /** 结算周期当月的日报量 */
  monthDaily: number
  /** 同月已结 / 在途申请在该组合已占掉的量（重提时不含本张） */
  monthSettled: number
  /** 新建申请时的默认结算数量 = max(0, 当月日报 − 已占) */
  monthDone: number
  /** 该期没有任何价格区间覆盖 */
  noPrice: boolean
  /** 该期跨两档及以上价格区间 */
  split: boolean
  /** 带出价那一档的日期范围，供「已按覆盖天数最多的那档带出」注用 */
  rangeText: string
}

/** 弹窗里的一行草稿（格子是字符串，落库前才转数值，同 ProjSettleInitModal 的 LineDraft） */
export interface FormLine {
  /** 组合键（`SettleCombo.key`）—— 与组合对位、重提回填用 */
  key: string
  /** 挂载的组合行 id（落库时随明细行走 /settle/create 的 lines.comboId）；'' = legacy 投影行 */
  comboId: string
  type: string
  unit: string
  stage: string
  qty: string
  price: string
  amount: string
  /** 该组合当期配置带出的价（placeholder「待定 / 定价」的判据，SRC 行上的 `ap` 同位） */
  ap: number | null
  coef: string | number
  reward: string
  note: string
  /** 人动过「结算数量」格子 → 换结算周期时不重铺这一格 */
  qtyTouched?: boolean
  /** 人动过「定价」格子 → 换结算周期时不重铺这一格 */
  priceTouched?: boolean
  /** 人动过「结算金额」格子（= 手填覆盖，SRC 的 `manual`）→ 数量与定价再怎么变都不重算金额 */
  manual?: boolean
}

/**
 * 批量发起的一条明细 (V236, ProjSettleInitModal 条目态; SettleBatchItemEditor 直写引用生效):
 * 每家供应商自带 周期/付款月/打款公司/付款方式 —— 同项目不同供应商打款主体可不同 (2026-11-11 拍板)。
 */
export interface SettleBatchItem {
  sup: string
  period: string
  payMonth: string
  company: string
  method: string
  /** 人动过付款月份 → 换结算周期不再跟着重铺 (原弹窗 pmTouched 同位, per 条目) */
  pmTouched: boolean
  lines: FormLine[]
}

/** 结算金额 = 数量 × 定价（两位小数）；任一侧没填/不为正记**空串**而不是 0 —— 空着才显得住
 *  「自动计算」placeholder，也让 lineEff 走「amount 空 → 现算」那条既有分支 */
export function autoAmount(l: { qty: string | number, price: string | number }): string {
  if (String(l.qty).trim() === '' || String(l.price).trim() === '') return ''
  const q = parseDec(l.qty)
  const p = parseDec(l.price)
  if (!q || !p || q.int <= 0n || p.int <= 0n) return ''
  return decText(decRound(decMul(q, p), 2))
}

/** 定价格子的显示值：组合没价（区间未命中 / 无生效档）留空，不写 0 */
function priceOf(c: SettleCombo): string {
  return c.ap == null ? '' : String(c.ap)
}

/** 组合键：有组合行 id 就认 id（同一 type|unit 下不同组合行是两个组合，不合并）；
 *  缺键（legacy 投影行 / 未回填的老单明细行）回退旧三键「类型|单位|环节」
 *  —— 与服务端 SettlePricingGate 的 legacy 回退键同口径，两边对「同一组合」的判据不分家 */
export function comboKeyOf(x: { comboId?: string, type: string, unit: string, stage?: string }): string {
  return x.comboId || `${x.type}|${x.unit}|${x.stage || ''}`
}

/** 明细行与组合是不是同一组合：双方都有组合行 id 就认 id（不跨组合合并、不跨组合扣已占量）；
 *  任一侧缺键（legacy 投影行 / 未回填的老单行）回退 type|unit 两段（历史口径，兼容不改） */
export function sameCombo(
  l: { comboId?: string, type: string, unit: string },
  c: { comboId?: string, type: string, unit: string },
): boolean {
  if (l.comboId && c.comboId) return l.comboId === c.comboId
  return l.type === c.type && l.unit === c.unit
}

/** 草稿行与组合的对位：组合键（`key`）优先，对不上再按同一组合回退
 *  —— 老单明细行没回填 comboId、而计价行已经挂上组合行 id 时，重提不能把上一轮核过的数弄丢了 */
function pairRow<T extends { key: string, comboId?: string, type: string, unit: string }>(
  rows: T[], c: SettleCombo,
): T | undefined {
  return rows.find((x) => x.key === c.key) ?? rows.find((x) => sameCombo(x, c))
}

/**
 * 全量展开：该供应商每一条可结算计价组合都列出来，这次不结算的把数量留 0（BR-STL-10）。
 * **新建**时数量默认取当月日报量（`monthDone`）、金额随之算好 —— 让 PM 对着日报再抄一遍数，
 * 抄错一位就是一笔错账（默认值只是起点，可以改）。
 * **重提**时照旧用单子上原来的数：那是审批人已经看过的数，不能悄悄换成日报的新值。
 */
export function expandRows(combos: SettleCombo[], existLines?: (Pick<SettleLine, 'comboId' | 'type' | 'unit' | 'stage' | 'qty' | 'price' | 'amount' | 'note' | 'bonus' | 'priceEdited' | 'amountEdited'> & { coef?: number | '' })[] | null): FormLine[] {
  const old = (existLines ?? []).map((l) => ({ ...l, key: comboKeyOf(l) }))
  const editing = !!existLines
  return combos.map((c) => {
    // 先认组合键（组合行 id / 缺键三键），对不上再按同一组合回退
    const l = pairRow(old, c)
    const cfg = priceOf(c)
    const qty = editing ? String(l ? l.qty : 0) : String(c.monthDone || 0)
    const price = editing ? (l?.price == null || l.price === '' ? cfg : String(l.price)) : cfg
    return {
      key: c.key, comboId: c.comboId, type: c.type, unit: c.unit, stage: c.stage, ap: c.ap,
      qty, price,
      amount: editing ? String(l?.amount ?? '') : autoAmount({ qty, price }),
      coef: l?.coef == null || l.coef === 100 ? '' : String(l.coef),
      reward: l?.bonus ? String(l.bonus) : '',
      note: l?.note ?? '',
      // 单子上这格与配置带出的价不一样 = 上一轮 PM 就是手改过的，换结算周期也别把它冲掉
      priceTouched: !!l && price !== cfg,
      manual: !!l?.amountEdited,
    }
  })
}

/**
 * 换了结算周期：定价按新月份落区间重取，新建时数量也换成新月份的日报量。
 * **人手改过的格子一律不动**（`qtyTouched` / `priceTouched` / `manual`）—— 自动值把人
 * 手填的数悄悄冲掉，是这种表格最招人恨的行为（SRC `retimeLines` 同义）。
 * 组合按位对，位上没有再按 key 找（同 SRC：按 key 先找会在「同类型同单位、环节不同」的两行
 * 都落到第一条，第二行被换成第一行的量、合计翻倍，所以先按位）。
 */
export function retimeRows(rows: FormLine[], combos: SettleCombo[], opts: { editing?: boolean } = {}): FormLine[] {
  return rows.map((l, i) => {
    const c = (combos[i]?.key === l.key ? combos[i] : combos.find((x) => x.key === l.key)) ?? combos.find((x) => sameCombo(l, x))
    if (!c || c.unavailable) return l
    const next: FormLine = { ...l, comboId: c.comboId, type: c.type, unit: c.unit, stage: c.stage, ap: c.ap }
    if (!opts.editing && !l.qtyTouched) next.qty = String(c.monthDone || 0)
    if (!l.priceTouched) next.price = priceOf(c)
    if (!l.manual) next.amount = autoAmount({ qty: next.qty, price: next.price })
    return next
  })
}

/** 手改标记：视图每次格子改动时调一次，把三枚 touched 位打上去并顺手重算金额（SRC `onLine` 同位） */
export function touchRow(l: FormLine, k: 'qty' | 'price' | 'amount', value: string): FormLine {
  const next: FormLine = { ...l, [k]: value }
  if (k === 'qty') next.qtyTouched = true
  if (k === 'price') next.priceTouched = true
  if (k !== 'amount') next.amount = l.manual ? l.amount : autoAmount({ qty: next.qty, price: next.price })
  else next.manual = true
  return next
}

/** 默认付款月份 = 当月，但不能早于结算周期月（SRC biz/settle.js `defaultPayMonth` 同位，F86） */
export function defaultPayMonth(month: string, today: string): string {
  const cur = String(today || '').slice(0, 7)
  return (month && month > cur) ? month : cur
}

/**
 * 重提时的两类「对不上」，**都必须显式挡住**（SRC `resubmitMismatch` 同位，F86）：
 *   ① 原供应商已不在本项目的供应商列表里 —— 下拉里没有它，浏览器会默默选中第一项，
 *      于是明细组合跟着换成别人的，写回去就是一张供应商与明细不匹配的单；
 *   ② 原明细的某个组合已被从计价明细里删掉 —— 同样不能默默换成别的。
 * 弹窗带着这张单打开时就要看见这句话（改不动也别提），而不是提交时才报。
 * 组合对位认组合行 id（`sameCombo`）：同一 type|unit 下的两个组合行不再盯成同一个。
 */
export function resubmitMismatch(
  exist: Pick<SettleApply, 'sup' | 'proj' | 'lines'> | null | undefined,
  parties: readonly { sup: string }[],
  combos: readonly Pick<SettleCombo, 'comboId' | 'type' | 'unit'>[],
  supplierName: string,
): string {
  if (!exist) return ''
  if (!parties.some((x) => x.sup === exist.sup)) {
    const nm = supplierName || exist.sup
    return `原供应商「${nm}」已不在本项目的供应商列表里，无法在此修改重提。`
      + '请先到项目详情把该供应商与计价明细补回，或联系商务处理。'
  }
  const gone = exist.lines.filter((l) => !combos.some((c) => sameCombo(l, c)))
  if (gone.length) {
    return `原明细的 ${gone.map((l) => `「${l.type} · ${l.unit}」`).join('、')} `
      + '已不在该供应商的计价明细里，不能直接重提。'
      + '请先到项目详情把这些组合补回，或改用现有组合重新录入。'
  }
  return ''
}

/* ── 当月申请流转 (F73, 借 SRC/biz/settle.js:292 supMonthApplies) ──
 * 项目详情「供应商与量」每行下面那一句 (0924-01): 这个月给他发了几张单、各停在哪个节点。
 * 「收到」按**提交时间**算 (第一条「PM 提交」留痕; 没有留痕的老单退回发起时间 at) ——
 * 结算周期月说的是"结哪个月的活", 而这里问的是"这个月给他发了几张单", 两件事。
 * 草稿不算: 还没提交, 供应商那边什么也没收到。 */
interface SupMonthApplies {
  total: number
  /** passed = 已结算 (整条链都过了) */
  passed: number
  /** 按审批链顺序排, 回退的排最后; 0 张的状态不出现 */
  byState: { state: string, n: number }[]
  list: SettleApply[]
}
export function supMonthApplies(applies: SettleApply[], proj: string, sup: string, month: string): SupMonthApplies {
  const sentAt = (a: SettleApply): string =>
    String(a.steps.find((x) => x.node === 'PM 提交' && x.at)?.at || a.at || '')
  const list = applies.filter((a) => a.proj === proj && a.sup === sup && a.state !== APPLY_STATES.draft
    && sentAt(a).slice(0, 7) === month)
  const order = SETTLE_FLOW.concat(SETTLE_RETURNED)
  const byState = order
    .map((state) => ({ state, n: list.filter((a) => a.state === state).length }))
    .filter((x) => x.n)
  return { total: list.length, passed: list.filter((a) => a.state === APPLY_STATES.done).length, byState, list }
}

/** 申请状态的徽标色 (SRC biz/settle.js:1056 applyTone): 草稿是灰的 —— 还没进链, 不是「待处理」 */
export function applyTone(st: string): 'up' | 'down' | 'mute' | 'warn' {
  return st === APPLY_STATES.done ? 'up' : st === SETTLE_RETURNED ? 'down' : st === APPLY_STATES.draft ? 'mute' : 'warn'
}

// ──── 子模块转发 (刀D1 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记;
//      与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export {
  lineEff, COEF_DEFAULT, lineCoef, lineBonus, lineScaled, lineTotal, coefBad,
  applyQty, applyNetAmount, applyScaled, applyBonus, applyTotal, linesTotal, lineCalcSummary, lineCalcTip,
} from './settleAmounts'
export type {
  BillState, BillAct, BillPatch, BillGenGroup, BillBatch, BillFlowCtx, BillActKey, BillRowAct, PayProgress,
} from './settleBill'
export {
  BILL_STATES, BILL_FLOW, BILL_FIRST, BILL_FINAL, BILL_TRANSITIONS, BILL_OFF, BILL_UPLOAD_FROM, BILL_PAY_FROM,
  BILL_VOID_FROM, BILL_REVERSE_FROM,
  billNodeIdx, billNextText, billFlowActiveState, billPaid, billOnWay, billPaySplit,
  BILL_NODES, billSteps, billFlow, billTone, billRowActs, billMatchLine,
  pendingGeneration, checkBillApplies,
  MID_DAY, payDates, splitBatch, splitBatchNote, splitBatchGroup,
  buildBill, billApprovePatch, BILL_WITHDRAW_NOTE, withdrawPatch, checkBillApprove, nonPdf, uploadWhy, uploadPatch,
  finConfirmPatch, checkFinConfirm, payNotePatch, payFailPatch, checkRepay, repayTargetState, repayPatch,
  checkVoid, voidPatch, checkBillReverse, canReversePayment, reverseBillPayPatch,
  payProgress, checkPayRegister, payRegisterPatch, billUnpaid,
  billPayNoteText, buildFlow,
} from './settleBill'
export { defaultAcct, isDiffAccountHolder, diffHolderWarningText } from './settleAccount'
export type { BillDocRow } from './settleDocs'
export { billContact, billDocRows, billDocName } from './settleDocs'
