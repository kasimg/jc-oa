// @vitest-environment jsdom
// 项目价格区间弹窗与供应商平铺计价弹窗: 提交前以定点十进制校验单价, 拒绝非数字与负数并就地提示, 不丢输入.
import { afterAll, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => { vi.stubEnv('VITE_API_DOMAINS', 'mock') })
import { createApp, h, nextTick, reactive } from 'vue'
import ProjRangeEditModal from '@/components/ProjRangeEditModal.vue'
import ProjSupplierPricingModal from '@/components/ProjSupplierPricingModal.vue'
import { PROJECTS, addParty, createProject, type ProjComboInput, type ProjItem } from '@/data/projects'

const flush = async (): Promise<void> => {
  for (let i = 0; i < 4; i++) { await nextTick(); await Promise.resolve() }
}

describe('ProjRangeEditModal 定点十进制非负校验', () => {
  beforeEach(() => { document.body.innerHTML = '' })

  it('非法文本与负数就地提示、拒绝保存且保留用户输入', async () => {
    const item = {
      type: '语音转写', unit: '条', stage: '标注', ap: 0.0055, done: 0,
      ranges: [{ ap: 0.0055, ar: 1.5, from: '2026-01-01', to: '2026-12-31', note: '调价' }],
    } as unknown as ProjItem
    const el = document.createElement('div')
    document.body.appendChild(el)
    let saved: unknown = null
    const props = reactive({
      open: false, mode: 'edit' as const, idx: 0, supName: '成都云标',
      comboLabel: '语音转写 · 条 · 标注', item,
    })
    createApp({
      render: () => h(ProjRangeEditModal, { ...props, onSaved: (rg: unknown) => { saved = rg } }),
    }).mount(el)
    props.open = true
    await flush()
    const apInput = [...el.querySelectorAll<HTMLInputElement>('input.inp')]
      .find((i) => i.value === '0.0055')!
    apInput.value = 'abc'
    apInput.dispatchEvent(new Event('input'))
    await flush()
    expect(el.textContent).toContain('需为非负数字')
    const ok = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('确定'))!
    ok.click()
    await flush()
    expect(saved).toBeNull()
    expect(apInput.value).toBe('abc')

    apInput.value = '-1'
    apInput.dispatchEvent(new Event('input'))
    await flush()
    expect(el.textContent).toContain('不能为负数')
    ok.click()
    await flush()
    expect(saved).toBeNull()

    apInput.value = '0.0055'
    apInput.dispatchEvent(new Event('input'))
    await flush()
    expect(el.textContent).not.toContain('需为非负数字')
    expect(el.textContent).not.toContain('不能为负数')
    const reasonLab = [...el.querySelectorAll('label')].find((l) => (l.textContent ?? '').includes('调价原因'))!
    const reasonInp = reasonLab.parentElement!.querySelector<HTMLInputElement>('input')!
    reasonInp.value = '调价'
    reasonInp.dispatchEvent(new Event('input'))
    await flush()
    ok.click()
    await flush()
    expect(saved).toMatchObject({ ap: 0.0055, ar: 1.5 })
  })
})

describe('ProjSupplierPricingModal 定点十进制非负校验', () => {
  const before = PROJECTS.length
  const makeProject = async (): Promise<Awaited<ReturnType<typeof createProject>>> =>
    createProject({
      name: '平铺校验项目', customer: 'C101', pm: '沈枭雄', started: '2026-12-15', deadline: '',
      accuracy: '', insiders: 0, members: [], tags: [], stages: ['标注'],
      customerStage: '2', customerStageName: '标注+质检', ar: 10,
      lines: [{ stage: '标注', templateId: '1', combos: [
        { vals: { data_type: '文本情感', unit: '条' }, est: 100, doneManual: 0 },
      ] as ProjComboInput[] }],
    })

  beforeEach(() => { document.body.innerHTML = '' })
  afterAll(() => { PROJECTS.splice(before) })

  it('非法单价就地提示、不调保存、弹窗与输入保留', async () => {
    const project = await makeProject()
    const cid = project.lines![0]!.combos[0]!.id!
    await addParty(project.id, 'S001', '成都云标', [
      { comboId: cid, type: '文本情感', unit: '条', stage: '标注', ap: 20 },
    ])
    const el = document.createElement('div')
    document.body.appendChild(el)
    const props = reactive({ open: false, project, supId: 'S001' })
    createApp({ render: () => h(ProjSupplierPricingModal, props) }).mount(el)
    props.open = true
    await flush()
    const row = [...el.querySelectorAll<HTMLElement>('.pricing-row')]
      .find((x) => (x.textContent ?? '').includes('文本情感'))!
    const input = row.querySelector<HTMLInputElement>('input.inp')!
    input.value = 'abc'
    input.dispatchEvent(new Event('input'))
    await flush()
    expect(el.textContent).toContain('需为非负数字')
    const save = el.querySelector<HTMLButtonElement>('button.btn.primary')!
    save.click()
    await flush()
    expect(el.textContent).toContain('计价明细')
    expect(project.parties[0]!.items[0]!.ap).toBe(20)

    input.value = '-2'
    input.dispatchEvent(new Event('input'))
    await flush()
    expect(el.textContent).toContain('不能为负数')
    save.click()
    await flush()
    expect(project.parties[0]!.items[0]!.ap).toBe(20)

    input.value = '25'
    input.dispatchEvent(new Event('input'))
    await flush()
    const reasonLab = [...el.querySelectorAll('label')].find((l) => (l.textContent ?? '').includes('调价原因'))!
    const reasonInp = reasonLab.parentElement!.querySelector<HTMLInputElement>('input')!
    reasonInp.value = '供应商调价'
    reasonInp.dispatchEvent(new Event('input'))
    await flush()
    save.click()
    await flush()
    expect(project.parties[0]!.items[0]!.ap).toBe(25)
  })
})
