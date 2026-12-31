// @vitest-environment jsdom
// 工单 05：筛选域支持「一页多列表」（targets 分段切换器 + 跨表共享条件）与考勤面板端到端联动测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn(),
}))

import { createPinia } from 'pinia'
import { createApp, h, nextTick, ref, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import FilterRail from '@/components/FilterRail.vue'
import MainLayout from '@/layouts/MainLayout.vue'
import MyAttendancePanel from '@/components/MyAttendancePanel.vue'
import {
  countFilterRailActive,
  hasFilterRailContent,
  resolveActiveTarget,
  type FilterRailConfig,
} from '@/components/filterRailBridge'
import { get } from '@/api/http'
import { vOaTip } from '@/components/oaTip'
import { useAuthStore } from '@/stores/auth'
import { clearToasts } from '@/stores/toast'
import type { ColumnFilterMap } from '@/biz/tableFilter'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const SESSION_KEY = 'oa-copy.session'

const ok = <T,>(data: T) => ({ code: 'OK', message: 'ok', data })

const mountedList: Array<{ app: VueApp; host: HTMLElement }> = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function mountFilterRail(initialConfig: FilterRailConfig): {
  host: HTMLElement
  config: ReturnType<typeof ref<FilterRailConfig>>
} {
  const config = ref<FilterRailConfig>(initialConfig)
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp({
    setup() {
      return () => h(FilterRail, { config: config.value })
    },
  })
  app.directive('oa-tip', vOaTip)
  app.mount(host)
  mountedList.push({ app, host })
  return { host, config }
}

async function mountAttendanceInLayout(): Promise<{ host: HTMLElement }> {
  localStorage.setItem(SESSION_KEY, JSON.stringify({
    user: 'tester',
    name: '李考',
    role: '员工',
    menus: ['mine'],
    can: [],
  }))
  const stub = { template: '<div />' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/mine', name: 'mine', component: MyAttendancePanel, meta: { group: '个人中心', title: '员工中心', menu: 'mine' } },
      { path: '/login', name: 'login', component: stub },
    ],
  })
  await router.push('/mine')
  await router.isReady()

  const pinia = createPinia()
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(MainLayout)
  app.use(pinia)
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(host)

  const auth = useAuthStore()
  auth.account = {
    user: 'tester',
    name: '李考',
    role: '员工',
    menus: ['mine'],
    can: [],
  }

  mountedList.push({ app, host })
  await tick()
  return { host }
}

afterEach(() => {
  while (mountedList.length) {
    const item = mountedList.pop()!
    item.app.unmount()
    item.host.remove()
  }
  clearToasts()
  localStorage.clear()
  vi.clearAllMocks()
})

beforeEach(() => {
  getMock.mockReset()
})

describe('filterRailBridge 多目标列表协议与向后兼容', () => {
  it('单列表配置保持 100% 向后兼容', () => {
    const single: FilterRailConfig = {
      searchEnabled: true,
      search: 'abc',
      cols: [{ key: 'status', title: '状态', filterType: 'enum' }],
      colFilters: { status: { values: ['正常'] } },
    }
    expect(resolveActiveTarget(single)).toBeNull()
    expect(hasFilterRailContent(single)).toBe(true)
    expect(countFilterRailActive(single)).toBe(2)
  })

  it('多目标列表正确解析当前目标、内容可用性与跨表条件计数', () => {
    const multi: FilterRailConfig = {
      searchEnabled: true,
      search: '年假',
      sharedFilters: [
        { key: 'year', label: '年份', kind: 'select', value: '2026', options: [{ value: '2026', label: '2026 年' }] },
        { key: 'month', label: '月份', kind: 'select', value: '', options: [{ value: '10', label: '10 月' }] },
      ],
      targets: [
        {
          key: 'daily',
          label: '考勤明细',
          cols: [{ key: 'status', title: '状态', filterType: 'enum' }],
          colFilters: { status: { values: ['迟到'] } },
        },
        {
          key: 'balance',
          label: '假期余额',
          cols: [{ key: 'leaveTypeText', title: '假期类型', filterType: 'enum' }],
          colFilters: { leaveTypeText: { values: ['年假'] } },
        },
      ],
      activeTarget: 'balance',
    }
    expect(resolveActiveTarget(multi)?.key).toBe('balance')
    expect(hasFilterRailContent(multi)).toBe(true)
    // 关键词(1) + 共享年份(1) + daily.status(1) + balance.leaveTypeText(1) = 4
    expect(countFilterRailActive(multi)).toBe(4)

    // 未指定或非法 activeTarget 回落首项
    expect(resolveActiveTarget({ ...multi, activeTarget: 'unknown' })?.key).toBe('daily')
  })
})

