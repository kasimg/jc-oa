// @vitest-environment jsdom
// 结算域附件双钮 (任务计划-附件预览全量对齐 §3.1 P6 / 接力表 S1–S5):
// S1 SettleBillDetailModal 盖章件/发票 + SettleBillActModal 上传暂存/只读材料: 有 path 可预览「预览」+「下载」(预览排前),
//    演示无 path 不出钮, 移除钮照旧, 页脚打包下载保留;
// S2 结算单行 pvInv 预览发票排在下载前 + 打包下载保留 (旧月报下钻已下线);
// S3/S5 ArSettleFileModal 待提交列表: pdf 双钮, zip/txt 仅下载, 空 path 无钮。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

// 上传落盘桩: 默认回带 path 的元数据 (真实体), 无实体档用 mockResolvedValueOnce(path: '') 造
vi.mock('@/data/attach', () => ({
  uploadAttach: vi.fn(async (_on: boolean, _biz: string, f: File) => ({
    name: f.name, size: f.size, type: f.type, path: `settle/${f.name}`,
  })),
}))

import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { uploadAttach } from '@/data/attach'
import SettleBillDetailModal from '@/components/SettleBillDetailModal.vue'
import SettleBillActModal from '@/components/SettleBillActModal.vue'
import ArSettleFileModal from '@/components/ArSettleFileModal.vue'
import SettlePage from '@/views/settle/index.vue'
import { SETTLE_BILLS } from '@/data/settles'
import type { BillFile, SettleBill } from '@/data/settles'
import type { Receivable } from '@/data/receivables'
import { flushPromises } from './helpers/flushPromises'
import { vOaTip } from '@/components/oaTip'

