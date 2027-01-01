// 结算记录·按签纯口径 (2026-12-23 商务签刀): 记录模式签序 + mock 轨按签裁行。不碰 reactive, 视图与测试共用。
import { nameList } from '@/utils/format'
import type { SettleApply } from '@/data/settles'
import { APPLY_STATES } from './state-texts.gen'

/** 记录模式签键 */
export type RecordTab = 'mine' | 'pending' | 'biz' | 'all'

/** 签序 (计划档决策 4/7): 商务签插在「待我处理」之后, 文案半角括号不可改 */
const RECORD_TABS = [
  { key: 'mine', label: '我发起的' },
  { key: 'pending', label: '待我处理' },
  { key: 'biz', label: '我负责的(商务)' },
] as const

/** 记录模式签清单: 有 act:settle.record.all 的在最末多「全部」 */
export function recordTabsOf(allVisible: boolean): { key: RecordTab, label: string }[] {
  const tabs = RECORD_TABS.map((t) => ({ ...t }))
  return allVisible ? [...tabs, { key: 'all', label: '全部' }] : tabs
}

/** mock 轨「轮到他审」的状态档 (服务端 status 1/3/4 = 商务/总经办/财务, §3.3) */
export const MOCK_PENDING_STATES: ReadonlySet<string> = new Set([APPLY_STATES.biz, APPLY_STATES.gm, APPLY_STATES.fin])

/** mock 轨商务签命中行: 行所属项目的商务负责人名单含本人 (nameList 同源 biz_owners + biz_owner 单值), 全状态不筛;
 *  项目查无 / 名单空 / 匿名一律不命中 —— 管理员不在名单同样不出行 (决策 3: 无管理员豁免) */
export function bizRowsOf<T extends Pick<SettleApply, 'proj'>>(
  rows: readonly T[],
  projects: readonly { id: string, bizOwners?: string[], bizOwner?: string }[],
  me: string,
): T[] {
  const name = me.trim()
  if (!name) return []
  const hit = new Set(projects.filter((p) => nameList(p.bizOwners, p.bizOwner).includes(name)).map((p) => p.id))
  return rows.filter((a) => hit.has(a.proj))
}

/** 结算单子页签键（结算单由供应商发起，主站不设 mine 签） */
export type BillTab = 'biz' | 'all'

export const BILL_TAB_DEFS = [
  { key: 'biz', label: '我负责的商务', point: 'settle.bill.biz' },
  { key: 'all', label: '全部', point: 'settle.bill.all' },
] as const

/** 按权限点过滤结算单子页签清单 */
export function billTabsOf(hasPoint: (point: string) => boolean): { key: BillTab, label: string }[] {
  return BILL_TAB_DEFS.filter((t) => hasPoint(t.point)).map(({ key, label }) => ({ key, label }))
}

/** 默认落位: 持「全部」签落 all，否则首个有权的结算单子页签 (ADR 0028) */
export function defaultBillTab(tabs: readonly { key: BillTab }[]): BillTab | null {
  return tabs.some((t) => t.key === 'all') ? 'all' : tabs[0]?.key ?? null
}

/** mock 轨结算单商务签过滤：关联申请所属项目的商务负责人名单命中当前用户 */
export function billBizRowsOf<T extends { applies: readonly string[] }>(
  bills: readonly T[],
  applies: readonly { id: string, proj: string }[],
  projects: readonly { id: string, bizOwners?: string[], bizOwner?: string }[],
  me: string,
): T[] {
  const name = me.trim()
  if (!name) return []
  const hitProjects = new Set(projects.filter((p) => nameList(p.bizOwners, p.bizOwner).includes(name)).map((p) => p.id))
  const hitApplies = new Set(applies.filter((a) => hitProjects.has(a.proj)).map((a) => a.id))
  return bills.filter((b) => b.applies.some((id) => hitApplies.has(id)))
}
