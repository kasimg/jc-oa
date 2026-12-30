// @vitest-environment jsdom
// 电子工资条批详情抽屉 (发放记录 → 详情) 三件展示/交互:
//   ① 摘要条「已确认」前出「总数」= 已确认 + 有异议 + 未确认 (批内总人数);
//   ② 三项计数带底色胶囊 (已确认 up 绿 / 有异议 down 红 / 未确认 warn 黄);
//   ③ 批行明细表按确认状态筛选 (纯前端过滤明细, 顶部统计维持整批口径; 筛选无行时给专属空态词面)。
// createApp 直挂组件 (仓内无 @vue/test-utils), mock @/api/http —— 照 my-self-views 同族形态。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h } from 'vue'
import type { App } from 'vue'
import PayrollSlipPanel from '@/components/PayrollSlipPanel.vue'
import { get } from '@/api/http'
import { oaOptionsOf, oaSelectedOf, pickOa } from './helpers/oa-select'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const BATCH = {
  id: '99', name: '2026年11月工资条', statYear: 2026, statMonth: 11, status: 2, statusText: '已发送',
  sentAt: '2026-11-30 10:00', slipCount: 2, confirmedCount: 1, disputedCount: 1, remark: '',
}

const DETAIL = {
  ...BATCH,
  slips: [
    {
      id: '501', employeeId: '1', employeeName: '张确认', grossAmount: 10000, taxAmount: 100, netAmount: 9900,
      confirmStatus: 1, confirmStatusText: '已确认', feedbackText: '',
    },
    {
      id: '502', employeeId: '2', employeeName: '李异议', grossAmount: 8000, taxAmount: 50, netAmount: 7950,
      confirmStatus: 2, confirmStatusText: '有异议', feedbackText: '个税不对',
    },
  ],
  statistics: { confirmedCount: 1, disputedCount: 1, unconfirmedCount: 0, netTotal: 17850 },
}

let app: App | null = null
let host: HTMLElement

function mountPanel(): void {
  host = document.createElement('div')
  document.body.appendChild(host)
  app = createApp({ render: () => h(PayrollSlipPanel, { active: 'batches' }) })
  app.mount(host)
}

function drawerEl(): HTMLElement {
  const el = host.querySelector<HTMLElement>('.fixed.inset-0')
  expect(el, '批详情抽屉已打开').toBeTruthy()
  return el!
}

function drawerText(): string {
  return drawerEl().textContent ?? ''
}

function drawerRows(): { text: string, badgeClass: string }[] {
  return [...drawerEl().querySelectorAll('tbody tr')].map((tr) => ({
    text: (tr.textContent ?? '').trim(),
    badgeClass: tr.querySelector('.badge')?.className ?? '',
  }))
}

function summaryChipTexts(): { text: string, cls: string }[] {
  return [...drawerEl().querySelectorAll('.badge')].map((b) => ({
    text: (b.textContent ?? '').trim(),
    cls: b.className,
  }))
}

async function openDetail(): Promise<void> {
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/payroll/slip-batches')) {
      return Promise.resolve(ok({ rows: { total: 1, page: 1, size: 20, rows: [BATCH] } }) as never)
    }
    if (path.startsWith('/payroll/slip-batch')) {
      return Promise.resolve(ok({ rows: DETAIL }) as never)
    }
    return Promise.resolve(ok({ rows: [] }) as never)
  })
  mountPanel()
  await flushPromises()
  const detailBtn = [...host.querySelectorAll<HTMLButtonElement>('tbody button')]
    .find((b) => b.getAttribute('aria-label') === '详情')
  expect(detailBtn, '发放记录行有详情入口').toBeTruthy()
  detailBtn!.click()
  await flushPromises()
}

beforeEach(() => {
  getMock.mockReset()
})

afterEach(() => {
  app?.unmount()
  host?.remove()
  app = null
})

describe('工资条批详情抽屉 — 统计底色与确认状态筛选', () => {
  it('摘要条: 已确认前出总数, 三项计数各带底色胶囊, 批行确认状态徽标色档与语义一致', async () => {
    await openDetail()
    expect(drawerText()).toMatch(/总数\s*2/)
    const chips = summaryChipTexts()
    expect(chips.find((c) => /^已确认\s*1$/.test(c.text))?.cls).toContain('up')
    expect(chips.find((c) => /^有异议\s*1$/.test(c.text))?.cls).toContain('down')
    expect(chips.find((c) => /^未确认\s*0$/.test(c.text))?.cls).toContain('warn')
    const rows = drawerRows()
    expect(rows.find((r) => r.text.includes('张确认'))?.badgeClass).toContain('up')
    expect(rows.find((r) => r.text.includes('李异议'))?.badgeClass).toContain('down')
  })

  it('确认状态筛选: 默认全部, 选中筛选只过滤明细行, 顶部统计维持整批口径; 无行时出专属空态', async () => {
    await openDetail()
    const drawer = { element: drawerEl() }
    expect(oaSelectedOf(drawer, '.oas')).toBe('全部确认状态')
    drawer.element.querySelector('.oas')?.dispatchEvent(new Event('click'))
    await flushPromises()
    expect(oaOptionsOf(drawer, '.oas')).toEqual(['未确认', '已确认', '有异议'])

    await pickOa(drawer, '.oas', '有异议')
    expect(oaSelectedOf(drawer, '.oas')).toBe('有异议')
    const disputedRows = drawerRows()
    expect(disputedRows.map((r) => r.text).join(' ')).toContain('李异议')
    expect(disputedRows.map((r) => r.text).join(' ')).not.toContain('张确认')
    // 顶部统计仍是整批口径 (总数 2 / 已确认 1 / 有异议 1 / 未确认 0)
    expect(drawerText()).toMatch(/总数\s*2/)
    expect(drawerText()).toMatch(/已确认\s*1/)
    expect(drawerText()).toMatch(/有异议\s*1/)

    await pickOa(drawer, '.oas', '未确认')
    expect(oaSelectedOf(drawer, '.oas')).toBe('未确认')
    expect(drawerText()).toContain('该确认状态下没有工资条明细')
    expect(drawerText()).not.toContain('张确认')
    expect(drawerText()).not.toContain('李异议')
  })
})