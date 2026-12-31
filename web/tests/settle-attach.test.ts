// @vitest-environment jsdom
// 结算申请附件 (计划档 §3.1 前端行): 发起/重提弹窗附件区 (label/limit=5/上传/提交体/回显增删/草稿批回显)
// + 详情抽屉「附件（N）」块 (文件名+大小, 可预览→「预览」previewUrl +「下载」fileUrl 双钮, 不可预览仅「下载」, 无附件不渲染)
// + biz/attach 预览白名单 + normalizeApply 兜底 + API 轨请求体形状 (create-batch 每 item 同份 / resubmit 带)
import { createApp, h, nextTick, reactive } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createPinia, setActivePinia } from 'pinia'
import ProjSettleInitModal from '@/components/ProjSettleInitModal.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import { isPreviewable, PREVIEW_EXTS } from '@/biz/preview'
import type { AttachFile } from '@/biz/attach'
import { normalizeApply } from '@/data/settleStore'
import { PROJECTS, type Project } from '@/data/projects'
import { SETTLE_APPLIES } from '@/data/settles'
import type { SettleApply } from '@/data/settles'
import { SUPPLIERS } from '@/data/suppliers'
import { SUPPLIER_STATES } from '@/biz/state-texts.gen'
import { injectSystemDemo } from './fixtures/system-demo'

injectSystemDemo()

const D101 = PROJECTS.find((p) => p.id === 'PRJ-D101') as Project

async function tick(): Promise<void> {
  await nextTick()
  await nextTick()
  await nextTick()
}
async function flush(): Promise<void> {
  await new Promise((r) => { setTimeout(r, 0) })
  await tick()
}

/** 七键附件夹具 */
function att(name: string, path = `settle/${name}`): AttachFile {
  return { id: `at-${name}`, name, size: 2048, type: 'application/octet-stream', path, at: '2026-12-17 10:00', by: '管理员' }
}

/** 造一张已回退的单 (不塞进 SETTLE_APPLIES: 重提写的是对象本身, 不污染种子档) */
function mkReturned(over: Partial<SettleApply> = {}): SettleApply {
  return {
    id: 'SA-T-001', at: '2026-07-31 18:20', pm: '沈枭雄', sup: 'S001', proj: 'PRJ-D101',
    month: '2026-07', payMonth: '2026-08', payer: '镇江嘉创', way: '月中月末各半',
    state: '已回退', ver: 2, note: '合格率未达标，请重核数量', lines: [
      { type: '内容审核', unit: '条', stage: '标注', qty: 120, price: 0.85, amount: 102, coef: 100, bonus: 0, note: '上轮核过 120 条', priceEdited: true, amountEdited: false },
    ],
    steps: [], attachments: [], ...over,
  } as unknown as SettleApply
}

/** 造一张草稿批内行 (编辑批次预填用) */
function mkDraftBatchRow(id: string, sup: string, over: Partial<SettleApply> = {}): SettleApply {
  return {
    id, at: '2026-11-10 10:00', pm: '沈枭雄', sup, proj: 'PRJ-D101',
    month: '2026-10', payMonth: '2026-11', payer: '镇江嘉创', way: '月末全付',
    state: '草稿', ver: 1, note: '一批三家核对用', batch: 'BT-202611-009',
    lines: [
      { type: sup === 'S001' ? '内容审核' : '违规归类', unit: '条', stage: '标注', qty: 120, price: 0.85, amount: 102, coef: 100, bonus: 0, note: '', priceEdited: false, amountEdited: false },
    ],
    steps: [], logs: [], attachments: [], ...over,
  } as unknown as SettleApply
}

interface ModalApi {
  el: HTMLDivElement
  open: () => Promise<void>
  text: () => string
  saved: () => number
  click: (t: string) => Promise<void>
  attachRoot: () => HTMLElement
  attachNames: () => string[]
  attachButton: () => HTMLButtonElement
  upload: (files: File[]) => Promise<void>
  removeAttach: (name: string) => Promise<void>
  pickCompany: (nth?: number) => Promise<void>
  rows: () => HTMLTableRowElement[]
  fillQty: (nth: number) => Promise<void>
}

