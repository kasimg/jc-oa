// @vitest-environment jsdom
// 表单画布·金额互斥前置拦截 (2026-11-12): 顶层金额控件与明细金额列并存必被后端保存口拒
// (ApprovalCtrlPropsValidator.checkAmountConflict), 画布在「加的那一刻」就拦并亮同句文案 ——
// 用户不用填完一堆才在保存时挨错。createApp 直挂 (仓内无 @vue/test-utils), mock @/api/http。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick } from 'vue'
import type { App } from 'vue'
import { post } from '@/api/http'
import ApprovalFormCanvas from '@/components/ApprovalFormCanvas.vue'
import { REIM_FORM_TYPE, REIM_LINES_CHILDREN } from '@/data/approval'
import { toasts } from '@/stores/toast'
import type { ApprovalCustomTypeRow } from '@/data/approval'

const CONFLICT = '明细已含金额列时不能再放金额控件（金额以明细合计为准）'

let app: App | null = null
let host: HTMLElement

/** 模板行: controls/meta 由各用例给 (draftOf 从行车读) */
function templateOf(controls: string[], meta: ApprovalCustomTypeRow['meta'] = {},
  formType = 2001): ApprovalCustomTypeRow {
  return {
    id: '9', formType, name: '测试模板', remark: '', enabled: true,
    controls, meta, component: null, preset: false, fields: [], controlsFirst: false,
    launchable: true, retired: false, endRequired: false,
  }
}

async function mount(controls: string[], meta: ApprovalCustomTypeRow['meta'] = {},
  formType = 2001): Promise<void> {
  app = createApp({
    render: () => h(ApprovalFormCanvas, { template: templateOf(controls, meta, formType) }),
  })
  app.mount(host)
  await nextTick()
}

/** 画布卡片按钮词面 = 名称 + 类型名 + 必填 (e2e 同款锚) */
function cardNames(): string[] {
  return Array.from(host.querySelectorAll('button'))
    .map((b) => (b.textContent ?? '').replace(/\s+/g, ''))
    .filter((t) => t.length > 0)
}

/** 点开控件库「添加控件」 */
async function openLibrary(): Promise<void> {
  const btn = Array.from(host.querySelectorAll('button'))
    .find((b) => (b.textContent ?? '').includes('添加控件'))
  btn?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
}

/** 控件库里的通用控件钮 (词面含默认名, 排除「已添加」态) */
function libraryBtn(name: string): HTMLButtonElement | undefined {
  return Array.from(host.querySelectorAll('button'))
    .find((b) => {
      const t = (b.textContent ?? '').replace(/\s+/g, '')
      return t.startsWith(name) && !t.includes('已添加') && !t.includes('已随组件自带')
    }) as HTMLButtonElement | undefined
}

beforeEach(() => {
  vi.clearAllMocks()
  toasts.splice(0, toasts.length)
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  toasts.splice(0, toasts.length)
})

describe('表单画布 · 金额控件与明细金额列互斥', () => {
  it('明细已含金额列时, 控件库加金额控件被拒并亮后端同句文案', async () => {
    await mount(['lines'], { lines: { name: '费用明细', required: false, hint: '', content: '', children: [{ t: 'amount', name: '金额', required: false }] } })
    await openLibrary()
    libraryBtn('金额')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(toasts.some((t) => t.msg === CONFLICT)).toBe(true)
    // 没进草稿: 画布上仍只有明细一张卡
    expect(cardNames().some((t) => t.startsWith('金额金额'))).toBe(false)
  })

  it('已有顶层金额控件时, 给明细加金额列被拒并亮同一文案', async () => {
    await mount(['amount', 'lines'], { lines: { name: '费用明细', required: false, hint: '', content: '', children: [{ t: 'text', name: '品名', required: false }] } })
    // 点明细卡进右侧设置, 再点子控件「金额」加钮 (title 词面, e2e 同款)
    const linesCard = Array.from(host.querySelectorAll('button'))
      .find((b) => (b.textContent ?? '').replace(/\s+/g, '').startsWith('费用明细'))
    linesCard?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const addAmount = host.querySelector('button[title="添加子控件：金额"]')
    addAmount?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(toasts.some((t) => t.msg === CONFLICT)).toBe(true)
  })

  it('明细没配金额列时, 金额控件照常可加 (拦截不误伤)', async () => {
    await mount(['lines'], { lines: { name: '费用明细', required: false, hint: '', content: '', children: [{ t: 'text', name: '品名', required: false }] } })
    await openLibrary()
    libraryBtn('金额')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(toasts.some((t) => t.msg === CONFLICT)).toBe(false)
    expect(cardNames().some((t) => t.startsWith('金额金额'))).toBe(true)
  })
})

