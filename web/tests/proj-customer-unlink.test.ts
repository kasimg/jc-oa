// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, h, nextTick, reactive } from 'vue'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { CUSTOMERS, type Customer } from '@/data/customers'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, type Project } from '@/data/projects'
import { clearToasts, toasts } from '@/stores/toast'
import { bizOwnersForCustomer, customerUnlinkConsequence, needsCustomerUnlinkConfirm } from '@/biz/proj'

const CUSTOMER_SEED = JSON.parse(JSON.stringify(CUSTOMERS)) as Customer[]
const STAGE_SEED = JSON.parse(JSON.stringify(PRICING_CONFIG.customerStages)) as typeof PRICING_CONFIG.customerStages

function addCustomer(over: Partial<Customer> & { id: string }): Customer {
  const row: Customer = {
    code: over.id, name: over.id, short: over.id, industry: [], bizOwners: [], contact: '', phone: '',
    contacts: [], status: '启用', note: '', createdAt: '', invoices: [], ...over,
  }
  CUSTOMERS.push(row)
  return row
}

beforeEach(() => {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
    { id: '1', name: '标+检', stages: ['标', '检'], sortNo: 0 })
  clearToasts()
})
afterEach(() => {
  CUSTOMERS.splice(0, CUSTOMERS.length, ...JSON.parse(JSON.stringify(CUSTOMER_SEED)))
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
    ...STAGE_SEED.map((r) => ({ ...r, stages: [...r.stages] })))
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

function fixture(over: Partial<Project> = {}): Project {
  return {
    id: 'project-20261228-1', name: '换客户解除关联项目', pm: '沈枭雄', state: '执行中',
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
    customerChangeHasLinks: false, customerChangeUnlinks: [],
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

function customerBox(root: ParentNode): HTMLElement {
  const label = [...root.querySelectorAll('label')]
    .find((l) => (l.textContent ?? '').replace('*', '').trim() === '客户')
  const box = label?.parentElement?.querySelector<HTMLElement>('.oas')
  if (!box) throw new Error('客户选择器不在场')
  return box
}

async function pickCustomer(root: ParentNode, optionText: string): Promise<void> {
  const box = customerBox(root)
  box.click()
  await settle()
  const popId = box.getAttribute('aria-controls')
  const pop = (popId ? document.getElementById(popId) : null) ?? document.body.querySelector('.oa-pop') ?? box
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')]
    .find((o) => (o.textContent ?? '').includes(optionText))
  if (!opt) throw new Error(`客户候选项「${optionText}」不在场`)
  opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await settle()
}

function button(root: ParentNode, text: string): HTMLButtonElement {
  const btn = [...root.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === text
    || (b.textContent ?? '').includes(text))
  if (!btn) throw new Error(`按钮「${text}」不在场`)
  return btn
}

function dialog(): HTMLElement | null {
  return document.querySelector<HTMLElement>('[role="alertdialog"]')
}

describe('项目维护抽屉 · 换客户解除旧关联提示 (ticket 06)', () => {
  it('换客户保存前提示将解除的合同与询报价; 取消无持久变更, 确认后保存并刷新', async () => {
    addCustomer({ id: 'C-OLD', code: 'OLD', name: '原客户全称', short: '原客户', bizOwners: ['林川', '周颖'] })
    addCustomer({ id: 'C-NEW', code: 'NEW', name: '新客户全称', short: '新客户', bizOwners: ['周颖', '钱七'] })
    const p = fixture({
      customerChangeHasLinks: true,
      customerChangeUnlinks: [
        { kind: 'contract', code: 'HT-001', name: '原客户合同' },
        { kind: 'inquiry', code: 'INQ-7', name: '语音转写 · 标注' },
      ],
    })
    const before = PROJECTS.length
    PROJECTS.push(p)
    const { app, el } = await mountDrawer(p)
    await pickCustomer(el, '新客户（NEW）')
    button(el, '保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()

    const box = dialog()
    expect(box).not.toBeNull()
    expect(box?.textContent).toContain('合同 HT-001（原客户合同）')
    expect(box?.textContent).toContain('询报价记录 INQ-7（语音转写 · 标注）')
    expect(box?.textContent).toContain('原客户归属及历史保留')
    expect(PROJECTS.find((x) => x.id === p.id)?.customer).toBe('C-OLD')
    expect(PROJECTS.find((x) => x.id === p.id)?.logs).toHaveLength(0)

    button(box!, '取消').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(dialog()).toBeNull()
    expect(PROJECTS.find((x) => x.id === p.id)?.customer).toBe('C-OLD')
    expect(PROJECTS.find((x) => x.id === p.id)?.logs).toHaveLength(0)

    button(el, '保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    button(dialog()!, '确认更换并保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    const saved = PROJECTS.find((x) => x.id === p.id)!
    expect(saved.customer).toBe('C-NEW')
    expect(saved.logs).toHaveLength(1)
    expect(saved.customerChangeHasLinks).toBe(false)
    expect(saved.customerChangeUnlinks).toEqual([])
    expect(toasts.some((t) => t.msg === '已保存')).toBe(true)
    app.unmount()
    el.remove()
    PROJECTS.splice(before)
  })

  it('未更换客户时不提示也不解除关联', async () => {
    addCustomer({ id: 'C-OLD', code: 'OLD', name: '原客户全称', short: '原客户', bizOwners: ['林川', '周颖'] })
    const p = fixture({
      customerChangeHasLinks: true,
      customerChangeUnlinks: [{ kind: 'contract', code: 'HT-001', name: '原客户合同' }],
    })
    const before = PROJECTS.length
    PROJECTS.push(p)
    const { app, el } = await mountDrawer(p)
    const inp = [...el.querySelectorAll('label')]
      .find((l) => (l.textContent ?? '').trim().startsWith('项目名称'))?.parentElement
      ?.querySelector<HTMLInputElement>('input')
    inp!.value = '同客户仅改名'
    inp!.dispatchEvent(new Event('input'))
    await settle()
    button(el, '保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(dialog()).toBeNull()
    const saved = PROJECTS.find((x) => x.id === p.id)!
    expect(saved.name).toBe('同客户仅改名')
    expect(saved.customerChangeHasLinks).toBe(true)
    expect(saved.customerChangeUnlinks).toEqual([{ kind: 'contract', code: 'HT-001', name: '原客户合同' }])
    app.unmount()
    el.remove()
    PROJECTS.splice(before)
  })

  it('无可见单据详情时仅提示将解除原客户关联, 不暴露不可读单据', async () => {
    addCustomer({ id: 'C-OLD', code: 'OLD', name: '原客户全称', short: '原客户', bizOwners: ['林川'] })
    addCustomer({ id: 'C-NEW', code: 'NEW', name: '新客户全称', short: '新客户', bizOwners: ['林川'] })
    const p = fixture({
      bizOwners: ['林川'],
      customerChangeHasLinks: true,
      customerChangeUnlinks: [],
    })
    const before = PROJECTS.length
    PROJECTS.push(p)
    const { app, el } = await mountDrawer(p)
    await pickCustomer(el, '新客户（NEW）')
    button(el, '保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    const box = dialog()
    expect(box?.textContent).toContain('将解除原客户关联单据与本项目的关联')
    expect(box?.textContent).not.toContain('HT-')
    expect(box?.textContent).not.toContain('INQ-')
    app.unmount()
    el.remove()
    PROJECTS.splice(before)
  })

  it('提示文案纯函数: 列出可见单据并在无详情时给通用提示', () => {
    expect(customerUnlinkConsequence([
      { kind: 'contract', code: 'HT-9', name: '合同甲' },
      { kind: 'inquiry', code: 'INQ-3', name: '标注' },
    ])).toContain('合同 HT-9（合同甲）；询报价记录 INQ-3（标注）')
    expect(customerUnlinkConsequence([])).toContain('将解除原客户关联单据与本项目的关联')
  })

  it('确认解除关联后校验失败不残留确认态: 修正后再次保存仍须重新确认', async () => {
    addCustomer({ id: 'C-OLD', code: 'OLD', name: '原客户全称', short: '原客户', bizOwners: ['林川'] })
    addCustomer({ id: 'C-NEW', code: 'NEW', name: '新客户全称', short: '新客户', bizOwners: ['林川'] })
    const p = fixture({
      customerChangeHasLinks: true,
      customerChangeUnlinks: [{ kind: 'contract', code: 'HT-001', name: '原客户合同' }],
    })
    const before = PROJECTS.length
    PROJECTS.push(p)
    const { app, el } = await mountDrawer(p)
    await pickCustomer(el, '新客户（NEW）')
    button(el, '保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(dialog()).not.toBeNull()

    const nameInput = [...el.querySelectorAll('label')]
      .find((l) => (l.textContent ?? '').trim().startsWith('项目名称'))?.parentElement
      ?.querySelector<HTMLInputElement>('input')
    if (!nameInput) throw new Error('找不到项目名称输入框')
    nameInput.value = '新客户泄露名称'
    nameInput.dispatchEvent(new Event('input'))
    await settle()
    button(dialog()!, '确认更换并保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(dialog()).toBeNull()
    expect(PROJECTS.find((x) => x.id === p.id)?.customer).toBe('C-OLD')

    nameInput.value = '换客户解除关联项目'
    nameInput.dispatchEvent(new Event('input'))
    await settle()
    button(el, '保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(dialog()).not.toBeNull()
    button(dialog()!, '确认更换并保存').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    const saved = PROJECTS.find((x) => x.id === p.id)!
    expect(saved.customer).toBe('C-NEW')
    expect(saved.logs).toHaveLength(1)
    app.unmount()
    el.remove()
    PROJECTS.splice(before)
  })

  it('Web 复用 biz/proj 换客户联动纯函数', () => {
    expect(needsCustomerUnlinkConfirm('C1', 'C2', true, [])).toBe(true)
    expect(needsCustomerUnlinkConfirm('C1', 'C1', true, [])).toBe(false)
    expect(bizOwnersForCustomer(['林川', '周颖'], ['周颖', '钱七'])).toEqual(['周颖'])
    expect(bizOwnersForCustomer(['林川'], null)).toEqual(['林川'])
  })

  it('保存入口消费确认标志: unlink/unitReset 不跨路径残留, 取消清价同时清续确认', () => {
    const src = readFileSync(join(process.cwd(), 'src/components/ProjEditDrawer.vue'), 'utf8')
    const save = src.slice(src.indexOf('async function save()'), src.indexOf('</script>'))
    expect(save).toContain('const confirmUnlink = unlinkConfirmed')
    expect(save).toContain('unlinkConfirmed = false')
    expect(save).toContain('unitResetConfirmed = false')
    expect(save).toContain('resetCarryUnlink = confirmUnlink')
    expect(src).toContain('function cancelUnitReset()')
  })
})