const hosts: Array<{ app: App, el: HTMLDivElement }> = []
const SESSION_KEY = 'oa-copy.session'

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function mountComp(comp: unknown, props: Record<string, unknown>, pinia = true): HTMLDivElement {
  if (pinia) setActivePinia(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(comp as never, props)
  app.directive('oa-tip', vOaTip)
  if (pinia) app.use(createPinia())
  app.mount(el)
  hosts.push({ app, el })
  return el
}

function mkFile(name: string, path: string, id = `f-${name}`): BillFile {
  return { id, name, size: 2048, type: 'application/pdf', at: '2026-12-22 10:00', by: '张云', path }
}

function mkBill(over: Partial<SettleBill> = {}): SettleBill {
  return {
    id: 'SB-T-901', sup: 'S001', supplierName: '测试供应商', payer: '镇江嘉创',
    month: '2026-07', payMonth: '2026-07', amount: 1000, bonus: 0, state: '待付款',
    mid: 500, end: 500, bank: '工行', acct: '6222', applies: [], released: [],
    genAt: '2026-08-01', genBy: '张云', batchNote: '', payNote: '', payNoteLogs: [],
    costAt: '', costNode: '', agreementNo: '', periods: ['2026-07'], supplement: false,
    ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [],
    ...over,
  } as SettleBill
}

/** 含该文件名的最内层行块 (行内自带链接/按钮) */
function rowOf(el: HTMLElement, name: string): HTMLElement {
  const cands = [...el.querySelectorAll<HTMLElement>('div')].filter((d) => (d.textContent ?? '').includes(name))
  const inner = cands.filter((d) => !cands.some((o) => o !== d && d.contains(o)))
  const row = inner[0]
  if (!row) throw new Error(`找不到文件行「${name}」`)
  return row
}

function linksIn(row: HTMLElement): Array<{ label: string, href: string, target: string | null }> {
  return [...row.querySelectorAll('a')].map((a) => ({
    label: (a.textContent ?? '').trim(),
    href: a.getAttribute('href') ?? '',
    target: a.getAttribute('target'),
  }))
}

const PREVIEW = (path: string): string => `/api/file/preview?path=${encodeURIComponent(path)}`
const DOWNLOAD = (path: string): string => `/api/file/download?path=${encodeURIComponent(path)}`

/** 模拟选文件即上传 (settle 动作弹窗的隐藏 input) */
async function pickActFiles(el: HTMLElement, kind: 'stamp' | 'inv', files: File[]): Promise<void> {
  const input = el.querySelector<HTMLInputElement>(`#bill-act-${kind}-input`)
  if (!input) throw new Error(`找不到 ${kind} 文件输入框`)
  Object.defineProperty(input, 'files', { value: files, configurable: true })
  input.dispatchEvent(new Event('change'))
  await tick()
}

/** 模拟选文件上传 (ArSettleFileModal) */
async function pickArFiles(el: HTMLElement, files: File[]): Promise<void> {
  const input = el.querySelector<HTMLInputElement>('input[type=file]')
  if (!input) throw new Error('找不到附件输入框')
  Object.defineProperty(input, 'files', { value: files, configurable: true })
  input.dispatchEvent(new Event('change'))
  await tick()
}

beforeEach(() => {
  localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' }))
  vi.stubGlobal('fetch', vi.fn(async () => { throw new Error('offline') }))
})

afterEach(() => {
  for (const { app, el } of hosts.splice(0)) {
    app.unmount()
    el.remove()
  }
  document.body.innerHTML = ''
  localStorage.removeItem(SESSION_KEY)
  vi.mocked(uploadAttach).mockClear()
  vi.unstubAllGlobals()
})

describe('S1 SettleBillDetailModal 盖章件/发票双钮', () => {
  const bill = mkBill({
    stampFiles: [mkFile('盖章单.pdf', 'settle/stamp.pdf'), mkFile('扫描件.zip', 'settle/scan.zip')],
    invFiles: [mkFile('专票.docx', 'settle/inv.docx'), mkFile('历史演示票.pdf', '')],
  })

  it('主站: 可预览出「预览」+「下载」(预览排前, 新标签), zip 仅「下载」, 空 path 演示件不出钮', async () => {
    const el = mountComp(SettleBillDetailModal, { bill })
    await tick()

    const stampRow = rowOf(el, '盖章单.pdf')
    expect(linksIn(stampRow)).toEqual([
      { label: '预览', href: PREVIEW('settle/stamp.pdf'), target: '_blank' },
      { label: '下载', href: DOWNLOAD('settle/stamp.pdf'), target: '_blank' },
    ])
    const invRow = rowOf(el, '专票.docx')
    expect(linksIn(invRow).map((l) => l.label)).toEqual(['预览', '下载'])
    expect(linksIn(invRow)[0]!.href).toBe(PREVIEW('settle/inv.docx'))
    expect(linksIn(invRow)[1]!.href).toBe(DOWNLOAD('settle/inv.docx'))

    // 不可预览: 只有下载
    expect(linksIn(rowOf(el, '扫描件.zip'))).toEqual([
      { label: '下载', href: DOWNLOAD('settle/scan.zip'), target: '_blank' },
    ])
    // 空 path 历史档: 无预览无死链
    expect(linksIn(rowOf(el, '历史演示票.pdf'))).toEqual([])

    // 页脚打包下载保留
    expect(el.textContent).toContain('下载全部发票')
  })

  it('门户形态: 同一双钮口径 (预览在前, 空 path 不出钮)', async () => {
    const el = mountComp(SettleBillDetailModal, { bill, portal: true }, false)
    await tick()
    expect(linksIn(rowOf(el, '盖章单.pdf')).map((l) => l.label)).toEqual(['预览', '下载'])
    expect(linksIn(rowOf(el, '扫描件.zip')).map((l) => l.label)).toEqual(['下载'])
    expect(linksIn(rowOf(el, '历史演示票.pdf'))).toEqual([])
  })
})

describe('S1 SettleBillActModal 暂存 + 只读材料双钮', () => {
  it('财务确认只读材料: 有 path 出双钮 (预览排前), 无 path 演示件不出钮, 经办人/时刻照旧', async () => {
    const bill = mkBill({
      state: '待财务确认',
      stampFiles: [mkFile('盖章单.pdf', 'settle/stamp.pdf'), mkFile('演示盖章单.pdf', '')],
      invFiles: [mkFile('专票.pdf', 'settle/inv.pdf')],
    })
    const el = mountComp(SettleBillActModal, { act: 'finOk', bill })
    await tick()

    expect(linksIn(rowOf(el, '盖章单.pdf'))).toEqual([
      { label: '预览', href: PREVIEW('settle/stamp.pdf'), target: '_blank' },
      { label: '下载', href: DOWNLOAD('settle/stamp.pdf'), target: '_blank' },
    ])
    expect(linksIn(rowOf(el, '专票.pdf')).map((l) => l.label)).toEqual(['预览', '下载'])
    expect(linksIn(rowOf(el, '演示盖章单.pdf'))).toEqual([])
    expect(rowOf(el, '盖章单.pdf').textContent).toContain('张云 · 2026-12-22 10:00')
  })

  it('上传暂存: 有 path 双钮 + 移除钮; 无 path (mock 轨) 无钮但移除钮照旧; 点移除即删行', async () => {
    const el = mountComp(SettleBillActModal, { act: 'upload', bill: mkBill({ state: '待供应商上传确认' }) })
    await tick()

    await pickActFiles(el, 'stamp', [new File(['x'], '盖章单.pdf', { type: 'application/pdf' })])
    const staged = rowOf(el, '盖章单.pdf')
    expect(linksIn(staged)).toEqual([
      { label: '预览', href: PREVIEW('settle/盖章单.pdf'), target: '_blank' },
      { label: '下载', href: DOWNLOAD('settle/盖章单.pdf'), target: '_blank' },
    ])
    expect(staged.querySelector('button.icon-btn')).toBeTruthy()

    vi.mocked(uploadAttach).mockResolvedValueOnce({ name: '无实体票.pdf', size: 1024, type: 'application/pdf', path: '' })
    await pickActFiles(el, 'inv', [new File(['x'], '无实体票.pdf', { type: 'application/pdf' })])
    const demoRow = rowOf(el, '无实体票.pdf')
    expect(linksIn(demoRow)).toEqual([])
    expect(demoRow.querySelector('button.icon-btn')).toBeTruthy()

    // 移除钮照旧: 点掉后行消失
    rowOf(el, '盖章单.pdf').querySelector<HTMLButtonElement>('button.icon-btn')!.click()
    await tick()
    expect(el.textContent).not.toContain('盖章单.pdf')
    expect(el.textContent).toContain('无实体票.pdf')
  })
})

describe('S2 结算单行 pvInv 预览发票', () => {
  const added: string[] = []

  async function mountSettlePage(): Promise<HTMLDivElement> {
    localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'admin', name: '管理员', role: '管理员', can: ['settle.tab.record', 'settle.tab.bill'] }))
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/settle', name: 'settle', component: SettlePage }],
    })
    await router.push('/settle?tab=bill')
    await router.isReady()
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(SettlePage as never)
    app.directive('oa-tip', vOaTip)
    app.use(createPinia())
    app.use(router)
    app.mount(el)
    hosts.push({ app, el })
    await tick()
    return el
  }

  function pushBill(b: SettleBill): SettleBill {
    SETTLE_BILLS.push(b)
    added.push(b.id)
    return b
  }

  function billRow(el: HTMLElement, id: string): HTMLElement {
    const tr = [...el.querySelectorAll<HTMLElement>('tbody tr')].find((r) => (r.textContent ?? '').includes(id))
    if (!tr) throw new Error(`找不到结算单行「${id}」`)
    return tr
  }

  const actLabels = (tr: HTMLElement): string[] =>
    [...tr.querySelectorAll<HTMLButtonElement>('button[aria-label]')].map((b) => b.getAttribute('aria-label') ?? '')

  afterEach(() => {
    for (const id of added.splice(0)) {
      const i = SETTLE_BILLS.findIndex((b) => b.id === id)
      if (i >= 0) SETTLE_BILLS.splice(i, 1)
    }
  })

  it('含可预览发票: 「预览发票」排在「下载」前, 点开走 previewLink 首张可预览票; 无预览发票则不出钮; 下载发票仍在', async () => {
    const opened: Array<[string, string | undefined]> = []
    vi.stubGlobal('open', (url: string, target?: string) => { opened.push([url, target]); return null })
    const withInv = pushBill(mkBill({
      id: 'SB-T-902', state: '已退回',
      invFiles: [mkFile('归档包.zip', 'settle/a.zip'), mkFile('专票.pdf', 'settle/inv.pdf')],
    }))
    pushBill(mkBill({ id: 'SB-T-903', state: '已退回', invFiles: [mkFile('历史票.pdf', '')] }))

    const el = await mountSettlePage()

    const labels = actLabels(billRow(el, withInv.id))
    expect(labels.slice(0, 3)).toEqual(['详情', '预览发票', '下载'])
    expect(labels.indexOf('预览发票')).toBeLessThan(labels.indexOf('下载'))

    // 打包下载保留 («已退回» 只剩 3 个常驻位, 下载发票收在「更多」里)
    const more = billRow(el, withInv.id).querySelector<HTMLButtonElement>('button[aria-label="更多操作"]')
    if (!more) throw new Error('找不到「更多」钮')
    more.click()
    await tick()
    const items = [...billRow(el, withInv.id).querySelectorAll('[role=menuitem]')].map((b) => (b.textContent ?? '').trim())
    expect(items).toContain('下载发票')

    // 点「预览发票」: 新标签打开首张可预览发票 (zip 跳过)
    billRow(el, withInv.id).querySelector<HTMLButtonElement>('button[aria-label="预览发票"]')!.click()
    await tick()
    expect(opened).toEqual([[PREVIEW('settle/inv.pdf'), '_blank']])

    // 无预览发票的单不出此钮 (发票带 id 仍给「下载发票」)
    expect(actLabels(billRow(el, 'SB-T-903'))).toEqual(['详情', '下载', '下载发票'])
  })
})

