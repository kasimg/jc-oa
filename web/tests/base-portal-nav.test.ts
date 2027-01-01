import { describe, expect, it } from 'vitest'
import {
  BASE_PORTAL_NAV_GROUPS,
  canAccessNavKey,
  filterNavGroupsByRole,
  type BasePortalRole,
} from '../base-portal/src/nav'

function keysOf(role: BasePortalRole): string[] {
  return filterNavGroupsByRole(role).flatMap((g) => g.items.map((i) => i.key))
}

describe('基地门户导航分组与四类角色动态裁剪', () => {
  it('三大分组顺序固定为 员工中心 / 任务与经营 / 财务与人事', () => {
    expect(BASE_PORTAL_NAV_GROUPS.map((g) => g.label)).toEqual([
      '员工中心',
      '任务与经营',
      '财务与人事',
    ])
  })

  it('普通员工仅可见员工中心与基地任务/产量台账，不可见管理/审批/财务与人事', () => {
    const groups = filterNavGroupsByRole('employee')
    expect(groups.map((g) => g.label)).toEqual(['员工中心', '任务与经营'])
    expect(keysOf('employee')).toEqual(['home', 'attendance', 'tasks', 'perf-ledger'])
    expect(canAccessNavKey('employee', 'dashboard')).toBe(false)
    expect(canAccessNavKey('employee', 'approvals')).toBe(false)
    expect(canAccessNavKey('employee', 'roster')).toBe(false)
  })

  it('任务负责人新增基地看板、统一审批台与月报统计，但无财务与人事分组', () => {
    const groups = filterNavGroupsByRole('task_leader')
    expect(groups.map((g) => g.label)).toEqual(['员工中心', '任务与经营'])
    expect(keysOf('task_leader')).toEqual([
      'home',
      'attendance',
      'dashboard',
      'tasks',
      'perf-ledger',
      'approvals',
      'reports',
    ])
    expect(canAccessNavKey('task_leader', 'approvals')).toBe(true)
    expect(canAccessNavKey('task_leader', 'payroll')).toBe(false)
    expect(canAccessNavKey('task_leader', 'roster')).toBe(false)
  })

  it('基地负责人与总部兼管可见全部三大分组与 14 个菜单项', () => {
    const expected = [
      'home',
      'attendance',
      'dashboard',
      'tasks',
      'perf-ledger',
      'approvals',
      'reports',
      'payroll',
      'perf-rules',
      'roster',
      'schedule',
      'internal-settle',
      'expense',
      'ledger',
    ]
    for (const role of ['base_manager', 'hq_multi'] as const) {
      expect(filterNavGroupsByRole(role).map((g) => g.label)).toEqual([
        '员工中心',
        '任务与经营',
        '财务与人事',
      ])
      expect(keysOf(role)).toEqual(expected)
      expect(canAccessNavKey(role, 'roster')).toBe(true)
    }
  })
})
