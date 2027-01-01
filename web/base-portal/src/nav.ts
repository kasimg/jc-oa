// 基地门户单栏层级导航定义与四类角色动态裁剪（ADR 0031）
// 三大分组：员工中心 / 任务与经营 / 财务与人事
// 四类角色：普通员工 / 任务负责人 / 基地负责人 / 总部兼管

export type BasePortalRole = 'employee' | 'task_leader' | 'base_manager' | 'hq_multi'

export const BASE_PORTAL_ROLE_LABELS: Record<BasePortalRole, string> = {
  employee: '普通员工',
  task_leader: '任务负责人',
  base_manager: '基地负责人',
  hq_multi: '总部兼管',
}

export interface BasePortalNavItem {
  key: string
  label: string
  path: string
  groupKey: string
  /** 允许访问的角色列表（留空表示全部角色可见） */
  roles?: readonly BasePortalRole[]
  /** 工单状态标记，用于占位页说明 */
  ticketHint?: string
}

export interface BasePortalNavGroup {
  key: string
  label: string
  items: readonly BasePortalNavItem[]
}

const LEAD_AND_ABOVE: readonly BasePortalRole[] = ['task_leader', 'base_manager', 'hq_multi']
const MANAGER_AND_ABOVE: readonly BasePortalRole[] = ['base_manager', 'hq_multi']

export const BASE_PORTAL_NAV_GROUPS: readonly BasePortalNavGroup[] = [
  {
    key: 'employee-center',
    label: '员工中心',
    items: [
      { key: 'home', label: '主页', path: '/home', groupKey: 'employee-center' },
      { key: 'attendance', label: '考勤看板', path: '/attendance', groupKey: 'employee-center' },
    ],
  },
  {
    key: 'task-operating',
    label: '任务与经营',
    items: [
      { key: 'dashboard', label: '基地看板', path: '/dashboard', groupKey: 'task-operating', roles: LEAD_AND_ABOVE },
      { key: 'tasks', label: '基地任务', path: '/tasks', groupKey: 'task-operating' },
      { key: 'perf-ledger', label: '产量与绩效台账', path: '/perf-ledger', groupKey: 'task-operating' },
      { key: 'approvals', label: '统一审批台', path: '/approvals', groupKey: 'task-operating', roles: LEAD_AND_ABOVE },
      { key: 'reports', label: '月报统计', path: '/reports', groupKey: 'task-operating', roles: LEAD_AND_ABOVE },
    ],
  },
  {
    key: 'finance-hr',
    label: '财务与人事',
    items: [
      { key: 'payroll', label: '月度计薪单', path: '/payroll', groupKey: 'finance-hr', roles: MANAGER_AND_ABOVE },
      { key: 'perf-rules', label: '绩效规则列表', path: '/perf-rules', groupKey: 'finance-hr', roles: MANAGER_AND_ABOVE },
      { key: 'roster', label: '基地花名册', path: '/roster', groupKey: 'finance-hr', roles: MANAGER_AND_ABOVE },
      { key: 'schedule', label: '排班管理', path: '/schedule', groupKey: 'finance-hr', roles: MANAGER_AND_ABOVE },
      { key: 'internal-settle', label: '内部结算', path: '/internal-settle', groupKey: 'finance-hr', roles: MANAGER_AND_ABOVE },
      { key: 'expense', label: '基地支出', path: '/expense', groupKey: 'finance-hr', roles: MANAGER_AND_ABOVE },
      { key: 'ledger', label: '经营台账', path: '/ledger', groupKey: 'finance-hr', roles: MANAGER_AND_ABOVE },
    ],
  },
]

function itemVisibleForRole(item: BasePortalNavItem, role: BasePortalRole): boolean {
  if (!item.roles || item.roles.length === 0) return true
  return item.roles.includes(role)
}

/** 按基地门户角色裁剪可见分组与菜单项（空分组自动隐去） */
export function filterNavGroupsByRole(role: BasePortalRole): BasePortalNavGroup[] {
  const result: BasePortalNavGroup[] = []
  for (const group of BASE_PORTAL_NAV_GROUPS) {
    const items = group.items.filter((item) => itemVisibleForRole(item, role))
    if (items.length > 0) {
      result.push({ key: group.key, label: group.label, items })
    }
  }
  return result
}

/** 按菜单 key 查找导航项 */
export function findNavItem(key: string): BasePortalNavItem | undefined {
  for (const group of BASE_PORTAL_NAV_GROUPS) {
    const hit = group.items.find((item) => item.key === key)
    if (hit) return hit
  }
  return undefined
}

/** 判断指定角色是否有权访问某导航项 */
export function canAccessNavKey(role: BasePortalRole, key: string): boolean {
  const item = findNavItem(key)
  if (!item) return false
  return itemVisibleForRole(item, role)
}
