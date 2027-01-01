// 合同列表页签纯函数 (ADR 0027 工单 04): 固定顺序 owner → all, 按权限点过滤与默认签选择。
export type ContractTabKey = 'owner' | 'all'

export interface ContractTabDef {
  key: ContractTabKey
  label: string
}

/** 固定顺序 (渲染序 = 默认签优先级; 无权签不渲染) */
export const CONTRACT_TABS: readonly ContractTabDef[] = [
  { key: 'owner', label: '我负责的' },
  { key: 'all', label: '全部' },
]

/** 签权限点: `contract.tab.<tab>` (词表见 permPoints.ts) */
export function contractTabPoint(tab: ContractTabKey): string {
  return `contract.tab.${tab}`
}

/** 有权限点的合同页签 (固定顺序) */
export function visibleContractTabs(hasPoint: (point: string) => boolean): ContractTabDef[] {
  return CONTRACT_TABS.filter((t) => hasPoint(contractTabPoint(t.key)))
}

/** 默认合同页签 = 持「全部」点落 all，否则第一个有权限签 (无任何签点 → null; ADR 0028) */
export function defaultContractTab(hasPoint: (point: string) => boolean): ContractTabKey | null {
  const visible = visibleContractTabs(hasPoint)
  return visible.some((t) => t.key === 'all') ? 'all' : visible[0]?.key ?? null
}
