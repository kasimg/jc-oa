// @vitest-environment jsdom
// 公司资料树行级预览钮 (任务计划-统一文件预览-2026-12-22 §3.1 W5–W6):
// W5 可预览文件 (pdf/docx/pptx) 显 eye 预览钮排「下载」前, 点击新标签 previewUrl; zip/txt/无 path 不显;
//    下载/删除照旧;
// W6 操作列宽随钮数调整 (可删行 3 钮 / 不可删行 2 钮), 不挤破表格。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(async () => ({ code: 'OK', message: 'ok', data: { rows: null } })),
  post: vi.fn(),
  patch: vi.fn(),
  upload: vi.fn(),
  fetchBlob: vi.fn(),
  http: vi.fn(),
  setUnauthorizedHandler: vi.fn(),
  ApiError: class ApiError extends Error {},
}))

import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import KbFileTreePage from '@/views/kbfiletree/index.vue'
import { KBFILETREE, rowToKbDir } from '@/data/kbfiletree'
import { OA_TIP_DELAY, vOaTip } from '@/components/oaTip'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const SESSION_KEY = 'oa-copy.session'

const hosts: Array<{ app: App, el: HTMLDivElement }> = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function login(can: string[]): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '资料管理员', id: '62', can }))
}

function file(id: string, name: string, path: string, createdBy = '99'): Record<string, unknown> {
  return {
    id, name, path, size: 2048, type: 'application/octet-stream',
    createdBy, createdByName: createdBy === '62' ? '白慧娟' : '李四', createdAt: '2026-12-22 09:30:00',
  }
}

function serveTree(): void {
  KBFILETREE.splice(0, KBFILETREE.length, rowToKbDir({
    id: '501', parentId: null, name: '规章制度', createdBy: '7', createdByName: '张三',
    hasPassword: false, locked: false,
    files: [
      file('9001', '制度.pdf', 'kbfile/202612/a_制度.pdf', '99'),
      file('9002', '报告.docx', 'kbfile/202612/b_报告.docx', '62'),
      file('9003', '汇报.pptx', 'kbfile/202612/c_汇报.pptx', '62'),
      file('9004', '归档.zip', 'kbfile/202612/d_归档.zip', '62'),
      file('9005', '备注.txt', 'kbfile/202612/e_备注.txt', '62'),
      file('9006', '坏值.pdf', '', '62'),
    ],
  }))
}

async function mountPage(): Promise<HTMLDivElement> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/kbfiletree', component: { template: '<div />' } }],
  })
  await router.push('/kbfiletree')
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(KbFileTreePage)
  app.use(createPinia())
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  hosts.push({ app, el })
  await tick()
  // 选中目录 → 右侧文件列表出当前目录 files
  const dirBtn = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '规章制度')
  if (!dirBtn) throw new Error('找不到目录「规章制度」')
  dirBtn.click()
  await tick()
  return el
}

function rowOf(el: HTMLElement, name: string): HTMLTableRowElement {
  const tr = [...el.querySelectorAll<HTMLTableRowElement>('tbody tr')].find((r) => (r.textContent ?? '').includes(name))
  if (!tr) throw new Error(`找不到文件行「${name}」`)
  return tr
}

