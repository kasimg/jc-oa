// @vitest-environment jsdom
// 供应商完善闸 P2 (2026-10-18) + 材料过期闸 B4 (2026-10-19): 「新增供应商」候选过滤补钉 ——
// 候选 = 启用 ∧ 材料未过期 (supUsableOf) ∧ 未挂本项目
// (非启用/材料过期档不得出现在候选, 与后端 PRJ-0031/PRJ-0034 同口径)。
import { createApp, h, nextTick, reactive } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ProjAddSupplierModal from '@/components/ProjAddSupplierModal.vue'
import { PROJECTS, createProject, type Project } from '@/data/projects'
import { SUPPLIERS } from '@/data/suppliers'
import { toasts } from '@/stores/toast'

const D101 = PROJECTS.find((p) => p.id === 'PRJ-D101') as Project

/** 真实调用方同形: 先挂一枚 false 的 open, 点了才翻 true (candidates 在 watch(open) 里铺) */
async function mountModal(project: Project): Promise<HTMLDivElement> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const props = reactive({ open: false, project })
  createApp({ render: () => h(ProjAddSupplierModal, props) }).mount(el)
  props.open = true
  await nextTick()
  await nextTick()
  return el
}
const nameOf = (id: string): string => SUPPLIERS.find((s) => s.id === id)!.name

describe('新增供应商候选过滤 (启用 ∧ 材料未过期 ∧ 未挂本项目)', () => {
  beforeEach(() => { document.body.innerHTML = '' })

  it('非启用档 (待供应商完善) 与材料过期档都不出现在候选; 未过期且未挂的都在', async () => {
    const el = await mountModal(D101)
    const text = el.textContent ?? ''
    // 种子里的待完善档 (S-0025 贵州言构等) 一家都不进候选
    for (const id of ['S-0025', 'S-0026', 'S-0027', 'S-0028', 'S-0029']) {
      expect(text).not.toContain(nameOf(id))
    }
    // 种子材料已过期的 (S-0001 三证皆过期 / S-0002 信用+证件过期 / S003 证件过期) 也不进候选
    for (const id of ['S-0001', 'S-0002', 'S003']) {
      expect(text).not.toContain(nameOf(id))
    }
    // 可发起 (启用 ∧ 材料未过期) ∧ 未挂 D101 (parties=[S001,S002]) 的照常出现
    for (const id of ['S004', 'S-0030']) {
      expect(text).toContain(nameOf(id))
    }
  })
  it('已挂在本项目的启用档也不重复出现在候选', async () => {
    const el = await mountModal(D101)
    const text = el.textContent ?? ''
    for (const id of ['S001', 'S002']) {
      expect(text).not.toContain(nameOf(id))
    }
  })
  it('材料过期档续期后回到候选 (与后端 PRJ-0034 续期放行同口径)', async () => {
    const s = SUPPLIERS.find((x) => x.id === 'S-0001')!
    const keep = { lic: s.licenseExp, credit: s.creditExp, id: s.idExp, legalId: s.legalIdExp }
    try {
      s.licenseExp = '2030-01-01'
      s.creditExp = '2030-01-01'
      s.idExp = '2030-01-01'
      s.legalIdExp = '2030-01-01' // 2026-10-30 并轨: 企业档材料行吃 legalIdExp
      const el = await mountModal(D101)
      expect(el.textContent ?? '').toContain(nameOf('S-0001'))
    } finally {
      s.licenseExp = keep.lic
      s.creditExp = keep.credit
      s.idExp = keep.id
      s.legalIdExp = keep.legalId
    }
  })

  it('多选挂入: 勾中的每家各出一张勾选表, 没勾的没有', async () => {
    const el = await mountModal(D101)
    const boxes = [...el.querySelectorAll<HTMLInputElement>('label input[type=checkbox]')]
    expect(boxes.length).toBeGreaterThanOrEqual(2)
    const blocks = (): number => el.querySelectorAll('.supplier-block').length
    // 勾第一家 → 只出这一家的明细区
    boxes[0]!.click()
    await nextTick()
    expect(blocks()).toBe(1)
    // 明细区标题带供应商名 (名字后面紧跟「 · 计价明细」)
    const firstName = boxes[0]!.closest('label')!.querySelector('span')!.textContent!.trim()
    expect(el.textContent).toContain(`${firstName} · 计价明细`)
    // 再勾第二家 → 两家各一张
    boxes[1]!.click()
    await nextTick()
    expect(blocks()).toBe(2)
    // 取消勾第一家 → 只剩一张
    boxes[0]!.click()
    await nextTick()
    expect(blocks()).toBe(1)
  })

  it('按供应商名称模糊过滤候选; 无匹配出空态, 清空 × 恢复全量', async () => {
    const el = await mountModal(D101)
    const namesInList = (): string[] => [...el.querySelectorAll('label')]
      .map((l) => l.querySelector('span')!.textContent!.trim())
    const all = namesInList()
    expect(all.length).toBeGreaterThanOrEqual(2)
    // 取一个能排除掉部分候选的连续子串 (前 2 字起, 全部命中就加长), 验的是「部分词面也能模糊命中」
    const target = all[0]!
    let kw = target.slice(0, 2)
    while (all.every((n) => n.includes(kw)) && kw.length < target.length) kw = target.slice(0, kw.length + 1)
    const expectNames = all.filter((n) => n.includes(kw))
    expect(expectNames).toContain(target)
    expect(expectNames.length).toBeLessThan(all.length)

    const input = el.querySelector<HTMLInputElement>('input[type=search]')!
    input.value = kw
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new Event('blur')) // OaSearch 失焦立即落值 (不等 300ms 防抖)
    await nextTick()
    expect(namesInList()).toEqual(expectNames)

    // 无匹配: 清单空 + 专用空态, 不出原「没有可邀请的供应商」误导文案
    input.value = '不存在的供应商名称'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new Event('blur'))
    await nextTick()
    expect(namesInList()).toEqual([])
    expect(el.textContent).toContain('没有名称包含「不存在的供应商名称」的供应商')
    expect(el.textContent).not.toContain('没有可邀请的供应商')

    // × 清空 → 全量恢复
    el.querySelector<HTMLButtonElement>('button[aria-label="清空"]')!.click()
    await nextTick()
    expect(namesInList()).toEqual(all)
  })
})

