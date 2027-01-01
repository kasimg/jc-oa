import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { loginHref } from '@/utils/redirect'
import { loadBasePortalContext, portalContext } from './context'
import BasePortalLayout from './layout/BasePortalLayout.vue'
import { BASE_PORTAL_NAV_GROUPS, canAccessNavKey } from './nav'
import LoginView from './views/LoginView.vue'
import RosterView from './views/roster/RosterView.vue'
import TasksView from './views/tasks/TasksView.vue'
import AttendanceBoardView from './views/attendance/AttendanceBoardView.vue'
import SchedulingView from './views/scheduling/SchedulingView.vue'
import ApprovalView from './views/approvals/ApprovalView.vue'
import InternalSettleView from './views/internal-settle/InternalSettleView.vue'
import EmployeeHomeView from './views/home/EmployeeHomeView.vue'
import BaseDashboardView from './views/dashboard/BaseDashboardView.vue'
import PerfLedgerView from './views/reports/PerfLedgerView.vue'
import ReportsView from './views/reports/ReportsView.vue'
import PerfRulesView from './views/perf-rules/PerfRulesView.vue'
import PayrollView from './views/payroll/PayrollView.vue'
import ExpenseView from './views/expense/ExpenseView.vue'
import OperatingLedgerView from './views/expense/OperatingLedgerView.vue'

const childRoutes: RouteRecordRaw[] = BASE_PORTAL_NAV_GROUPS.flatMap((group) =>
  group.items.map((item) => ({
    path: item.path.slice(1),
    name: `base-portal-${item.key}`,
    component:
      item.key === 'roster'
        ? RosterView
        : item.key === 'tasks'
          ? TasksView
          : item.key === 'attendance'
            ? AttendanceBoardView
            : item.key === 'approvals'
              ? ApprovalView
              : item.key === 'schedule'
                ? SchedulingView
                : item.key === 'reports'
                  ? ReportsView
                  : item.key === 'home'
                    ? EmployeeHomeView
                    : item.key === 'dashboard'
                      ? BaseDashboardView
                      : item.key === 'perf-ledger'
                        ? PerfLedgerView
                        : item.key === 'internal-settle'
                          ? InternalSettleView
                          : item.key === 'payroll'
                            ? PayrollView
                            : item.key === 'perf-rules'
                              ? PerfRulesView
                              : item.key === 'expense'
                                ? ExpenseView
                                : OperatingLedgerView,
    meta: { navKey: item.key },
  })),
)

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'base-portal-login', component: LoginView },
    {
      path: '/',
      component: BasePortalLayout,
      redirect: '/roster',
      children: [
        ...childRoutes,
        { path: 'attendance-board', redirect: '/attendance' },
        { path: 'attendance-monthly', redirect: '/reports' },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

router.beforeEach(async (to) => {
  if (to.path === '/login') return true
  const auth = useAuthStore()
  if (!auth.account) {
    return loginHref(to.fullPath)
  }
  if (!portalContext.value) {
    try {
      await loadBasePortalContext()
    } catch {
      return true
    }
  }
  const navKey = typeof to.meta.navKey === 'string' ? to.meta.navKey : ''
  const role = portalContext.value?.portalRole ?? 'employee'
  if (navKey && !canAccessNavKey(role, navKey)) {
    return '/home'
  }
  return true
})
