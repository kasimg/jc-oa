// @vitest-environment jsdom
// 统一文件预览 · 前端单源 (任务计划-附件预览全量对齐-2026-12-22 §3.1 P1–P5):
// P1 previewLink/downloadLink 双钮单源: 可预览→previewUrl / 不可预览→仅 downloadLink / path 空→均空串 / url 反解 path;
// P2 AttachPicker / SettleDetailModal / personneldetail 挂载双钮: docx 预览+下载 (预览在前), zip 仅下载, 空 path 无钮;
// P3 AttachBox: url-only / url 反解 / path 直给 → 可预览双钮, 不可预览仅下载, url 空显演示档;
// P4 不可预览与空实体: zip/txt 无预览钮, zip 仅下载, 空 path 不渲染死链;
// P5 合同空 url: 无预览无下载, 演示档文案保留;
// W1 biz/preview.isPreviewable 13 种扩展名 (大小写不敏感) 全 true, zip/txt/无扩展名/a.pdf.txt 全 false。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const DETAIL = {
  rows: {
    employee: { id: 'E-T1', empName: '张三', workStatus: 2, workStatusText: '正式', departmentName: '标注部' },
    attachments: [
      { id: 'A1', bizType: 1, bizTypeText: '学历证明', fileName: '毕业证.docx', storedPath: 'personnel/E-T1/a1.docx', fileSize: 2048 },
      { id: 'A2', bizType: 1, bizTypeText: '身份证明', fileName: '档案包.zip', storedPath: 'personnel/E-T1/a2.zip', fileSize: 4096 },
      { id: 'A3', bizType: 1, bizTypeText: '其他材料', fileName: '无实体件.pdf', storedPath: '', fileSize: 1024 },
    ],
    contracts: [], educations: [], workExps: [], emergencies: [], families: [],
  },
}

vi.mock('@/api/http', () => ({
  get: vi.fn(async (url: string) => {
    if (url.startsWith('/personnel/employee/full-detail')) return { code: 'OK', message: 'ok', data: DETAIL }
    return { code: 'OK', message: 'ok', data: { rows: [], hiddenColumns: {} } }
  }),
  post: vi.fn(),
  patch: vi.fn(),
  upload: vi.fn(),
  fetchBlob: vi.fn(),
  http: vi.fn(),
  setUnauthorizedHandler: vi.fn(),
  ApiError: class ApiError extends Error {},
}))

