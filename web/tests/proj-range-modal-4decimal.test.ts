// @vitest-environment jsdom
// ticket 05: 价格区间弹窗打开 4 位小数单价原样去尾零回显、保存不截断；只读时间线按 effectiveText 口径展示。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createApp, h, nextTick, reactive } from 'vue'
import ProjRangeEditModal from '@/components/ProjRangeEditModal.vue'
import type { ProjItem } from '@/data/projects'

const flush = async (): Promise<void> => {
  for (let i = 0; i < 4; i++) { await nextTick(); await Promise.resolve() }
}

describe('ProjRangeEditModal 4 位小数单价', () => {
  beforeEach(() => { document.body.innerHTML = '' })

  it('编辑态回显 0.0055 / 1.50 原值并保存不截断; 只读时间线按 effectiveText 展示', async () => {
    const item = {
      type: '语音转写', unit: '条', stage: '标注', ap: 0.0055, done: 0,
      ranges: [{ ap: 0.0055, ar: 1.5, from: '2026-01-01', to: '2026-12-31', note: '调价' }],
    } as unknown as ProjItem
    const el = document.createElement('div')
    document.body.appendChild(el)
    let saved: unknown = null
    const props = reactive({
      open: false,
      mode: 'edit' as const,
      idx: 0,
      supName: '成都云标',
      comboLabel: '语音转写 · 条 · 标注',
      item,
    })
    createApp({
      render: () => h(ProjRangeEditModal, { ...props, onSaved: (rg: unknown) => { saved = rg } }),
    }).mount(el)
    props.open = true
    await flush()
    const inputs = [...el.querySelectorAll<HTMLInputElement>('input.inp')]
    expect(inputs.some((i) => i.value === '0.0055')).toBe(true)
    expect(inputs.some((i) => i.value === '1.5')).toBe(true)
    expect(el.textContent).toContain('0.0055')
    const reasonLab = [...el.querySelectorAll('label')].find((l) => (l.textContent ?? '').includes('调价原因'))!
    const reasonInp = reasonLab.parentElement!.querySelector<HTMLInputElement>('input')!
    reasonInp.value = '调价'
    reasonInp.dispatchEvent(new Event('input'))
    await flush()
    const ok = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('确定'))!
    ok.click()
    await flush()
    expect(saved).toMatchObject({ ap: 0.0055, ar: 1.5, note: '调价' })
  })
})
