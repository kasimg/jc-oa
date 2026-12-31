// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, h, nextTick, reactive } from 'vue'

import type { Project } from '@/data/projects'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'proj'))

import { CUSTOMERS, type Customer } from '@/data/customers'

const CUSTOMER_SEED = JSON.parse(JSON.stringify(CUSTOMERS)) as Customer[]

beforeEach(() => {
  localStorage.clear()
  localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' }))
  CUSTOMERS.splice(0, CUSTOMERS.length,
    { id: 'C-OLD', code: 'OLD', name: '原客户全称', short: '原客户', industry: [], bizOwners: ['林川'],
      contact: '', phone: '', contacts: [], status: '启用', note: '', createdAt: '', invoices: [] },
    { id: 'C-NEW', code: 'NEW', name: '新客户全称', short: '新客户', industry: [], bizOwners: ['林川'],
      contact: '', phone: '', contacts: [], status: '启用', note: '', createdAt: '', invoices: [] })
  document.body.innerHTML = ''
})
afterEach(() => {
  CUSTOMERS.splice(0, CUSTOMERS.length, ...JSON.parse(JSON.stringify(CUSTOMER_SEED)))
  localStorage.clear()
  document.body.innerHTML = ''
  vi.restoreAllMocks()
})

function fixture(): Project {
  return {
    id: 'project-20261228-9', name: '被拒换客户项目', pm: '沈枭雄', state: '执行中',
    customer: 'C-OLD', customerName: '原客户全称', customerShort: '原客户',
    started: '2026-01-01', deadline: '', accuracy: '', createdAt: '2026-01-01',
    parties: [], pricing: [], stages: ['标', '检'], tags: [], insiders: 0, logs: [],
    pms: ['沈枭雄'], bizOwners: ['林川'], customerStageIds: ['1'], customerStageNames: ['标+检'],
    pricingRows: [{
      id: 'cp1', customerStageId: '1', customerStageName: '标+检', type: '语音转写', unit: '条',
      est: 10, people: 1,
      stages: [
        { stage: '标', details: [{ id: 'd1', type: '语音转写', unit: '条', ap: 3, doneManual: 0, done: 0 }] },
        { stage: '检', details: [{ id: 'd2', type: '语音转写', unit: '条', ap: 3, doneManual: 0, done: 0 }] },
      ],
    }],
    customerLocked: false, customerLockReasons: [], customerChangeGuide: '',
    customerChangeHasLinks: true,
    customerChangeUnlinks: [{ kind: 'contract', code: 'HT-REJ', name: '原客户合同' }],
  }
}

async function settle(): Promise<void> {
  for (let i = 0; i < 6; i += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

const envelope = (data: unknown) => ({
  ok: true, status: 200, json: async () => ({ code: 'OK', message: 'ok', data }),
})
const failure = (code: string, message: string) => ({
  ok: true, status: 200, json: async () => ({ code, message, data: null }),
})

describe('ProjEditDrawer 换客户确认后服务端拒绝', () => {
  it('确认解除关联后保存被拒: 展示失败原因, 不弹已保存也不 emit saved', async () => {
    const message = '项目已发生业务，不能更换所属客户：已填报项目日报。如需为新客户开展业务，请新建项目。'
    const fetchSpy = vi.fn(async (url: string) => {
      if (url.endsWith('/api/projects')) return envelope({ rows: [], hiddenColumns: {} })
      if (url.endsWith('/api/project/update')) return failure('PRJ-0079', message)
      return envelope({})
    })
    const origFetch = globalThis.fetch
    globalThis.fetch = fetchSpy as unknown as typeof fetch
    const { default: ProjEditDrawer } = await import('@/components/ProjEditDrawer.vue')
    const { clearToasts, toasts } = await import('@/stores/toast')
    clearToasts()
    let saved = 0
    const state = reactive<{ open: boolean; project: Project | null }>({ open: false, project: null })
    const app = createApp({
      setup() {
        return () => h(ProjEditDrawer as never, {
          open: state.open,
          project: state.project,
          onSaved: () => { saved += 1 },
        })
      },
    })
    app.use(createPinia())
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    state.project = fixture()
    state.open = true
    await settle()

    const customerLabel = [...el.querySelectorAll('label')]
      .find((l) => (l.textContent ?? '').replace('*', '').trim() === '客户')
    const box = customerLabel?.parentElement?.querySelector<HTMLElement>('.oas')
    expect(box).toBeTruthy()
    box!.click()
    await settle()
    const popId = box!.getAttribute('aria-controls')
    const pop = (popId ? document.getElementById(popId) : null) ?? document.body.querySelector('.oa-pop') ?? box!
    const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')]
      .find((o) => (o.textContent ?? '').includes('新客户（NEW）'))
    expect(opt).toBeTruthy()
    opt!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await settle()

    const saveBtn = [...el.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('保存'))
    saveBtn!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    const dialog = document.querySelector<HTMLElement>('[role="alertdialog"]')
    expect(dialog?.textContent).toContain('合同 HT-REJ（原客户合同）')
    expect(fetchSpy.mock.calls.some(([u]) => String(u).endsWith('/api/project/update'))).toBe(false)

    const ok = [...dialog!.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('确认更换并保存'))
    ok!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(fetchSpy.mock.calls.some(([u]) => String(u).endsWith('/api/project/update'))).toBe(true)
    expect(el.textContent).toContain('已填报项目日报')
    expect(toasts.some((t) => t.kind === 'err' && t.msg.includes('已填报项目日报'))).toBe(true)
    expect(toasts.some((t) => t.msg === '已保存')).toBe(false)
    expect(saved).toBe(0)
    app.unmount()
    el.remove()
    globalThis.fetch = origFetch
  })
})
