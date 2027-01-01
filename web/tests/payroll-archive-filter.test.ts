// 薪资档案人员筛选 · 面板挂载行为钉 (I2 测行为): ① 搜索词/部门变化 → 勾选清空 + 回第 1 页 +
// 重查请求带筛选参数; ② 换组/换月保留筛选词、勾选清空; ③ 空态文案随有无筛选切换;
// ④ 「统一」标签与悬浮说明不再渲染。挂载与数据层替身写法照 attendance-matrix / payroll-archive-grid。
// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, nextTick, reactive } from 'vue'
import type { Component } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

vi.mock('@/utils/csv', () => ({
  downloadCsv: vi.fn(),
}))

/** 薪酬数据层替身: 两个启用组, 启动即得 (薪酬页启动已拉部门树, 面板不另取数) */
vi.mock('@/data/payroll', () => {
  const SAL_GROUP_OPTIONS = reactive([
    { id: '1', name: '甲组', enabled: true },
    { id: '2', name: '乙组', enabled: true },
  ])
  return {
    SAL_GROUP_OPTIONS,
    loadPayrollGroupOptions: vi.fn(() => Promise.resolve()),
    loadPayrollEmployees: vi.fn(() => Promise.resolve()),
    PAYROLL_API_ON: true,
    SAL_ITEMS: reactive([]),
    itemNameById: () => '',
  }
})

/** 部门候选替身: 只测面板接线 (部门树拉取归薪酬页启动) */
vi.mock('@/data/org', () => ({
  deptParentOptions: () => [
    { id: '31', label: '技术部' },
    { id: '32', label: '财务部' },
  ],
}))

/** 持编辑点 (编辑钮可见 / 勾选可用) */
vi.mock('@/stores/auth', () => ({
  useAuthStore: () => ({ hasPoint: () => true }),
}))

/** 重子件最小桩 (挂载噪音): 只测面板本身 */
vi.mock('@/components/PayrollSettlementPanel.vue', () => ({
  default: { name: 'PayrollSettlementPanel', render: () => null },
}))
vi.mock('@/components/PayrollArchiveModal.vue', () => ({
  default: { name: 'PayrollArchiveModal', render: () => null },
}))
vi.mock('@/components/PayrollPrintDrawer.vue', () => ({
  default: { name: 'PayrollPrintDrawer', render: () => null },
}))

import { get } from '@/api/http'
import PayrollArchivePanel from '@/components/PayrollArchivePanel.vue'

const getMock = vi.mocked(get)

