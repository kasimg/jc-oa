// @vitest-environment jsdom
// 工单 08：结算管理完整改造（第二条 48px 竖栏 + 左侧 182px 筛选栏 + 双导出入口分离 + 悬浮批量操作栏）
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn(),
}))

const downloadCsvMock = vi.fn()
vi.mock('@/utils/csv', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/utils/csv')>()
  return {
    ...actual,
    downloadCsv: (...args: unknown[]) => downloadCsvMock(...args),
  }
})

const exportBillsXlsxMock = vi.fn().mockResolvedValue('结算单-筛选.xlsx')
vi.mock('@/data/settleExport', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/settleExport')>()
  return {
    ...actual,
    exportBillsXlsx: (...args: unknown[]) => exportBillsXlsxMock(...args),
  }
})

import { createPinia } from 'pinia'
import { createApp, nextTick, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import MainLayout from '@/layouts/MainLayout.vue'
import SettlePage from '@/views/settle/index.vue'
import { get } from '@/api/http'
import { BOOT_ERRORS } from '@/data/helpers'
import { resetProjectsBoot } from '@/data/projects'
import {
  resetMySettlesBoot,
  resetSettlesBoot,
  SETTLE_BILLS,
} from '@/data/settleStore'
import type { SettleApply, SettleBill } from '@/data/settles'
import { useAuthStore } from '@/stores/auth'
import { clearToasts } from '@/stores/toast'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const SESSION_KEY = 'oa-copy.session'

function applyRow(id: string, extra: Partial<SettleApply> = {}): SettleApply {
  return {
    id,
    at: '2026-11-01 10:00',
    pm: '白慧娟',
    sup: 'S001',
    supplierName: '星辰标注',
    proj: 'P7',
    month: '2026-10',
    payMonth: '2026-11',
    payer: '镇江嘉创',
    way: '月末全付',
    state: '草稿',
    ver: 1,
    note: '',
    steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, coef: 100, bonus: 0, note: '' }],
    ...extra,
  } as SettleApply
}

function billRow(id: string, extra: Partial<SettleBill> = {}): SettleBill {
  return {
    id,
    sup: 'S001',
    supplierName: '星辰标注',
    payer: '镇江嘉创',
    payMonth: '2026-11',
    periods: ['2026-10'],
    applies: ['A1'],
    amount: 1000,
    mid: 0,
    end: 1000,
    stampFiles: [],
    invFiles: [],
    state: '待付款',
    payNote: '',
    ...extra,
  } as SettleBill
}

function respond(map: Record<string, unknown>): void {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    const hit = map[u]
    if (!hit) return { code: 'OK', message: 'ok', data: { rows: [] } }
    return { code: 'OK', message: 'ok', data: hit }
  })
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

const mountedList: Array<{ app: VueApp; host: HTMLElement }> = []

async function mountSettleApp(
  initial = '/settle',
  can: string[] = ['settle.tab.record', 'settle.tab.bill', 'settle.tab.urge', 'settle.record.all', 'settle.bill.all', 'bill.note', 'settle.apply'],
): Promise<{ host: HTMLElement; router: Router }> {
  const account = {
    user: 'bai',
    name: '白慧娟',
    role: '财务',
    menus: ['settle'],
    can,
  }
  localStorage.setItem(SESSION_KEY, JSON.stringify(account))

  const stub = { template: '<div data-test="stub">stub</div>' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/settle', name: 'settle', component: SettlePage, meta: { group: '财务', title: '结算管理', menu: 'settle' } },
      { path: '/messages', name: 'messages', component: stub, meta: { group: '个人中心', title: '消息中心', menu: 'messages' } },
      { path: '/login', name: 'login', component: stub },
    ],
  })
  await router.push(initial)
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
  auth.account = account

  mountedList.push({ app, host })
  await tick()
  await tick()
  return { host, router }
}