describe('FilterRail 目标列表分段切换器与专属筛选隔离', () => {
  it('单目标或无目标时不渲染分段切换器；2+ 目标时顶部渲染并高亮当前目标', async () => {
    const singleMounted = mountFilterRail({
      targets: [{ key: 'only', label: '唯一列表', cols: [{ key: 'a', title: '列A', filterType: 'enum' }] }],
    })
    await tick()
    expect(singleMounted.host.querySelector('[data-test="filter-rail-targets"]')).toBeNull()

    const activeTarget = ref('daily')
    const dailyFilters = ref<ColumnFilterMap>({ status: { values: ['正常'] } })
    const balanceFilters = ref<ColumnFilterMap>({})
    const sharedYear = ref('2026')

    const makeCfg = (): FilterRailConfig => ({
      searchEnabled: true,
      search: '',
      activeTarget: activeTarget.value,
      onSelectTarget: (k) => {
        activeTarget.value = k
        multiMounted.config.value = makeCfg()
      },
      sharedFilters: [
        {
          key: 'year',
          label: '年份',
          kind: 'select',
          value: sharedYear.value,
          options: [
            { value: '2026', label: '2026 年' },
            { value: '2025', label: '2025 年' },
          ],
          onUpdate: (v) => {
            sharedYear.value = v
            multiMounted.config.value = makeCfg()
          },
        },
      ],
      targets: [
        {
          key: 'daily',
          label: '考勤明细',
          cols: [{ key: 'status', title: '状态', filterType: 'enum' }],
          colFilters: dailyFilters.value,
          facetLoader: async () => ({ items: [{ value: '正常', label: '正常', count: 1 }, { value: '迟到', label: '迟到', count: 1 }], totalDistinct: 2, truncated: false }),
          onUpdateColFilters: (next) => {
            dailyFilters.value = next
            multiMounted.config.value = makeCfg()
          },
        },
        {
          key: 'balance',
          label: '假期余额',
          cols: [{ key: 'leaveTypeText', title: '假期类型', filterType: 'enum' }],
          colFilters: balanceFilters.value,
          facetLoader: async () => ({ items: [{ value: '年假', label: '年假', count: 1 }, { value: '病假', label: '病假', count: 1 }], totalDistinct: 2, truncated: false }),
          onUpdateColFilters: (next) => {
            balanceFilters.value = next
            multiMounted.config.value = makeCfg()
          },
        },
      ],
    })

    const multiMounted = mountFilterRail(makeCfg())
    await tick()

    const switcher = multiMounted.host.querySelector('[data-test="filter-rail-targets"]')
    expect(switcher).toBeTruthy()
    const btns = [...multiMounted.host.querySelectorAll<HTMLButtonElement>('[data-test="filter-rail-target"]')]
    expect(btns.map((b) => b.textContent?.trim())).toEqual(['考勤明细', '假期余额'])
    expect(btns[0].getAttribute('aria-pressed')).toBe('true')
    expect(btns[1].getAttribute('aria-pressed')).toBe('false')

    // 初始展示 daily 专属列，不展示 balance 专属列
    expect(multiMounted.host.querySelector('[data-col-key="status"]')).toBeTruthy()
    expect(multiMounted.host.querySelector('[data-col-key="leaveTypeText"]')).toBeNull()

    // 切换到 balance
    btns[1].click()
    await tick()
    expect(btns[1].getAttribute('aria-pressed')).toBe('true')
    expect(multiMounted.host.querySelector('[data-col-key="leaveTypeText"]')).toBeTruthy()
    expect(multiMounted.host.querySelector('[data-col-key="status"]')).toBeNull()

    // 在 balance 勾选「年假」
    multiMounted.host.querySelector<HTMLButtonElement>('[data-col-key="leaveTypeText"] button')!.click()
    await tick()
    const cb = multiMounted.host.querySelector<HTMLInputElement>('[data-col-key="leaveTypeText"] input[type="checkbox"]')!
    cb.checked = true
    cb.dispatchEvent(new Event('change'))
    await tick()
    expect(balanceFilters.value.leaveTypeText?.values).toEqual(['年假'])
    expect(dailyFilters.value.status?.values).toEqual(['正常'])

    // 切回 daily，各自状态独立保持
    btns[0].click()
    await tick()
    expect(multiMounted.host.textContent).toContain('状态: 正常')
    expect(multiMounted.host.textContent).not.toContain('假期类型: 年假')

    // 共享条件区域存在且可更新
    const sharedSec = multiMounted.host.querySelector('[data-test="filter-rail-shared"]')
    expect(sharedSec).toBeTruthy()
    const sel = sharedSec!.querySelector<HTMLSelectElement>('select')!
    sel.value = '2025'
    sel.dispatchEvent(new Event('change'))
    await tick()
    expect(sharedYear.value).toBe('2025')
  })
})