function btnOf(row: Element, label: string): HTMLButtonElement | null {
  return row.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`)
}

/** 操作列按钮词面序 (aria-label 即动作名) */
function actLabels(row: Element): (string | null)[] {
  return [...row.querySelectorAll<HTMLButtonElement>('button')].map((b) => b.getAttribute('aria-label'))
}

function tipOf(el: HTMLElement): string {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  el.dispatchEvent(new MouseEvent('mouseenter'))
  vi.advanceTimersByTime(OA_TIP_DELAY + 1)
  const text = document.querySelector('.oa-tip')?.textContent ?? ''
  el.dispatchEvent(new MouseEvent('mouseleave'))
  vi.useRealTimers()
  return text
}

beforeEach(() => {
  document.body.innerHTML = ''
  serveTree()
  vi.stubGlobal('scrollTo', () => undefined)
})

afterEach(() => {
  for (const { app, el } of hosts.splice(0)) {
    app.unmount()
    el.remove()
  }
  KBFILETREE.splice(0, KBFILETREE.length)
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
  vi.unstubAllGlobals()
})

describe('W5 资料树预览钮', () => {
  it('pdf/docx/pptx 显 eye 预览钮排「下载」前, 点击新标签打开 previewUrl', async () => {
    login(['kbfile.upload'])
    const opened: Array<[string, string | undefined]> = []
    vi.stubGlobal('open', (url: string, target?: string) => { opened.push([url, target]); return null })
    const el = await mountPage()

    for (const name of ['制度.pdf', '报告.docx', '汇报.pptx']) {
      const row = rowOf(el, name)
      expect(actLabels(row).slice(0, 2), name).toEqual(['预览', '下载'])
    }
    // 预览钮在下载钮前 (DOM 序), 悬浮文案 = 预览文件
    const pdfRow = rowOf(el, '制度.pdf')
    const pvBtn = btnOf(pdfRow, '预览')!
    const dlBtn = btnOf(pdfRow, '下载')!
    expect(pvBtn.compareDocumentPosition(dlBtn) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(tipOf(pvBtn)).toBe('预览文件')

    btnOf(rowOf(el, '制度.pdf'), '预览')!.click()
    btnOf(rowOf(el, '报告.docx'), '预览')!.click()
    btnOf(rowOf(el, '汇报.pptx'), '预览')!.click()
    await tick()
    expect(opened).toEqual([
      ['/api/file/preview?path=kbfile%2F202612%2Fa_%E5%88%B6%E5%BA%A6.pdf', '_blank'],
      ['/api/file/preview?path=kbfile%2F202612%2Fb_%E6%8A%A5%E5%91%8A.docx', '_blank'],
      ['/api/file/preview?path=kbfile%2F202612%2Fc_%E6%B1%87%E6%8A%A5.pptx', '_blank'],
    ])
  })

  it('zip/txt/无 path 不显预览钮; 下载/删除照旧 (无 path 下载置灰, 删除弹确认框)', async () => {
    login(['kbfile.upload'])
    const el = await mountPage()

    expect(btnOf(rowOf(el, '归档.zip'), '预览')).toBeNull()
    expect(btnOf(rowOf(el, '备注.txt'), '预览')).toBeNull()
    expect(btnOf(rowOf(el, '坏值.pdf'), '预览')).toBeNull()
    // 不可预览行只剩下载 (+ 可删行的删除)
    expect(actLabels(rowOf(el, '归档.zip'))).toEqual(['下载', '删除'])
    // 无 path 行下载钮置灰照旧 + 下载钮仍在
    const badRow = rowOf(el, '坏值.pdf')
    expect(btnOf(badRow, '下载')!.disabled).toBe(true)
    expect(actLabels(badRow)).toEqual(['下载', '删除'])

    // 删除照旧: 工单 01 起第 3 项收进「更多操作」, 展开后点删除弹「删除文件」确认框
    btnOf(rowOf(el, '报告.docx'), '更多操作')!.click()
    await tick()
    const delItem = [...document.body.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')].find((b) => b.textContent?.trim() === '删除')
    expect(delItem).toBeTruthy()
    delItem!.click()
    await tick()
    expect(el.textContent).toContain('删除文件')
    expect(el.textContent).toContain('将删除文件「报告.docx」')
  })
})

describe('W6 资料树操作列宽度', () => {
  it('可删行 3 钮 / 无权删行 2 钮, 操作列宽随钮数调整且不挤破表格', async () => {
    login(['kbfile.upload']) // 无 deleteAny: 仅本人行 (createdBy=62) 可删
    const el = await mountPage()

    const ownRow = rowOf(el, '报告.docx')
    const otherRow = rowOf(el, '制度.pdf')
    expect(actLabels(ownRow)).toEqual(['预览', '下载', '更多操作'])
    expect(actLabels(otherRow)).toEqual(['预览', '下载'])

    // 操作列表头定宽 ≥ 3 钮一行 (28px×3 + gap 1.5×2 + 格内距 14×2 = 124px), 旧 100px 不够
    const actsTh = [...el.querySelectorAll<HTMLTableCellElement>('thead th')].find((th) => th.textContent?.trim() === '操作')
    if (!actsTh) throw new Error('找不到操作列表头')
    const widthCls = [...actsTh.classList].find((c) => /^w-\[\d+px\]$/.test(c))
    if (!widthCls) throw new Error('操作列未声明像素定宽')
    const width = Number(widthCls.match(/\d+/)![0])
    expect(width).toBeGreaterThanOrEqual(124)

    // 行内按钮同排不换行 (flex nowrap), 两行都不挤破: 所有操作钮在同一父层
    for (const row of [ownRow, otherRow]) {
      const wrap = btnOf(row, '下载')!.parentElement!
      expect(wrap.className).toContain('flex')
      expect(wrap.className).toContain('whitespace-nowrap')
      expect(btnOf(row, '预览')!.parentElement).toBe(wrap)
    }
  })
})
