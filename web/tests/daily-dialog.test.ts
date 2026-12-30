// @vitest-environment jsdom
// 工单 04: 项目日报居中弹窗行为测试 (TDD)
// 覆盖: Drawer variant="dialog" 契约、ProjDailyTab 单日只读明细居中弹窗与来源状态保留、
//       ProjDailyModal 填写/补填居中表单弹窗（初值/弃改确认/提交中保护/失败保留输入/成功 saved）
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick, reactive, type App } from 'vue'
import { createPinia } from 'pinia'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import Drawer from '@/components/Drawer.vue'
import ProjDailyTab from '@/components/ProjDailyTab.vue'
import ProjDailyModal from '@/components/ProjDailyModal.vue'
import { PROJECTS, type Project } from '@/data/projects'
import * as projectsData from '@/data/projects'

const mounted: Array<{ app: App; el: HTMLDivElement }> = []

function mountApp(render: () => ReturnType<typeof h>, opts: { pinia?: boolean } = {}): { app: App; el: HTMLDivElement } {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp({ render })
  if (opts.pinia) app.use(createPinia())
  app.mount(el)
  const handle = { app, el }
  mounted.push(handle)
  return handle
}

async function settle(rounds = 4): Promise<void> {
  for (let i = 0; i < rounds; i += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

function btnByText(el: HTMLElement, text: string): HTMLButtonElement {
  const hit = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === text || b.textContent?.trim().includes(text))
  if (!hit) throw new Error(`未找到按钮: ${text}`)
  return hit
}

function backdropOf(el: HTMLElement): HTMLElement {
  const hit = [...el.querySelectorAll<HTMLElement>('div')].find((d) => d.className.includes('bg-ink/35'))
  if (!hit) throw new Error('未找到遮罩层')
  return hit
}

function makeProject(): Project {
  const base = PROJECTS.find((p) => p.parties.length && p.parties[0]!.items.length)!
  const sup = base.parties[0]!.sup
  const item = base.parties[0]!.items[0]!
  return {
    ...JSON.parse(JSON.stringify(base)),
    id: 'project-t04-daily',
    name: '工单04测试项目',
    daily: [
      {
        date: '2026-10-12',
        sup: '__ALL__',
        by: '测试人',
        quality: 96,
        remark: '既有备注',
        items: [{ type: item.type, unit: item.unit, qty: 120 }],
        heads: { 验收: 4 },
      },
      {
        date: '2026-10-11',
        sup,
        by: '测试人',
        quality: 90,
        items: [{ type: item.type, unit: item.unit, qty: 80 }],
        heads: { 验收: 2 },
      },
    ],
  } as Project
}

beforeEach(() => {
  document.body.innerHTML = ''
})

afterEach(() => {
  while (mounted.length) {
    const m = mounted.pop()!
    m.app.unmount()
    m.el.remove()
  }
  vi.restoreAllMocks()
})

describe('Drawer variant="dialog" 居中弹窗契约', () => {
  it('使用居中布局、role="dialog"、aria-modal="true"，保留默认 drawer 兼容', async () => {
    const d = mountApp(() => h(Drawer, { open: true, title: '居中测试', variant: 'dialog', size: 'md' }, {
      default: () => h('div', '弹窗正文'),
    }))
    await settle()
    const root = d.el.querySelector('[role="dialog"]')
    expect(root).toBeTruthy()
    expect(root?.getAttribute('aria-modal')).toBe('true')
    expect(root?.className).toContain('grid')
    expect(root?.className).toContain('place-items-center')
    expect(d.el.innerHTML).toContain('rounded-[14px]')
    expect(d.el.textContent).toContain('居中测试')
    expect(d.el.textContent).toContain('弹窗正文')

    const side = mountApp(() => h(Drawer, { open: true, title: '侧边测试' }, {
      default: () => h('div', '抽屉正文'),
    }))
    await settle()
    expect(side.el.querySelector('[role="dialog"]')).toBeNull()
    expect(side.el.innerHTML).toContain('right-0')
  })

  it('dialog 态继承 dirty 判脏与 busy 拦关协议', async () => {
    const closed: number[] = []
    const m = mountApp(() => h(Drawer, {
      open: true,
      title: '有改动弹窗',
      variant: 'dialog',
      dirty: true,
      onClose: () => { closed.push(1) },
    }, { default: () => h('div', '正文') }))
    await settle()
    backdropOf(m.el).click()
    await settle()
    expect(m.el.textContent).toContain('放弃未保存的修改？')
    expect(closed).toHaveLength(0)

    btnByText(m.el, '继续编辑').click()
    await settle()
    expect(m.el.textContent).not.toContain('放弃未保存的修改？')

    m.el.querySelector<HTMLButtonElement>('button.icon-btn')!.click()
    await settle()
    expect(m.el.textContent).toContain('放弃未保存的修改？')
    btnByText(m.el, '放弃并关闭').click()
    await settle()
    expect(closed).toHaveLength(1)

    const busyClosed: number[] = []
    const b = mountApp(() => h(Drawer, {
      open: true,
      title: '提交中弹窗',
      variant: 'dialog',
      dirty: true,
      busy: true,
      onClose: () => { busyClosed.push(1) },
    }, { default: () => h('div', '正文') }))
    await settle()
    backdropOf(b.el).click()
    b.el.querySelector<HTMLButtonElement>('button.icon-btn')!.click()
    await settle()
    expect(b.el.textContent).toContain('提交中弹窗')
    expect(busyClosed).toHaveLength(0)
  })
})

describe('ProjDailyTab 单日只读明细居中弹窗', () => {
  it('点日期打开居中只读明细，展示项目/日期/日产量/合格率/投产人力/计价明细/环节人力，关闭后保留搜索与勾选', async () => {
    const project = makeProject()
    const item = project.parties[0]!.items[0]!
    const m = mountApp(() => h(ProjDailyTab, { project }), { pinia: true })
    await settle()

    // 设置搜索条件并验证只保留 2026-10-12 (OaSearch 防抖 300ms，回车立即落值)
    const search = m.el.querySelector<HTMLInputElement>('input[placeholder*="搜索日期"]')!
    search.value = '2026-10-12'
    search.dispatchEvent(new Event('input'))
    search.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await settle()
    expect(m.el.querySelectorAll('tbody tr')).toHaveLength(1)

    // 点日期打开居中只读明细弹窗
    const dateBtn = [...m.el.querySelectorAll<HTMLButtonElement>('tbody button')].find((b) => b.textContent?.trim() === '2026-10-12')!
    dateBtn.click()
    await settle()

    const dialog = m.el.querySelector('[role="dialog"]')
    expect(dialog).toBeTruthy()
    expect(dialog?.getAttribute('aria-modal')).toBe('true')
    expect(dialog?.textContent).toContain('日报明细 · 2026-10-12')
    expect(dialog?.textContent).toContain('工单04测试项目')
    expect(dialog?.textContent).toContain('120')
    expect(dialog?.textContent).toContain('96')
    expect(dialog?.textContent).toContain('4')
    expect(dialog?.textContent).toContain(`${item.type} · ${item.unit}`)
    expect(dialog?.textContent).toContain('验收')

    // 关闭后搜索条件与行列表保留
    btnByText(dialog as HTMLElement, '关闭').click()
    await settle()
    expect(m.el.querySelector('[role="dialog"]')).toBeNull()
    expect(search.value).toBe('2026-10-12')
    expect(m.el.querySelectorAll('tbody tr')).toHaveLength(1)
  })
})

describe('ProjDailyModal 填写/补填居中弹窗', () => {
  it('指定日期打开时为居中弹窗并带出既有初值；改动后点遮罩/× 弹弃改确认', async () => {
    const project = makeProject()
    const state = reactive({ open: true, date: '2026-10-12' })
    const closed: number[] = []
    const m = mountApp(() => h(ProjDailyModal, {
      open: state.open,
      project,
      date: state.date,
      onClose: () => { closed.push(1); state.open = false },
    }), { pinia: true })
    await settle()

    const dialog = m.el.querySelector('[role="dialog"]')
    expect(dialog).toBeTruthy()
    expect(dialog?.textContent).toContain('修改日报')
    expect(dialog?.textContent).toContain('保存即覆盖')
    expect(dialog?.textContent).toContain('工单04测试项目')

    const inputs = [...dialog!.querySelectorAll<HTMLInputElement>('input')]
    expect(inputs.some((i) => i.value === '96')).toBe(true)
    expect(inputs.some((i) => i.value === '既有备注')).toBe(true)

    // 修改备注后点遮罩应弹弃改确认
    const remarkInput = inputs.find((i) => i.value === '既有备注')!
    remarkInput.value = '修改后的备注'
    remarkInput.dispatchEvent(new Event('input'))
    await settle()

    backdropOf(m.el).click()
    await settle()
    expect(m.el.textContent).toContain('放弃未保存的修改？')
    expect(closed).toHaveLength(0)
  })

  it('提交中禁用取消并防止重复提交与误关；失败时保留输入；成功时发出 saved', async () => {
    const project = makeProject()
    let rejectFn!: (err: Error) => void
    const addSpy = vi.spyOn(projectsData, 'addDaily').mockImplementationOnce(() => new Promise<Project>((_, reject) => {
      rejectFn = reject
    }))
    const closed: number[] = []
    const saved: number[] = []
    const m = mountApp(() => h(ProjDailyModal, {
      open: true,
      project,
      date: '2026-10-12',
      onClose: () => { closed.push(1) },
      onSaved: () => { saved.push(1) },
    }), { pinia: true })
    await settle()

    const dialog = m.el.querySelector('[role="dialog"]') as HTMLElement
    const remarkInput = [...dialog.querySelectorAll<HTMLInputElement>('input')].find((i) => i.value === '既有备注')!
    remarkInput.value = '待保存内容'
    remarkInput.dispatchEvent(new Event('input'))
    await settle()

    const saveBtn = btnByText(dialog, '保存')
    const cancelBtn = btnByText(dialog, '取消')
    saveBtn.click()
    await settle()

    // 提交中防重复提交与误关
    expect(addSpy).toHaveBeenCalledTimes(1)
    expect(cancelBtn.disabled).toBe(true)
    cancelBtn.click()
    backdropOf(m.el).click()
    m.el.querySelector<HTMLButtonElement>('button.icon-btn')!.click()
    await settle()
    expect(closed).toHaveLength(0)

    // 失败时保留输入且不关窗
    rejectFn(new Error('模拟保存失败'))
    await settle(6)
    expect(saved).toHaveLength(0)
    expect(closed).toHaveLength(0)
    expect(remarkInput.value).toBe('待保存内容')
    expect(cancelBtn.disabled).toBe(false)

    // 再次提交成功
    addSpy.mockResolvedValueOnce(project)
    saveBtn.click()
    await settle(6)
    expect(addSpy).toHaveBeenCalledTimes(2)
    expect(saved).toHaveLength(1)
  })
})
