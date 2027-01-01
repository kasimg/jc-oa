import { readFileSync, existsSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, it, expect } from 'vitest'
import { BASE_PORTAL_NAV_GROUPS, filterNavGroupsByRole, type BasePortalRole } from '../base-portal/src/nav'

const REPO_ROOT = resolve(__dirname, '../..')

describe('base-portal cutover & full-chain regression (Ticket 10)', () => {
  it('all 14 base portal nav items are live with zero ticketHint and zero PlaceholderView bindings', () => {
    const allItems = BASE_PORTAL_NAV_GROUPS.flatMap((g) => g.items)
    expect(allItems).toHaveLength(14)
    for (const item of allItems) {
      expect(item.ticketHint).toBeUndefined()
    }
    const routerSrc = readFileSync(resolve(REPO_ROOT, 'web/base-portal/src/router.ts'), 'utf-8')
    expect(routerSrc).not.toContain('? PlaceholderView')
  })

  it('4-role permission matrix isolates employee, task_leader, base_manager, and hq_multi menus', () => {
    const keysFor = (role: BasePortalRole) =>
      filterNavGroupsByRole(role).flatMap((g) => g.items.map((i) => i.key))

    const emp = keysFor('employee')
    expect(emp).toContain('home')
    expect(emp).toContain('attendance')
    expect(emp).toContain('tasks')
    expect(emp).not.toContain('dashboard')
    expect(emp).not.toContain('approvals')
    expect(emp).not.toContain('schedule')
    expect(emp).not.toContain('payroll')
    expect(emp).not.toContain('expense')

    const leader = keysFor('task_leader')
    expect(leader).toContain('dashboard')
    expect(leader).toContain('approvals')
    expect(leader).toContain('reports')
    expect(leader).not.toContain('payroll')
    expect(leader).not.toContain('expense')

    const manager = keysFor('base_manager')
    const hq = keysFor('hq_multi')
    expect(manager).toHaveLength(14)
    expect(hq).toHaveLength(14)
  })

  it('main site /base-operating and /base-daily cut over to BasePortalRedirectView while keeping main-site /base and finance/project hooks', () => {
    const baseOpSrc = readFileSync(resolve(REPO_ROOT, 'web/src/views/base-operating/index.vue'), 'utf-8')
    const baseDailySrc = readFileSync(resolve(REPO_ROOT, 'web/src/views/base-daily/index.vue'), 'utf-8')
    expect(baseOpSrc).toContain('BasePortalRedirectView')
    expect(baseDailySrc).toContain('BasePortalRedirectView')

    // 主站保留基地管理启停、项目内部成本与财务付款待办联动
    expect(existsSync(resolve(REPO_ROOT, 'web/src/views/base/index.vue'))).toBe(true)
    expect(existsSync(resolve(REPO_ROOT, 'web/src/components/BaseInternalSettlePanel.vue'))).toBe(true)
    expect(existsSync(resolve(REPO_ROOT, 'web/src/components/ApBaseExpenseTodoPanel.vue'))).toBe(true)
  })

  it('permission-policy.json covers all 16 basePortal read keys with supplier denied and serverFiltered scope', () => {
    const policy = JSON.parse(
      readFileSync(resolve(REPO_ROOT, 'server/src/main/resources/permission-policy.json'), 'utf-8'),
    ) as { readAcl: Record<string, { readRoles: string[]; denyBases?: string[]; scope?: string }> }

    const expectedKeys = [
      'basePortalContext',
      'basePortalTasks',
      'basePortalAttendanceBoard',
      'basePortalSchedules',
      'basePortalAttendanceMonthly',
      'basePortalApprovalYield',
      'basePortalApprovalTasks',
      'basePortalInternalSettleRef',
      'basePortalPerfLedger',
      'basePortalYieldMonthly',
      'basePortalEmployeeHome',
      'basePortalDashboard',
      'basePortalPerfRules',
      'basePortalPayroll',
      'basePortalExpenses',
      'basePortalOperatingLedger',
    ]

    for (const key of expectedKeys) {
      const entry = policy.readAcl[key]
      expect(entry, `missing permission-policy key: ${key}`).toBeDefined()
      expect(entry.denyBases).toContain('supplier')
      expect(entry.scope).toBe('serverFiltered')
    }
  })

  it('all Flyway base-portal migrations exist without version collision and BaseOperatingErrorCode has zero duplicates', () => {
    const expectedMigrations = [
      'V490__base_portal_task_claim_and_owner.sql',
      'V491__base_portal_web_punch_and_daily_entry.sql',
      'V492__base_portal_approval_audit.sql',
      'V493__base_portal_implicit_att_group_and_schedule.sql',
      'V494__base_portal_perf_and_payroll_freeze.sql',
      'V495__base_portal_expense_ten_categories.sql',
      'V496__base_portal_main_site_cutover.sql',
    ]
    for (const file of expectedMigrations) {
      expect(existsSync(resolve(REPO_ROOT, 'server/src/main/resources/db/migration', file))).toBe(true)
    }

    const errSrc = readFileSync(
      resolve(REPO_ROOT, 'server/src/main/java/com/jc/oa/baseoperating/BaseOperatingErrorCode.java'),
      'utf-8',
    )
    const codes = Array.from(errSrc.matchAll(/"(BASEOP-\d+)"/g), (m) => m[1])
    expect(codes.length).toBeGreaterThanOrEqual(100)
    expect(new Set(codes).size).toBe(codes.length)
  })
})
