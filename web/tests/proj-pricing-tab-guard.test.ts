// @vitest-environment jsdom
// 项目计价页签: 区间行编辑/删除按钮受 project.price 权限点控制; 区间保存失败保持弹窗开启不丢输入.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, nextTick, type App as VueApp } from 'vue'

vi.hoisted(() => { vi.stubEnv('VITE_API_DOMAINS', 'mock') })
const mocks = vi.hoisted(() => ({ saveRange: vi.fn(), deleteRange: vi.fn() }))
vi.mock('@/data/projects', async (importOriginal) => {
  const orig = await importOriginal<typeof import('@/data/projects')>()
  return { ...orig, saveRange: mocks.saveRange, deleteRange: mocks.deleteRange }
})

import ProjPricingTab from '@/components/ProjPricingTab.vue'
import { PRICE_CHANGE_REASON_MSG } from '@/biz/pricing'
import type { Project } from '@/data/projects'
import { clearToasts, toasts } from '@/stores/toast'

const SESSION_KEY = 'oa-copy.session'
const project = (): Project => ({
  id: 'P1', name: '假项目', pricing: [], pricingRows: [], pricingLogs: [],
  lines: [],
  parties: [{
    sup: 'S001',
    items: [{ type: '语音转写', unit: '条', stage: '标注', ap: 5, done: 0,
      ranges: [{ ap: 5, ar: null, from: '2026-01-01', to: '2026-12-31' }] }],
  }],
}) as unknown as Project

let mounted: { app: VueApp, host: HTMLElement } | null = null
const flush = async (): Promise<void> => {
  for (let i = 0; i < 4; i++) { await nextTick(); await Promise.resolve() }
}
function mount(p: Project, can: string[]): HTMLElement {
  localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '项目经理', can }))
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(ProjPricingTab, { project: p })
  app.use(createPinia())
  app.mount(host)
  mounted = { app, host }
  return host
}
const buttonsOf = (host: HTMLElement): HTMLButtonElement[] =>
  [...host.querySelectorAll<HTMLButtonElement>('button')]

beforeEach(() => {
  mounted = null
  mocks.saveRange.mockReset()
  mocks.deleteRange.mockReset()
  clearToasts()
})
afterEach(() => {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
})

describe('ProjPricingTab 权限点与保存失败保窗', () => {
  it('无 project.price 权限点时区间行编辑/删除按钮不可见; 有权限点可见', async () => {
    const denied = mount(project(), [])
    await flush()
    expect(buttonsOf(denied).some((b) => b.textContent?.trim() === '编辑')).toBe(false)
    expect(buttonsOf(denied).some((b) => b.textContent?.trim() === '删除')).toBe(false)
    expect(buttonsOf(denied).some((b) => b.textContent?.includes('新增区间'))).toBe(false)
    mounted?.app.unmount()
    mounted?.host.remove()
    mounted = null

    const allowed = mount(project(), ['project.price'])
    await flush()
    expect(buttonsOf(allowed).some((b) => b.textContent?.trim() === '编辑')).toBe(true)
    expect(buttonsOf(allowed).some((b) => b.textContent?.trim() === '删除')).toBe(true)
  })

  it('区间保存失败时弹窗保持开启且保留用户输入', async () => {
    mocks.saveRange.mockRejectedValue(new Error('后端拒绝保存'))
    const host = mount(project(), ['project.price'])
    await flush()
    buttonsOf(host).find((b) => b.textContent?.trim() === '编辑')!.click()
    await flush()
    expect(host.textContent).toContain('编辑价格区间')
    const apInput = [...host.querySelectorAll<HTMLInputElement>('input.inp')]
      .find((i) => i.value === '5')!
    apInput.value = '6.5'
    apInput.dispatchEvent(new Event('input'))
    const reasonLab = [...host.querySelectorAll('label')].find((l) => (l.textContent ?? '').includes('调价原因'))!
    const reasonInput = reasonLab.parentElement!.querySelector<HTMLInputElement>('input')!
    reasonInput.value = '调价'
    reasonInput.dispatchEvent(new Event('input'))
    await flush()
    buttonsOf(host).find((b) => b.textContent?.includes('确定'))!.click()
    await flush()
    expect(mocks.saveRange).toHaveBeenCalled()
    expect(host.textContent).toContain('编辑价格区间')
    const still = [...host.querySelectorAll<HTMLInputElement>('input.inp')]
      .find((i) => i.value === '6.5')
    expect(still, '保存失败后用户输入仍在').toBeTruthy()
  })

  it('删除区间缺原因或服务端失败时确认弹窗保持开启、保留已填原因并经 toast 统一提示错误; 成功后关闭', async () => {
    mocks.deleteRange.mockRejectedValueOnce(new Error(PRICE_CHANGE_REASON_MSG))
    const host = mount(project(), ['project.price'])
    await flush()
    buttonsOf(host).find((b) => b.textContent?.trim() === '删除')!.click()
    await flush()
    expect(host.textContent).toContain('删除价格区间')
    const reasonLab = [...host.querySelectorAll('label')].find((l) => (l.textContent ?? '').includes('调价原因'))!
    const reasonInput = reasonLab.parentElement!.querySelector<HTMLInputElement>('input')!
    buttonsOf(host).find((b) => b.textContent?.includes('确认删除'))!.click()
    await flush()
    expect(mocks.deleteRange).toHaveBeenCalledWith('P1', 'S001', expect.any(String), 0, 0, '')
    expect(host.textContent).toContain('删除价格区间')
    expect(host.textContent).not.toContain(PRICE_CHANGE_REASON_MSG)
    expect(toasts.filter((t) => t.kind === 'err' && t.msg === PRICE_CHANGE_REASON_MSG)).toHaveLength(1)
    expect(reasonInput.value).toBe('')

    clearToasts()
    reasonInput.value = '取消区间'
    reasonInput.dispatchEvent(new Event('input'))
    await flush()
    mocks.deleteRange.mockRejectedValueOnce(new Error('后端拒绝删除'))
    buttonsOf(host).find((b) => b.textContent?.includes('确认删除'))!.click()
    await flush()
    expect(mocks.deleteRange).toHaveBeenLastCalledWith('P1', 'S001', expect.any(String), 0, 0, '取消区间')
    expect(host.textContent).toContain('删除价格区间')
    expect(host.textContent).not.toContain('后端拒绝删除')
    expect(reasonInput.value).toBe('取消区间')
    expect(toasts.filter((t) => t.kind === 'err' && t.msg.includes('后端拒绝删除'))).toHaveLength(1)

    clearToasts()
    mocks.deleteRange.mockResolvedValueOnce(project())
    buttonsOf(host).find((b) => b.textContent?.includes('确认删除'))!.click()
    await flush()
    expect(host.textContent).not.toContain('删除价格区间')
    expect(toasts.some((t) => t.kind === 'ok' && t.msg === '价格区间已删除')).toBe(true)
  })
})
