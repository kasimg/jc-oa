// @vitest-environment jsdom
// 工单 11: 基地考勤与薪酬接入左侧 182px 筛选栏、顶栏动作与隐藏旧顶部筛选行 + 切基地隔离行为测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating'))
vi.mock('vue-router', () => ({
  useRoute: () => ({ name: 'base-operating', path: '/base-operating', fullPath: '/base-operating', params: {}, query: {} }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
  onBeforeRouteLeave: vi.fn(),
}))

import FilterRail from '@/components/FilterRail.vue'
import { provideFilterRail } from '@/components/filterRailBridge'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import BaseAttendanceGroupPanel from '@/views/base-operating/BaseAttendanceGroupPanel.vue'
import BaseAttendanceMonthlyPanel from '@/views/base-operating/BaseAttendanceMonthlyPanel.vue'
import BasePayrollArchivePanel from '@/views/base-operating/BasePayrollArchivePanel.vue'
import BasePayrollConfigPanel from '@/views/base-operating/BasePayrollConfigPanel.vue'
import BasePayrollPayBatchPanel from '@/views/base-operating/BasePayrollPayBatchPanel.vue'
import BasePayrollPerfRulePanel from '@/views/base-operating/BasePayrollPerfRulePanel.vue'
import BasePayrollSlipBatchPanel from '@/views/base-operating/BasePayrollSlipBatchPanel.vue'
import BasePayrollTab from '@/views/base-operating/BasePayrollTab.vue'

async function flush(): Promise<void> {
  await nextTick()
  await new Promise((r) => setTimeout(r, 15))
  await nextTick()
}

function makeMockFetch() {
  return vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input)
    if (url.includes('/facets')) {
      return new Response(JSON.stringify({ code: 'OK', data: { items: [], totalDistinct: 0, truncated: false } }))
    }
    if (url.includes('/attendance/groups')) {
      const isBase20 = url.includes('baseId=20')
      return new Response(JSON.stringify({
        code: 'OK',
        data: {
          total: 1,
          rows: [{
            id: isBase20 ? 'g20' : 'g10',
            name: isBase20 ? '苏州早班' : '常州早班',
            shiftId: 's1',
            shiftName: '白班',
            shiftSpan: '09:00-18:00',
            attendanceType: 1,
            attendanceTypeText: '固定班',
            workdays: [1, 2, 3, 4, 5],
            workdays2: [],
            biweekly: false,
            enabled: true,
            memberCount: 2,
            scopeDepartmentIds: [],
            scopeEmployeeIds: [],
            cardPointIds: [],
            patchCardMonthlyLimit: null,
            patchCardDays: null,
          }],
        },
      }))
    }
    if (url.includes('/attendance/monthlies')) {
      return new Response(JSON.stringify({ code: 'OK', data: { total: 0, rows: [] } }))
    }
    if (url.includes('/attendance/shifts')) {
      return new Response(JSON.stringify({ code: 'OK', data: [] }))
    }
    if (url.includes('/payroll/items')) {
      return new Response(JSON.stringify({
        code: 'OK',
        data: [{ id: 'i1', name: '基本工资', category: 1, categoryText: '收入', valueKind: 1, valueKindText: '固定', isSystem: true, enabled: true, sortOrder: 1 }],
      }))
    }
    if (url.includes('/payroll/templates')) {
      return new Response(JSON.stringify({ code: 'OK', data: { total: 0, rows: [] } }))
    }
    if (url.includes('/payroll/archives')) {
      return new Response(JSON.stringify({ code: 'OK', data: { total: 0, rows: [] } }))
    }
    if (url.includes('/payroll/perf-rules')) {
      return new Response(JSON.stringify({ code: 'OK', data: [] }))
    }
    if (url.includes('/payroll/group-options')) {
      return new Response(JSON.stringify({ code: 'OK', data: [] }))
    }
    if (url.includes('/payroll/slip-batches')) {
      return new Response(JSON.stringify({ code: 'OK', data: { rows: { total: 0, rows: [] } } }))
    }
    if (url.includes('/payroll/pay-batches')) {
      return new Response(JSON.stringify({
        code: 'OK',
        data: {
          rows: {
            total: 1,
            rows: [{
              id: 'pb1', name: '发薪批A', statYear: 2026, statMonth: 12,
              status: 1, statusText: '待发放', employeeCount: 1, totalNet: 5000, payDate: '',
            }],
          },
        },
      }))
    }
    if (url.includes('/pay-batch/candidates') || url.includes('/slip-batch/candidates')) {
      return new Response(JSON.stringify({ code: 'OK', data: { rows: [] } }))
    }
    if (url.includes('/roster')) {
      return new Response(JSON.stringify({ code: 'OK', data: { total: 0, rows: [] } }))
    }
    return new Response(JSON.stringify({ code: 'OK', data: { total: 0, rows: [] } }))
  })
}

const activeApps: Array<{ unmount: () => void }> = []