describe('S3/S5 ArSettleFileModal 待提交列表双钮', () => {
  const row = { id: 'AR-T-901' } as Receivable

  it('pdf 双钮 (预览排前), zip/txt 仅下载, 空 path 无钮; 移除钮照旧', async () => {
    const el = mountComp(ArSettleFileModal, { row })
    await tick()

    await pickArFiles(el, [
      new File(['x'], '对账单.pdf', { type: 'application/pdf' }),
      new File(['x'], '归档包.zip', { type: 'application/zip' }),
      new File(['x'], '备注.txt', { type: 'text/plain' }),
    ])
    expect(linksIn(rowOf(el, '对账单.pdf')).map((l) => l.label)).toEqual(['预览', '下载'])
    expect(linksIn(rowOf(el, '对账单.pdf'))[0]!.href).toBe(PREVIEW('settle/对账单.pdf'))
    expect(linksIn(rowOf(el, '归档包.zip')).map((l) => l.label)).toEqual(['下载'])
    expect(linksIn(rowOf(el, '备注.txt')).map((l) => l.label)).toEqual(['下载'])

    vi.mocked(uploadAttach).mockResolvedValueOnce({ name: '无实体.pdf', size: 1024, type: 'application/pdf', path: '' })
    await pickArFiles(el, [new File(['x'], '无实体.pdf', { type: 'application/pdf' })])
    const demoRow = rowOf(el, '无实体.pdf')
    expect(linksIn(demoRow)).toEqual([])
    expect(demoRow.querySelector('button.icon-btn')).toBeTruthy()
  })
})