describe('表单画布 · 金额控件必填可勾 (默认选填)', () => {
  /** 点选画布上的金额卡 (加控件后已自动选中, 显式再点一下不依赖上行副作用) */
  async function selectAmountCard(): Promise<void> {
    const card = Array.from(host.querySelectorAll('button'))
      .find((b) => (b.textContent ?? '').replace(/\s+/g, '').startsWith('金额金额'))
    card?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
  }

  /** 右侧设置区「必填」勾选框 (字段设置区同形, 本 describe 只选中控件卡故唯一) */
  function requiredBox(): HTMLInputElement | null {
    return host.querySelector<HTMLInputElement>('input[type="checkbox"]')
  }

  /** 点保存并发请求, 回 meta 载荷 */
  async function saveAndMeta(): Promise<Record<string, { required?: boolean }>> {
    const saveBtn = Array.from(host.querySelectorAll('button'))
      .find((b) => (b.textContent ?? '').includes('保存表单设计'))
    saveBtn?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await new Promise((r) => setTimeout(r, 0))
    const call = vi.mocked(post).mock.calls.find((c) => c[0] === '/approval/customtype/save')
    expect(call, '保存请求已发出').toBeTruthy()
    return (call![1] as { meta: Record<string, { required?: boolean }> }).meta
  }

  it('金额卡选中后右侧出「必填」勾选框且默认未勾', async () => {
    await mount([])
    await openLibrary()
    libraryBtn('金额')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    await selectAmountCard()
    const box = requiredBox()
    expect(box, '金额控件也出必填勾选框').toBeTruthy()
    expect(box!.checked, '默认选填').toBe(false)
  })

  it('勾上必填后保存: 载荷 meta 金额条目 required = true', async () => {
    await mount([])
    await openLibrary()
    libraryBtn('金额')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    await selectAmountCard()
    requiredBox()!.click()
    await nextTick()
    const meta = await saveAndMeta()
    expect(meta.amount?.required).toBe(true)
  })

  it('不勾必填保存: 载荷 meta 金额条目 required = false', async () => {
    await mount(['amount'])
    await selectAmountCard()
    const meta = await saveAndMeta()
    expect(meta.amount?.required).toBe(false)
  })
})

describe('表单画布 · 明细子控件同型可重复 (2026-11-17)', () => {
  /** 点明细卡进右侧设置 */
  async function selectLinesCard(): Promise<void> {
    const card = Array.from(host.querySelectorAll('button'))
      .find((b) => (b.textContent ?? '').replace(/\s+/g, '').startsWith('费用明细'))
    card?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
  }

  /** 右侧设置区子控件卡 (每张 = 类型名 + 删钮) */
  function childCards(): string[] {
    const panel = host.querySelector('.w-64')
    return Array.from(panel?.querySelectorAll('.rounded-\\[8px\\].border') ?? [])
      .map((d) => (d.textContent ?? '').replace(/\s+/g, ''))
  }

  it('给明细加第二个「单行输入」列: 成功入列, 右侧出现两列', async () => {
    await mount(['lines'], { lines: { name: '费用明细', required: false, hint: '', content: '',
      children: [{ t: 'text', name: '品名', required: false }] } })
    await selectLinesCard()
    // 可重复型仍出候选
    const addText = host.querySelector('button[title="添加子控件：单行输入"]')
    expect(addText, '已加过单行输入仍可再加').toBeTruthy()
    addText?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(childCards().filter((t) => t.includes('单行输入'))).toHaveLength(2)
    // 再加一个 = text#3
    const addTextAgain = host.querySelector('button[title="添加子控件：单行输入"]')
    addTextAgain?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(childCards().filter((t) => t.includes('单行输入'))).toHaveLength(3)
  })

  it('给明细加第二个「金额」列: 单例已存在, 候选里不再出金额', async () => {
    await mount(['lines'], { lines: { name: '费用明细', required: false, hint: '', content: '',
      children: [{ t: 'amount', name: '金额', required: false }] } })
    await selectLinesCard()
    expect(host.querySelector('button[title="添加子控件：金额"]'), '金额列单例已加即不出候选').toBeNull()
    // 其余可重复型照旧可选 (不误伤)
    expect(host.querySelector('button[title="添加子控件：单行输入"]')).toBeTruthy()
  })

  it('保存载荷: 两列 text 落 t = text / text#2', async () => {
    await mount(['lines'], { lines: { name: '费用明细', required: false, hint: '', content: '',
      children: [{ t: 'text', name: '品名', required: false }] } })
    await selectLinesCard()
    host.querySelector('button[title="添加子控件：单行输入"]')
      ?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const saveBtn = Array.from(host.querySelectorAll('button'))
      .find((b) => (b.textContent ?? '').includes('保存表单设计'))
    saveBtn?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await new Promise((r) => setTimeout(r, 0))
    const call = vi.mocked(post).mock.calls.find((c) => c[0] === '/approval/customtype/save')
    expect(call, '保存请求已发出').toBeTruthy()
    const meta = (call![1] as { meta: Record<string, { children?: { t: string }[] }> }).meta
    expect(meta.lines?.children?.map((c) => c.t)).toEqual(['text', 'text#2'])
  })
})