function mountModal(p: { project?: Project | null, exist?: SettleApply | null, batch?: SettleApply[] | null } = {}): ModalApi {
  const el = document.createElement('div')
  document.body.appendChild(el)
  let saved = 0
  const props = reactive({
    open: false, project: p.project ?? null, supId: '',
    exist: p.exist ?? null, batch: p.batch ?? null,
  })
  createApp({
    render: () => h(ProjSettleInitModal, { ...props, onSaved: () => { saved += 1 }, onClose: () => undefined }),
  }).mount(el)
  /** 附件区根节点 = 「附件（整批共用，…）」标签的父 div (AttachPicker 根) */
  function attachRoot(): HTMLElement {
    const label = [...el.querySelectorAll('label')].find((l) => (l.textContent ?? '').trim().startsWith('附件（整批共用'))
    if (!label?.parentElement) throw new Error('弹窗里找不到附件区')
    return label.parentElement
  }
  const api = {
    el,
    open() { props.open = true; return tick() },
    text: () => el.textContent ?? '',
    saved: () => saved,
    async click(t: string) {
      const b = [...el.querySelectorAll('button')].find((x) => x.textContent?.trim() === t)
      if (!b) throw new Error(`找不到按钮「${t}」`)
      b.click()
      return tick()
    },
    attachRoot,
    // 行文本 = 文件名 span (右侧另有查看/下载按钮与移除钮, 不混进来)
    attachNames: (): string[] => [...attachRoot().querySelectorAll('li')].map((li) => li.querySelector('span')?.textContent?.trim() ?? ''),
    attachButton: (): HTMLButtonElement => [...attachRoot().querySelectorAll('button')].find((b) => b.textContent?.trim() === '添加附件') as HTMLButtonElement,
    async upload(files: File[]) {
      const input = attachRoot().querySelector('input[type=file]') as HTMLInputElement
      Object.defineProperty(input, 'files', { value: files, configurable: true })
      input.dispatchEvent(new Event('change'))
      await flush()
      return tick()
    },
    async removeAttach(name: string) {
      const li = [...attachRoot().querySelectorAll('li')].find((x) => (x.textContent ?? '').includes(name))
      if (!li) throw new Error(`附件区里没有「${name}」`)
      ;(li.querySelector('button') as HTMLButtonElement).click()
      return tick()
    },
    /** 按字段标签点名第 nth 个打款公司下拉, 点选「镇江嘉创」 */
    async pickCompany(nth = 0) {
      const boxes = [...el.querySelectorAll<HTMLElement>('.oas')].filter((b) =>
        (b.parentElement?.firstElementChild?.textContent ?? '').trim().startsWith('打款公司'))
      const box = boxes[nth]
      if (!box) throw new Error(`找不到第 ${nth + 1} 个打款公司下拉`)
      const popOf = (): Element | null => {
        const id = box.getAttribute('aria-controls')
        return (id ? document.getElementById(id) : null) ?? box.querySelector('.oa-pop')
      }
      if (!popOf()) box.click()
      await tick()
      const pop = popOf() ?? document.body
      const opt = [...pop.querySelectorAll('.oa-opt')].find((o) => (o.textContent?.trim() ?? '').includes('镇江嘉创'))
      if (!opt) throw new Error('打款公司下拉里没有「镇江嘉创」')
      opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
      return tick()
    },
    rows: (): HTMLTableRowElement[] => [...el.querySelectorAll('tbody tr')].filter((tr) => tr.querySelector('input')) as HTMLTableRowElement[],
    /** 填第 nth 条明细第一格 (结算数量) */
    async fillQty(nth: number) {
      const input = api.rows()[nth]?.querySelector('input') as HTMLInputElement
      input.value = '10'
      input.dispatchEvent(new Event('input', { bubbles: true }))
      input.dispatchEvent(new Event('change', { bubbles: true }))
      return tick()
    },
  }
  return api
}

