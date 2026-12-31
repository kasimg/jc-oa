// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, h, nextTick, reactive } from 'vue'

// 行为钉显式降 mock 轨: CUSTOMERS/PROJECTS 种子与写回合都在 mock 轨落位
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { CUSTOMERS, type Customer } from '@/data/customers'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, type Project } from '@/data/projects'
import { clearToasts, toasts } from '@/stores/toast'

const CUSTOMER_SEED = JSON.parse(JSON.stringify(CUSTOMERS)) as Customer[]
const STAGE_SEED = JSON.parse(JSON.stringify(PRICING_CONFIG.customerStages)) as typeof PRICING_CONFIG.customerStages
const ADDED_IDS: string[] = []

function stubCustomerStages(): void {
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
    { id: '1', name: '标+检', stages: ['标', '检'], sortNo: 0 })
}

function addCustomer(over: Partial<Customer> & { id: string }): Customer {
  const row: Customer = {
    code: over.id, name: over.id, short: over.id, industry: [], bizOwners: [], contact: '', phone: '',
    contacts: [], status: '启用', note: '', createdAt: '', invoices: [], ...over,
  }
  CUSTOMERS.push(row)
  ADDED_IDS.push(row.id)
  return row
}

beforeEach(() => {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
  stubCustomerStages()
  clearToasts()
})
afterEach(() => {
  CUSTOMERS.splice(0, CUSTOMERS.length, ...JSON.parse(JSON.stringify(CUSTOMER_SEED)))
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
    ...STAGE_SEED.map((r) => ({ ...r, stages: [...r.stages] })))
  ADDED_IDS.splice(0)
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

function fixture(over: Partial<Project> = {}): Project {
  return {
    id: 'project-20261228-1', name: '换客户测试项目', pm: '沈枭雄', state: '执行中',
    customer: 'C-OLD', customerName: '原客户全称', customerShort: '原客户',
    customerContacts: [{ id: 'OLD-1', name: '原对接' }],
    pms: ['沈枭雄'], bizOwners: ['林川', '周颖'], assistants: [],
    started: '2026-01-01', deadline: '', accuracy: '', createdAt: '2026-01-01',
    parties: [], pricing: [], stages: ['标', '检'], tags: [], insiders: 0, logs: [],
    customerStageIds: ['1'], customerStageNames: ['标+检'],
    pricingRows: [{
      id: 'cp1', customerStageId: '1', customerStageName: '标+检', type: '语音转写', unit: '条',
      est: 10, people: 1,
      stages: [
        { stage: '标', details: [{ id: 'd1', type: '语音转写', unit: '条', ap: 3, doneManual: 0, done: 0 }] },
        { stage: '检', details: [{ id: 'd2', type: '语音转写', unit: '条', ap: 3, doneManual: 0, done: 0 }] },
      ],
    }],
    customerLocked: false, customerLockReasons: [], customerChangeGuide: '',
    ...over,
  }
}

async function settle(): Promise<void> {
  for (let i = 0; i < 6; i += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

async function mountDrawer(project: Project): Promise<{ app: ReturnType<typeof createApp>; el: HTMLElement }> {
  const { default: ProjEditDrawer } = await import('@/components/ProjEditDrawer.vue')
  const state = reactive<{ open: boolean; project: Project | null }>({ open: false, project: null })
  const app = createApp({
    setup() {
      return () => h(ProjEditDrawer as never, { open: state.open, project: state.project })
    },
  })
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  state.project = project
  state.open = true
  await settle()
  return { app, el }
}

function fieldBlock(root: ParentNode, labelText: string): HTMLElement {
  const label = [...root.querySelectorAll('label')].find((l) => (l.textContent ?? '').trim().startsWith(labelText))
  if (!label?.parentElement) throw new Error(`label「${labelText}」不在场`)
  return label.parentElement
}

function customerBox(root: ParentNode): HTMLElement {
  const label = [...root.querySelectorAll('label')]
    .find((l) => (l.textContent ?? '').replace('*', '').trim() === '客户')
  const box = label?.parentElement?.querySelector<HTMLElement>('.oas')
  if (!box) throw new Error('客户选择器不在场')
  return box
}

function popOf(shell: Element | null | undefined): Element | null {
  const id = shell?.getAttribute('aria-controls')
  return (id ? document.getElementById(id) : null) ?? shell?.querySelector('.oa-pop') ?? null
}

async function pickCustomer(root: ParentNode, optionText: string): Promise<void> {
  const box = customerBox(root)
  box.click()
  await settle()
  const pop = popOf(box) ?? box
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')]
    .find((o) => (o.textContent ?? '').includes(optionText))
  if (!opt) throw new Error(`客户候选项「${optionText}」不在场`)
  opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await settle()
}

function chipTexts(root: ParentNode, labelText: string): string[] {
  return [...fieldBlock(root, labelText).querySelectorAll<HTMLElement>('.ppk-chip')]
    .map((c) => (c.textContent ?? '').trim())
}

async function pickMulti(root: ParentNode, labelText: string, optionText: string): Promise<void> {
  const ppk = fieldBlock(root, labelText).querySelector<HTMLElement>('.ppk')
  if (!ppk) throw new Error(`字段「${labelText}」的 MultiSelect 不在场`)
  ppk.click()
  await settle()
  const pop = popOf(ppk) ?? ppk
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => (o.textContent ?? '').includes(optionText))
  if (!opt) throw new Error(`候选项「${optionText}」不在场`)
  opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await settle()
}

async function typeInto(inp: HTMLInputElement, value: string): Promise<void> {
  inp.value = value
  inp.dispatchEvent(new Event('input'))
  await settle()
}

function inputOf(root: ParentNode, labelText: string): HTMLInputElement {
  const label = [...root.querySelectorAll('label')].find((l) => (l.textContent ?? '').trim().startsWith(labelText))
  const inp = label?.parentElement?.querySelector<HTMLInputElement>('input')
  if (!inp) throw new Error(`字段「${labelText}」的输入框不在场`)
  return inp
}

function button(root: ParentNode, text: string): HTMLButtonElement {
  const btn = [...root.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes(text))
  if (!btn) throw new Error(`按钮「${text}」不在场`)
  return btn
}

describe('项目维护抽屉 · 换客户联动 (ticket 05)', () => {
  it('选有权客户后清空旧对接人、商务负责人取交集并可重选新对接人; 保存成功刷新并留一条变更记录', async () => {
    addCustomer({
      id: 'C-OLD', code: 'OLD', name: '原客户全称', short: '原客户',
      bizOwners: ['林川', '周颖'], contacts: [{ id: 'OLD-1', name: '原对接' }],
    })
    addCustomer({
      id: 'C-NEW', code: 'NEW', name: '新客户全称', short: '新客户',
      bizOwners: ['周颖', '钱七'], contacts: [{ id: 'NEW-1', name: '新对接' }],
    })
    const p = fixture()
    const before = PROJECTS.length
    PROJECTS.push(p)
    const { app, el } = await mountDrawer(p)
    expect(customerBox(el).textContent).toContain('原客户（OLD）')
    expect(chipTexts(el, '客户对接人').join('')).toContain('原对接')
    expect(chipTexts(el, '商务负责人').join('')).toContain('林川')

    await pickCustomer(el, '新客户（NEW）')
    expect(customerBox(el).textContent).toContain('新客户（NEW）')
    expect(chipTexts(el, '客户对接人')).toEqual([])
    const biz = chipTexts(el, '商务负责人').join('')
    expect(biz).toContain('周颖')
    expect(biz).not.toContain('林川')
    await pickMulti(el, '客户对接人', '新对接')
    button(el, '保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()

    const saved = PROJECTS.find((x) => x.id === p.id)!
    expect(saved.customer).toBe('C-NEW')
    expect(saved.customerName).toBe('新客户全称')
    expect(saved.bizOwners).toEqual(['周颖'])
    expect(saved.customerContacts).toEqual([{ id: 'NEW-1', name: '新对接' }])
    expect(saved.customerStageIds).toEqual(['1'])
    expect(saved.pricingRows?.length).toBe(1)
    expect(saved.logs).toHaveLength(1)
    expect(saved.logs[0]?.detail).toContain('客户：原客户全称 → 新客户全称')
    expect(toasts.some((t) => t.msg === '已保存')).toBe(true)
    app.unmount()
    el.remove()
    PROJECTS.splice(before)
  })

  it('缺少客户目录: 保留原客户显示与人员/对接人, 仍可维护其他字段且不产生换客户留痕', async () => {
    const p = fixture({
      customer: 'CX-MISSING', customerName: '缺目录原客户', customerShort: '缺目录',
      customerContacts: [{ id: 'M1', name: '原对接' }], bizOwners: ['林川'],
    })
    const before = PROJECTS.length
    PROJECTS.push(p)
    const { app, el } = await mountDrawer(p)
    expect(customerBox(el).textContent).toContain('缺目录原客户')
    expect(chipTexts(el, '客户对接人').join('')).toContain('原对接')
    expect(chipTexts(el, '商务负责人').join('')).toContain('林川')

    await typeInto(inputOf(el, '项目名称'), '缺目录改名项目')
    button(el, '保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    const saved = PROJECTS.find((x) => x.id === p.id)!
    expect(saved.name).toBe('缺目录改名项目')
    expect(saved.customer).toBe('CX-MISSING')
    expect(saved.customerName).toBe('缺目录原客户')
    expect(saved.customerContacts).toEqual([{ id: 'M1', name: '原对接' }])
    expect(saved.bizOwners).toEqual(['林川'])
    expect(saved.logs[0]?.detail).not.toContain('客户：')
    app.unmount()
    el.remove()
    PROJECTS.splice(before)
  })

  it('已锁定项目: 客户选择禁用并展示锁定原因与新建指引', async () => {
    addCustomer({ id: 'C-OLD', code: 'OLD', name: '原客户全称', short: '原客户', bizOwners: ['林川'] })
    addCustomer({ id: 'C-NEW', code: 'NEW', name: '新客户全称', short: '新客户', bizOwners: ['林川'] })
    const p = fixture({
      bizOwners: ['林川'], customerLocked: true,
      customerLockReasons: ['已填报项目日报'],
      customerChangeGuide: '如需为新客户开展业务，请新建项目；原项目继续保留历史工作与单据。',
    })
    const { app, el } = await mountDrawer(p)
    const box = customerBox(el)
    expect(box.className).toContain('dis')
    box.click()
    await settle()
    expect(popOf(box)).toBeNull()
    expect(el.textContent).toContain('所属客户已锁定')
    expect(el.textContent).toContain('已填报项目日报')
    expect(el.textContent).toContain('新建项目')
    app.unmount()
    el.remove()
  })

  it('无交集新客户: 商务负责人被清空, 保存前必须补选, 不产生更新', async () => {
    addCustomer({ id: 'C-OLD', code: 'OLD', name: '原客户全称', short: '原客户', bizOwners: ['林川'] })
    addCustomer({ id: 'C-NONE', code: 'NONE', name: '无交集客户', short: '无交集', bizOwners: ['钱七'] })
    const p = fixture({ bizOwners: ['林川'] })
    const before = PROJECTS.length
    PROJECTS.push(p)
    const { app, el } = await mountDrawer(p)
    await pickCustomer(el, '无交集（NONE）')
    expect(chipTexts(el, '商务负责人')).toEqual([])
    button(el, '保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(el.textContent).toContain('请填写：商务负责人')
    expect(toasts.some((t) => t.kind === 'err' && t.msg.includes('商务负责人'))).toBe(true)
    expect(PROJECTS.find((x) => x.id === p.id)?.customer).toBe('C-OLD')
    expect(PROJECTS.find((x) => x.id === p.id)?.bizOwners).toEqual(['林川'])
    app.unmount()
    el.remove()
    PROJECTS.splice(before)
  })
})
