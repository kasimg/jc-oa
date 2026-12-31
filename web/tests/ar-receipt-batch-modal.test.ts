// @vitest-environment jsdom
// 客户回款确认交互 (reconcile ticket 05):
// 单笔确认必填实际到账日 (不再默认当天); 批量确认同客户跨项目勾选, 校验合计=转账金额, 各单独立归集。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
vi.mock('@/data/receivables', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/receivables')>()
  return { ...actual, arConfirmPay: vi.fn(), arConfirmPayBatch: vi.fn() }
})
import { createApp, defineComponent, h, nextTick, ref, type Ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import ArBatchConfirmModal from '@/components/ArBatchConfirmModal.vue'
import ArConfirmModal from '@/components/ArConfirmModal.vue'
import { RECEIVABLES, arConfirmPay, arConfirmPayBatch, type Receivable } from '@/data/receivables'
import { toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

function ar(id: string, amount: number, customer = 'C101', proj = 'PRJ-D101', state: Receivable['state'] = '已录入'): Receivable {
  return {
    id, customer, customerShort: customer === 'C101' ? '快手' : '其他', proj, amount, state,
    due: '2027-01-10', gotAt: '', invoice: '', dunning: 0, logs: [], dunLogs: [], settleFiles: [],
  }
}

interface Host { host: HTMLElement, open: Ref<boolean>, done: number, unmount: () => void }

function mount(comp: unknown, props: Record<string, unknown>, onDone?: () => void): Host {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const open = ref(false)
  let done = 0
  const pinia = createPinia()
  setActivePinia(pinia)
  const Shell = defineComponent(() => () => h(comp as never, {
    ...props, open: open.value,
    'onUpdate:open': (v: boolean) => { open.value = v },
    onDone: () => { done += 1; onDone?.() },
    onClose: () => { open.value = false },
  }))
  const app = createApp(Shell)
  app.use(pinia)
  app.mount(host)
  return {
    host, open,
    get done() { return done },
    unmount: () => { app.unmount(); host.remove() },
  }
}

function setInput(host: HTMLElement, label: string, value: string): void {
  const el = host.querySelector(`input[aria-label="${label}"]`) as HTMLInputElement | null
  expect(el, `未找到字段 ${label}`).toBeTruthy()
  el!.value = value
  el!.dispatchEvent(new Event('input'))
}

async function setDate(host: HTMLElement, label: string, ymd: string): Promise<void> {
  const trigger = host.querySelector(`[role="combobox"][aria-label="${label}"]`) as HTMLElement | null
  expect(trigger, `未找到日期字段 ${label}`).toBeTruthy()
  trigger!.click()
  await nextTick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  expect(pop, '未打开日期弹层').toBeTruthy()
  const [ty, tm] = ymd.split('-').map(Number)
  for (let i = 0; i < 36; i++) {
    if (pop!.querySelector(`[data-date="${ymd}"]`)) break
    const m = pop!.textContent?.match(/(\d{4})年\s*(\d{1,2})月/)
    if (!m) break
    const diff = (ty! * 12 + tm!) - (Number(m[1]) * 12 + Number(m[2]))
    if (diff === 0) break
    const btn = pop!.querySelector<HTMLButtonElement>(
      diff > 0 ? 'button[aria-label="下个月"]' : 'button[aria-label="上个月"]',
    )
    expect(btn, '未找到切月按钮').toBeTruthy()
    btn!.click()
    await nextTick()
  }
  const dayBtn = pop!.querySelector<HTMLButtonElement>(`[data-date="${ymd}"]`)
  expect(dayBtn, `未找到日期按钮 ${ymd}`).toBeTruthy()
  dayBtn!.click()
  await nextTick()
}

function button(host: HTMLElement, text: string): HTMLButtonElement {
  const b = [...host.querySelectorAll('button')].find((x) => (x.textContent ?? '').includes(text)) as HTMLButtonElement | undefined
  expect(b, `未找到按钮 ${text}`).toBeTruthy()
  return b!
}

async function pickCustomer(host: HTMLElement, name: string): Promise<void> {
  const shell = host.querySelector('.oas') as HTMLElement
  expect(shell).toBeTruthy()
  shell.click()
  await nextTick()
  const popId = shell.getAttribute('aria-controls')
  const pop = (popId ? document.getElementById(popId) : null) ?? document.body.querySelector('.oa-pop') ?? host
  const opt = [...pop.querySelectorAll('.oa-opt')].find((x) => (x.textContent ?? '').includes(name)) as HTMLElement | undefined
  expect(opt, `未找到客户选项 ${name}`).toBeTruthy()
  opt!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await nextTick()
}

let keepAr: Receivable[]

beforeEach(() => {
  vi.mocked(arConfirmPay).mockReset()
  vi.mocked(arConfirmPayBatch).mockReset()
  keepAr = JSON.parse(JSON.stringify(RECEIVABLES))
  RECEIVABLES.splice(0, RECEIVABLES.length,
    ar('AR-T-A', 90, 'C101', 'PRJ-D101'),
    ar('AR-T-B', 10, 'C101', 'PRJ-D102'),
    ar('AR-T-C', 20, 'C102', 'PRJ-D103'),
    ar('AR-T-PAID', 50, 'C101', 'PRJ-D101', '已回款'))
})

afterEach(() => {
  RECEIVABLES.splice(0, RECEIVABLES.length, ...keepAr)
  document.body.innerHTML = ''
  toasts.splice(0, toasts.length)
  vi.clearAllMocks()
})

describe('ArBatchConfirmModal 跨项目批量确认', () => {
  it('选客户后仅列该客户待收应收单; 合计与转账金额不一致被拦; 一致后提交', async () => {
    const m = mount(ArBatchConfirmModal, {})
    m.open.value = true
    await flushPromises()
    await nextTick()
    await pickCustomer(m.host, '快手')
    const boxes = [...m.host.querySelectorAll<HTMLInputElement>('input[type=checkbox]')]
    expect(boxes).toHaveLength(2) // AD 两笔待收, 跨项目; 排除其他客户与已回款
    for (const box of boxes) {
      box.checked = true
      box.dispatchEvent(new Event('change'))
      await nextTick()
    }
    expect(m.host.textContent).toContain('已选合计 ¥100.00')
    await setDate(m.host, '实际到账日', '2027-01-20')
    setInput(m.host, '本笔转账金额', '99.99')
    await nextTick()
    button(m.host, '确认批量收款').click()
    await flushPromises()
    expect(m.host.textContent).toContain('所选应收单合计与本笔转账金额不一致')
    expect(arConfirmPayBatch).not.toHaveBeenCalled()

    vi.mocked(arConfirmPayBatch).mockResolvedValue([
      ar('AR-T-A', 90, 'C101', 'PRJ-D101', '已回款'),
      ar('AR-T-B', 10, 'C101', 'PRJ-D102', '已回款'),
    ])
    setInput(m.host, '本笔转账金额', '100')
    await nextTick()
    button(m.host, '确认批量收款').click()
    await flushPromises()
    expect(arConfirmPayBatch).toHaveBeenCalledWith(['AR-T-A', 'AR-T-B'], '2027-01-20', '100')
    expect(m.done).toBe(1)
    expect(toasts[toasts.length - 1]?.msg).toContain('已确认批量收款 2 笔')
    m.unmount()
  })
})

describe('ArConfirmModal 单笔确认实际到账日', () => {
  it('未填实际到账日被拦; 填写后携带实际到账日提交', async () => {
    vi.mocked(arConfirmPay).mockResolvedValue(true)
    const row = ar('AR-T-A', 90, 'C101', 'PRJ-D101')
    const m = mount(ArConfirmModal, { row })
    await nextTick()
    button(m.host, '确认已收款').click()
    await flushPromises()
    expect(arConfirmPay).not.toHaveBeenCalled()
    expect(m.host.textContent).toContain('实际到账日必填')
    await setDate(m.host, '实际到账日', '2027-01-15')
    await nextTick()
    button(m.host, '确认已收款').click()
    await flushPromises()
    expect(arConfirmPay).toHaveBeenCalledWith('AR-T-A', '2027-01-15')
    expect(m.done).toBe(1)
    expect(toasts[toasts.length - 1]?.msg).toBe('已确认收款，记为「已回款」')
    m.unmount()
  })
})
