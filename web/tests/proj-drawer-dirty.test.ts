// @vitest-environment jsdom
// 项目维护基础信息抽屉 (ProjEditDrawer) 遮罩/× 判脏行为钉 (2026-12-22 抽屉遮罩判脏刀):
// 特质例子表: clean 点遮罩直接关; 改字段点遮罩/× 弹 ConfirmBox; 继续编辑留原地; 放弃并关闭才关; 底部取消钮直接关。
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick, reactive, type App } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ProjEditDrawer from '@/components/ProjEditDrawer.vue'
import type { Project } from '@/data/projects'

afterEach(() => {
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

function fixtureProject(): Project {
  return {
    id: 'project-20261222-01', name: '判脏测试项目', pm: '沈枭雄', state: '执行中',
    customer: 'C101', customerName: '测试客户', started: '2026-01-01', deadline: '', accuracy: '',
    createdAt: '2026-01-01', parties: [], pricing: [], stages: [], tags: [], insiders: 0, logs: [],
    pms: ['沈枭雄'], bizOwners: ['林川'],
  }
}

async function settle(): Promise<void> {
  for (let i = 0; i < 6; i += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

interface Mounted { app: App; el: HTMLElement; state: { open: boolean; project: Project | null } }

function mountDrawer(): Mounted {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
  const el = document.createElement('div')
  document.body.appendChild(el)
  const state = reactive<{ open: boolean; project: Project | null }>({ open: false, project: null })
  const app = createApp({
    render: () => h(ProjEditDrawer as never, {
      open: state.open,
      project: state.project,
      onClose: () => { state.open = false },
    }),
  })
  app.mount(el)
  state.project = fixtureProject()
  state.open = true
  return { app, el, state }
}

const backdrop = (el: HTMLElement): HTMLElement => {
  const hit = [...el.querySelectorAll<HTMLElement>('div')].find((d) => d.className.includes('bg-ink/35'))
  if (!hit) throw new Error('遮罩未渲染')
  return hit
}
const nameInput = (el: HTMLElement): HTMLInputElement => {
  const label = [...el.querySelectorAll('label')].find((l) => l.textContent?.includes('项目名称'))
  const inp = label?.parentElement?.querySelector<HTMLInputElement>('input')
  if (!inp) throw new Error('项目名称输入框未渲染')
  return inp
}
const btnByText = (el: HTMLElement, text: string): HTMLButtonElement => {
  const btn = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim().includes(text))
  if (!btn) throw new Error(`钮未渲染: ${text}`)
  return btn
}

describe('ProjEditDrawer 遮罩/× 判脏', () => {
  it('未改动: 点遮罩直接关 (不弹 ConfirmBox)', async () => {
    const m = mountDrawer()
    await settle()
    expect(m.el.innerHTML).toContain('维护项目信息')

    backdrop(m.el).click()
    await settle()
    expect(m.el.innerHTML).not.toContain('放弃未保存的修改？')
    expect(m.el.innerHTML).not.toContain('维护项目信息')
    expect(m.state.open).toBe(false)
    m.app.unmount()
    m.el.remove()
  })

  it('改了项目名称: 点遮罩弹确认, 继续编辑留原地且保留修改, 放弃并关闭才关', async () => {
    const m = mountDrawer()
    await settle()
    expect(nameInput(m.el).value).toBe('判脏测试项目')

    const inp = nameInput(m.el)
    inp.value = '改名后的项目'
    inp.dispatchEvent(new Event('input'))
    await settle()
    expect((nameInput(m.el) as HTMLInputElement).value).toBe('改名后的项目')

    backdrop(m.el).click()
    await settle()
    expect(m.el.innerHTML).toContain('放弃未保存的修改？')
    expect(m.el.innerHTML).toContain('关闭后本次填写的内容将丢失。')
    expect(m.state.open).toBe(true)

    btnByText(m.el, '继续编辑').click()
    await settle()
    expect(m.el.innerHTML).not.toContain('放弃未保存的修改？')
    expect(m.el.innerHTML).toContain('维护项目信息')
    expect((nameInput(m.el) as HTMLInputElement).value).toBe('改名后的项目')

    backdrop(m.el).click()
    await settle()
    btnByText(m.el, '放弃并关闭').click()
    await settle()
    expect(m.el.innerHTML).not.toContain('维护项目信息')
    expect(m.state.open).toBe(false)
    m.app.unmount()
    m.el.remove()
  })

  it('改了项目名称后改回原值: 视为无改动, 点遮罩直接关', async () => {
    const m = mountDrawer()
    await settle()

    const inp = nameInput(m.el)
    inp.value = '临时改名'
    inp.dispatchEvent(new Event('input'))
    await settle()
    const inp2 = nameInput(m.el)
    inp2.value = '判脏测试项目'
    inp2.dispatchEvent(new Event('input'))
    await settle()

    backdrop(m.el).click()
    await settle()
    expect(m.el.innerHTML).not.toContain('放弃未保存的修改？')
    expect(m.el.innerHTML).not.toContain('维护项目信息')
    expect(m.state.open).toBe(false)
    m.app.unmount()
    m.el.remove()
  })

  it('改了字段点底部取消钮: 直接关闭 (取消=明确弃改, 不弹确认); 点 × 则弹确认', async () => {
    const m = mountDrawer()
    await settle()

    const inp = nameInput(m.el)
    inp.value = '取消直接关'
    inp.dispatchEvent(new Event('input'))
    await settle()

    btnByText(m.el, '取消').click()
    await settle()
    expect(m.el.innerHTML).not.toContain('放弃未保存的修改？')
    expect(m.el.innerHTML).not.toContain('维护项目信息')
    m.app.unmount()
    m.el.remove()

    const m2 = mountDrawer()
    await settle()
    const inp2 = nameInput(m2.el)
    inp2.value = '点×要确认'
    inp2.dispatchEvent(new Event('input'))
    await settle()
    const closeBtn = m2.el.querySelector<HTMLButtonElement>('button[aria-label="关闭"]')
    if (!closeBtn) throw new Error('× 钮未渲染')
    closeBtn.click()
    await settle()
    expect(m2.el.innerHTML).toContain('放弃未保存的修改？')
    expect(m2.state.open).toBe(true)
    btnByText(m2.el, '放弃并关闭').click()
    await settle()
    expect(m2.state.open).toBe(false)
    m2.app.unmount()
    m2.el.remove()
  })
})