describe('新增供应商明细区 = 项目执行价格条目勾选表 (空态/已选徽标/未勾拒)', () => {
  beforeEach(() => { document.body.innerHTML = ''; toasts.splice(0) })

  async function makeProject(): Promise<Project> {
    return createProject({
      name: '新增勾选表项目', customer: 'C101', pm: '沈枭雄', started: '2026-12-17', deadline: '',
      accuracy: '', insiders: 0, members: [], tags: [], stages: ['标注'],
      customerStage: '2', customerStageName: '标注+质检', ar: 10,
      lines: [{
        stage: '标注', templateId: '1', combos: [
          { vals: { data_type: '默认', unit: '条' }, est: 100, doneManual: 0, queue: '队列一', remark: '单镜头', ap: 20 },
          { vals: { data_type: '语音转写', unit: '小时' }, est: 20, doneManual: 0 },
        ],
      }],
    })
  }

  it('项目无任何计价条目 → 明细区出空态, 无行可勾', async () => {
    const empty = await createProject({
      name: '空计价项目', customer: 'C101', pm: '沈枭雄', started: '2026-12-17', deadline: '',
      accuracy: '', insiders: 0, members: [], tags: [], stages: [], customerStage: '2',
      customerStageName: '标注+质检', pricingRows: [],
    })
    const el = await mountModal(empty)
    const box = el.querySelector<HTMLInputElement>('label input[type=checkbox]')!
    box.click()
    await nextTick()
    expect(el.querySelectorAll('.supplier-block')).toHaveLength(1)
    expect(el.textContent).toContain('没有可勾选的执行价格条目')
    expect(el.querySelectorAll('.pricing-row')).toHaveLength(0)
  })

  it('块头「已选 N 条」徽标随勾选行变化; 勾了供应商但 0 条 → 不提交 + 报至少填一条', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    const el = await mountModal(row)
    const box = el.querySelector<HTMLInputElement>('label input[type=checkbox]')!
    box.click()
    await nextTick()
    expect(el.textContent).toContain('已选 0 条')
    const rows = [...el.querySelectorAll<HTMLElement>('.pricing-row')]
    expect(rows).toHaveLength(2)
    // 勾 1 条 → 徽标 1; 再勾 1 条 → 2
    rows[0]!.querySelector<HTMLInputElement>('input[type=checkbox]')!.click()
    await nextTick()
    expect(el.textContent).toContain('已选 1 条')
    rows[1]!.querySelector<HTMLInputElement>('input[type=checkbox]')!.click()
    await nextTick()
    expect(el.textContent).toContain('已选 2 条')
    // 全部取消 → 0 条, 提交被拒 (不挂入)
    rows[0]!.querySelector<HTMLInputElement>('input[type=checkbox]')!.click()
    rows[1]!.querySelector<HTMLInputElement>('input[type=checkbox]')!.click()
    await nextTick()
    expect(el.textContent).toContain('已选 0 条')
    el.querySelector<HTMLButtonElement>('button.btn.primary')!.click()
    await nextTick()
    await nextTick()
    expect(row.parties).toHaveLength(0)
    expect(el.textContent).toContain('至少填一条计价明细（没有组合挂不进项目）')
    expect(toasts.some((t) => t.kind === 'err' && t.msg.includes('至少填一条计价明细'))).toBe(true)
    PROJECTS.splice(before)
  })

  it('列头每个供应商块只出一份 (多选两家各一份)', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    const el = await mountModal(row)
    const boxes = [...el.querySelectorAll<HTMLInputElement>('label input[type=checkbox]')]
    expect(boxes.length).toBeGreaterThanOrEqual(2)
    boxes[0]!.click()
    boxes[1]!.click()
    await nextTick()
    const blocks = [...el.querySelectorAll<HTMLElement>('.supplier-block')]
    expect(blocks).toHaveLength(2)
    expect(blocks.map((b) => (b.textContent ?? '').match(/执行环节/g)?.length ?? 0)).toEqual([1, 1])
    PROJECTS.splice(before)
  })
})