const flush = async (): Promise<void> => {
  for (let i = 0; i < 6; i += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

interface CannedRow {
  employeeId: string
  employeeName: string
  unified?: boolean
}

/** 读壳替身: rows = 当前页行 (unified 缺省 false) */
function shell(rows: CannedRow[]): { code: string, message: string, data: Record<string, unknown> } {
  return {
    code: 'OK',
    message: 'ok',
    data: {
      rows: {
        rows: rows.map((r) => ({
          employeeId: r.employeeId,
          employeeName: r.employeeName,
          cells: [{ itemId: '11', amount: 8000, unified: r.unified === true }],
        })),
        total: rows.length,
        page: 1,
        size: 20,
      },
      hiddenColumns: {},
      columns: [{ itemId: '11', itemName: '基本工资' }],
      monthLocked: false,
      csvText: '',
    },
  }
}

const ROWS: CannedRow[] = [
  { employeeId: '7', employeeName: '张三' },
  { employeeId: '8', employeeName: '李四' },
]

function mount(): { host: HTMLElement, unmount: () => void } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(PayrollArchivePanel as Component)
  app.mount(host)
  return { host, unmount: () => app.unmount() }
}

function queryOfLastGet(): URLSearchParams {
  const calls = getMock.mock.calls
  const url = String(calls[calls.length - 1]?.[0] ?? '')
  return new URLSearchParams(url.split('?')[1] ?? '')
}

/** 两个 OaSelect 按模板序取: 0 = 薪资组, 1 = 部门 */
function selectAt(host: HTMLElement, i: number): HTMLElement {
  const all = [...host.querySelectorAll<HTMLElement>('.oas')]
  const hit = all[i]
  if (!hit) throw new Error(`第 ${i} 个 OaSelect 不存在`)
  return hit
}

async function pickOption(host: HTMLElement, selectIndex: number, label: string): Promise<void> {
  const sel = selectAt(host, selectIndex)
  sel.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await flush()
  const popId = sel.getAttribute('aria-controls')
  const pop = (popId ? document.getElementById(popId) : null) ?? document.body.querySelector('.oa-pop') ?? sel
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')]
    .find((o) => o.textContent?.trim() === label)
  if (!opt) throw new Error(`选项「${label}」不存在`)
  opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await flush()
}

/** OaSearch 回车立即落值 → 面板重查 */
async function search(host: HTMLElement, text: string): Promise<void> {
  const inp = host.querySelector<HTMLInputElement>('input[type="search"]')
  if (!inp) throw new Error('搜索框不存在')
  inp.value = text
  inp.dispatchEvent(new Event('input', { bubbles: true }))
  inp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', isComposing: false, bubbles: true }))
  await flush()
}

async function toggleEditing(host: HTMLElement): Promise<void> {
  const btn = [...host.querySelectorAll('button')].find((b) => b.textContent?.trim() === '编辑')
  if (!btn) throw new Error('编辑钮不存在')
  btn.click()
  await flush()
}

function firstCheckbox(host: HTMLElement): HTMLInputElement {
  const box = host.querySelector<HTMLInputElement>('tbody input[type="checkbox"]')
  if (!box) throw new Error('勾选框不存在')
  return box
}

describe('PayrollArchivePanel 人员筛选', () => {
  beforeEach(() => {
    getMock.mockReset()
    getMock.mockResolvedValue(shell(ROWS))
  })
  afterEach(() => {
    document.body.innerHTML = ''
    vi.clearAllMocks()
  })

  it('搜索词/部门变化: 勾选清空、请求带 keyword + departmentId 且 page=1', async () => {
    const m = mount()
    await flush()
    expect(getMock).toHaveBeenCalled()
    await toggleEditing(m.host)
    const box = firstCheckbox(m.host)
    box.click()
    await flush()
    expect(box.checked).toBe(true)

    await search(m.host, '张')
    expect(queryOfLastGet().get('keyword')).toBe('张')
    expect(queryOfLastGet().get('page')).toBe('1')
    expect(firstCheckbox(m.host).checked).toBe(false) // 筛选变化清勾选

    await pickOption(m.host, 1, '技术部')
    expect(queryOfLastGet().get('keyword')).toBe('张') // 两筛选取交集, 搜索词保留
    expect(queryOfLastGet().get('departmentId')).toBe('31')
    expect(queryOfLastGet().get('page')).toBe('1')
    expect(firstCheckbox(m.host).checked).toBe(false)
    m.unmount()
  })

  it('换月/换组: 搜索词与部门保留、勾选清空、回第 1 页', async () => {
    const m = mount()
    await flush()
    await search(m.host, '张')
    await pickOption(m.host, 1, '技术部')
    await toggleEditing(m.host)
    firstCheckbox(m.host).click()
    await flush()
    expect(firstCheckbox(m.host).checked).toBe(true)

    const monthTrigger = m.host.querySelector<HTMLElement>('[role="combobox"]')
    if (!monthTrigger) throw new Error('月份框不存在')
    // 换月必须换到「非当月」：默认月 = 当月，写死月份会随日期失效；固定取 1 号避免 31 日回退上月溢出（如 12/31 → 11/31 → 12/1）
    const now = new Date()
    const other = new Date(now.getFullYear(), now.getMonth() - 1, 1)
    const otherMonth = `${other.getFullYear()}-${String(other.getMonth() + 1).padStart(2, '0')}`
    const otherMonthNum = String(other.getMonth() + 1)
    monthTrigger.click()
    await flush()
    const monthPop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
    if (!monthPop) throw new Error('月份弹层不存在')
    for (let y = now.getFullYear(); y > other.getFullYear(); y -= 1) {
      monthPop.querySelector<HTMLButtonElement>('button[aria-label="上一年"]')?.click()
      await flush()
    }
    const monthBtn = monthPop.querySelector<HTMLButtonElement>(`[data-month="${otherMonth}"]`)
    if (!monthBtn) throw new Error(`月份按钮 ${otherMonth} 不存在`)
    monthBtn.click()
    await flush()
    expect(queryOfLastGet().get('month')).toBe(otherMonthNum)
    expect(queryOfLastGet().get('keyword')).toBe('张')
    expect(queryOfLastGet().get('departmentId')).toBe('31')
    expect(queryOfLastGet().get('page')).toBe('1')
    expect(firstCheckbox(m.host).checked).toBe(false)

    await pickOption(m.host, 0, '乙组')
    expect(queryOfLastGet().get('groupId')).toBe('2')
    expect(queryOfLastGet().get('month')).toBe(otherMonthNum)
    expect(queryOfLastGet().get('keyword')).toBe('张')
    expect(queryOfLastGet().get('departmentId')).toBe('31')
    expect(firstCheckbox(m.host).checked).toBe(false)
    m.unmount()
  })

  it('空态文案: 无筛选「该组暂无在册员工」, 有筛选「没有符合条件的人」', async () => {
    getMock.mockResolvedValue(shell([]))
    const m = mount()
    await flush()
    expect(m.host.textContent).toContain('该组暂无在册员工')

    await search(m.host, '张')
    expect(m.host.textContent).toContain('没有符合条件的人')
    expect(m.host.textContent).not.toContain('该组暂无在册员工')
    m.unmount()
  })

  it('「统一」标签与悬浮说明不再渲染 (canned 行 unified=true)', async () => {
    getMock.mockResolvedValue(shell([{ employeeId: '7', employeeName: '张三', unified: true }]))
    const m = mount()
    await flush()
    expect(m.host.textContent).toContain('张三')
    expect(m.host.textContent).not.toContain('统一')
    expect(m.host.textContent).not.toContain('未设个人基准值，此处显示项目统一金额')
    m.unmount()
  })
})