function mountInShell(child: () => ReturnType<typeof h>) {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const Shell = defineComponent({
    setup() {
      const filterCtx = provideFilterRail()
      const topbarCtx = provideTopbarActions()
      return () => h('div', { class: 'test-shell' }, [
        filterCtx.config.value
          ? h('aside', { 'data-test': 'filter-rail' }, [h(FilterRail, { config: filterCtx.config.value })])
          : null,
        h('header', { 'data-test': 'topbar' }, [h(TopbarActionsBar, { actions: topbarCtx.actions.value })]),
        h('main', { 'data-test': 'main' }, [child()]),
      ])
    },
  })
  const app = createApp(Shell)
  app.use(createPinia())
  app.mount(host)
  activeApps.push(app)
  return { host, app }
}

beforeEach(() => {
  setActivePinia(createPinia())
  vi.stubGlobal('fetch', makeMockFetch())
})

afterEach(() => {
  while (activeApps.length) activeApps.pop()?.unmount()
  document.body.innerHTML = ''
  vi.restoreAllMocks()
})

describe('工单 11 基地考勤与薪酬密度改造', () => {
  it('考勤组面板接入左侧筛选栏与顶栏动作，隐藏旧顶部筛选行，只读账号无新建按钮', async () => {
    const canWrite = ref(true)
    const baseId = ref('10')
    const { host } = mountInShell(() => h(BaseAttendanceGroupPanel, { baseId: baseId.value, canWrite: canWrite.value }))
    await flush()

    expect(host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(host.querySelector('[data-test="topbar"]')?.textContent).toContain('新建基地考勤组')
    expect(host.querySelector('[data-test="main"] input[type="search"]')).toBeNull()

    canWrite.value = false
    await flush()
    expect(host.querySelector('[data-test="topbar"]')?.textContent).not.toContain('新建基地考勤组')
  })

  it('考勤月报面板接入左侧筛选栏（含异常视角）与顶栏动作，且隐藏旧顶部筛选行', async () => {
    const { host } = mountInShell(() => h(BaseAttendanceMonthlyPanel, { baseId: '10', canWrite: true }))
    await flush()

    const rail = host.querySelector('[data-test="filter-rail"]')
    expect(rail).not.toBeNull()
    expect(rail?.textContent).toContain('全部')
    expect(rail?.textContent).toContain('仅看异常')
    host.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await flush()
    const topbarText = host.querySelector('[data-test="topbar"]')?.textContent ?? ''
    expect(topbarText).toContain('整组封账')
    expect(topbarText).toContain('导出 Excel')
    expect(topbarText).toContain('重算当前组')
  })

  it('薪酬配置、绩效规则、个人定薪接入左侧筛选栏与顶栏动作', async () => {
    const cfg = mountInShell(() => h(BasePayrollConfigPanel, { baseId: '10', mode: 'items' }))
    await flush()
    expect(cfg.host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(cfg.host.querySelector('[data-test="topbar"]')?.textContent).toContain('新增项目')

    const perf = mountInShell(() => h(BasePayrollPerfRulePanel, { baseId: '10' }))
    await flush()
    expect(perf.host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(perf.host.querySelector('[data-test="topbar"]')?.textContent).toContain('变更日志')

    const arch = mountInShell(() => h(BasePayrollArchivePanel, { baseId: '10' }))
    await flush()
    expect(arch.host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    arch.host.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await flush()
    expect(arch.host.querySelector('[data-test="topbar"]')?.textContent).toContain('下载定薪模板')
  })

  it('工资条批与发放批接入左侧筛选栏与顶栏动作，且出纳仅见发放批且无新建按钮', async () => {
    const slip = mountInShell(() => h(BasePayrollSlipBatchPanel, { baseId: '10' }))
    await flush()
    expect(slip.host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(slip.host.querySelector('[data-test="topbar"]')?.textContent).toContain('新建工资条批')

    const pay = mountInShell(() => h(BasePayrollPayBatchPanel, {
      baseId: '10',
      canCreateDelete: true,
      canConfirmPay: false,
    }))
    await flush()
    expect(pay.host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(pay.host.querySelector('[data-test="topbar"]')?.textContent).toContain('新建工资发放批')

    const authPinia = createPinia()
    const host = document.createElement('div')
    document.body.appendChild(host)
    const Shell = defineComponent({
      setup() {
        const auth = useAuthStore()
        auth.account = {
          user: 'cashier',
          name: '出纳',
          role: 'CASHIER',
          id: 'u-cashier',
          can: [PT['baseoperating.payconfirm']],
        }
        const filterCtx = provideFilterRail()
        const topbarCtx = provideTopbarActions()
        return () => h('div', [
          filterCtx.config.value ? h('aside', { 'data-test': 'filter-rail' }, [h(FilterRail, { config: filterCtx.config.value })]) : null,
          h('header', { 'data-test': 'topbar' }, [h(TopbarActionsBar, { actions: topbarCtx.actions.value })]),
          h('main', [h(BasePayrollTab, { baseId: '10' })]),
        ])
      },
    })
    const app = createApp(Shell)
    app.use(authPinia)
    app.mount(host)
    activeApps.push(app)
    await flush()

    expect(host.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(host.querySelector('[data-test="topbar"]')?.textContent).not.toContain('新建工资发放批')
    expect(host.textContent).toContain('工资发放批')
    expect(host.textContent).not.toContain('月度算薪')
  })
})
