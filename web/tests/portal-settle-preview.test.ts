// @vitest-environment jsdom
// 门户结算页附件预览 (任务计划-附件预览全量对齐-2026-12-22 §3.1 P8/P13):
// R1 上传弹窗暂存行按 previewLink/downloadLink 出双钮 (预览排前), 移除钮照旧;
// R2 结算单材料行可预览文件出双钮, 详情页脚「下载全部发票」保留并吃 downloadLink;
// R3 mock 轨上传 path 空 → 暂存行不渲染预览/下载死链;
// R4 材料含 zip/txt → 不出预览, 仅下载。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => { vi.stubEnv('VITE_API_DOMAINS', 'mock') })
const uploadMock = vi.hoisted(() => vi.fn())
vi.mock('@/data/attach', async (importOriginal) => {
  const mod = await importOriginal<typeof import('@/data/attach')>()
  return { ...mod, uploadAttach: (on: boolean, biz: unknown, f: File) => uploadMock(on, biz, f) }
})
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { flushPromises } from './helpers/flushPromises'
import PortalSettle from '../portal/src/views/settle/index.vue'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import type { SettleBill } from '@/data/settles'
import { downloadLink, previewLink } from '@/biz/preview'
import { fileUrl, previewUrl } from '@/utils/file'
import { saveSession } from '../portal/src/session'

const SID = 'S-0002'
const SESSION = { user: 's0002', name: '测试供应商', sid: SID }
const APPLY_BACKUP = [...SETTLE_APPLIES.map((a) => ({ ...a }))]
const BILL_BACKUP = [...SETTLE_BILLS.map((b) => ({ ...b }))]

beforeEach(() => {
  saveSession(SESSION)
  uploadMock.mockReset()
})
afterEach(() => {
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...APPLY_BACKUP.map((a) => ({ ...a })))
  SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...BILL_BACKUP.map((b) => ({ ...b })))
  document.body.innerHTML = ''
})

async function mount(): Promise<{ app: App, el: HTMLDivElement }> {
  const app = createApp(PortalSettle as never)
  app.use(createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }] }))
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  await nextTick()
  return { app, el }
}
function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
}

async function settle(): Promise<void> {
  await flushPromises()
  await nextTick()
  await nextTick()
}

async function toBillTab(el: HTMLElement): Promise<void> {
  const tab = [...el.querySelectorAll('button,[role="tab"],span')].find((n) => (n.textContent ?? '').trim() === '结算单')
  expect(tab, '结算单页签在').toBeTruthy()
  ;(tab as HTMLElement).click()
  await settle()
}

function btnByText(el: HTMLElement, t: string): HTMLButtonElement {
  const b = [...el.querySelectorAll('button')].find((x) => (x.textContent ?? '').trim() === t)
  expect(b, `按钮「${t}」在`).toBeTruthy()
  return b as HTMLButtonElement
}

function billRow(id: string, state: string, patch: Record<string, unknown> = {}): SettleBill {
  return {
    id, sup: SID, supplierName: '测试供应商', payer: '镇江嘉创',
    month: '2026-10', payMonth: '2026-11', amount: 100, bonus: 0, state, mid: 0, end: 100,
    bank: '工商银行', acct: '62220', applies: [], released: [], genAt: '2026-11-01 10:00', genBy: '测试供应商',
    batchNote: '', payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '',
    periods: ['2026-10'], supplement: false, ver: 2, rejectNote: '',
    stampFiles: [], invFiles: [], logs: [], rounds: [], ...patch,
  } as unknown as SettleBill
}

function billFile(id: string, name: string, path: string): Record<string, unknown> {
  return { id, name, size: 2048, type: 'application/octet-stream', at: '2026-11-01 10:00', by: '测试供应商', path }
}

/** 上传弹窗里挑文件 (走 onFiles → uploadAttach 桩) */
async function pickUpload(el: HTMLElement, which: 'stamp' | 'inv', name: string): Promise<void> {
  const input = el.querySelector(`#portal-${which}-input`) as HTMLInputElement
  expect(input, `上传输入框 ${which} 在`).toBeTruthy()
  Object.defineProperty(input, 'files', { value: [new File(['x'], name, { type: 'application/pdf' })], configurable: true })
  input.dispatchEvent(new Event('change'))
  await settle()
}

/** 文件名所在行 = 含该文件名文本节点的那层 div (暂存行与材料行同构) */
function fileRow(el: HTMLElement, name: string): HTMLElement {
  const w = document.createTreeWalker(el, NodeFilter.SHOW_TEXT)
  let n: Node | null
  while ((n = w.nextNode())) {
    if ((n.nodeValue ?? '').includes(name)) {
      const host = n.parentElement?.closest('div')
      if (host) return host as HTMLElement
    }
  }
  throw new Error(`找不到含「${name}」的文件行`)
}
const linkOf = (row: HTMLElement): { text: string, href: string }[] =>
  [...row.querySelectorAll('a')].map((a) => ({ text: (a.textContent ?? '').trim(), href: a.getAttribute('href') ?? '' }))