/** 临时放开 S002 材料闸, 让 D101 批内两家可用 */
function withS2Usable(): { restore: () => void } {
  const s2 = SUPPLIERS.find((x) => x.id === 'S002')!
  const keep = { status: s2.status, creditExp: s2.creditExp, licenseExp: s2.licenseExp, legalIdExp: s2.legalIdExp }
  s2.status = SUPPLIER_STATES.active
  s2.creditExp = '2030-12-31'
  s2.licenseExp = '2030-12-31'
  s2.legalIdExp = '2030-12-31'
  return { restore: () => { s2.status = keep.status; s2.creditExp = keep.creditExp; s2.licenseExp = keep.licenseExp; s2.legalIdExp = keep.legalIdExp } }
}

let appliesSnap: SettleApply[] = []
beforeEach(() => {
  document.body.innerHTML = ''
  D101.bizOwners = ['林川']
  appliesSnap = JSON.parse(JSON.stringify(SETTLE_APPLIES))
})
afterEach(() => {
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...appliesSnap)
})

describe('biz/preview 预览白名单 (2026-12-22 统一预览单源: 旧 PREVIEW_FILE_EXTS 四格式白名单已废)', () => {
  it('PREVIEW_EXTS 与 isPreviewable: 原生 7 种 + office 6 种 (大小写不敏感) 可预览, 其余不可', () => {
    expect(PREVIEW_EXTS).toEqual(['pdf', 'jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp', 'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx'])
    for (const n of ['a.pdf', 'b.JPG', 'c.jpeg', 'd.Png']) expect(isPreviewable(n), n).toBe(true)
    for (const n of ['a.docx', 'c.xlsx', 'e.pptx']) expect(isPreviewable(n), n).toBe(true)
    for (const n of ['b.zip', 'f.txt', '无扩展名', 'g.pdf.txt']) expect(isPreviewable(n), n).toBe(false)
  })
})

describe('normalizeApply 兜底', () => {
  it('缺 attachments 键的历史行兜底为 []，其它键原样透传', () => {
    const raw = { ...mkReturned(), attachments: undefined } as unknown as SettleApply
    const out = normalizeApply(raw)
    expect(out.attachments).toEqual([])
    expect(out.id).toBe('SA-T-001')
    expect(out.steps).toEqual([])
  })
})

describe('发起弹窗附件区', () => {
  it('补充说明后渲染 AttachPicker: label 与小字逐字, 上传 5 个后按钮禁用且不再收 (limit=5)', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    expect(m.text()).toContain('附件（整批共用，可空，至多 5 个，单个不超过 30MB）')
    expect(m.text()).toContain('pdf / 图片 / Word / Excel / PPT 可在线预览，其它格式下载查看')
    // 附件区收在表下独立卡片，位于固定底栏补充说明内联输入框之前
    const noteInput = m.el.querySelector<HTMLInputElement>('input[placeholder*="补充说明"]')!
    expect(noteInput).toBeTruthy()
    expect(m.attachRoot().compareDocumentPosition(noteInput) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    await m.upload([1, 2, 3, 4, 5].map((i) => new File(['x'], `f${i}.pdf`, { type: 'application/pdf' })))
    expect(m.attachNames()).toHaveLength(5)
    expect(m.attachButton().disabled).toBe(true)
    await m.upload([new File(['x'], 'f6.pdf', { type: 'application/pdf' })])
    expect(m.attachNames()).toHaveLength(5)
  })

  it('发起弹窗带 2 个附件 (a.pdf + b.docx) 提交一批 2 家: create-batch 每 item 同份 attachments, 两行回读各 2 条七键同形', async () => {
    const { restore } = withS2Usable()
    try {
      const before = SETTLE_APPLIES.length
      const m = mountModal({ project: D101 })
      await m.open()
      await m.click('添加供应商')
      await m.upload([new File(['a'], 'a.pdf', { type: 'application/pdf' }), new File(['b'], 'b.docx')])
      expect(m.attachNames()).toHaveLength(2)
      expect(m.attachNames()).toEqual(['a.pdf', 'b.docx'])
      await m.fillQty(0)
      await m.fillQty(1)
      await m.pickCompany(0)
      await m.pickCompany(1)
      await m.click('提交审批（2 家）')
      expect(m.saved()).toBe(1)
      expect(SETTLE_APPLIES.length).toBe(before + 2)
      const rows = [SETTLE_APPLIES[0]!, SETTLE_APPLIES[1]!]
      for (const r of rows) {
        expect(r.attachments).toHaveLength(2)
        expect(r.attachments!.map((x) => x.name)).toEqual(['a.pdf', 'b.docx'])
        expect(Object.keys(r.attachments![0]!).sort()).toEqual(['at', 'by', 'id', 'name', 'path', 'size', 'type'])
      }
      expect(rows[0]!.attachments).toEqual(rows[1]!.attachments)
    } finally {
      restore()
    }
  })

  it('草稿 (asDraft) 带 1 个附件可保存并回读 1 条；不带附件回读 []', async () => {
    const m1 = mountModal({ project: D101 })
    await m1.open()
    await m1.upload([new File(['a'], 'a.pdf', { type: 'application/pdf' })])
    await m1.pickCompany(0)
    await m1.click('存草稿')
    expect(m1.saved()).toBe(1)
    expect(SETTLE_APPLIES[0]!.attachments).toHaveLength(1)
    expect(SETTLE_APPLIES[0]!.attachments![0]!.name).toBe('a.pdf')

    const m2 = mountModal({ project: D101 })
    await m2.open()
    await m2.pickCompany(0)
    await m2.click('存草稿')
    expect(m2.saved()).toBe(1)
    expect(SETTLE_APPLIES[0]!.attachments).toEqual([])
  })
})

