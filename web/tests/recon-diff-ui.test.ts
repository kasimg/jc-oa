// @vitest-environment jsdom
// 逐票结算开票差异主站交互 (ticket 07): 详情面板状态/快照/历史展示、按钮权限闸、
// 填写说明、财务确认 (含依据过期提示与重读)、重新核对; 详情抽屉接入差异面板。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.mock('@/data/reconDiff', () => ({
  readInvoiceDiff: vi.fn(),
  recheckReconDiff: vi.fn(),
  explainReconDiff: vi.fn(),
  confirmReconDiff: vi.fn(),
}))
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import ArInvoiceDiffPanel from '@/components/ArInvoiceDiffPanel.vue'
import ArInvoiceDetailDrawer from '@/components/ArInvoiceDetailDrawer.vue'
import {
  confirmReconDiff, explainReconDiff, readInvoiceDiff, recheckReconDiff,
  type ReconInvoiceDiff,
} from '@/data/reconDiff'
import type { Invoice } from '@/data/invoices'
import { toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const BASE_ROW: ReconInvoiceDiff = {
  id: 'd7', invoiceId: '7', invoiceNo: 'INV-001', invoiceVersion: 2, issuedOn: '2026-11-15',
  proj: 'PRJ-D101', projectName: '快手项目', customer: 'C101', customerName: '北京快手',
  customerShort: '快手', invoiceAmount: '100.00', linkedAmount: '100.01', diffAmount: '0.01',
  diffSide: '结算较高', checkStatus: '待确认', progressStatus: '处理中', basisVersion: 3,
  linkedSettleIds: ['s1'], explanation: '差异系结算录入尾差', explainedBy: '商务甲',
  explainedAt: '2026-12-01 10:00:00', confirmedBy: '', confirmedAt: '', confirmedReason: '',
  confirmedConclusion: '', confirmedDiff: '',
  snapshots: [{
    trailId: 't9', occurredOn: '2026-12-02', operatedAt: '2026-12-02 11:00:00',
    confirmedBy: '财务乙', confirmedAt: '2026-12-02 11:00:00', reason: '尾差属实可接受',
    conclusion: '接受差异', diff: '0.01', ruleVersion: 'RECON_DIFF_V1',
    documents: [
      { docType: 'sales_invoice', docTypeText: '销项发票', docId: '7', docCode: 'INV-001', docVersion: 2 },
      { docType: 'customer_settlement', docTypeText: '客户结算', docId: 's1', docCode: 'CS-1', docVersion: 1 },
    ],
    relations: [{ settleId: 's1', attributionMonth: '2026-10', startOn: '2026-10-01', endOn: '2026-10-31', linkAmount: '100.01', settleAmount: '100.01', settleVersion: 1 }],
    basis: { formula: '结算开票差额 = 关联客户结算含税金额合计 − 发票价税合计', compareRule: '逐票比对到分，零容差', calcRuleVersion: 'RECON_DIFF_V1', moneyRuleVersion: 'MONEY_RULE_V1' },
    amounts: [
      { label: '发票价税合计', field: 'invoiceAmount', value: '100.00', sensitivity: 'AMOUNT', masked: false },
      { label: '结算开票差额', field: 'diffAmount', value: '0.01', sensitivity: 'AMOUNT', masked: false },
    ],
  }],
  events: [{ id: 'e1', eventType: 'RECHECK', eventText: '重新核对', fromCheckStatus: '待确认', toCheckStatus: '待确认', fromProgressStatus: '待处理', toProgressStatus: '处理中', basisVersion: 3, note: '核对依据变更，重新核对', actorName: '系统', at: '2026-12-01 09:00:00' }],
}

const BASE_INV: Invoice = {
  id: '7', no: 'INV-001', dir: '销项', pay: '已收款', tax: '6%', date: '2026-11-15',
  proj: 'PRJ-D101', type: '专票', amount: 100, deduct: '全额抵扣', customer: 'C101',
  customerShort: '快手', linkStatus: '已关联', linkedAmount: '100.01', version: 2,
  links: [{ settleId: 's1', attributionMonth: '2026-10', startOn: '2026-10-01', endOn: '2026-10-31', linkAmount: '100.01', settleAmount: '100.01' }],
}

function mountPanel(row: ReconInvoiceDiff | null | undefined, canExplain = true, canConfirm = true) {
  if (row !== undefined) vi.mocked(readInvoiceDiff).mockResolvedValue(row)
  const host = document.createElement('div')
  document.body.appendChild(host)
  const pinia = createPinia()
  setActivePinia(pinia)
  const app = createApp(defineComponent(() => () => h(ArInvoiceDiffPanel as never, {
    invoice: BASE_INV, canExplain, canConfirm,
  })))
  app.use(pinia)
  app.mount(host)
  return { host, unmount: () => { app.unmount(); host.remove() } }
}

function button(host: HTMLElement, text: string): HTMLButtonElement | undefined {
  return [...host.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes(text))
}

beforeEach(() => {
  vi.mocked(readInvoiceDiff).mockReset()
  vi.mocked(recheckReconDiff).mockReset()
  vi.mocked(explainReconDiff).mockReset()
  vi.mocked(confirmReconDiff).mockReset()
})
afterEach(() => {
  document.body.innerHTML = ''
  toasts.splice(0, toasts.length)
  vi.clearAllMocks()
})

describe('ArInvoiceDiffPanel 展示与权限闸', () => {
  it('展示状态/进度/差额、说明、确认快照全套字段与差异历史', async () => {
    const m = mountPanel({ ...BASE_ROW, checkStatus: '已确认', progressStatus: '已确认', confirmedBy: '财务乙', confirmedAt: '2026-12-02 11:00:00', confirmedReason: '尾差属实可接受', confirmedConclusion: '接受差异', confirmedDiff: '0.01' })
    await flushPromises()
    await nextTick()
    const text = m.host.textContent ?? ''
    for (const s of ['已确认', '结算较高', '100.01', '0.01', '差异系结算录入尾差', '财务乙',
      '确认快照 #1', '销项发票 INV-001（v2）', '客户结算 CS-1（v1）', '2026-10 月',
      '结算开票差额 = 关联客户结算含税金额合计 − 发票价税合计', 'RECON_DIFF_V1',
      'MONEY_RULE_V1', '尾差属实可接受', '接受差异', '重新核对', '差异历史']) {
      expect(text).toContain(s)
    }
    expect(text).toContain('不改账务、不核销应收')
    expect(button(m.host, '填写说明')).toBeUndefined()
    expect(button(m.host, '财务确认')).toBeUndefined()
    m.unmount()
  })

  it('一致行不出现说明/确认入口, 仍有重新核对按钮', async () => {
    vi.mocked(readInvoiceDiff).mockResolvedValue({
      ...BASE_ROW, checkStatus: '一致', progressStatus: '', diffAmount: '0.00', diffSide: '一致',
      explanation: '', snapshots: [], events: [],
    })
    const m = mountPanel(undefined, true, false)
    await flushPromises()
    await nextTick()
    expect(m.host.textContent).toContain('一致')
    expect(button(m.host, '填写说明')).toBeUndefined()
    expect(button(m.host, '财务确认')).toBeUndefined()
    expect(button(m.host, '重新核对')).toBeTruthy()
    m.unmount()
  })

  it('待确认行按 canExplain/canConfirm 显露按钮; 两者都无则无重核入口', async () => {
    const m1 = mountPanel(BASE_ROW, true, false)
    await flushPromises()
    await nextTick()
    expect(button(m1.host, '填写说明')).toBeTruthy()
    expect(button(m1.host, '财务确认')).toBeUndefined()
    expect(button(m1.host, '重新核对')).toBeTruthy()
    m1.unmount()

    const m2 = mountPanel(BASE_ROW, false, true)
    await flushPromises()
    await nextTick()
    expect(button(m2.host, '填写说明')).toBeUndefined()
    expect(button(m2.host, '财务确认')).toBeTruthy()
    m2.unmount()

    const m3 = mountPanel(BASE_ROW, false, false)
    await flushPromises()
    await nextTick()
    expect(button(m3.host, '填写说明')).toBeUndefined()
    expect(button(m3.host, '财务确认')).toBeUndefined()
    expect(button(m3.host, '重新核对')).toBeUndefined()
    m3.unmount()
  })
})

describe('ArInvoiceDiffPanel 动作交互', () => {
  it('填写说明必填校验, 提交后回读处理中与说明文本', async () => {
    vi.mocked(explainReconDiff).mockResolvedValue({
      ...BASE_ROW, progressStatus: '处理中', explanation: '已核对结算期拆分',
    })
    const m = mountPanel({ ...BASE_ROW, checkStatus: '待确认', progressStatus: '待处理', explanation: '' }, true, false)
    await flushPromises()
    await nextTick()
    button(m.host, '填写说明')!.click()
    await nextTick()
    button(m.host, '保存说明')!.click()
    await flushPromises()
    expect(m.host.textContent).toContain('请填写差异说明')
    expect(explainReconDiff).not.toHaveBeenCalled()
    const note = m.host.querySelector('textarea[aria-label="差异说明"]') as HTMLTextAreaElement
    note.value = '已核对结算期拆分'
    note.dispatchEvent(new Event('input'))
    await nextTick()
    button(m.host, '保存说明')!.click()
    await flushPromises()
    expect(vi.mocked(explainReconDiff)).toHaveBeenCalledWith('7', '已核对结算期拆分')
    expect(toasts.some((t) => t.msg.includes('差异说明已保存'))).toBe(true)
    expect(m.host.textContent).toContain('已核对结算期拆分')
    m.unmount()
  })

  it('财务确认提交打开时的依据版本/原因/结论; 依据过期显提示并触发重读且不落确认', async () => {
    vi.mocked(confirmReconDiff).mockResolvedValue({
      ...BASE_ROW, checkStatus: '已确认', progressStatus: '已确认',
      confirmedBy: '财务乙', confirmedAt: '2026-12-03 09:00:00', confirmedReason: '尾差属实',
      confirmedConclusion: '接受差异', confirmedDiff: '0.01',
    })
    const m = mountPanel(BASE_ROW, false, true)
    await flushPromises()
    await nextTick()
    button(m.host, '财务确认')!.click()
    await nextTick()
    const reason = m.host.querySelector('input[aria-label="差异确认原因"]') as HTMLInputElement
    reason.value = '尾差属实'
    reason.dispatchEvent(new Event('input'))
    await nextTick()
    button(m.host, '确认差异')!.click()
    await flushPromises()
    expect(vi.mocked(confirmReconDiff)).toHaveBeenCalledWith('7', 3, '尾差属实', '接受差异')
    expect(toasts.some((t) => t.msg.includes('财务确认'))).toBe(true)
    expect(m.host.textContent).toContain('已确认')
    m.unmount()
  })

  it('确认依据过期: 错误上屏、重读最新行并禁用再次提交', async () => {
    vi.mocked(confirmReconDiff).mockRejectedValue(new Error('核对依据已变化，请查看最新内容并重新核对后再确认'))
    const m = mountPanel(BASE_ROW, false, true)
    await flushPromises()
    await nextTick()
    expect(readInvoiceDiff).toHaveBeenCalledTimes(1)
    button(m.host, '财务确认')!.click()
    await nextTick()
    const reason = m.host.querySelector('input[aria-label="差异确认原因"]') as HTMLInputElement
    reason.value = '依据已变'
    reason.dispatchEvent(new Event('input'))
    await nextTick()
    button(m.host, '确认差异')!.click()
    await flushPromises()
    expect(m.host.textContent).toContain('核对依据已变化，请查看最新内容并重新核对后再确认')
    expect(m.host.textContent).toContain('弹窗展示的不是最新内容')
    expect(m.host.textContent).not.toContain('请关闭后查看')
    expect(readInvoiceDiff).toHaveBeenCalledTimes(2)
    expect(button(m.host, '确认差异')!.disabled).toBe(true)
    m.unmount()
  })

  it('重新核对走数据层并回读最新状态', async () => {
    vi.mocked(recheckReconDiff).mockResolvedValue({
      ...BASE_ROW, checkStatus: '一致', progressStatus: '已解决', linkedAmount: '100.00', diffAmount: '0.00', diffSide: '一致',
    })
    const m = mountPanel(BASE_ROW, true, false)
    await flushPromises()
    await nextTick()
    button(m.host, '重新核对')!.click()
    await flushPromises()
    expect(vi.mocked(recheckReconDiff)).toHaveBeenCalledWith('7')
    expect(toasts.some((t) => t.msg.includes('重新核对'))).toBe(true)
    expect(m.host.textContent).toContain('已解决')
    m.unmount()
  })
})

describe('ArInvoiceDetailDrawer 接入差异面板', () => {
  it('销项发票详情展示差异区域, 并把说明/确认权限点传给面板', async () => {
    vi.mocked(readInvoiceDiff).mockResolvedValue(BASE_ROW)
    const host = document.createElement('div')
    document.body.appendChild(host)
    const open = ref(false)
    const pinia = createPinia()
    setActivePinia(pinia)
    const app = createApp(defineComponent(() => () => h(ArInvoiceDetailDrawer as never, {
      invoice: BASE_INV, canEdit: false, canExplain: true, canConfirm: true, open: open.value,
      'onUpdate:open': (v: boolean) => { open.value = v },
    })))
    app.use(pinia)
    app.mount(host)
    open.value = true
    await flushPromises()
    await flushPromises()
    await nextTick()
    const text = host.textContent ?? ''
    expect(text).toContain('结算开票差异')
    expect(text).toContain('填写说明')
    expect(text).toContain('财务确认')
    app.unmount()
    host.remove()
  })
})
