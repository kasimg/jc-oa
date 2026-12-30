// 客户详情页栏目定义与第二竖栏配置构造（保持与 PageTabs TABS 同源）
import type { RailSubTab } from '@/layouts/railLayout'

export const CUSTOMER_DETAIL_TABS = [
  { key: 'overview', label: '概览' },
  { key: 'contracts', label: '合同' },
  { key: 'projects', label: '项目' },
  { key: 'invoices', label: '开票' },
] as const

export type CustomerDetailTabKey = typeof CUSTOMER_DETAIL_TABS[number]['key']

export function buildCustomerDetailSubTabs(
  contractsCount: number,
  projectsCount: number,
  invoicesCount: number,
): RailSubTab[] {
  const counts: Record<CustomerDetailTabKey, number | undefined> = {
    overview: undefined,
    contracts: contractsCount || undefined,
    projects: projectsCount || undefined,
    invoices: invoicesCount || undefined,
  }
  return CUSTOMER_DETAIL_TABS.map((t) => {
    const count = counts[t.key]
    return {
      name: t.key,
      title: count ? `${t.label}（${count}）` : t.label,
      shortLabel: t.label,
    }
  })
}
