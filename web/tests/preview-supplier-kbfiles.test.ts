// @vitest-environment jsdom
// 附件预览全量对齐 · 供应商与资料旧页 (任务计划-附件预览全量对齐-2026-12-22 §3.1 P7/U1–U5):
// U1 供应商附件全入口: supplier 六组+完税凭证、ProfileTab 基地、ChangeDrawer 草稿含 pdf/zip/空 path
//    → 有 path 可预览显「预览」+「下载」(预览在前); zip 仅下载; 空 path 无钮
// U2 旧 /kbfiles: 行多附件含 pdf/zip/docx + 无 path 历史行 → 可预览文件显预览动作排在打包下载前;
//    打包下载保留; 无 path 无死钮
// U3 KbFileFormDrawer 待保存列表: pdf 双钮; zip 仅下载; 空 path 无钮; 移除照旧
// U4 历史无 path: 供应商/资料历史元数据行 → 不出预览不动死按钮
// U5 不可预览行: zip/txt → 不出预览仅下载
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import type { Router } from 'vue-router'
import { createPinia } from 'pinia'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

vi.mock('@/data/approval', async (importOriginal) => {
  const mod = await importOriginal<Record<string, unknown>>()
  return { ...mod, loadApprovalUsers: vi.fn(async () => {}) }
})

import SupplierView from '@/views/supplier/index.vue'
import SupplierProfileTab from '@/components/SupplierProfileTab.vue'
import SupplierChangeDrawer from '@/components/SupplierChangeDrawer.vue'
import KbFilesPage from '@/views/kbfiles/index.vue'
import KbFileFormDrawer from '@/views/kbfiles/KbFileFormDrawer.vue'
import { SUPPLIERS, type Supplier, type SupplierFile } from '@/data/suppliers'
import { KBFILES, rowToKbFile } from '@/data/kbfiles'
import { vOaTip } from '@/components/oaTip'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const SESSION_KEY = 'oa-copy.session'

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
  await nextTick()
}

const hosts: Array<{ app: App, el: HTMLDivElement }> = []
function track(app: App, el: HTMLDivElement): void {
  hosts.push({ app, el })
}

async function makeRouter(path: string): Promise<Router> {
  const Blank = { template: '<div />' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: Blank },
      { path: '/suppliers', component: Blank },
      { path: '/portal', component: Blank },
      { path: '/supplier/:id', component: Blank },
      { path: '/kbfiles', component: Blank },
    ],
  })
  await router.push(path)
  await router.isReady()
  return router
}

async function mountComp(
  comp: unknown,
  props: Record<string, unknown>,
  opts: { router?: Router, pinia?: boolean } = {},
): Promise<HTMLDivElement> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(comp as never, props)
  if (opts.router) app.use(opts.router)
  if (opts.pinia) app.use(createPinia())
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  track(app, el)
  await tick()
  return el
}

/** 文件行: 找到含文件名的 span 后取其 flex 行容器 */
function rowFor(root: ParentNode, text: string): HTMLElement {
  const span = [...root.querySelectorAll('span')].find((s) => (s.textContent ?? '').includes(text))
  const row = span?.closest('div.flex')
  if (!row) throw new Error(`找不到文件行「${text}」`)
  return row as HTMLElement
}

function linkLabels(row: ParentNode): string[] {
  return [...row.querySelectorAll('a')].map((a) => a.textContent?.trim() ?? '')
}

function links(row: ParentNode): HTMLAnchorElement[] {
  return [...row.querySelectorAll('a')]
}

function trFor(root: ParentNode, text: string): HTMLTableRowElement {
  const tr = [...root.querySelectorAll<HTMLTableRowElement>('tr')].find((r) => (r.textContent ?? '').includes(text))
  if (!tr) throw new Error(`找不到表格行「${text}」`)
  return tr
}

function btnLabels(row: ParentNode): string[] {
  return [...row.querySelectorAll<HTMLButtonElement>('button[aria-label]')].map((b) => b.getAttribute('aria-label') ?? '')
}

async function clickTab(el: HTMLElement, label: string): Promise<void> {
  const btn = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === label)
  if (!btn) throw new Error(`找不到页签「${label}」`)
  btn.click()
  await tick()
}