beforeEach(() => {
  localStorage.clear()
  clearToasts()
  downloadCsvMock.mockClear()
  exportBillsXlsxMock.mockClear()
  for (const k of Object.keys(BOOT_ERRORS)) delete BOOT_ERRORS[k]
  resetSettlesBoot()
  resetMySettlesBoot()
  resetProjectsBoot()
  respond({
    '/projects': { rows: [{ id: 'P7', name: '项目七', pm: '白慧娟', biz: '林商务', parties: [] }] },
    '/settleApplies': { rows: [applyRow('A1'), applyRow('A2', { payMonth: '2026-12', state: '待商务审批' })] },
    '/settleBills': {
      rows: [
        billRow('B1', { payMonth: '2026-11', state: '待付款', amount: 1000 }),
        billRow('B2', { payMonth: '2026-12', state: '已付款', amount: 2500 }),
      ],
    },
    '/settleBillTabs?tab=all': {
      rows: [
        billRow('B1', { payMonth: '2026-11', state: '待付款', amount: 1000 }),
        billRow('B2', { payMonth: '2026-12', state: '已付款', amount: 2500 }),
      ],
    },
    '/mySettleApplies?tab=mine': { rows: [applyRow('A1')] },
    '/mySettleApplies?tab=pending': { rows: [] },
    '/mySettleApplies?tab=biz': { rows: [applyRow('A2', { payMonth: '2026-12', state: '待商务审批' })] },
    '/mySettleApplies?tab=all': { rows: [applyRow('A1'), applyRow('A2', { payMonth: '2026-12', state: '待商务审批' })] },
  })
})

afterEach(() => {
  while (mountedList.length) {
    const item = mountedList.pop()
    item?.app.unmount()
    item?.host.remove()
  }
})

