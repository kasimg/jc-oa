// @vitest-environment jsdom
// 销项发票登记抽屉 OCR 校正/保存交互 (2026-12-22 OCR 刀 + ticket 04 T05):
// 上传原件 → OCR 全票面回填高亮 → 人工校正错误日期/金额与补填漏识字段 → 按核对值保存;
// 识别失败仍可完整手工录入; 保存载荷带原件/OCR 原值/确认值。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.mock('@/api/upload', () => ({ uploadFile: vi.fn() }))
vi.mock('@/api/ocr', () => ({ ocrExtract: vi.fn() }))
vi.mock('@/data/invoices', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/data/invoices')>()
  return { ...actual, launchInvoice: vi.fn() }
})
import { createApp, defineComponent, h, nextTick, ref, type Ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import ArInvoiceModal from '@/components/ArInvoiceModal.vue'
import { useAuthStore } from '@/stores/auth'
import { toasts } from '@/stores/toast'
import { CUSTOMERS } from '@/data/customers'
import { CUST_MAP, launchInvoice, type Invoice } from '@/data/invoices'
import { PROJECTS } from '@/data/projects'
import { CUSTOMERS_SEED } from '@/data/customers.seed'
import { PROJECTS_SEED } from '@/data/projects.seed'
import { CUST_MAP_SEED } from '@/data/invoices.seed'
import { uploadFile } from '@/api/upload'
import { ocrExtract } from '@/api/ocr'
import type { OcrExtractResult, UploadMeta } from '@/biz/attach'
import { flushPromises } from './helpers/flushPromises'

const META: UploadMeta = { name: '发票.jpg', size: 1024, type: 'image/jpeg', path: 'ar/202612/inv.jpg' }

interface Host {
  host: HTMLElement
  open: Ref<boolean>
  done: Invoice[]
  unmount: () => void
}

function mountModal(): Host {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const open = ref(false)
  const done: Invoice[] = []
  const pinia = createPinia()
  setActivePinia(pinia)
  useAuthStore().adopt({ user: 'tester', name: '测试', role: '管理员', menus: ['*'] })
  const Shell = defineComponent(() => () => h(ArInvoiceModal as never, {
    open: open.value,
    'onUpdate:open': (v: boolean) => { open.value = v },
    onDone: (inv: Invoice) => done.push(inv),
  }))
  const app = createApp(Shell)
  app.use(pinia)
  app.mount(host)
  return { host, open, done, unmount: () => { app.unmount(); host.remove() } }
}

function pick(host: HTMLElement, file: File): void {
  const input = host.querySelector('input[type=file]') as HTMLInputElement
  expect(input, '未找到识别发票的选图 input').toBeTruthy()
  Object.defineProperty(input, 'files', { value: [file], configurable: true })
  input.dispatchEvent(new Event('change'))
}

function inputByLabel(host: HTMLElement, label: string): HTMLInputElement {
  const el = host.querySelector(`input[aria-label="${label}"]`) as HTMLInputElement | null
  expect(el, `未找到字段 ${label}`).toBeTruthy()
  return el!
}

function dateByLabel(host: HTMLElement, label: string): HTMLElement {
  const el = host.querySelector(`[role="combobox"][aria-label="${label}"]`) as HTMLElement | null
  expect(el, `未找到日期字段 ${label}`).toBeTruthy()
  return el!
}

async function pickDate(host: HTMLElement, label: string, ymd: string): Promise<void> {
  const combo = dateByLabel(host, label)
  combo.click()
  await nextTick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  expect(pop, `日期弹层未打开: ${label}`).toBeTruthy()
  for (let i = 0; i < 24; i += 1) {
    const dayBtn = pop!.querySelector<HTMLButtonElement>(`[data-date="${ymd}"]`)
    if (dayBtn) {
      dayBtn.click()
      await nextTick()
      return
    }
    const cells = pop!.querySelectorAll<HTMLButtonElement>('[data-date]')
    const curYm = (cells[15] ?? cells[0])?.getAttribute('data-date')?.slice(0, 7) ?? ''
    const nextBtn = pop!.querySelector<HTMLButtonElement>(ymd.slice(0, 7) > curYm ? 'button[aria-label="下个月"]' : 'button[aria-label="上个月"]')
    if (!nextBtn) break
    nextBtn.click()
    await nextTick()
  }
  throw new Error(`未在日历弹层中找到日期 ${ymd}`)
}

async function fillQuestion(host: HTMLElement, label: string, value: string): Promise<void> {
  const el = inputByLabel(host, label)
  el.value = value
  el.dispatchEvent(new Event('input'))
  await nextTick()
}

async function chooseOption(host: HTMLElement, idx: number, text: string): Promise<void> {
  const boxes = [...host.querySelectorAll<HTMLElement>('.oas')]
  boxes[idx]?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  const opt = [...document.body.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => (o.textContent ?? '').includes(text))
  expect(opt, `下拉未找到选项 ${text}`).toBeTruthy()
  opt!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await nextTick()
}

async function submit(host: HTMLElement): Promise<void> {
  const btn = [...host.querySelectorAll<HTMLButtonElement>('button')].find((b) => (b.textContent ?? '').includes('开票'))
  expect(btn, '未找到开票按钮').toBeTruthy()
  btn!.click()
  await flushPromises()
  await flushPromises()
}

function okLaunch(): void {
  vi.mocked(launchInvoice).mockResolvedValue({
    inv: {
      no: 'INV-OCR-01', dir: '销项', pay: '未收款', tax: '6%', date: '2026-11-15', proj: 'PRJ-D101',
      type: '专票', amount: 106, deduct: '全额抵扣', customer: 'C101',
    },
    ar: {
      id: 'AR-2611-01', customer: 'C101', proj: 'PRJ-D101', amount: 106, state: '已录入', due: '',
      gotAt: '', invoice: 'INV-OCR-01', dunning: 0, logs: [], dunLogs: [], settleFiles: [],
    },
  })
}

beforeEach(() => {
  // 真 API 轨在测试里接不到后台, seedRows 得空表; 直接回灌演示种子让客户匹配有真数据可命
  CUSTOMERS.splice(0, CUSTOMERS.length, ...CUSTOMERS_SEED.map((c) => ({ ...c })))
  CUST_MAP.splice(0, CUST_MAP.length, ...CUST_MAP_SEED.map((m) => ({ ...m })))
  PROJECTS.splice(0, PROJECTS.length, ...PROJECTS_SEED.map((p) => ({ ...p })))
  vi.mocked(launchInvoice).mockReset()
})

afterEach(() => {
  document.body.innerHTML = ''
  localStorage.clear()
  toasts.splice(0, toasts.length)
  vi.clearAllMocks()
})

describe('ArInvoiceModal 发票 OCR 校正与保存', () => {
  it('OCR 全票面字段回填高亮; 票号/日期/购销双方/三金额都回填, 抬头没命中提示手选', async () => {
    const result: OcrExtractResult = {
      type: 'sales-invoice',
      fields: {
        invoiceNo: 'INV-OCR-001', issuedOn: '2026-11-15', buyerName: '北京快手科技有限公司',
        buyerTaxId: '91110000MA0000001A', sellerName: '开票主体有限公司', sellerTaxId: '91110000MA0000002B',
        type: '普票', amountExcl: '86.00', taxAmount: '2.50', amount: '88.50', tax: '3%',
      },
      missing: [],
    }
    vi.mocked(uploadFile).mockResolvedValue(META)
    vi.mocked(ocrExtract).mockResolvedValue(result)
    const m = mountModal()
    m.open.value = true
    await flushPromises()
    await nextTick()
    pick(m.host, new File(['x'], '发票.jpg', { type: 'image/jpeg' }))
    await flushPromises()
    await flushPromises()

    expect(vi.mocked(uploadFile)).toHaveBeenCalledWith(true, 'ar', expect.any(File))
    expect(vi.mocked(ocrExtract)).toHaveBeenCalledWith('sales-invoice', 'ar/202612/inv.jpg')
    expect(m.host.textContent).toContain('已上传原件：发票.jpg')
    expect(m.host.textContent).toContain('识别结果逐项校正后提交')
    expect(m.host.textContent).not.toContain('请逐项核对校正后提交')
    // 客户 C101 (映射表命中, OaSelect 已选词面走 .oas-cur) 与票面全字段回填
    expect([...m.host.querySelectorAll('.oas-cur')].some((el) => (el.textContent ?? '').includes('快手'))).toBe(true)
    expect(inputByLabel(m.host, '发票号码').value).toBe('INV-OCR-001')
    expect(dateByLabel(m.host, '开票日期').textContent).toContain('2026-11-15')
    expect(inputByLabel(m.host, '价税合计').value).toBe('88.50')
    expect(inputByLabel(m.host, '不含税金额').value).toBe('86.00')
    expect(inputByLabel(m.host, '税额').value).toBe('2.50')
    expect(inputByLabel(m.host, '购方名称').value).toBe('北京快手科技有限公司')
    expect(inputByLabel(m.host, '购方税号').value).toBe('91110000MA0000001A')
    expect(inputByLabel(m.host, '销方名称').value).toBe('开票主体有限公司')
    expect(inputByLabel(m.host, '销方税号').value).toBe('91110000MA0000002B')
    expect(inputByLabel(m.host, '价税合计').className).toContain('ring-accent')
    expect(dateByLabel(m.host, '开票日期').className).toContain('ring-accent')
    const last = toasts[toasts.length - 1]
    expect(last.kind).toBe('warn')
    expect(last.msg).toContain('已识别回填 12 项')
    expect(last.msg).toContain('发票抬头')
    m.unmount()
  })

  it('OCR 错误日期/金额 + 漏识字段 → 人工校正补填后保存, 载荷保留原件与 OCR 原值', async () => {
    const result: OcrExtractResult = {
      type: 'sales-invoice',
      fields: {
        invoiceNo: 'INV-OCR-002', issuedOn: '2026-10-01', buyerName: '[演示]快手科技(北京)有限公司',
        type: '专票', tax: '6%', amount: '100',
      },
      missing: ['buyerTaxId', 'sellerName', 'sellerTaxId'],
    }
    vi.mocked(uploadFile).mockResolvedValue(META)
    vi.mocked(ocrExtract).mockResolvedValue(result)
    okLaunch()
    const m = mountModal()
    m.open.value = true
    await flushPromises()
    await nextTick()
    pick(m.host, new File(['x'], '发票.jpg', { type: 'image/jpeg' }))
    await flushPromises()
    await flushPromises()
    // 客户名=主档名, 自动带出客户 C101 与同名抬头; 项目仍需手选
    await chooseOption(m.host, 5, 'PRJ-D101')
    await pickDate(m.host, '开票日期', '2026-11-15')
    await pickDate(m.host, '约定回款日', '2026-12-15')
    await fillQuestion(m.host, '价税合计', '106')
    await fillQuestion(m.host, '不含税金额', '100.00')
    await fillQuestion(m.host, '税额', '6.00')
    await fillQuestion(m.host, '购方税号', '91110000MA0000001A')
    await fillQuestion(m.host, '销方名称', '开票主体有限公司')
    await fillQuestion(m.host, '销方税号', '91110000000000002B')
    await submit(m.host)

    const payload = vi.mocked(launchInvoice).mock.calls[0]?.[0]
    expect(payload).toMatchObject({
      customer: 'C101', proj: 'PRJ-D101', invoiceNo: 'INV-OCR-002', issuedOn: '2026-11-15', dueOn: '2026-12-15',
      type: '专票', tax: '6%', deduct: '全额抵扣', amount: 106,
      amountExcl: '100.00', taxAmount: '6.00', buyerName: '[演示]快手科技(北京)有限公司',
      buyerTaxId: '91110000MA0000001A', sellerName: '开票主体有限公司', sellerTaxId: '91110000000000002B',
      attachment: META,
    })
    expect(payload?.ocrRaw).toMatchObject({ issuedOn: '2026-10-01', amount: '100', invoiceNo: 'INV-OCR-002' })
    expect(payload?.ocrRaw?.issuedOn).not.toBe('2026-11-15')
    expect(m.done).toHaveLength(1)
    expect(toasts[toasts.length - 1]?.msg).toContain('已开票 INV-OCR-01')
    m.unmount()
  })

  it('OCR 失败 → 原件已留、可完整手工录入并保存 (不带 OCR 原值)', async () => {
    vi.mocked(uploadFile).mockResolvedValue(META)
    vi.mocked(ocrExtract).mockRejectedValue(new Error('识别服务暂时不可用，请稍后再试或手填'))
    okLaunch()
    const m = mountModal()
    m.open.value = true
    await flushPromises()
    await nextTick()
    pick(m.host, new File(['x'], '发票.jpg', { type: 'image/jpeg' }))
    await flushPromises()
    await flushPromises()

    expect(toasts[toasts.length - 1]).toMatchObject({ kind: 'err' })
    expect(toasts[toasts.length - 1]?.msg).toContain('识别服务暂时不可用')
    await fillQuestion(m.host, '发票号码', 'INV-MAN-001')
    await pickDate(m.host, '开票日期', '2026-11-20')
    await fillQuestion(m.host, '价税合计', '100')
    await chooseOption(m.host, 3, '快手')
    await chooseOption(m.host, 4, '[演示]快手科技(北京)有限公司')
    await chooseOption(m.host, 5, 'PRJ-D101')
    await submit(m.host)

    const payload = vi.mocked(launchInvoice).mock.calls[0]?.[0]
    expect(payload).toMatchObject({
      customer: 'C101', proj: 'PRJ-D101', invoiceNo: 'INV-MAN-001', issuedOn: '2026-11-20',
      amount: 100, attachment: META,
    })
    expect(payload?.ocrRaw).toBeUndefined()
    expect(m.done).toHaveLength(1)
    m.unmount()
  })

  it('票面三金额不一致 / 缺票号被本地校验拦下, 不调开票写链', async () => {
    vi.mocked(uploadFile).mockResolvedValue(META)
    vi.mocked(ocrExtract).mockResolvedValue({ type: 'sales-invoice', fields: { buyerName: '[演示]快手科技(北京)有限公司' }, missing: [] })
    const m = mountModal()
    m.open.value = true
    await flushPromises()
    await nextTick()
    pick(m.host, new File(['x'], '发票.jpg', { type: 'image/jpeg' }))
    await flushPromises()
    await flushPromises()
    await chooseOption(m.host, 5, 'PRJ-D101')
    await pickDate(m.host, '开票日期', '2026-11-15')
    await pickDate(m.host, '约定回款日', '2026-12-15')
    await fillQuestion(m.host, '价税合计', '106')
    await fillQuestion(m.host, '不含税金额', '100.00')
    await fillQuestion(m.host, '税额', '5.00')
    await submit(m.host)
    expect(m.host.textContent).toContain('请填写发票号码')
    await fillQuestion(m.host, '发票号码', 'INV-BAD-AMT')
    await submit(m.host)
    expect(m.host.textContent).toContain('票面金额不一致')
    expect(launchInvoice).not.toHaveBeenCalled()
    m.unmount()
  })
})