const pdf = (name: string, path: string): SupplierFile => ({ name, size: 12, path })
const zip = (name: string, path: string): SupplierFile => ({ name, size: 24, path })
const history = (name: string): SupplierFile => ({ name, size: 1 })

let savedSupplierFiles: Record<string, SupplierFile[]> = {}
const FILE_KEYS = ['bases', 'licenseFiles', 'legalIdFrontFiles', 'legalIdBackFiles', 'creditFiles', 'otherFiles', 'taxFiles'] as const

beforeEach(() => {
  document.body.innerHTML = ''
  localStorage.clear()
  savedSupplierFiles = {}
  KBFILES.splice(0, KBFILES.length)
})

afterEach(() => {
  for (const { app, el } of hosts.splice(0)) {
    app.unmount()
    el.remove()
  }
  const sup = SUPPLIERS.find((s) => s.id === 'S-0001')
  if (sup) {
    for (const k of FILE_KEYS) {
      const saved = savedSupplierFiles[k]
      if (saved) sup[k] = saved
    }
  }
  KBFILES.splice(0, KBFILES.length)
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
  vi.unstubAllGlobals()
})

describe('U1 供应商附件全入口双钮', () => {
  it('supplier 六组: pdf 预览+下载 (预览在前) / zip 仅下载 / 空 path 无钮; 完税凭证行钮同一判据', async () => {
    const sup = SUPPLIERS.find((s) => s.id === 'S-0001')!
    for (const k of FILE_KEYS) savedSupplierFiles[k] = [...sup[k]]
    sup.licenseFiles = [pdf('执照-预览.pdf', 'supplier/202612/license.pdf'), zip('执照-压缩包.zip', 'supplier/202612/license.zip'), history('执照-历史.pdf')]
    sup.legalIdFrontFiles = [pdf('人像面-预览.pdf', 'supplier/202612/front.pdf')]
    sup.legalIdBackFiles = [pdf('国徽面-预览.pdf', 'supplier/202612/back.pdf')]
    sup.creditFiles = [pdf('信用-预览.pdf', 'supplier/202612/credit.pdf')]
    sup.bases = [pdf('基地-预览.jpg', 'supplier/202612/base.jpg')]
    sup.otherFiles = [pdf('其他-预览.docx', 'supplier/202612/other.docx')]
    sup.taxFiles = [pdf('完税-预览.pdf', 'supplier/202612/tax.pdf'), zip('完税-压缩包.zip', 'supplier/202612/tax.zip'), history('完税-历史.pdf')]

    const router = await makeRouter('/supplier/S-0001')
    const el = await mountComp(SupplierView, { id: 'S-0001', mode: 'supplier' }, { router, pinia: true })

    const opened: Array<[string, string | undefined]> = []
    vi.stubGlobal('open', (url: string, target?: string) => { opened.push([url, target]); return null })

    await clickTab(el, '资质附件')
    // 六组各露出可预览件 → 预览+下载, 预览排前且新标签
    const LICENSE_PDF = rowFor(el, '执照-预览.pdf')
    expect(linkLabels(LICENSE_PDF)).toEqual(['预览', '下载'])
    const [pv, dl] = links(LICENSE_PDF)
    expect(pv!.getAttribute('href')).toBe('/api/file/preview?path=supplier%2F202612%2Flicense.pdf')
    expect(dl!.getAttribute('href')).toBe('/api/file/download?path=supplier%2F202612%2Flicense.pdf')
    expect(pv!.compareDocumentPosition(dl!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    for (const a of [pv!, dl!]) {
      expect(a.getAttribute('target')).toBe('_blank')
      expect(a.getAttribute('rel')).toBe('noopener')
    }
    for (const name of ['人像面-预览.pdf', '国徽面-预览.pdf', '信用-预览.pdf', '基地-预览.jpg', '其他-预览.docx']) {
      expect(linkLabels(rowFor(el, name)), name).toEqual(['预览', '下载'])
    }
    // U5 不可预览 (zip) 仅下载 (无预览); U4 历史无 path 无钮
    expect(linkLabels(rowFor(el, '执照-压缩包.zip'))).toEqual(['下载'])
    expect(linkLabels(rowFor(el, '执照-历史.pdf'))).toEqual([])
    expect(rowFor(el, '执照-历史.pdf').querySelectorAll('a')).toHaveLength(0)

    // 完税凭证 OaTable 行钮: 预览+下载 / 仅下载 / 无钮
    await clickTab(el, '完税凭证')
    const taxPdf = trFor(el, '完税-预览.pdf')
    expect(btnLabels(taxPdf)).toEqual(['预览', '下载'])
    expect(btnLabels(trFor(el, '完税-压缩包.zip'))).toEqual(['下载'])
    expect(btnLabels(trFor(el, '完税-历史.pdf'))).toEqual([])

    // 点行钮走 previewLink/downloadLink (新窗)
    const taxPv = [...taxPdf.querySelectorAll<HTMLButtonElement>('button[aria-label]')].find((b) => b.getAttribute('aria-label') === '预览')!
    const taxDl = [...taxPdf.querySelectorAll<HTMLButtonElement>('button[aria-label]')].find((b) => b.getAttribute('aria-label') === '下载')!
    taxPv.click()
    taxDl.click()
    await tick()
    expect(opened).toEqual([
      ['/api/file/preview?path=supplier%2F202612%2Ftax.pdf', '_blank'],
      ['/api/file/download?path=supplier%2F202612%2Ftax.pdf', '_blank'],
    ])
  })

  it('SupplierProfileTab 基地展示文件行: pdf 双钮 / zip 仅下载 / 空 path 无钮', async () => {
    const base = SUPPLIERS.find((s) => s.id === 'S-0001')!
    const rec: Supplier = {
      ...base,
      bases: [pdf('基地-1.pdf', 'supplier/202612/base1.pdf'), zip('基地-2.zip', 'supplier/202612/base2.zip'), history('基地-历史.jpg')],
    }
    const el = await mountComp(SupplierProfileTab, { rec })
    const row1 = rowFor(el, '基地-1.pdf')
    expect(linkLabels(row1)).toEqual(['预览', '下载'])
    const [pv, dl] = links(row1)
    expect(pv!.getAttribute('href')).toBe('/api/file/preview?path=supplier%2F202612%2Fbase1.pdf')
    expect(dl!.getAttribute('href')).toBe('/api/file/download?path=supplier%2F202612%2Fbase1.pdf')
    expect(pv!.compareDocumentPosition(dl!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(pv!.getAttribute('target')).toBe('_blank')
    expect(linkLabels(rowFor(el, '基地-2.zip'))).toEqual(['下载'])
    const hist = rowFor(el, '基地-历史.jpg')
    expect(linkLabels(hist)).toEqual([])
    expect(hist.querySelectorAll('a')).toHaveLength(0)
  })

  it('SupplierChangeDrawer 草稿附件: pdf 双钮 / zip 仅下载 / 空 path 无钮; 移除钮照旧', async () => {
    const base = SUPPLIERS.find((s) => s.id === 'S-0001')!
    const rec: Supplier = {
      ...base,
      licenseFiles: [pdf('草稿-预览.pdf', 'supplier/202612/draft.pdf'), zip('草稿-包.zip', 'supplier/202612/draft.zip'), history('草稿-历史.doc')],
    }
    const el = await mountComp(SupplierChangeDrawer, { s: rec, forSupplier: true }, { pinia: true })
    const pvRow = rowFor(el, '草稿-预览.pdf')
    expect(linkLabels(pvRow)).toEqual(['预览', '下载'])
    const [pv, dl] = links(pvRow)
    expect(pv!.getAttribute('href')).toBe('/api/file/preview?path=supplier%2F202612%2Fdraft.pdf')
    expect(dl!.getAttribute('href')).toBe('/api/file/download?path=supplier%2F202612%2Fdraft.pdf')
    expect(linkLabels(rowFor(el, '草稿-包.zip'))).toEqual(['下载'])
    const hist = rowFor(el, '草稿-历史.doc')
    expect(linkLabels(hist)).toEqual([])
    expect(hist.querySelectorAll('a')).toHaveLength(0)

    // 移除钮照旧: 点 X 摘掉该行
    const removeBtn = pvRow.querySelector<HTMLButtonElement>('button')
    expect(removeBtn).toBeTruthy()
    removeBtn!.click()
    await tick()
    expect([...el.querySelectorAll('span')].some((s) => (s.textContent ?? '').includes('草稿-预览.pdf'))).toBe(false)
  })
})

describe('U2 旧 /kbfiles 公司资料页预览+打包下载', () => {
  function seedKbfiles(): void {
    KBFILES.push(
      rowToKbFile({
        id: '9301', title: '多附件资料', cat: '制度模板', note: '',
        files: [
          { path: 'kbfile/202612/a.pdf', name: '制度.pdf', size: 1024, type: 'application/pdf' },
          { path: 'kbfile/202612/b.zip', name: '附件包.zip', size: 2048, type: 'application/zip' },
          { path: 'kbfile/202612/c.docx', name: '补充.docx', size: 512, type: 'application/msword' },
          { path: 'kbfile/202612/d.txt', name: '说明.txt', size: 64, type: 'text/plain' },
          { path: '', name: '历史原件.pdf', size: 32, type: 'application/pdf' },
        ],
        createdBy: '62', createdAt: '2026-12-22 10:00:00', updatedAt: '2026-12-22 10:00:00',
      }),
      rowToKbFile({
        id: '9302', title: '单附件资料', cat: '制度模板', note: '',
        files: [{ path: 'kbfile/202612/only.pdf', name: '单件.pdf', size: 100, type: 'application/pdf' }],
        createdBy: '62', createdAt: '2026-12-22 09:00:00', updatedAt: '2026-12-22 09:00:00',
      }),
      rowToKbFile({
        id: '9303', title: '历史无实体资料', cat: '制度模板', note: '',
        files: [{ path: '', name: '旧档.pdf', size: 1, type: 'application/pdf' }],
        createdBy: '62', createdAt: '2026-12-22 08:00:00', updatedAt: '2026-12-22 08:00:00',
      }),
    )
  }

  it('多附件行: 可预览 pdf/docx 各出预览排在打包下载前; zip/txt/空 path 不出预览; 打包下载保留', async () => {
    localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '资料管理员', id: '62', can: [] }))
    seedKbfiles()
    const router = await makeRouter('/kbfiles')
    const el = await mountComp(KbFilesPage, {}, { router, pinia: true })

    const opened: Array<[string, string | undefined]> = []
    vi.stubGlobal('open', (url: string, target?: string) => { opened.push([url, target]); return null })

    const multi = trFor(el, '多附件资料')
    // 工单 01 起常驻前 2 钮: 预览 pdf、预览 docx (打包下载、复制链接收进「更多操作」)
    expect(btnLabels(multi)).toEqual(['预览 制度.pdf', '预览 补充.docx', '更多操作'])
    // 打开「更多」: 打包下载与复制链接保留, 且没有 zip/txt/空 path 的预览动作
    multi.querySelector<HTMLButtonElement>('button[aria-label="更多操作"]')!.click()
    await tick()
    const menuItems = [...multi.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')].map((b) => b.textContent?.trim())
    expect(menuItems).toEqual(['打包下载(4)', '复制链接'])

    // 预览点按走 previewLink (新窗)
    for (const label of ['预览 制度.pdf', '预览 补充.docx']) {
      multi.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`)!.click()
    }
    await tick()
    expect(opened).toEqual([
      ['/api/file/preview?path=kbfile%2F202612%2Fa.pdf', '_blank'],
      ['/api/file/preview?path=kbfile%2F202612%2Fc.docx', '_blank'],
    ])
  })

  it('单附件行: 预览排在下载附件前 (DOM 顺序); 下载附件钮保留', async () => {
    localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '资料管理员', id: '62', can: [] }))
    seedKbfiles()
    const router = await makeRouter('/kbfiles')
    const el = await mountComp(KbFilesPage, {}, { router, pinia: true })
    const single = trFor(el, '单附件资料')
    expect(btnLabels(single)).toEqual(['预览', '下载附件', '更多操作'])
    const pv = single.querySelector<HTMLButtonElement>('button[aria-label="预览"]')!
    const dl = single.querySelector<HTMLButtonElement>('button[aria-label="下载附件"]')!
    expect(pv.compareDocumentPosition(dl) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  it('管理员行: 编辑/分配/删除不把预览挤进「更多」', async () => {
    localStorage.setItem(SESSION_KEY, JSON.stringify({
      user: 'kasim', name: '管理员', role: '管理员', id: '1',
      can: ['kbfile.upload', 'kbfile.deleteAny'],
    }))
    seedKbfiles()
    const router = await makeRouter('/kbfiles')
    const el = await mountComp(KbFilesPage, {}, { router, pinia: true })
    const single = trFor(el, '单附件资料')
    expect(btnLabels(single)).toEqual(['预览', '下载附件', '更多操作'])
  })

  it('U4 历史无 path 行: 不出预览也不出死下载钮 (只剩基础动作)', async () => {
    localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '资料管理员', id: '62', can: [] }))
    seedKbfiles()
    const router = await makeRouter('/kbfiles')
    const el = await mountComp(KbFilesPage, {}, { router, pinia: true })
    const hist = trFor(el, '历史无实体资料')
    expect(btnLabels(hist)).toEqual(['复制链接'])
    expect(btnsText(hist)).not.toContain('打包下载')
  })
})

function btnsText(row: ParentNode): string {
  return [...row.querySelectorAll('button')].map((b) => `${b.getAttribute('aria-label') ?? ''}${b.textContent ?? ''}`).join(' ')
}

describe('U3 KbFileFormDrawer 待保存附件列表双钮', () => {
  beforeEach(() => {
    KBFILES.push(rowToKbFile({
      id: '9401', title: '待保存资料', cat: '制度模板', note: '',
      files: [
        { path: 'kbfile/202612/p.pdf', name: '待存.pdf', size: 100, type: 'application/pdf' },
        { path: 'kbfile/202612/p.zip', name: '待存.zip', size: 200, type: 'application/zip' },
        { path: '', name: '待存-空.pdf', size: 10, type: 'application/pdf' },
      ],
      createdBy: '62', createdAt: '2026-12-22 10:00:00', updatedAt: '2026-12-22 10:00:00',
    }))
  })

  async function mountForm(editId: string): Promise<HTMLDivElement> {
    const open = ref(false)
    const Root = defineComponent({
      setup: () => () => h(KbFileFormDrawer, {
        open: open.value,
        editId,
        'onUpdate:open': (v: boolean) => { open.value = v },
      }),
    })
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(Root)
    app.use(createPinia())
    app.directive('oa-tip', vOaTip)
    app.mount(el)
    track(app, el)
    open.value = true
    await tick()
    return el
  }

  it('pdf 双钮 (预览在前) / zip 仅下载 / 空 path 无钮; 移除钮照旧', async () => {
    const el = await mountForm('9401')
    const pdfRow = rowFor(el, '待存.pdf')
    expect(linkLabels(pdfRow)).toEqual(['预览', '下载'])
    const [pv, dl] = links(pdfRow)
    expect(pv!.getAttribute('href')).toBe('/api/file/preview?path=kbfile%2F202612%2Fp.pdf')
    expect(dl!.getAttribute('href')).toBe('/api/file/download?path=kbfile%2F202612%2Fp.pdf')
    expect(pv!.compareDocumentPosition(dl!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(pv!.getAttribute('target')).toBe('_blank')
    expect(linkLabels(rowFor(el, '待存.zip'))).toEqual(['下载'])
    const emptyRow = rowFor(el, '待存-空.pdf')
    expect(linkLabels(emptyRow)).toEqual([])
    expect(emptyRow.querySelectorAll('a')).toHaveLength(0)

    // 移除照旧: 移除钮仍在, 点掉一行
    const removeBtn = emptyRow.querySelector<HTMLButtonElement>('button')
    expect(removeBtn).toBeTruthy()
    removeBtn!.click()
    await tick()
    expect([...el.querySelectorAll('span')].some((s) => (s.textContent ?? '').includes('待存-空.pdf'))).toBe(false)
    // 保存钮仍在
    expect([...el.querySelectorAll('button')].some((b) => b.textContent?.includes('保存'))).toBe(true)
  })
})