describe('表单画布 · 报销预设行明细列锁 (V252)', () => {
  const REIM_META = {
    lines: { name: '报销明细', required: true, hint: '', content: '',
      children: [...REIM_LINES_CHILDREN] },
  }

  // 移除控件钮 = 卡头唯一 .btn.xs.danger (静态 title 已迁 v-oa-tip 指令, DOM 不再有 title 属性)
  function linesCardBtn(): HTMLButtonElement {
    const card = Array.from(host.querySelectorAll('div.rounded-\\[10px\\]'))
      .find((d) => (d.textContent ?? '').replace(/\s+/g, '').includes('报销明细'))
    const btn = card?.querySelector('button.btn.xs.danger')
    expect(btn, '明细卡上的「移除控件」按钮').toBeTruthy()
    return btn as HTMLButtonElement
  }

  it('选中明细卡: 右侧只读展示固化五列, 无编辑入口', async () => {
    await mount(['lines'], REIM_META, REIM_FORM_TYPE)
    const card = Array.from(host.querySelectorAll('button'))
      .find((b) => (b.textContent ?? '').replace(/\s+/g, '').startsWith('报销明细'))
    card?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const text = host.textContent ?? ''
    for (const col of ['费用类型', '发生时间', '费用金额', '费用说明', '附件']) {
      expect(text, `列名「${col}」上屏`).toContain(col)
    }
    expect(text).toContain('已固化')
    expect(host.querySelector('button[title="添加子控件：金额"]')).toBeNull()
    // 右侧设置区无删除子控件钮 (卡头的「移除控件」不在该区; 该区无 .btn.danger)
    const panel = host.querySelector('.w-64')
    expect(panel, '右侧设置区').toBeTruthy()
    expect(panel!.querySelectorAll('.btn.danger').length, '无删除子控件钮').toBe(0)
    const nameInput = Array.from(host.querySelectorAll<HTMLInputElement>('.inp'))
      .find((i) => i.value === '报销明细')
    expect(nameInput, '控件名仍可改').toBeTruthy()
  })

  it('明细块整删再加回 = 固定五列 (保存载荷钉形状)', async () => {
    await mount(['lines'], REIM_META, REIM_FORM_TYPE)
    linesCardBtn().dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(cardNames().some((t) => t.startsWith('报销明细'))).toBe(false)
    await openLibrary()
    libraryBtn('明细')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const saveBtn = Array.from(host.querySelectorAll('button'))
      .find((b) => (b.textContent ?? '').includes('保存表单设计'))
    saveBtn?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await new Promise((r) => setTimeout(r, 0))
    const call = vi.mocked(post).mock.calls.find((c) => c[0] === '/approval/customtype/save')
    expect(call, '保存请求已发出').toBeTruthy()
    const meta = (call![1] as { meta: Record<string, { children?: unknown[] }> }).meta
    expect(meta.lines?.children).toEqual(REIM_LINES_CHILDREN.map((c) => ({
      t: c.t, name: c.name, required: c.required,
      dictType: c.t === 'dictPick' ? c.dictType : undefined,
      maxFiles: c.t === 'attach' ? c.maxFiles : undefined,
    })))
  })
})
