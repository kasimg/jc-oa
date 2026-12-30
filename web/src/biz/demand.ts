// 需求管理判据单源 (2026-11-19 切片4): 状态码 / 优先级 / 工作量词表 + 状态×当事人×点位 → 可操作
// 动作清单 + 留言资格 —— 纯规则, 不碰 reactive 数组、不发请求 (照 biz/baseFill.ts 判据单源先例)。
// 词面走 C2 生成链 (state-texts.gen 的 demand.state 族), 本文件只补生成物没有的码表与徽标色;
// 动作可见性只做前端显隐映射, 真闸仍在服务端 (@RequiresPoint + 当事人闸, DEMAND-1xxx)。
import * as STATE_TEXTS from '@/biz/state-texts.gen'

/** 状态词面 (生成链 facade; state-texts.json 的 web 指针落在本文件) */
export const DEMAND_STATES = STATE_TEXTS.DEMAND_STATES

/** 状态码 (demand_main.status SMALLINT, V273 列注释 0~5; 比较一律引本键, 红线 A8) */
export const DEMAND_STATUS = {
  pending: 0,
  processing: 1,
  waitingAccept: 2,
  done: 3,
  rejected: 4,
  cancelled: 5,
} as const

type DemandStatusCode = (typeof DEMAND_STATUS)[keyof typeof DEMAND_STATUS]

/** 状态筛选项 (码值照后端; 空串 = 不筛, 由页面判) */
export const DEMAND_STATUS_OPTIONS: readonly { code: DemandStatusCode, label: string }[] = [
  { code: DEMAND_STATUS.pending, label: DEMAND_STATES.pending },
  { code: DEMAND_STATUS.processing, label: DEMAND_STATES.processing },
  { code: DEMAND_STATUS.waitingAccept, label: DEMAND_STATES.waitingAccept },
  { code: DEMAND_STATUS.done, label: DEMAND_STATES.done },
  { code: DEMAND_STATUS.rejected, label: DEMAND_STATES.rejected },
  { code: DEMAND_STATUS.cancelled, label: DEMAND_STATES.cancelled },
]

/** 优先级 (demand_main.priority SMALLINT: 1 高 / 2 中默认 / 3 低) */
const DEMAND_PRIORITY = { high: 1, middle: 2, low: 3 } as const
type DemandPriorityCode = (typeof DEMAND_PRIORITY)[keyof typeof DEMAND_PRIORITY]

export const DEMAND_PRIORITY_OPTIONS: readonly { code: DemandPriorityCode, label: string }[] = [
  { code: DEMAND_PRIORITY.high, label: '高' },
  { code: DEMAND_PRIORITY.middle, label: '中' },
  { code: DEMAND_PRIORITY.low, label: '低' },
]

/** 需求状态码字符串 → 展示标签（表头胶囊与分面补齐共用） */
export function demandStatusLabel(v: string): string {
  return DEMAND_STATUS_OPTIONS.find((o) => String(o.code) === v)?.label ?? v
}

/** 需求优先级码字符串 → 展示标签（表头胶囊与分面补齐共用） */
export function demandPriorityLabel(v: string): string {
  return DEMAND_PRIORITY_OPTIONS.find((o) => String(o.code) === v)?.label ?? v
}

/** 默认优先级 = 中 (与 DemandConstants.DEFAULT_PRIORITY 同值) */
export const DEMAND_DEFAULT_PRIORITY: DemandPriorityCode = DEMAND_PRIORITY.middle

/** 工作量档位 (1 轻 / 2 中 / 3 重; 完成时必填, 统计加权分 = Σ workload) */
const DEMAND_WORKLOAD = { light: 1, medium: 2, heavy: 3 } as const
type DemandWorkloadCode = (typeof DEMAND_WORKLOAD)[keyof typeof DEMAND_WORKLOAD]

export const DEMAND_WORKLOAD_OPTIONS: readonly { code: DemandWorkloadCode, label: string }[] = [
  { code: DEMAND_WORKLOAD.light, label: '轻' },
  { code: DEMAND_WORKLOAD.medium, label: '中' },
  { code: DEMAND_WORKLOAD.heavy, label: '重' },
]

/** 分类字典 key (后端 DemandConstants.DICT_CAT) */
export const DEMAND_DICT_CAT = 'demandCat'

/** 分类缺省值 (V274 字典 is_default 行) */
export const DEMAND_DEFAULT_CATEGORY = '默认'