describe('修改重提弹窗附件', () => {
  it('exist.attachments 2 条回显; 删 1 加 1 → 重提落新列表', async () => {
    const e = mkReturned({ attachments: [att('old1.pdf'), att('old2.docx')] })
    const m = mountModal({ exist: e })
    await m.open()
    expect(m.attachNames()).toEqual(['old1.pdf', 'old2.docx'])
    await m.removeAttach('old1.pdf')
    expect(m.attachNames()).toEqual(['old2.docx'])
    await m.upload([new File(['n'], 'new3.zip')])
    expect(m.attachNames()).toEqual(['old2.docx', 'new3.zip'])
    await m.click('重新提交')
    expect(m.saved()).toBe(1)
    expect(e.attachments!.map((x) => x.name)).toEqual(['old2.docx', 'new3.zip'])
    expect(e.state).toBe('待商务审批')
  })
})

describe('附件行固定双钮 (AttachPicker)', () => {
  it('弹窗回显带 path 的附件: 行内双钮——可预览格式「预览」+「下载」, 不可预览仅「下载」; 均新标签', async () => {
    const e = mkReturned({ attachments: [att('报价单.pdf'), att('结算表.xlsx'), att('归档.zip')] })
    const m = mountModal({ exist: e })
    await m.open()
    const links = [...m.attachRoot().querySelectorAll('a')]
    expect(links.map((l) => l.textContent?.trim())).toEqual(['预览', '下载', '预览', '下载', '下载'])
    for (const l of links) expect(l.getAttribute('target')).toBe('_blank')
    expect(links[0]!.getAttribute('href')).toContain('/api/file/preview?path=')
    expect(links[1]!.getAttribute('href')).toContain('/api/file/download?path=')
    expect(links[2]!.getAttribute('href')).toContain('/api/file/preview?path=settle%2F%E7%BB%93%E7%AE%97%E8%A1%A8.xlsx')
    expect(links[3]!.getAttribute('href')).toContain('/api/file/download?path=')
    expect(links[4]!.getAttribute('href')).toContain('/api/file/download?path=')
  })

  it('path 空 (无实体件 / mock 轨上传后): 不渲染查看/下载按钮, 不出死链', async () => {
    const m = mountModal({ project: D101 })
    await m.open()
    await m.upload([new File(['x'], 'a.pdf')])
    expect(m.attachNames()).toEqual(['a.pdf'])
    expect(m.attachRoot().querySelectorAll('a')).toHaveLength(0)
  })
})