describe('MyAttendancePanel 一页多列表端到端接入 FilterRail', () => {
  it('顶部切换考勤明细/假期余额，共享关键词双表联动，专属列筛选互不影响且无冗余内容区搜索框', async () => {
    getMock.mockImplementation(((url: string) => {
      const u = String(url)
      if (u === '/attendance/self') {
        return Promise.resolve(ok({
          rows: {
            employeeId: 'e1',
            employeeName: '李考',
            groupName: '研发部',
            workDate: '2026-10-15',
            workdayToday: true,
            workStartTime: '09:00',
            workEndTime: '18:00',
            onPunchAt: '08:55',
            offPunchAt: '',
          },
        }) as never)
      }
      if (u.startsWith('/attendance/dailies')) {
        return Promise.resolve(ok({
          rows: {
            total: 2,
            page: 1,
            size: 31,
            rows: [
              { id: 'd1', workDate: '2026-10-14', status: 1, statusText: '正常', lateMinutes: 0, earlyMinutes: 0, firstPunchAt: '08:58', lastPunchAt: '18:02' },
              { id: 'd2', workDate: '2026-10-15', status: 2, statusText: '迟到', lateMinutes: 15, earlyMinutes: 0, firstPunchAt: '09:15', lastPunchAt: '18:00' },
            ],
          },
        }) as never)
      }
      if (u.includes('/attendance/self/monthly')) {
        return Promise.resolve(ok({
          monthly: {
            shouldDays: 22,
            attendDays: 10,
            lateCount: 1,
            lateMinutes: 15,
            earlyCount: 0,
            earlyMinutes: 0,
            missCardCount: 0,
            absentDays: 0,
            leaveDays: 0,
            overtimeCount: 0,
            confirmStatus: 0,
            confirmStatusText: '未确认',
            sealed: false,
          },
        }) as never)
      }
      if (u.startsWith('/attendance/self/leave-balance')) {
        return Promise.resolve(ok({
          rows: {
            rows: [
              { id: 'b1', leaveType: 1, leaveTypeText: '年假', statYear: 2026, grantedDays: 10, usedDays: 2, remainingDays: 8, remainingMinutes: null, remark: '2026年度年假' },
              { id: 'b2', leaveType: 2, leaveTypeText: '调休', statYear: 2026, grantedDays: 3, usedDays: 1, remainingDays: 2, remainingMinutes: null, remark: '加班调休' },
            ],
          },
        }) as never)
      }
      return Promise.resolve(ok({ rows: { rows: [] } }) as never)
    }) as typeof get)

    const { host } = await mountAttendanceInLayout()
    const rail = host.querySelector('[data-test="filter-rail"]')
    expect(rail).toBeTruthy()

    // 顶部目标列表切换器
    const targetBtns = [...rail!.querySelectorAll<HTMLButtonElement>('[data-test="filter-rail-target"]')]
    expect(targetBtns.map((b) => b.textContent?.trim())).toEqual(['考勤明细', '假期余额'])

    // 内容区无冗余搜索框
    const mainArea = host.querySelector('main') ?? host
    expect(mainArea.querySelectorAll('[data-test="oa-search"]').length).toBe(0)

    // 初始两张表都有完整数据
    const tables = [...host.querySelectorAll('[data-test="list-pane"]')]
    expect(tables.length).toBe(2)
    const dailyBody = () => tables[0].querySelector('tbody')?.textContent ?? ''
    const balanceBody = () => tables[1].querySelector('tbody')?.textContent ?? ''
    expect(dailyBody()).toContain('正常')
    expect(dailyBody()).toContain('迟到')
    expect(balanceBody()).toContain('年假')
    expect(balanceBody()).toContain('调休')

    // 共享关键词过滤双表同步生效（OaSearch 防抖 300ms，回车立即落值）
    const searchInput = rail!.querySelector<HTMLInputElement>('[data-test="filter-rail-search"] input')!
    searchInput.value = '年假'
    searchInput.dispatchEvent(new Event('input'))
    searchInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await tick()
    expect(dailyBody()).not.toContain('2026-10-14')
    expect(balanceBody()).toContain('年假')
    expect(balanceBody()).not.toContain('调休')

    // 清空关键词后双表恢复
    searchInput.value = ''
    searchInput.dispatchEvent(new Event('input'))
    searchInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await tick()
    expect(dailyBody()).toContain('正常')
    expect(dailyBody()).toContain('迟到')
    expect(balanceBody()).toContain('年假')
    expect(balanceBody()).toContain('调休')

    // 仅在「考勤明细」筛状态=迟到，不影响「假期余额」
    rail!.querySelector<HTMLButtonElement>('[data-col-key="status"] button')!.click()
    await tick()
    const lateLabel = [...rail!.querySelectorAll<HTMLLabelElement>('[data-col-key="status"] label')]
      .find((l) => l.textContent?.includes('迟到'))!
    const lateCb = lateLabel.querySelector<HTMLInputElement>('input[type="checkbox"]')!
    lateCb.checked = true
    lateCb.dispatchEvent(new Event('change'))
    await tick()
    expect(dailyBody()).toContain('迟到')
    expect(dailyBody()).not.toContain('2026-10-14')
    expect(balanceBody()).toContain('年假')
    expect(balanceBody()).toContain('调休')

    // 切换到「假期余额」，再筛假期类型=调休；再切回「考勤明细」各自状态保持
    targetBtns[1].click()
    await tick()
    rail!.querySelector<HTMLButtonElement>('[data-col-key="leaveTypeText"] button')!.click()
    await tick()
    const compLabel = [...rail!.querySelectorAll<HTMLLabelElement>('[data-col-key="leaveTypeText"] label')]
      .find((l) => l.textContent?.includes('调休'))!
    const compCb = compLabel.querySelector<HTMLInputElement>('input[type="checkbox"]')!
    compCb.checked = true
    compCb.dispatchEvent(new Event('change'))
    await tick()
    expect(balanceBody()).toContain('调休')
    expect(balanceBody()).not.toContain('年假')
    // daily 表筛选仍保持
    expect(dailyBody()).toContain('迟到')
    expect(dailyBody()).not.toContain('2026-10-14')

    // 共享月份下拉切换触发重拉
    const sharedSelects = [...rail!.querySelectorAll<HTMLSelectElement>('[data-test="filter-rail-shared"] select')]
    expect(sharedSelects.length).toBeGreaterThanOrEqual(2)
    getMock.mockClear()
    sharedSelects[1].value = '9'
    sharedSelects[1].dispatchEvent(new Event('change'))
    await tick()
    const urls = getMock.mock.calls.map((c) => String(c[0]))
    expect(urls.some((u) => u.includes('/attendance/dailies') && u.includes('2026-09'))).toBe(true)
    expect(urls.some((u) => u.includes('/attendance/self/monthly') && u.includes('month=9'))).toBe(true)
  })
})