import { createApp, defineComponent, h, KeepAlive, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import AttachPicker from '@/components/AttachPicker.vue'
import AttachBox from '@/components/AttachBox.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import PersonnelDetailPage from '@/views/personneldetail/index.vue'
import { downloadLink, isPreviewable, previewLink, PREVIEW_EXTS } from '@/biz/preview'
import type { AttachFile } from '@/biz/attach'
import type { SettleApply } from '@/data/settles'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'

function att(name: string, path = `settle/${name}`): AttachFile {
  return { id: `at-${name}`, name, size: 2048, type: 'application/octet-stream', path, at: '2026-12-22 10:00', by: '管理员' }
}

function applyWith(files: AttachFile[]): SettleApply {
  return {
    id: 'SA-T-002', at: '2026-12-22 10:00', pm: '沈枭雄', sup: 'S001', proj: 'PRJ-D101',
    month: '2026-12', payMonth: '2027-01', payer: '镇江嘉创', way: '月末全付',
    state: '待商务审批', ver: 1, note: '', lines: [], steps: [], attachments: files,
  } as unknown as SettleApply
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
  await nextTick()
}

const hosts: Array<{ app: App, el: HTMLDivElement }> = []
function mountWith(el: HTMLDivElement, app: App): void {
  document.body.appendChild(el)
  hosts.push({ app, el })
}

/** 链接词面序 (用户可见的「预览」「下载」) */
function linkTexts(root: ParentNode): string[] {
  return [...root.querySelectorAll('a')].map((l) => l.textContent?.trim() ?? '')
}

beforeEach(() => {
  document.body.innerHTML = ''
  vi.stubGlobal('scrollTo', () => undefined)
})
afterEach(() => {
  for (const { app, el } of hosts.splice(0)) {
    app.unmount()
    el.remove()
  }
  vi.unstubAllGlobals()
})

describe('W1 isPreviewable 格式单源', () => {
  it('13 种扩展名 (含大写/混合大小写) 全 true; zip/txt/无扩展名/a.pdf.txt 全 false', () => {
    expect(PREVIEW_EXTS).toEqual([
      'pdf', 'jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp',
      'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx',
    ])
    for (const n of [
      'a.pdf', 'b.jpg', 'c.jpeg', 'd.png', 'e.gif', 'f.webp', 'g.bmp',
      'h.doc', 'i.docx', 'j.xls', 'k.xlsx', 'l.ppt', 'm.pptx',
    ]) expect(isPreviewable(n), n).toBe(true)
    for (const n of ['n.PDF', 'o.Jpg', 'p.DOCX', 'q.Xlsx', 'r.Ppt']) expect(isPreviewable(n), n).toBe(true)
    for (const n of ['s.zip', 't.txt', '无扩展名', 'u.pdf.txt']) expect(isPreviewable(n), n).toBe(false)
  })
})

describe('P1 previewLink/downloadLink 双钮单源', () => {
  it('可预览 (docx/pdf/大写扩展名) → previewUrl 且下载同 path; zip/txt → previewLink 空串、downloadLink = fileUrl', () => {
    expect(previewLink({ name: '报价单.docx', path: 'settle/a.docx' })).toBe('/api/file/preview?path=settle%2Fa.docx')
    expect(downloadLink({ name: '报价单.docx', path: 'settle/a.docx' })).toBe('/api/file/download?path=settle%2Fa.docx')
    expect(previewLink({ name: '现场.JPG', path: 'settle/b.JPG' })).toBe('/api/file/preview?path=settle%2Fb.JPG')
    expect(previewLink({ name: '归档.zip', path: 'settle/c.zip' })).toBe('')
    expect(downloadLink({ name: '归档.zip', path: 'settle/c.zip' })).toBe('/api/file/download?path=settle%2Fc.zip')
    expect(previewLink({ name: '备注.txt', path: 'settle/d.txt' })).toBe('')
    expect(downloadLink({ name: '备注.txt', path: 'settle/d.txt' })).toBe('/api/file/download?path=settle%2Fd.txt')
  })

  it('path 空 (无实体件) + 无 url → 两者空串; 无扩展名仅下载', () => {
    expect(previewLink({ name: '报价单.docx', path: '' })).toBe('')
    expect(downloadLink({ name: '报价单.docx', path: '' })).toBe('')
    expect(previewLink({ name: '归档.zip', path: '' })).toBe('')
    expect(downloadLink({ name: '归档.zip', path: '' })).toBe('')
    expect(previewLink({ name: '无扩展名', path: 'settle/e' })).toBe('')
    expect(downloadLink({ name: '无扩展名', path: 'settle/e' })).toBe('/api/file/download?path=settle%2Fe')
  })

  it('url 反解 path: /api/file/download?path= 与 /api/file/preview?path= 解码后按同一口径拼直链', () => {
    const pdf = { name: 'a.pdf', url: '/api/file/download?path=contract%2Fa.pdf' }
    expect(previewLink(pdf)).toBe('/api/file/preview?path=contract%2Fa.pdf')
    expect(downloadLink(pdf)).toBe('/api/file/download?path=contract%2Fa.pdf')
    const doc = { name: 'b.docx', url: '/api/file/preview?path=contract%2F2026%2Fb.docx' }
    expect(previewLink(doc)).toBe('/api/file/preview?path=contract%2F2026%2Fb.docx')
    expect(downloadLink(doc)).toBe('/api/file/download?path=contract%2F2026%2Fb.docx')
    // 中文名编码 url 反解后仍按 encodeURIComponent 同形重拼
    const cn = { name: '制度.pdf', url: `/api/file/download?path=${encodeURIComponent('kbfile/202612/a_制度.pdf')}` }
    expect(previewLink(cn)).toBe(`/api/file/preview?path=${encodeURIComponent('kbfile/202612/a_制度.pdf')}`)
    // path 显式给了优先于 url
    expect(previewLink({ name: 'a.pdf', path: 'contract/direct.pdf', url: '/api/file/download?path=contract%2Fa.pdf' }))
      .toBe('/api/file/preview?path=contract%2Fdirect.pdf')
  })

  it('反解负例: url 空串 / 非本仓直链 / 无 path 参数 → 两者空串 (不出死链)', () => {
    for (const url of ['', 'https://example.com/a.pdf', '/api/file/download?foo=1', '/api/file/download', 'contract/a.pdf']) {
      expect(previewLink({ name: 'a.pdf', url }), url).toBe('')
      expect(downloadLink({ name: 'a.pdf', url }), url).toBe('')
    }
  })
})

describe('P2 AttachPicker 附件行双钮', () => {
  it('docx 显「预览」+「下载」(预览在前), zip 仅「下载」, 空 path 不渲染按钮; 均新标签', async () => {
    const el = document.createElement('div')
    const app = createApp(AttachPicker, {
      apiOn: false, biz: 'settle', limit: 5,
      modelValue: [
        att('合同.docx'), att('清单.xlsx'), att('汇报.pptx'),
        att('归档.zip'), att('无实体件.pdf', ''),
      ],
    })
    app.mount(el)
    mountWith(el, app)
    await tick()
    const li = [...el.querySelectorAll('li')]
    expect(linkTexts(li[0]!)).toEqual(['预览', '下载'])
    expect(linkTexts(li[1]!)).toEqual(['预览', '下载'])
    expect(linkTexts(li[2]!)).toEqual(['预览', '下载'])
    expect(linkTexts(li[3]!)).toEqual(['下载'])
    const links = [...el.querySelectorAll('a')]
    expect(links.map((l) => l.textContent?.trim())).toEqual(['预览', '下载', '预览', '下载', '预览', '下载', '下载'])
    for (const l of links) expect(l.getAttribute('target')).toBe('_blank')
    const docxLinks = [...li[0]!.querySelectorAll('a')]
    expect(docxLinks[0]!.getAttribute('href')).toContain('/api/file/preview?path=')
    expect(docxLinks[1]!.getAttribute('href')).toContain('/api/file/download?path=')
    expect(docxLinks[0]!.compareDocumentPosition(docxLinks[1]!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(li[3]!.querySelector('a')!.getAttribute('href')).toContain('/api/file/download?path=')
    expect(li[4]!.querySelectorAll('a')).toHaveLength(0)
  })
})

describe('P2 结算详情附件行双钮', () => {
  it('docx/pdf 走 previewUrl + 下载; zip 仅下载; 空 path 无钮', async () => {
    const el = document.createElement('div')
    const app = createApp(SettleDetailModal, {
      apply: applyWith([att('合同.docx'), att('清单.xlsx'), att('归档.zip'), att('无实体件.pdf', '')]),
    })
    app.use(createPinia())
    app.directive('oa-tip', vOaTip)
    app.mount(el)
    mountWith(el, app)
    await tick()
    expect(linkTexts(el)).toEqual(['预览', '下载', '预览', '下载', '下载'])
    const links = [...el.querySelectorAll('a')]
    for (const l of links) expect(l.getAttribute('target')).toBe('_blank')
    expect(links[0]!.getAttribute('href')).toContain('/api/file/preview?path=')
    expect(links[1]!.getAttribute('href')).toContain('/api/file/download?path=')
    expect(links[2]!.getAttribute('href')).toContain('/api/file/preview?path=')
    expect(links[3]!.getAttribute('href')).toContain('/api/file/download?path=')
    expect(links[4]!.getAttribute('href')).toContain('/api/file/download?path=')
    // 空 path 行 (唯一一行只挂文件名, 无按钮)
    const emptyRow = [...el.querySelectorAll('div')].find((d) => !d.className.includes('sd-print-surface') && (d.textContent ?? '').includes('无实体件.pdf') && d.className.includes('rounded-[10px]'))
    expect(emptyRow).toBeTruthy()
    expect(emptyRow!.querySelectorAll('a')).toHaveLength(0)
  })
})

describe('P2 员工详情附件操作双钮', () => {
  it('docx 行操作「预览」+「下载」(预览在前), zip 仅「下载」, 空 path 行无预览/下载钮', async () => {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/personnel/detail/:id', component: { template: '<div />' } }],
    })
    await router.push('/personnel/detail/E-T1')
    await router.isReady()
    const el = document.createElement('div')
    // 页面首拉挂 onActivated (KeepAlive 缓存页), 挂载壳包一层 KeepAlive 才触发换水
    const Root = defineComponent({ render: () => h(KeepAlive, null, { default: () => h(PersonnelDetailPage) }) })
    const app = createApp(Root)
    app.use(createPinia())
    app.use(router)
    app.directive('oa-tip', vOaTip)
    const opened: string[] = []
    vi.stubGlobal('open', (url: string) => { opened.push(url); return null })
    app.mount(el)
    mountWith(el, app)
    await tick()

    const rowsOf = (name: string): HTMLTableRowElement | undefined =>
      [...el.querySelectorAll<HTMLTableRowElement>('tbody tr')].find((tr) => (tr.textContent ?? '').includes(name))
    const actsOf = (name: string): (string | null)[] => {
      const row = rowsOf(name)
      if (!row) throw new Error(`找不到附件行「${name}」`)
      return [...row.querySelectorAll<HTMLButtonElement>('button')].map((b) => b.getAttribute('aria-label'))
    }
    const btnOf = (name: string, label: string): HTMLButtonElement => {
      const btn = rowsOf(name)?.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`)
      if (!btn) throw new Error(`附件行「${name}」上找不到操作钮「${label}」`)
      return btn
    }

    expect(actsOf('毕业证.docx')).toEqual(['预览', '下载', '更多操作'])
    expect(actsOf('档案包.zip')).toEqual(['下载', '删除'])
    expect(actsOf('无实体件.pdf')).toEqual(['删除'])
    const pv = btnOf('毕业证.docx', '预览')
    const dl = btnOf('毕业证.docx', '下载')
    expect(pv.compareDocumentPosition(dl) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()

    pv.click()
    dl.click()
    btnOf('档案包.zip', '下载').click()
    await tick()
    expect(opened).toEqual([
      '/api/file/preview?path=personnel%2FE-T1%2Fa1.docx',
      '/api/file/download?path=personnel%2FE-T1%2Fa1.docx',
      '/api/file/download?path=personnel%2FE-T1%2Fa2.zip',
    ])
  })
})

describe('P3 AttachBox 合同/需求双钮', () => {
  function mountBox(files: { name: string, size: number, url?: string, path?: string }[]): HTMLDivElement {
    const el = document.createElement('div')
    const app = createApp(AttachBox, { modelValue: files })
    app.mount(el)
    mountWith(el, app)
    return el
  }

  it('url-only 可预览 → 预览+下载 (预览在前); url 反解 path; path 直给同规', () => {
    const el = mountBox([
      { name: '合同.pdf', size: 2048, url: '/api/file/download?path=contract%2Fa.pdf' },
      { name: '清单.xlsx', size: 2048, path: 'demand/x.xlsx' },
    ])
    const rows = [...el.children[0]!.children] as HTMLElement[]
    expect(rows).toHaveLength(2)
    for (const row of rows) {
      const texts = linkTexts(row)
      // url 非空行文件名本身仍是既有链接 (旧结构不改); 动作钮在行尾「预览」+「下载」
      expect(texts.slice(-2)).toEqual(['预览', '下载'])
    }
    const row0 = rows[0]!.querySelectorAll('a')
    expect([...row0].map((l) => l.textContent?.trim())).toEqual(['合同.pdf', '预览', '下载'])
    expect(row0[1]!.getAttribute('href')).toBe('/api/file/preview?path=contract%2Fa.pdf')
    expect(row0[2]!.getAttribute('href')).toBe('/api/file/download?path=contract%2Fa.pdf')
    for (const l of [...row0].slice(1)) expect(l.getAttribute('target')).toBe('_blank')
    expect(row0[1]!.compareDocumentPosition(row0[2]!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    const row1 = rows[1]!.querySelectorAll('a')
    expect([...row1].map((l) => l.textContent?.trim())).toEqual(['预览', '下载'])
    expect(row1[0]!.getAttribute('href')).toBe('/api/file/preview?path=demand%2Fx.xlsx')
    expect(row1[1]!.getAttribute('href')).toBe('/api/file/download?path=demand%2Fx.xlsx')
  })

  it('不可预览 (zip) 仅下载; url 空 → 演示档 · 无原件, 无链接', () => {
    const el = mountBox([
      { name: '附件.zip', size: 2048, url: '/api/file/download?path=contract%2Fc.zip' },
      { name: '旧档.pdf', size: 1024, url: '' },
    ])
    const rows = [...el.children[0]!.children] as HTMLElement[]
    const zipAnchors = [...rows[0]!.querySelectorAll('a')]
    // 仅既有文件名链接 + 「下载」钮, 无「预览」
    expect(zipAnchors.map((l) => l.textContent?.trim())).toEqual(['附件.zip', '下载'])
    expect(zipAnchors[1]!.getAttribute('href')).toBe('/api/file/download?path=contract%2Fc.zip')
    expect(linkTexts(rows[0]!)).not.toContain('预览')
    expect(rows[1]!.querySelectorAll('a')).toHaveLength(0)
    expect(rows[1]!.textContent).toContain('旧档.pdf')
    expect(rows[1]!.textContent).toContain('演示档 · 无原件')
  })
})

describe('P4 不可预览与空实体附件行', () => {
  it('txt/zip 行无预览钮仅下载; 空 path 行不渲染预览/下载死链', async () => {
    const el = document.createElement('div')
    const app = createApp(AttachPicker, {
      apiOn: false, biz: 'settle', limit: 5,
      modelValue: [att('说明.txt'), att('归档.zip'), att('无实体件.docx', '')],
    })
    app.mount(el)
    mountWith(el, app)
    await tick()
    const li = [...el.querySelectorAll('li')]
    expect(linkTexts(li[0]!)).toEqual(['下载'])
    expect(linkTexts(li[1]!)).toEqual(['下载'])
    expect(li[0]!.querySelector('a')!.getAttribute('href')).toContain('/api/file/download?path=')
    expect(li[1]!.querySelector('a')!.getAttribute('href')).toContain('/api/file/download?path=')
    // 空 path 行: 一个链接都没有 (不出 preview or download 空 path 死链)
    expect(li[2]!.querySelectorAll('a')).toHaveLength(0)
  })
})

describe('P5 合同空 url 旧档', () => {
  it('files url 为空 → 无预览无下载链接, 演示档文案保留', () => {
    const el = document.createElement('div')
    const app = createApp(AttachBox, {
      modelValue: [{ name: 'x.pdf', size: 1, url: '' }],
    })
    app.mount(el)
    mountWith(el, app)
    expect(linkTexts(el)).toEqual([])
    expect(el.querySelectorAll('a')).toHaveLength(0)
    expect(el.textContent).toContain('x.pdf')
    expect(el.textContent).toContain('演示档 · 无原件')
  })
})