describe('编辑草稿批回显附件', () => {
  it('batch[0].attachments 1 条 → 弹窗回显 1 条; 保存走 create-batch 立新批同份', async () => {
    const { restore } = withS2Usable()
    try {
      const before = SETTLE_APPLIES.length
      const m = mountModal({
        batch: [mkDraftBatchRow('SA-2611-201', 'S001', { attachments: [att('batch.pdf')] }), mkDraftBatchRow('SA-2611-202', 'S002', { attachments: [att('batch.pdf')] })],
      })
      await m.open()
      expect(m.attachNames()).toEqual(['batch.pdf'])
      await m.click('存草稿')
      expect(m.saved()).toBe(1)
      expect(SETTLE_APPLIES.length).toBe(before + 2)
      for (const r of [SETTLE_APPLIES[0]!, SETTLE_APPLIES[1]!]) {
        expect(r.attachments!.map((x) => x.name)).toEqual(['batch.pdf'])
      }
    } finally {
      restore()
    }
  })
})

describe('详情抽屉附件块', () => {
  async function mountDetail(apply: SettleApply, portal = false): Promise<{ app: ReturnType<typeof createApp>, el: HTMLDivElement }> {
    setActivePinia(createPinia())
    const app = createApp(SettleDetailModal, portal ? { apply, portal } : { apply })
    app.use(createPinia())
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await tick()
    return { app, el }
  }

  it('有附件: 渲染「附件（N）」块, 逐行文件名+大小+双钮; 可预览格式「预览」+「下载」(预览排前, 含 docx), zip 仅「下载」', async () => {
    const list = [att('报价单.pdf'), att('现场.jpg'), att('补充.jpeg'), att('照片.png'), att('说明.docx'), att('归档.zip')]
    const m = await mountDetail(mkReturned({ attachments: list }))
    expect(m.el.textContent).toContain('附件（6）')
    for (const f of list) expect(m.el.textContent).toContain(f.name)
    expect(m.el.textContent).toContain('2 KB')
    const links = [...m.el.querySelectorAll('a')]
    // 5 个可预览各 2 钮 + zip 1 钮 = 11
    expect(links).toHaveLength(11)
    const rowOf = (name: string): Element | undefined =>
      [...m.el.querySelectorAll('div')].find((d) => !d.className.includes('sd-print-surface') && d.className.includes('rounded-[10px]') && (d.textContent ?? '').includes(name))
    for (const f of list) {
      const row = rowOf(f.name)
      if (!row) throw new Error(`找不到附件行「${f.name}」`)
      const rowLinks = [...row.querySelectorAll('a')]
      const previewable = isPreviewable(f.name)
      // 每行右侧双钮: 可预览「预览」+「下载」(预览在前), 不可预览仅「下载」
      expect(rowLinks.map((l) => l.textContent?.trim()), f.name).toEqual(previewable ? ['预览', '下载'] : ['下载'])
      for (const l of rowLinks) expect(l.getAttribute('target')).toBe('_blank')
      const previewA = rowLinks.find((l) => l.textContent?.trim() === '预览')
      const downloadA = rowLinks.find((l) => l.textContent?.trim() === '下载')
      expect((downloadA?.getAttribute('href') ?? '').startsWith('/api/file/download?path='), f.name).toBe(true)
      if (previewable) expect((previewA?.getAttribute('href') ?? '').startsWith('/api/file/preview?path='), f.name).toBe(true)
      else expect(previewA).toBeUndefined()
    }
    // 细节点名: pdf/docx 走 preview / zip 走 download
    const btnOf = (name: string, label: string): HTMLAnchorElement | undefined =>
      [...(rowOf(name)?.querySelectorAll('a') ?? [])].find((l) => l.textContent?.trim() === label)
    expect(btnOf('报价单.pdf', '预览')?.getAttribute('href')).toContain('/api/file/preview')
    expect(btnOf('说明.docx', '预览')?.getAttribute('href')).toContain('/api/file/preview')
    expect(btnOf('归档.zip', '下载')?.getAttribute('href')).toContain('/api/file/download')
    m.app.unmount()
    m.el.remove()
  })

  it('门户 (供应商会话): apply 带附件也不渲染附件块', async () => {
    const m = await mountDetail(mkReturned({ attachments: [att('报价单.pdf')] }), true)
    expect(m.el.textContent).not.toContain('附件（')
    expect(m.el.textContent).not.toContain('报价单.pdf')
    m.app.unmount()
    m.el.remove()
  })

  it('无附件: 不渲染附件块 (既有明细表 / 合计行 / 审批条仍在)', async () => {
    const m = await mountDetail(mkReturned({ attachments: [] }))
    expect(m.el.textContent).not.toContain('附件（')
    expect(m.el.textContent).toContain('供应商（分组）')
    expect(m.el.textContent).toContain('申请合计')
    expect(m.el.textContent).toContain('展开完整轨迹')
    m.app.unmount()
    m.el.remove()
  })
})

