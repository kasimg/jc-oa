// 报销列表页签纯函数 (ADR 0027 工单 04): 固定顺序 mine → all, 按权限点过滤与默认签选择。
export type ReimTabKey = 'mine' | 'all'

export interface ReimTabDef {
  key: ReimTabKey
  label: string
}

/** 固定顺序 (渲染序 = 默认签优先级; 无权签不渲染) */
export const REIM_TABS: readonly ReimTabDef[] = [
  { key: 'mine', label: '我发起的' },
  { key: 'all', label: '全部' },
]

/** 签权限点: `reim.tab.<tab>` (词表见 permPoints.ts) */
export function reimTabPoint(tab: ReimTabKey): string {
  return `reim.tab.${tab}`
}

/** 有权限点的报销页签 (固定顺序) */
export function visibleReimTabs(hasPoint: (point: string) => boolean): ReimTabDef[] {
  return REIM_TABS.filter((t) => hasPoint(reimTabPoint(t.key)))
}

/** 默认报销页签 = 持「全部」点落 all，否则第一个有权限签 (无任何签点 → null; ADR 0028) */
export function defaultReimTab(hasPoint: (point: string) => boolean): ReimTabKey | null {
  const visible = visibleReimTabs(hasPoint)
  return visible.some((t) => t.key === 'all') ? 'all' : visible[0]?.key ?? null
}
