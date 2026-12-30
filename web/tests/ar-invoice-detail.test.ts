// @vitest-environment jsdom
// 销项发票保存后重读/更正/补关联交互 (ticket 04 T05/T06/T08/T16):
// 详情抽屉对照原件、OCR 原值、确认值与差异; 更正必填原因并只提交变更字段; 补关联可多选结算期。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.mock('@/data/invoices', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/invoices')>()
  return {
    ...actual, updateInvoice: vi.fn(), linkInvoiceSettlements: vi.fn(),
    unlinkInvoiceSettlements: vi.fn(),
  }
})
vi.mock('@/data/settleCustomer', () => ({
  readSettleCustomerMonths: vi.fn(),
  readSettleCustomer: vi.fn(),
}))
vi.mock('@/data/reconDiff', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/reconDiff')>()
  return { ...actual, readInvoiceDiff: vi.fn() }
})
import { createApp, defineComponent, h, nextTick, ref, type Ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import ArInvoiceDetailDrawer from '@/components/ArInvoiceDetailDrawer.vue'
import ArInvoiceCorrectModal from '@/components/ArInvoiceCorrectModal.vue'
import ArInvoiceLinkModal from '@/components/ArInvoiceLinkModal.vue'
import {
  INV_LINK_STATES, linkInvoiceSettlements, unlinkInvoiceSettlements, updateInvoice, type Invoice,
} from '@/data/invoices'
import { readSettleCustomer, readSettleCustomerMonths } from '@/data/settleCustomer'
import { readInvoiceDiff } from '@/data/reconDiff'
import { toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const BASE: Invoice = {
  id: '7', no: 'INV-001', dir: '销项', pay: '已收款', tax: '6%', date: '2026-11-15',
  proj: 'PRJ-D101', type: '专票', amount: 106, deduct: '全额抵扣', customer: 'C101', customerShort: '快手',
  buyerName: '客户全称', buyerTaxId: '9111', sellerName: '开票主体', sellerTaxId: '9112',
  amountExcl: '100.00', taxAmount: '6.00', linkStatus: INV_LINK_STATES.linked, linkedAmount: '80.00',
  links: [
    { settleId: 's1', attributionMonth: '2026-10', startOn: '2026-10-01', endOn: '2026-10-31', linkAmount: '30.00', settleAmount: '30.00' },
    { settleId: 's2', attributionMonth: '2026-11', startOn: '2026-11-01', endOn: '2026-11-30', linkAmount: '50.00', settleAmount: '50.00' },
  ],
  source: {
    attachments: [{ id: 'INV-7', name: '发票原件.pdf', size: 1024, type: 'application/pdf', path: 'ar/202611/inv.pdf' }],
    ocrRaw: { invoiceNo: 'INV-001', issuedOn: '2026-11-01', amount: '100.00', buyerName: '客户全称' },
    confirmed: { invoiceNo: 'INV-001', issuedOn: '2026-11-15', amount: '106.00', buyerName: '客户全称', type: '专票', tax: '6%' },
    diff: {
      issuedOn: { before: '2026-11-01', after: '2026-11-15' },
      amount: { before: '100.00', after: '106.00' },
    },
  },
  receivableId: 'AR-2611-01', receivableState: '已回款', receivedOn: '2026-12-01',
  receivableAmount: '106.00', receiptDiff: '10.00', version: 2,
}

interface Host { host: HTMLElement, open: Ref<boolean>, emitted: Invoice[], unmount: () => void }

function mount(comp: unknown, props: Record<string, unknown>, onDone?: (inv: Invoice) => void): Host {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const open = ref(false)
  const emitted: Invoice[] = []
  const pinia = createPinia()
  setActivePinia(pinia)
  const Shell = defineComponent(() => () => h(comp as never, {
    ...props, open: open.value,
    'onUpdate:open': (v: boolean) => { open.value = v },
    onDone: (inv: Invoice) => { emitted.push(inv); onDone?.(inv) },
  }))
  const app = createApp(Shell)
  app.use(pinia)
  app.mount(host)
  return { host, open, emitted, unmount: () => { app.unmount(); host.remove() } }
}

beforeEach(() => {
  vi.mocked(updateInvoice).mockReset()
  vi.mocked(linkInvoiceSettlements).mockReset()
  vi.mocked(unlinkInvoiceSettlements).mockReset()
  vi.mocked(readSettleCustomerMonths).mockReset()
  vi.mocked(readSettleCustomer).mockReset()
  vi.mocked(readInvoiceDiff).mockReset()
  vi.mocked(readInvoiceDiff).mockResolvedValue(null)
})
afterEach(() => {
  document.body.innerHTML = ''
  toasts.splice(0, toasts.length)
  vi.clearAllMocks()
})

describe('ArInvoiceDetailDrawer 保存后重读', () => {
  it('对照原件、OCR 原值、确认值与提交前差异, 并显示关联结算期与到账差异', async () => {
    const m = mount(ArInvoiceDetailDrawer, { invoice: BASE })
    m.open.value = true
    await flushPromises()
    await nextTick()
    const text = m.host.textContent ?? ''
    expect(text).toContain('发票原件.pdf')
    const a = m.host.querySelector('a[href*="/api/file/download"]') as HTMLAnchorElement
    expect(a).toBeTruthy()
    expect(decodeURIComponent(a.getAttribute('href') ?? '')).toContain('ar/202611/inv.pdf')
    expect(text).toContain('2026-11-01') // OCR 原值
    expect(text).toContain('2026-11-15') // 确认值
    expect(text).toContain('2026-11-01 → 2026-11-15') // 提交前差异
    expect(text).toContain('100.00 → 106.00')
    expect(text).toContain('2026-10 月')
    expect(text).toContain('30.00')
    expect(text).toContain('50.00')
    expect(text).toContain('AR-2611-01')
    expect(text).toContain('2026-12-01')
    expect(text).toContain('10.00')
    m.unmount()
  })

  it('无原件/无 OCR/未关联: 显示待关联结算与手工录入提示; 操作钮 emit 更正/关联', async () => {
    const blank: Invoice = { ...BASE, source: null, links: [], linkStatus: INV_LINK_STATES.pending, linkedAmount: '0.00', receivableId: '' }
    const host = document.createElement('div')
    document.body.appendChild(host)
    const open = ref(false)
    const got: Invoice[] = []
    const pinia = createPinia()
    setActivePinia(pinia)
    const Shell = defineComponent(() => () => h(ArInvoiceDetailDrawer as never, {
      invoice: blank, canEdit: true, open: open.value,
      'onUpdate:open': (v: boolean) => { open.value = v },
      onCorrect: (v: Invoice) => got.push(v), onLink: (v: Invoice) => got.push(v),
    }))
    const app = createApp(Shell)
    app.use(pinia)
    app.mount(host)
    open.value = true
    await flushPromises()
    await nextTick()
    const text = host.textContent ?? ''
    expect(text).toContain('未上传发票原件')
    expect(text).toContain('暂无 OCR 识别记录')
    expect(text).toContain('待关联结算')
    expect(text).toContain('更正发票')
    expect(text).toContain('关联结算')
    const btn = [...host.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('更正发票'))
    btn!.click()
    await nextTick()
    expect(got).toHaveLength(1)
    app.unmount()
    host.remove()
  })
})

describe('ArInvoiceDetailDrawer 解除客户结算关联', () => {
  it('有编辑权限时已关联结算期行展示解除关联, 确认需填原因并提交刷新详情与差异', async () => {
    const after: Invoice = {
      ...BASE, links: [], linkedAmount: '0.00',
      linkStatus: INV_LINK_STATES.pending, version: 3,
    }
    vi.mocked(unlinkInvoiceSettlements).mockResolvedValue(after)
    const host = document.createElement('div')
    document.body.appendChild(host)
    const open = ref(false)
    const current = ref<Invoice>(BASE)
    const pinia = createPinia()
    setActivePinia(pinia)
    const Shell = defineComponent(() => () => h(ArInvoiceDetailDrawer as never, {
      invoice: current.value, canEdit: true, open: open.value,
      'onUpdate:open': (v: boolean) => { open.value = v },
      onUnlinked: (inv: Invoice) => { current.value = inv },
    }))
    const app = createApp(Shell)
    app.use(pinia)
    app.mount(host)
    open.value = true
    await flushPromises()
    await nextTick()
    expect(readInvoiceDiff).toHaveBeenCalledTimes(1)
    const btns = [...host.querySelectorAll('button')].filter((b) => (b.textContent ?? '').includes('解除关联'))
    expect(btns).toHaveLength(2)
    btns[0]!.click()
    await nextTick()
    const confirm = [...host.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('确认解除'))!
    confirm.click()
    await flushPromises()
    expect(unlinkInvoiceSettlements).not.toHaveBeenCalled()
    expect(host.textContent).toContain('请填写解除原因')
    const reason = host.querySelector('input[aria-label="解除原因"]') as HTMLInputElement
    reason.value = '误关联结算期'
    reason.dispatchEvent(new Event('input'))
    await nextTick()
    confirm.click()
    await flushPromises()
    expect(vi.mocked(unlinkInvoiceSettlements)).toHaveBeenCalledWith('7', ['s1'], '误关联结算期')
    expect(toasts[toasts.length - 1]?.msg).toContain('已解除发票 INV-001')
    await flushPromises()
    await nextTick()
    expect(host.textContent).toContain('待关联结算')
    expect(host.textContent).toContain('关联金额 0.00')
    expect(readInvoiceDiff).toHaveBeenCalledTimes(2)
    app.unmount()
    host.remove()
  })

  it('无编辑权限时不渲染解除关联按钮', async () => {
    const m = mount(ArInvoiceDetailDrawer, { invoice: BASE, canEdit: false })
    m.open.value = true
    await flushPromises()
    await nextTick()
    expect([...m.host.querySelectorAll('button')].some((b) => (b.textContent ?? '').includes('解除关联')))
      .toBe(false)
    m.unmount()
  })
})

describe('ArInvoiceCorrectModal 保存后更正', () => {
  it('改金额缺原因被拒; 填原因后只提交改动字段并留痕提示', async () => {
    vi.mocked(updateInvoice).mockResolvedValue({ ...BASE, amount: 100000, version: 3 })
    const m = mount(ArInvoiceCorrectModal, { invoice: BASE })
    m.open.value = true
    await flushPromises()
    await nextTick()
    const amount = m.host.querySelector('input[aria-label="更正价税合计"]') as HTMLInputElement
    amount.value = '100000'
    amount.dispatchEvent(new Event('input'))
    await nextTick()
    const save = (): HTMLButtonElement => [...m.host.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('保存更正'))!
    save().click()
    await flushPromises()
    expect(m.host.textContent).toContain('更正发票关键字段必须填写原因')
    expect(updateInvoice).not.toHaveBeenCalled()

    const reason = m.host.querySelector('input[aria-label="更正原因"]') as HTMLInputElement
    reason.value = '票面金额录错'
    reason.dispatchEvent(new Event('input'))
    await nextTick()
    save().click()
    await flushPromises()
    expect(vi.mocked(updateInvoice)).toHaveBeenCalledWith({
      id: '7', amount: 100000, reason: '票面金额录错',
    })
    expect(m.emitted).toHaveLength(1)
    expect(toasts[toasts.length - 1]?.msg).toContain('已更正发票')
    m.unmount()
  })
})

describe('ArInvoiceLinkModal 补关联客户结算期', () => {
  it('列出本项目多期结算期, 勾选多期提交后记录全额关联金额', async () => {
    vi.mocked(readSettleCustomerMonths).mockResolvedValue({
      project: 'PRJ-D101', projectName: '快手项目',
      months: [
        { month: '2026-10', exists: true, entered: true, total: 30, updatedAt: '', applyState: null, periodCount: 1 },
        { month: '2026-11', exists: true, entered: true, total: 50, updatedAt: '', applyState: null, periodCount: 1 },
      ],
    })
    vi.mocked(readSettleCustomer).mockImplementation(async (_project, month) => ({
      project: 'PRJ-D101', projectName: '快手项目', month, exists: true, total: month === '2026-10' ? 30 : 50,
      lines: [], apply: null, supplierTotal: 0, supplierLines: [],
      periods: [{
        id: month === '2026-10' ? 'p-10' : 'p-11', attributionMonth: month,
        startOn: `${month}-01`, endOn: month === '2026-10' ? '2026-10-31' : '2026-11-30',
        amount: month === '2026-10' ? 30 : 50, lineCount: 1, legacy: false, needsVerify: false,
        pendingVerify: [], snapshot: { tags: [], owners: [] }, lines: [], version: 1, createdAt: '', updatedAt: '',
      }],
    }))
    vi.mocked(linkInvoiceSettlements).mockResolvedValue({
      ...BASE, links: BASE.links, linkedAmount: '80.00', linkStatus: INV_LINK_STATES.linked,
    })
    const inv: Invoice = { ...BASE, links: [], linkStatus: INV_LINK_STATES.pending, linkedAmount: '0.00' }
    const m = mount(ArInvoiceLinkModal, { invoice: inv })
    m.open.value = true
    await flushPromises()
    await flushPromises()
    await nextTick()
    const boxes = [...m.host.querySelectorAll<HTMLInputElement>('input[type=checkbox]')]
    expect(boxes).toHaveLength(2)
    expect(m.host.textContent).toContain('2026-10 月')
    expect(m.host.textContent).toContain('2026-11 月')
    for (const box of boxes) {
      box.checked = true
      box.dispatchEvent(new Event('change'))
      await nextTick()
    }
    expect(m.host.textContent).toContain('已选 2 期')
    const confirm = [...m.host.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('确认关联'))!
    confirm.click()
    await flushPromises()
    expect(vi.mocked(linkInvoiceSettlements)).toHaveBeenCalledWith('7', ['p-10', 'p-11'])
    expect(m.emitted).toHaveLength(1)
    expect(toasts[toasts.length - 1]?.msg).toContain('已关联 2 期客户结算')
    m.unmount()
  })
})
