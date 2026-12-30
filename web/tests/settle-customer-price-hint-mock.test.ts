// @vitest-environment jsdom
// 10 客户结算调价提示 mock 轨: VITE_API_DOMAINS=mock 下 mock 轨仍按调价台账显示曾调价,
// 点开可见原报价/当前承接单价与实际结算单价, 无需真实后端.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import SettleCustomerDetailDrawer from '@/components/SettleCustomerDetailDrawer.vue'
import { currentMonth } from '@/biz/settleCustomer'
import { PROJECTS, createProject, updateProject, type Project } from '@/data/projects'
import { resetMockPricingHistory } from '@/data/pricingHistory'
import { flushPromises } from './helpers/flushPromises'

const CUR = currentMonth()

function pricingRow(ar: number) {
  return {
    id: 'CP-M1', customerPricingId: 'CP-M1', customerStageId: '1', customerStageName: '数据采集+标注',
    type: '内容审核', unit: '条', queue: 'Q-01', ar, est: 10, people: 1, remark: '',
    stages: [{
      stage: '标注',
      details: [{
        id: 'D-M1', comboId: 'D-M1', type: '内容审核', unit: '条', queue: 'Q-01', remark: '',
        ap: 2, baseDone: 0, doneManual: 0, done: 0,
      }],
    }],
  }
}

async function makePricedProject(): Promise<Project> {
  const created = await createProject({
    name: '调价提示mock界面项目', customer: 'C1', pm: '沈枭雄', pms: ['沈枭雄'],
    bizOwners: ['白慧娟'], started: '2026-01-01', deadline: '', accuracy: '', insiders: 0,
    members: [], tags: [], stages: ['标注'], customerStages: ['1'], pricingRows: [pricingRow(10)],
  })
  const p = PROJECTS.find((x) => x.id === created.id)!
  await updateProject(p.id, {
    name: p.name, customer: p.customer, pm: p.pm, pms: p.pms ?? [p.pm],
    bizOwners: p.bizOwners ?? [], started: p.started, deadline: p.deadline,
    accuracy: p.accuracy, insiders: p.insiders, members: p.members ?? [], tags: p.tags,
    stages: p.stages, customerStages: p.customerStageIds ?? ['1'],
    pricingRows: p.pricingRows!.map((r) => ({
      ...r, ar: 12,
      stages: r.stages.map((s) => ({ ...s, details: (s.details ?? []).map((d) => ({ ...d })) })),
    })),
    reason: '客户议价上调',
  })
  return p
}

interface Host { el: HTMLDivElement; app: App; projectId: string }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
  await flushPromises()
  await nextTick()
}

async function mountDrawer(p: Project): Promise<HTMLElement> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const state = reactive({ open: false })
  const app = createApp({
    render: () => h(SettleCustomerDetailDrawer, {
      project: p, month: CUR, open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.mount(el)
  hosts.push({ el, app, projectId: p.id })
  state.open = true
  await tick()
  return el
}

beforeEach(() => {
  resetMockPricingHistory()
  localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' }))
})

afterEach(() => {
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
    const i = PROJECTS.findIndex((p) => p.id === h.projectId)
    if (i >= 0) PROJECTS.splice(i, 1)
  }
  document.body.innerHTML = ''
  resetMockPricingHistory()
  localStorage.removeItem('oa-copy.session')
})

describe('10 客户结算调价提示 (mock 轨)', () => {
  it('mock 调价后结算明细显示曾调价并可查看原报价与当前承接单价', async () => {
    const p = await makePricedProject()
    const el = await mountDrawer(p)
    const hint = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => (b.textContent ?? '').trim() === '曾调价')
    expect(hint).toBeTruthy()
    hint!.click()
    await tick()
    const panel = [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')]
      .find((x) => x.classList.contains('z-[70]') && (x.textContent ?? '').includes('调价历史'))
    expect(panel).toBeTruthy()
    const text = (panel!.textContent ?? '').replace(/\s+/g, '')
    expect(text).toContain('原报价：10')
    expect(text).toContain('当前承接单价：12')
    expect(text).toContain('实际客户结算单价：12')
    expect(text).toContain('原因：客户议价上调')
  })
})
