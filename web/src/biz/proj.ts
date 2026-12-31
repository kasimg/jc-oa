// 项目状态常量单源 (Q25 三期, 2026-10-14): 项目域状态词与徽标色只住这里, 比较引键
// (PROJECT_STATES.done 式), 徽标色单源 PROJECT_BADGE (projects 列表/项目详情/看板下钻三处同款)。
// 住 biz 是为了 biz/settle 等规则层也能引 (A1: biz 禁 import data 值; 这里只 import type, 方向合法)。
// 词面已收编平台治理 C2 生成链: state-texts.gen.ts 单源 (server state-texts.json), 本文件只补徽标色。
import type { ProjState } from '@/data/projects'


/** 项目下拉选项词面单源 (数据源单源刀, 2026-11-07): 「项目名（项目 id)」—— 原 id·名称 (资产表单) /
 *  纯名 (报销/银行/合同/结算) / 名（状态) (应收两弹窗) 三形收编; 状态词面不进选项 (有独立状态档,
 *  搜索打字走名字), 重名场景靠 id 消歧。写侧下拉一律走这里, 不许再拼词面。 */
export function projOptionText(p: Pick<{ id: string; name: string }, 'id' | 'name'>): string {
  const name = String(p.name).trim()
  const id = String(p.id).trim()
  return id ? `${name}（${id}）` : name
}

/** 状态徽标色: 试标中=灰点裸文本(空串), 其余带底 badge (对照 ref-projects.png) */
export const PROJECT_BADGE: Record<ProjState, string> = {
  试标中: '',
  执行中: 'info',
  已验收: 'teal',
  已对账: 'warn',
  已开票: 'warn',
  已收款: 'up',
  已终止: 'down',
}

/**
 * 推进边点 (按钮权限刀4, 2026-10-18): 当前态推下一条边要持有的「状态:x → y」权限点,
 * 与后端 ProjectWriteService.gateEdge 的 to∈{1..5} 映射同构 (D1 提交 0eb4e8a1)。
 * 键面照 PROJECT_BADGE 先例用状态词, 值是会话 can 同形 (act: 前缀已剥);
 * 终态 (已收款/已终止) 无下一条边不出键。
 */
export const PROJ_EDGE_POINT: Partial<Record<ProjState, string>> = {
  试标中: 'status.exec',
  执行中: 'status.accept',
  已验收: 'status.recon',
  已对账: 'status.invoice',
  已开票: 'status.paid',
}

/** 详情页推进钮显隐: 该态有边可推 且 持有那条边的点 (holds 注入判定, biz 不摸会话) */
export function canAdvanceEdge(state: ProjState, holds: (point: string) => boolean): boolean {
  const pt = PROJ_EDGE_POINT[state]
  return pt !== undefined && holds(pt)
}

/** 逆流转点 (2026-12-18): 已收款 → 执行中, 与后端 ProjectConstants.STATUS_RECYCLE 同词 */
export const PROJ_RECYCLE_POINT = 'status.recycle'
/** 逆流转留痕动作词 (与后端 ProjectLogActionEnum.RECYCLE 同词) */
export const PROJ_RECYCLE_ACT = '状态逆流转'

/** 详情页「回到执行中」钮显隐: 当前态已是收款 且 持有逆流转点 */
export function canRecycleEdge(state: ProjState, holds: (point: string) => boolean): boolean {
  return state === '已收款' && holds(PROJ_RECYCLE_POINT)
}

/** 同自然月逆流转次数 (at 形如 yyyy-MM-dd HH:mm:ss; monthPrefix = 当前 YYYY-MM) */
export function recycleTimesThisMonth(
  logs: ReadonlyArray<{ at: string; act: string }>, monthPrefix: string,
): number {
  return logs.filter((l) => l.act === PROJ_RECYCLE_ACT && l.at.startsWith(monthPrefix)).length
}

/** 换客户解除旧关联提示 (文案与 app/src/biz/validators.ts 同源): 仅列服务端下发的可见单据 */
export interface CustomerUnlinkDoc {
  kind: string
  code: string
  name: string
}

export const CUSTOMER_UNLINK_NOTICE = '更换所属客户后，将解除原客户关联单据与本项目的关联；原单据、原客户归属及历史保留，不会转给新客户。'

/** 所属客户锁定兜底文案与新建指引 (与 server ProjectConstants / app validators 逐字同源) */
export const CUSTOMER_LOCK_FALLBACK_REASON = '项目已发生业务'
export const CUSTOMER_LOCK_GUIDE_TEXT = '如需为新客户开展业务，请新建项目；原项目继续保留历史工作与单据，供原客户继续结算与开票。'

export function customerUnlinkConsequence(docs: readonly CustomerUnlinkDoc[]): string {
  const items = docs
    .filter((d) => d.code.trim() !== '' || d.name.trim() !== '')
    .map((d) => {
      const label = d.kind === 'inquiry' ? '询报价记录' : '合同'
      const code = d.code.trim()
      const name = d.name.trim()
      return `${label}${code !== '' ? ` ${code}` : ''}${name !== '' ? `（${name}）` : ''}`
    })
  return items.length > 0 ? `${CUSTOMER_UNLINK_NOTICE}将解除：${items.join('；')}` : CUSTOMER_UNLINK_NOTICE
}

/** 换客户保存前是否需弹确认: 仅原客户改变且存在关联单据时触发 */
export function needsCustomerUnlinkConfirm(
  originalCustomer: string,
  nextCustomer: string,
  hasLinks: boolean,
  docs: readonly CustomerUnlinkDoc[],
): boolean {
  return originalCustomer !== nextCustomer && (hasLinks || docs.length > 0)
}

/** 换客户时商务负责人只保留仍在新客户名单里的交集; customerOwners = null 表示缺目录不清人 */
export function bizOwnersForCustomer(current: string[], customerOwners: readonly string[] | null): string[] {
  if (customerOwners === null) return current
  const pool = new Set(customerOwners)
  return current.filter((n) => pool.has(n))
}

/** 抽屉当前客户是否需要换客户解除关联确认: 原客户改变且存在关联单据 */
export function projectNeedsCustomerUnlinkConfirm(
  project: { customer: string; customerChangeHasLinks?: boolean; customerChangeUnlinks?: readonly CustomerUnlinkDoc[] } | null,
  nextCustomer: string,
): boolean {
  if (!project) return false
  return needsCustomerUnlinkConfirm(project.customer, nextCustomer,
    project.customerChangeHasLinks === true, project.customerChangeUnlinks ?? [])
}

/** 客户对接人候选: 客户目录存在取当前名单, 缺目录兜底项目原对接人 */
export function customerContactOptions(
  contacts: readonly { id: string; name: string }[] | null,
  fallback: readonly { id: string; name: string }[] | undefined,
): { v: string; t: string; name: string; detail: string }[] {
  return (contacts ?? fallback ?? []).map((c) => ({ v: c.id, t: c.name, name: c.name, detail: c.name }))
}