describe('R1/R3 上传弹窗暂存行双钮', () => {
  it('R1 有 path 的 pdf 出「预览」+「下载」(预览在前), 移除钮照旧; 发票行同规', async () => {
    uploadMock.mockImplementation(async (_on: boolean, _biz: unknown, f: File) => ({
      name: f.name, size: f.size, type: f.type, path: `settle/202612/${f.name}`,
    }))
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length, billRow('SB-2610-S901', '待上传材料'))
    const m = await mount()
    await toBillTab(m.el)
    btnByText(m.el, '上传材料并确认').click()
    await settle()

    await pickUpload(m.el, 'stamp', '盖章件.pdf')
    await pickUpload(m.el, 'inv', '发票.pdf')

    const stamp = linkOf(fileRow(m.el, '盖章件.pdf'))
    expect(stamp).toEqual([
      { text: '预览', href: previewUrl('settle/202612/盖章件.pdf') },
      { text: '下载', href: fileUrl('settle/202612/盖章件.pdf') },
    ])
    expect(stamp[1]!.href).toBe(downloadLink({ name: '盖章件.pdf', path: 'settle/202612/盖章件.pdf' }))
    const inv = linkOf(fileRow(m.el, '发票.pdf'))
    expect(inv.map((l) => l.text)).toEqual(['预览', '下载'])
    // 新标签打开
    for (const l of fileRow(m.el, '盖章件.pdf').querySelectorAll('a')) {
      expect(l.getAttribute('target')).toBe('_blank')
      expect(l.getAttribute('rel')).toBe('noopener')
    }

    // 移除钮照旧: 点掉后该行消失
    const row = fileRow(m.el, '盖章件.pdf')
    row.querySelector('button')!.click()
    await settle()
    expect(m.el.textContent).not.toContain('盖章件.pdf')
    teardown(m)
  })

  it('R3 mock 轨上传 path 空 → 不渲染预览/下载死链, 移除钮照旧', async () => {
    uploadMock.mockImplementation(async (_on: boolean, _biz: unknown, f: File) => ({
      name: f.name, size: f.size, type: f.type, path: '',
    }))
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length, billRow('SB-2610-S901', '待上传材料'))
    const m = await mount()
    await toBillTab(m.el)
    btnByText(m.el, '上传材料并确认').click()
    await settle()
    await pickUpload(m.el, 'stamp', '盖章件.pdf')

    const row = fileRow(m.el, '盖章件.pdf')
    expect(linkOf(row)).toEqual([])
    expect(row.querySelector('a')).toBeNull()
    row.querySelector('button')!.click()
    await settle()
    expect(m.el.textContent).not.toContain('盖章件.pdf')
    teardown(m)
  })
})

describe('R2/R4 结算单材料行与批量下载', () => {
  it('R2 材料行可预览文件出「预览」+「下载」; 详情页脚「下载全部发票」保留且吃 downloadLink', async () => {
    const pdf = billFile('inv-1', '发票.pdf', 'settle/inv/a.pdf')
    const stamp = billFile('stamp-1', '盖章件.pdf', 'settle/stamp/s.pdf')
    const empty = billFile('inv-2', '无实体.pdf', '')
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length, billRow('SB-2610-S901', '待付款', {
      stampFiles: [stamp], invFiles: [pdf, empty],
    }))
    const openMock = vi.fn()
    vi.stubGlobal('open', openMock)
    const m = await mount()
    await toBillTab(m.el)

    const material = linkOf(fileRow(m.el, '发票.pdf'))
    expect(material).toEqual([
      { text: '预览', href: previewLink({ name: '发票.pdf', path: 'settle/inv/a.pdf' }) },
      { text: '下载', href: downloadLink({ name: '发票.pdf', path: 'settle/inv/a.pdf' }) },
    ])
    expect(material[0]!.href).toBe(previewUrl('settle/inv/a.pdf'))
    expect(material[1]!.href).toBe(fileUrl('settle/inv/a.pdf'))
    expect(linkOf(fileRow(m.el, '盖章件.pdf')).map((l) => l.text)).toEqual(['预览', '下载'])
    // 空 path 材料行无链接
    expect(linkOf(fileRow(m.el, '无实体.pdf'))).toEqual([])

    // 详情页脚「下载全部发票」: 有实体的发票逐张 downloadLink, 无实体不打开
    btnByText(m.el, '详情').click()
    await settle()
    btnByText(m.el, '下载全部发票').click()
    await settle()
    expect(openMock).toHaveBeenCalledTimes(1)
    expect(openMock.mock.calls[0]![0]).toBe(downloadLink({ name: '发票.pdf', path: 'settle/inv/a.pdf' }))
    vi.unstubAllGlobals()
    teardown(m)
  })

  it('R4 材料含 zip/txt → 不出预览, 仅下载', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length, billRow('SB-2610-S901', '待付款', {
      stampFiles: [billFile('stamp-1', '附件包.zip', 'settle/stamp/a.zip'), billFile('stamp-2', '说明.txt', 'settle/stamp/b.txt')],
    }))
    const m = await mount()
    await toBillTab(m.el)
    for (const [name, path] of [['附件包.zip', 'settle/stamp/a.zip'], ['说明.txt', 'settle/stamp/b.txt']] as const) {
      expect(previewLink({ name, path })).toBe('')
      const links = linkOf(fileRow(m.el, name))
      expect(links).toEqual([{ text: '下载', href: fileUrl(path) }])
    }
    teardown(m)
  })
})