/** 终态判定 (已完成/已驳回/已取消): 再操作或留言一律拒 DEMAND-1010 */
export function isDemandClosed(status: number): boolean {
  return status === DEMAND_STATUS.done
    || status === DEMAND_STATUS.rejected
    || status === DEMAND_STATUS.cancelled
}

/** 状态徽标色档 (badge 修饰类; 待受理/待验收橙, 处理中蓝, 已完成绿, 已驳回红, 已取消灰) */
export function demandStatusTone(status: number): string {
  if (status === DEMAND_STATUS.done) return 'up'
  if (status === DEMAND_STATUS.rejected) return 'down'
  if (status === DEMAND_STATUS.cancelled) return 'mute'
  if (status === DEMAND_STATUS.processing) return 'info'
  return 'warn'
}

/** 优先级徽标色档 (高红 / 中橙 / 低灰) */
export function demandPriorityTone(priority: number): string {
  if (priority === DEMAND_PRIORITY.high) return 'down'
  if (priority === DEMAND_PRIORITY.middle) return 'warn'
  return 'mute'
}

/** 当前会话在该单上的当事人身份 + 能力点位 (点位 = auth.hasPoint 纯映射) */
export interface DemandActor {
  /** 会话显示名 (auth.account.name; 服务端写了同样来源的提交人/受理人快照) */
  name: string
  /** act:demand.use (提交/编辑/撤回/留言/退回/验收) */
  canUse: boolean
  /** act:demand.handle (受理/驳回/完成) */
  canHandle: boolean
  /** act:demand.manage (改派/强制完成/代录; 管理点旁路) */
  canManage: boolean
}

interface DemandRole {
  submitter: boolean
  handler: boolean
}

/** 当事人身份 (显示名相等; 重名场景前端只影响显隐, 服务端按 userId 最终判定) */
export function demandRoleOf(
  row: { submitterName: string, handlerName: string },
  actor: Pick<DemandActor, 'name'>,
): DemandRole {
  const me = actor.name.trim()
  return {
    submitter: me !== '' && row.submitterName.trim() === me,
    handler: me !== '' && row.handlerName.trim() === me,
  }
}

/** 可执行动作键 (与 DemandActionModal 的 kind 一一对应, view/edit/accept 由页面分派) */
export type DemandActionKey =
  | 'edit' | 'cancel' | 'accept' | 'reject' | 'finish'
  | 'verify' | 'return' | 'forceFinish' | 'reassign'

/** 走 DemandActionModal 的动作 (理由类 / 完成 / 改派) */
export type DemandActionModalKind =
  | 'cancel' | 'reject' | 'return' | 'finish' | 'forceFinish' | 'reassign'

/**
 * 状态 × 当事人 × 点位 → 可操作动作清单 (顺序即按钮顺序)。
 * 点位门槛照服务端 @RequiresPoint: use 管提交人侧, handle 管受理人侧, manage 管管理侧;
 * 管理点旁路只在服务内放行当事人闸, 端点点位仍须持有 —— 例如 admin 也须持 handle 才出受理钮。
 */
export function demandActionsOf(
  row: { status: number, submitterName: string, handlerName: string },
  actor: DemandActor,
): DemandActionKey[] {
  if (isDemandClosed(row.status)) return []
  const role = demandRoleOf(row, actor)
  const canHandleAs = actor.canHandle && (role.handler || actor.canManage)
  const out: DemandActionKey[] = []
  if (row.status === DEMAND_STATUS.pending) {
    if (role.submitter && actor.canUse) out.push('edit')
    if (canHandleAs) out.push('accept', 'reject')
    if (actor.canManage) out.push('reassign')
    if (actor.canUse && (role.submitter || actor.canManage)) out.push('cancel')
  } else if (row.status === DEMAND_STATUS.processing) {
    if (canHandleAs) out.push('finish')
  } else if (row.status === DEMAND_STATUS.waitingAccept) {
    if (role.submitter && actor.canUse) out.push('verify', 'return')
    if (actor.canManage) out.push('forceFinish')
  }
  return out
}

/** 留言资格: 非终态 + 持 use 点 + 当事人 (admin 非当事人不能留言, 与服务端 gateParticipant 同口径) */
export function canCommentDemand(
  row: { status: number, submitterName: string, handlerName: string },
  actor: DemandActor,
): boolean {
  if (isDemandClosed(row.status) || !actor.canUse) return false
  const role = demandRoleOf(row, actor)
  return role.submitter || role.handler
}