describe('API 轨请求体', () => {
  it('createApplyBatch 每 item 带同份 attachments; resubmitApply 带 attachments (缺省不携带)', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const envelope = (data: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'settle')
    const fetchSpy = vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/settleApplies') || url.endsWith('/api/settleBills') || url.endsWith('/api/urgeLogs')) {
        return envelope({ rows: [], hiddenColumns: {} })
      }
      if (url.endsWith('/api/settle/create-batch')) return envelope([])
      if (url.endsWith('/api/settle/resubmit')) return envelope({ ...mkReturned(), state: '待商务审批' })
      throw new Error(`未预置的 URL: ${url}`)
    })
    vi.stubGlobal('fetch', fetchSpy)
    try {
      const settles = await import('@/data/settles')
      await settles.ensureSettlesBoot()
      calls.length = 0
      const files = [att('a.pdf'), att('b.docx')]
      const base = { proj: 'PRJ-D101', month: '2026-07', payMonth: '2026-08', payer: '镇江嘉创', way: '月中月末各半', note: '', lines: [], asDraft: false, attachments: files }
      await settles.createApplyBatch({ items: [{ ...base, sup: 'S001' }, { ...base, sup: 'S002' }] })
      const batchCall = calls.find((c) => c.url.endsWith('/api/settle/create-batch'))
      const items = (batchCall?.body as { items: Array<{ attachments: AttachFile[] }> }).items
      expect(items).toHaveLength(2)
      expect(items[0]!.attachments).toEqual(files)
      expect(items[1]!.attachments).toEqual(files)

      calls.length = 0
      await settles.resubmitApply({ id: 'SA-T-001' } as SettleApply, {
        month: '2026-07', payMonth: '2026-08', payer: '镇江嘉创', way: '月中月末各半', note: '', lines: [], attachments: files,
      })
      const res = calls.find((c) => c.url.endsWith('/api/settle/resubmit'))
      expect(res?.body).toMatchObject({ id: 'SA-T-001', attachments: files })

      calls.length = 0
      await settles.resubmitApply({ id: 'SA-T-001' } as SettleApply, {
        month: '2026-07', payMonth: '2026-08', payer: '镇江嘉创', way: '月中月末各半', note: '', lines: [],
      })
      const noAtt = calls.find((c) => c.url.endsWith('/api/settle/resubmit'))
      expect(noAtt?.body).not.toHaveProperty('attachments')

      calls.length = 0
      const editA = { month: '2026-11', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', note: '甲改', lines: [], attachments: files }
      const editB = { month: '2026-10', payMonth: '2026-11', payer: '镇江嘉创', way: '月末全付', note: '乙改', lines: [] }
      await settles.resubmitApplyBatch(
        [{ id: 'SA-T-001' } as SettleApply, { id: 'SA-T-002' } as SettleApply],
        [editA, editB],
      )
      const batchRes = calls.find((c) => c.url.endsWith('/api/settle/resubmit'))
      expect(batchRes?.body).toEqual({
        id: 'SA-T-001',
        items: [
          { id: 'SA-T-001', month: '2026-11', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', note: '甲改', lines: [] },
          { id: 'SA-T-002', month: '2026-10', payMonth: '2026-11', payer: '镇江嘉创', way: '月末全付', note: '乙改', lines: [] },
        ],
        attachments: files,
      })
    } finally {
      vi.unstubAllGlobals()
      vi.stubEnv('VITE_API_DOMAINS', 'mock')
    }
  })
})