describe('工单 08 结算管理密度改造', () => {
  it('三个一级目的地进入单栏层级导航二级页签，正文无重复横向页签', async () => {
    const { host } = await mountSettleApp('/settle')
    const subTabsEl = host.querySelector('[data-test="menu-subtabs"][data-menu-key="settle"]')
    expect(subTabsEl).not.toBeNull()
    const railText = subTabsEl?.textContent ?? ''
    expect(railText).toContain('记录')
    expect(railText).toContain('结算单')
    expect(railText).toContain('催促')
    expect(host.querySelector('[role="tablist"]')).toBeNull()
  })

  it('受限账号仅见获授权目的地且无「全部」视角与顶栏导出按钮', async () => {
    const { host } = await mountSettleApp('/settle', ['settle.tab.record'])
    const subTabsEl = host.querySelector('[data-test="menu-subtabs"][data-menu-key="settle"]')
    expect(subTabsEl).not.toBeNull()
    expect(subTabsEl?.textContent).toContain('记录')
    expect(subTabsEl?.textContent).not.toContain('结算单')
    expect(subTabsEl?.textContent).not.toContain('催促')

    const filterRail = host.querySelector('[data-test="filter-rail"]')
    expect(filterRail).not.toBeNull()
    expect(filterRail?.textContent).toContain('我发起的')
    expect(filterRail?.textContent).toContain('待我处理')
    expect(filterRail?.textContent).toContain('我负责的(商务)')
    expect(filterRail?.textContent).not.toContain('全部')
    expect(host.querySelector('header')?.textContent).not.toContain('导出筛选结果')
  })

  it('结算单筛选栏与表头联动、切栏返回保留查询，且双导出入口清晰分离', async () => {
    const { host } = await mountSettleApp('/settle?tab=bill')
    expect(SETTLE_BILLS.length).toBe(2)

    const filterRail = host.querySelector('[data-test="filter-rail"]')
    expect(filterRail).not.toBeNull()
    expect(filterRail?.textContent).toContain('付款月份')
    expect(filterRail?.textContent).toContain('当前节点 / 后续')

    // 顶栏承载「导出筛选结果」
    const exportFilteredBtn = [...host.querySelectorAll<HTMLButtonElement>('header button')].find((b) => b.textContent?.includes('导出筛选结果'))
    expect(exportFilteredBtn).toBeTruthy()
    exportFilteredBtn?.click()
    await tick()
    expect(exportBillsXlsxMock).toHaveBeenCalledTimes(1)
    expect(exportBillsXlsxMock.mock.calls[0]?.[1]).toHaveLength(2)

    // 勾选 1 条（少于筛选出的 2 条），只出现悬浮批量操作栏，不出现旧外置条
    const rowChecks = host.querySelectorAll('tbody input[type="checkbox"]')
    expect(rowChecks.length).toBe(2)
    ;(rowChecks[0] as HTMLInputElement).click()
    await tick()

    const floatingBar = host.querySelector('[data-test="floating-batch-bar"]')
    expect(floatingBar).not.toBeNull()
    expect(floatingBar?.textContent).toContain('已选 1 项')
    expect(floatingBar?.textContent).toContain('导出所选')

    // 旧外置批量条不再存在
    const legacyBars = [...host.querySelectorAll('div.bg-info-soft')].filter((el) => el.textContent?.includes('导出所选'))
    expect(legacyBars.length).toBe(0)

    // 点「导出所选」只导勾中的 1 行
    const exportSelectedBtn = [...(floatingBar?.querySelectorAll('button') ?? [])].find((b) => b.textContent?.includes('导出所选'))
    exportSelectedBtn?.click()
    await tick()
    expect(downloadCsvMock).toHaveBeenCalledTimes(1)
    expect(downloadCsvMock.mock.calls[0]?.[0]).toBe('结算单.csv')
    const csvText = String(downloadCsvMock.mock.calls[0]?.[1] ?? '')
    expect(csvText).toContain('B2')
    expect(csvText).not.toContain('B1')

    // 清除选择撤去悬浮栏
    const clearBtn = [...(floatingBar?.querySelectorAll('button') ?? [])].find((b) => b.textContent?.includes('清除选择'))
    clearBtn?.click()
    await tick()
    expect(host.querySelector('[data-test="floating-batch-bar"]')).toBeNull()

    // 在筛选栏输入关键词后切走再切回，查询应保留
    const searchInput = filterRail?.querySelector('input[type="search"], input[type="text"], input') as HTMLInputElement | null
    expect(searchInput).not.toBeNull()
    if (searchInput) {
      searchInput.value = 'B1'
      searchInput.dispatchEvent(new Event('input', { bubbles: true }))
      searchInput.dispatchEvent(new Event('blur', { bubbles: true }))
      await tick()
    }
    expect(host.querySelectorAll('tbody tr.hover\\:bg-hover, tbody input[type="checkbox"]').length).toBe(1)

    const recordRailBtn = [...host.querySelectorAll('[data-test="menu-subtabs"] button, [data-test="menu-subtabs"] a')]
      .find((el) => el.textContent?.includes('记录')) as HTMLElement | undefined
    recordRailBtn?.click()
    await tick()
    const billRailBtn = [...host.querySelectorAll('[data-test="menu-subtabs"] button, [data-test="menu-subtabs"] a')]
      .find((el) => el.textContent?.includes('结算单')) as HTMLElement | undefined
    billRailBtn?.click()
    await tick()

    const restoredInput = host.querySelector('[data-test="filter-rail"] input') as HTMLInputElement | null
    expect(restoredInput?.value).toBe('B1')
  })

  it('结算单排序保留勾选、筛选清空勾选', async () => {
    const { host } = await mountSettleApp('/settle?tab=bill')
    const rowChecks = host.querySelectorAll('tbody input[type="checkbox"]')
    ;(rowChecks[0] as HTMLInputElement).click()
    await tick()
    expect(host.querySelector('[data-test="floating-batch-bar"]')?.textContent).toContain('已选 1 项')

    // 点关键词筛选清空勾选 (blur 立即触发 OaSearch 防抖落值)
    const searchInput = host.querySelector('[data-test="filter-rail"] input') as HTMLInputElement
    searchInput.value = 'B2'
    searchInput.dispatchEvent(new Event('input', { bubbles: true }))
    searchInput.dispatchEvent(new Event('blur', { bubbles: true }))
    await tick()
    expect(host.querySelector('[data-test="floating-batch-bar"]')).toBeNull()
  })
})
