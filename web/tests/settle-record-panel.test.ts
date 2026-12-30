// @vitest-environment jsdom
// 结算记录列表·一批一行 (计划档 §3.1 web列表):
// W1 同批 N 张聚一行 (供应商「N 家」+名单、项目副行 batchLabel、周期/付款月去重并列、批内合计、操作仅明细);
// W2 无斑马纹/勾选列/「撤回所选」/行内动作; W3 点明细开整批抽屉 (块数/标题/页脚/家数);
// W5 多家批抽屉页脚驳回 (意见抽屉列受影响供应商, 意见必填, 整批回已回退且抽屉内各块同步);
// W9 已回退批修改重提带整批行 (单张沿用原单形态, 草稿编辑整批交回); 两处宿主 edit 通道带整批行、已回退批不删旧行;
// W12 草稿批一家未开号弹「供应商未开通账号」并点名、整批留草稿; 非发起人不显撤回; 不持 settle.reject 不显驳回。
// 另保留按发起人隔离/项目详情旧口径/记录计数 (签角标、状态选项、横幅按记录计)。
import { describe, expect, it, vi, beforeAll, afterAll } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { flushPromises } from './helpers/flushPromises'
import SettleRecordPanel from '@/components/SettleRecordPanel.vue'
import { PROJECTS } from '@/data/projects'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import type { SettleApply, SettleBill } from '@/data/settles'
import { injectSystemBaseline } from './fixtures/system-baseline'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'

const restoreBaseline = injectSystemBaseline()

const SESSION = { user: 'shenxiong', name: '沈枭雄', role: '项目经理' }
const ADMIN = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'] }
function setSession(s: Record<string, unknown>): void {
  localStorage.setItem('oa-copy.session', JSON.stringify(s))
}
beforeAll(() => setSession(SESSION))
afterAll(() => {
  localStorage.removeItem('oa-copy.session')
  restoreBaseline()
})

async function mountPanel(props: Record<string, unknown> = {}): Promise<{ app: App, el: HTMLDivElement }> {
  const app = createApp(SettleRecordPanel as never, props)
  app.use(createPinia())
  app.use(createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }] }))
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  return { app, el }
}
function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
  document.body.innerHTML = ''
}
async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}
async function click(m: { el: HTMLDivElement }, t: string, nth = 0): Promise<void> {
  const hits = [...m.el.querySelectorAll('button')].filter((b) => b.textContent?.trim() === t || b.getAttribute('aria-label') === t)
  const b = hits.at(nth)
  if (!b) throw new Error(`找不到按钮「${t}」; 实有: ${[...m.el.querySelectorAll('button')].map((x) => x.textContent?.trim() || x.getAttribute('aria-label')).join(' / ')}`)
  b.click()
  await tick()
}
async function clickIn(root: ParentNode, t: string): Promise<void> {
  const b = [...root.querySelectorAll('button')].find((x) => x.textContent?.trim() === t || x.getAttribute('aria-label') === t)
  if (!b) throw new Error(`找不到按钮「${t}」; 实有: ${[...root.querySelectorAll('button')].map((x) => x.textContent?.trim() || x.getAttribute('aria-label')).join(' / ')}`)
  b.click()
  await tick()
}
async function clickTab(m: { el: HTMLDivElement }, label: string): Promise<void> {
  const b = [...m.el.querySelectorAll('button')].find((x) => x.textContent?.trim().startsWith(label))
  if (!b) throw new Error(`找不到页签「${label}」`)
  b.click()
  await tick()
}
/** 打开状态下最后一个浮层 (抽屉/确认框) */
function topOverlay(m: { el: HTMLDivElement }): HTMLElement {
  const list = [...m.el.querySelectorAll<HTMLElement>('div.fixed.inset-0')]
  const hit = list.at(-1)
  if (!hit) throw new Error('没有打开的抽屉/浮层')
  return hit
}
function drawer(m: { el: HTMLDivElement }): HTMLElement {
  const hit = m.el.querySelector<HTMLElement>('div.fixed.inset-0')
  if (!hit) throw new Error('明细抽屉未打开')
  return hit
}
function blockCards(root: HTMLElement): HTMLElement[] {
  // 底部唯一审批节点卡 (计划档 settle-single-flow §3) 带 .afl, 不算供应商块
  return [...root.querySelectorAll<HTMLElement>('div.card')].filter((c) => !c.querySelector('.afl'))
}
async function openColPopover(m: { el: HTMLDivElement }, colKey: string): Promise<HTMLElement> {
  const trigger = m.el.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)
  if (!trigger) throw new Error(`找不到列头触发器「${colKey}」`)
  trigger.click()
  await tick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error(`列「${colKey}」表头浮层未打开`)
  return pop
}
function closeColPopover(): void {
  document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
}
async function getColFacetTexts(m: { el: HTMLDivElement }, colKey: string): Promise<string[]> {
  const pop = await openColPopover(m, colKey)
  const items = [...pop.querySelectorAll<HTMLLabelElement>('label')].map((l) => l.textContent?.replace(/\s+/g, ' ').trim() ?? '')
  closeColPopover()
  await tick()
  return items
}
async function pickColValues(m: { el: HTMLDivElement }, colKey: string, labels: string[], clearExisting = false): Promise<void> {
  const pop = await openColPopover(m, colKey)
  if (clearExisting) {
    const clearBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '清空')
    clearBtn?.click()
    await tick()
  }
  for (const label of labels) {
    const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => (l.textContent?.trim() ?? '').startsWith(label))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    if (!chk) throw new Error(`列「${colKey}」浮层里没有候选「${label}」`)
    if (!chk.checked) chk.click()
    await tick()
  }
  const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
  if (!okBtn) throw new Error('浮层缺少确定按钮')
  okBtn.click()
  await tick()
}
async function clearColViaPopover(m: { el: HTMLDivElement }, colKey: string): Promise<void> {
  const pop = await openColPopover(m, colKey)
  const resetBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '重置本列')
  if (!resetBtn) throw new Error('浮层缺少重置本列按钮')
  resetBtn.click()
  await tick()
}
async function pickState(m: { el: HTMLDivElement }, label: string): Promise<void> {
  await pickColValues(m, 'state', [label])
}
async function supplyOptions(m: { el: HTMLDivElement }): Promise<string[]> {
  return getColFacetTexts(m, 'state')
}
function rowOf(m: { el: HTMLDivElement }, text: string): Element | undefined {
  return [...m.el.querySelectorAll('tbody tr')].find((tr) => tr.textContent?.includes(text))
}
function countOf(text: string, s: string): number {
  return text.split(s).length - 1
}
function setInput(el: HTMLTextAreaElement, value: string): void {
  el.value = value
  el.dispatchEvent(new Event('input'))
}

const SEED_BACKUP = [...SETTLE_APPLIES.map((a) => ({ ...a }))]
function seed(rows: SettleApply[]): void {
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...rows.map((r) => ({ ...r })))
}
afterAll(() => {
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...SEED_BACKUP)
})

function mk(p: Partial<SettleApply> & { id: string }): SettleApply {
  return {
    at: '2026-11-01 10:00', pm: '沈枭雄', sup: 'S001', proj: 'PRJ-D101', month: '2026-07',
    payMonth: '2026-08', payer: '镇江嘉创', way: '月中月末各半', state: '待商务审批', ver: 1,
    note: '', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.8, amount: 80, coef: 100, bonus: 0, note: '' }],
    ...p,
  } as SettleApply
}
/** 一批三家 (BT-202611-001), 各 80 元; 默认同名周期, 可按行覆盖 */
function batch3(over: Partial<SettleApply> = {}): SettleApply[] {
  const sups = [
    ['S001', '成都云标数据服务有限公司'],
    ['S002', '西安数联标注科技有限公司'],
    ['S003', '马尼拉 BPO 有限公司'],
  ] as const
  return ['SA-2611-101', 'SA-2611-102', 'SA-2611-103'].map((id, i) => mk({
    id, batch: 'BT-202611-001', sup: sups[i]![0], supplierName: sups[i]![1], ...over,
  }))
}

describe('W1 一批一行聚批展示', () => {
  it('按项目名称模糊搜索，命中后保留整批', async () => {
    const project = PROJECTS.find((p) => p.id === 'PRJ-D101')!
    seed([...batch3(), mk({ id: 'SA-2611-999', proj: 'PRJ-D104', supplierName: '另一家供应商' })])
    const m = await mountPanel()
    try {
      const input = m.el.querySelector<HTMLInputElement>('input[placeholder^="搜索"]')!
      input.value = `  ${project.name.slice(-4)}  `
      input.dispatchEvent(new Event('input'))
      input.dispatchEvent(new Event('blur'))
      await tick()
      expect(rowOf(m, '马尼拉 BPO 有限公司')).toBeDefined()
      expect(rowOf(m, '另一家供应商')).toBeUndefined()
    } finally {
      teardown(m)
    }
  })


  it('同批 3 张 + 单张 1 张 → 2 行: 3 家+名单/副行 batchLabel/周期付款月去重并列/批内合计/操作仅明细', async () => {
    const b = batch3()
    b[0] = { ...b[0]!, month: '2026-12', payMonth: '2026-12' }
    b[1] = { ...b[1]!, month: '2026-11', payMonth: '2026-12' }
    b[2] = { ...b[2]!, month: '2026-12', payMonth: '2027-01' }
    seed([...b, mk({ id: 'SA-2611-090', state: '已结算', sup: 'S002', supplierName: '西安数联标注科技有限公司' })])
    const m = await mountPanel()
    expect(m.el.textContent).toContain('共 2 条')
    const rows = [...m.el.querySelectorAll('tbody tr')]
    expect(rows).toHaveLength(2)
    const batchRow = rowOf(m, '3 家')
    expect(batchRow).toBeTruthy()
    const t = batchRow?.textContent ?? ''
    expect(t).toContain('申请批次 BT-202611-001')
    expect(t).toContain('成都云标数据服务有限公司')
    expect(t).toContain('西安数联标注科技有限公司')
    expect(t).toContain('马尼拉 BPO 有限公司')
    expect(t).toContain('2026-12')
    expect(t).toContain('2026-11')
    expect(t).toContain('2027-01')
    expect(t).toContain('240.00')
    expect([...(batchRow?.querySelectorAll('button') ?? [])].map((x) => x.getAttribute('aria-label'))).toEqual(['明细', '删除'])
    const single = rowOf(m, '单张申请 SA-2611-090')
    expect(single).toBeTruthy()
    expect(single?.textContent).toContain('西安数联标注科技有限公司')
    expect(single?.textContent).not.toContain(' 家')
    expect(single?.textContent).toContain('80.00')
    expect([...(single?.querySelectorAll('button') ?? [])].map((x) => x.getAttribute('aria-label'))).toEqual(['明细'])
    expect(m.el.querySelector('tfoot')?.textContent).toContain('320.00')
    teardown(m)
  })
})

describe('W2 去斑马纹/勾选/操作条/行内动作', () => {
  it('列表无 oa-stripe-a/b、有勾选列 (所有行可勾)、行内仅「明细」「删除」', async () => {
    seed([...batch3(), mk({ id: 'SA-2611-090', state: '已结算', sup: 'S002', supplierName: '西安数联标注科技有限公司' })])
    const m = await mountPanel()
    expect(m.el.innerHTML).not.toMatch(/oa-stripe-[ab]/)
    expect(m.el.querySelector('input[aria-label="全选"]')).toBeTruthy()
    const boxes = [...m.el.querySelectorAll<HTMLInputElement>('input[aria-label^="选择第"]')]
    expect(boxes).toHaveLength(2)
    expect(boxes.every((b) => !b.disabled)).toBe(true)
    expect(m.el.textContent).not.toContain('撤回所选')
    const bodyBtns = [...m.el.querySelectorAll('tbody button')]
    expect(bodyBtns.length).toBe(3)
    expect(bodyBtns.every((b) => ['明细', '删除'].includes(b.getAttribute('aria-label') ?? ''))).toBe(true)
    for (const t of ['商务通过', '驳回', '撤回', '提交', '编辑']) expect(m.el.textContent).not.toContain(t)
    teardown(m)
  })
})

describe('W3 点明细开整批抽屉', () => {
  it('列表页脚合计行跨列与金额合计列对齐（项目内 7 列 / 主页面 8 列）', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      { id: 'SA-FOOT-1', at: '2026-12-01 10:00', pm: '沈枭雄', sup: 'S001', supplierName: '甲', proj: 'PRJ-D101', month: '2026-11', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', state: '草稿', ver: 1, note: '', steps: [], lines: [] } as unknown as SettleApply)
    const m1 = await mountPanel({ project: PROJECTS.find((p) => p.id === 'PRJ-D101') })
    await tick()
    const row1 = [...m1.el.querySelectorAll('tfoot tr td')]
    expect(row1[0]?.getAttribute('colspan')).toBeNull()
    expect(row1[1]?.getAttribute('colspan')).toBe('3')
    expect(row1[2]?.textContent).toContain('0.00')
    expect(row1[3]?.getAttribute('colspan')).toBe('3')
    teardown(m1)
    const m2 = await mountPanel()
    await tick()
    const row2 = [...m2.el.querySelectorAll('tfoot tr td')]
    expect(row2[0]?.getAttribute('colspan')).toBeNull()
    expect(row2[1]?.getAttribute('colspan')).toBe('4')
    expect(row2[2]?.textContent).toContain('0.00')
    expect(row2[3]?.getAttribute('colspan')).toBe('3')
    teardown(m2)
  })

  it('批行: 标题带批次键, 3 块, 页脚右「关闭」「驳回」「商务通过」, 左「3 家」', async () => {
    setSession(ADMIN)
    try {
      sessionStorage.clear()
      seed(batch3())
      const m = await mountPanel()
      await click(m, '明细')
      const d = drawer(m)
      expect(d.textContent).toContain('结算申请 BT-202611-001')
      expect(blockCards(d)).toHaveLength(3)
      expect(d.textContent).toContain('3 家')
      const btns = [...d.querySelectorAll('button')].map((b) => b.textContent?.trim() ?? '').filter(Boolean)
      for (const want of ['关闭', '驳回', '商务通过']) expect(btns).toContain(want)
      expect(btns).not.toContain('撤回')
      teardown(m)
    } finally {
      setSession(SESSION)
    }
  })

  it('单张行: 抽屉 1 块且页脚不写「家」字', async () => {
    seed([mk({ id: 'SA-2611-090', state: '待商务审批' })])
    const m = await mountPanel()
    await click(m, '明细')
    const d = drawer(m)
    expect(d.textContent).toContain('结算申请 SA-2611-090')
    expect(blockCards(d)).toHaveLength(1)
    expect(d.textContent).not.toMatch(/\d+\s*家/)
    const btns = [...d.querySelectorAll('button')].map((b) => b.textContent?.trim() ?? '').filter(Boolean)
    for (const want of ['关闭', '驳回', '商务通过']) expect(btns).toContain(want)
    teardown(m)
  })
})

describe('结算申请删除入口与确认弹窗', () => {
  it('已结算或挂在用结算单不提供直接删除入口 (列表无删除钮, 抽屉页脚无删除钮)', async () => {
    const bill = {
      id: 'SB-DEL-001', state: '待付款', amount: 240, paidAmount: 50,
      applies: ['SA-2611-101', 'SA-2611-102', 'SA-2611-103'],
    } as unknown as SettleBill
    SETTLE_BILLS.push(bill)
    try {
      seed(batch3({ state: '已结算', steps: [] }))
      const m = await mountPanel()
      expect([...(rowOf(m, '3 家')?.querySelectorAll('button') ?? [])]
        .map((b) => b.getAttribute('aria-label'))).toEqual(['明细'])
      await click(m, '明细')
      expect([...drawer(m).querySelectorAll('button')].map((b) => b.textContent?.trim()))
        .not.toContain('删除')
      teardown(m)
    } finally {
      const i = SETTLE_BILLS.findIndex((b) => b.id === 'SB-DEL-001')
      if (i >= 0) SETTLE_BILLS.splice(i, 1)
    }
  })

  it('草稿删除弹窗为轻确认, 确认后整批移除', async () => {
    seed(batch3({ state: '草稿', steps: [] }))
    const m = await mountPanel()
    const del = [...(rowOf(m, '3 家')?.querySelectorAll('button') ?? [])]
      .find((b) => b.getAttribute('aria-label') === '删除')
    del!.click()
    await tick()
    const box = topOverlay(m)
    expect(box.textContent).toContain('删除草稿')
    expect(box.textContent).toContain('草稿删除后不可恢复')
    expect(box.textContent).not.toContain('强烈不建议删除')
    await clickIn(box, '删除')
    expect(SETTLE_APPLIES).toHaveLength(0)
    teardown(m)
  })

  it('抽屉页脚删除入口打开同一确认弹窗 (流转中警告)', async () => {
    seed(batch3({ state: '待财务审批' }))
    const m = await mountPanel()
    await click(m, '明细')
    await clickIn(drawer(m), '删除')
    const box = topOverlay(m)
    expect(box.textContent).toContain('审批链会中断')
    expect(box.textContent).toContain('待办与通知不会自动撤回')
    teardown(m)
  })

  it('行级删除按钮按权限分离: 草稿看 settle.apply, 提交后看 settle.delete', async () => {
    setSession({ ...SESSION, can: ['settle.apply'] })
    seed(batch3({ state: '草稿', steps: [] }))
    const draft = await mountPanel()
    expect([...(rowOf(draft, '3 家')?.querySelectorAll('button') ?? [])].map((b) => b.getAttribute('aria-label')))
      .toEqual(['明细', '删除'])
    teardown(draft)
    setSession({ ...SESSION, can: ['settle.delete'] })
    seed(batch3({ state: '待商务审批' }))
    const submitted = await mountPanel()
    expect([...(rowOf(submitted, '3 家')?.querySelectorAll('button') ?? [])].map((b) => b.getAttribute('aria-label')))
      .toEqual(['明细', '删除'])
    teardown(submitted)
    setSession({ ...SESSION, can: ['settle.apply'] })
    seed(batch3({ state: '待商务审批' }))
    const pmSubmitted = await mountPanel()
    expect([...(rowOf(pmSubmitted, '3 家')?.querySelectorAll('button') ?? [])].map((b) => b.getAttribute('aria-label')))
      .toEqual(['明细'])
    teardown(pmSubmitted)
    setSession(SESSION)
  })
})

describe('W5 多家批驳回落回 + 意见抽屉列受影响供应商', () => {
  it('列名单 / 意见必填 / 确认后整批回已回退且抽屉内各块状态同步', async () => {
    setSession(ADMIN)
    try {
      seed(batch3())
      const m = await mountPanel()
      await click(m, '明细')
      await clickIn(drawer(m), '驳回')
      const rej = topOverlay(m)
      const names = ['成都云标数据服务有限公司', '西安数联标注科技有限公司', '马尼拉 BPO 有限公司']
      expect(rej.textContent).toContain('受影响供应商')
      for (const n of names) expect(rej.textContent).toContain(n)
      // 空意见必填
      await clickIn(rej, '驳回')
      expect(topOverlay(m).textContent).toContain('驳回意见为必填')
      expect(SETTLE_APPLIES.every((a) => a.state === '待商务审批')).toBe(true)
      setInput(rej.querySelector('textarea') as HTMLTextAreaElement, '数量不符')
      await tick()
      await clickIn(topOverlay(m), '驳回')
      await tick()
      expect(SETTLE_APPLIES.map((a) => a.state)).toEqual(['已回退', '已回退', '已回退'])
      expect(SETTLE_APPLIES.map((a) => a.ver)).toEqual([2, 2, 2])
      expect(SETTLE_APPLIES.every((a) => a.note === '数量不符')).toBe(true)
      // 抽屉保持打开, 各块同步已回退
      const d = drawer(m)
      const cards = blockCards(d)
      expect(cards).toHaveLength(3)
      expect(cards.every((c) => c.textContent?.includes('已回退'))).toBe(true)
      teardown(m)
    } finally {
      setSession(SESSION)
    }
  })
})

describe('W7 待供应商确认批: 管理员确认无误逐家代确认', () => {
  it('两家批 A 已确认 B 未确认: 只对 B 留确认痕, 整批进待总经办审批', async () => {
    setSession(ADMIN)
    try {
      seed([
        mk({ id: 'SA-2612-101', batch: 'BT-202612-001', state: '待供应商确认', pm: '管理员', sup: 'S001', supplierName: '成都云标数据服务有限公司', supplierConfirmed: true }),
        mk({ id: 'SA-2612-102', batch: 'BT-202612-001', state: '待供应商确认', pm: '管理员', sup: 'S002', supplierName: '西安数联标注科技有限公司', supplierConfirmed: false }),
      ])
      const m = await mountPanel()
      await click(m, '明细')
      await clickIn(drawer(m), '确认无误')
      const box = topOverlay(m)
      expect(box.textContent).toContain('申请批次 BT-202612-001（2 家）')
      expect(box.textContent).toContain('西安数联标注科技有限公司')
      expect(box.textContent).not.toContain('成都云标数据服务有限公司')
      expect(box.textContent).not.toContain('通过后转到')
      await clickIn(box, '确认无误')
      await tick()
      const a = SETTLE_APPLIES.find((x) => x.id === 'SA-2612-101')!
      const b = SETTLE_APPLIES.find((x) => x.id === 'SA-2612-102')!
      expect(SETTLE_APPLIES.every((x) => x.state === '待总经办审批')).toBe(true)
      expect(a.steps.filter((s) => s.node === '供应商确认')).toHaveLength(0)
      expect(b.steps.filter((s) => s.node === '供应商确认')).toHaveLength(1)
      teardown(m)
    } finally {
      setSession(SESSION)
    }
  })

  it('两家都未确认时点一次确认无误: 两家都留确认痕并整批进待总经办审批', async () => {
    setSession(ADMIN)
    try {
      seed([
        mk({ id: 'SA-2612-111', batch: 'BT-202612-002', state: '待供应商确认', pm: '管理员', sup: 'S001', supplierName: '成都云标数据服务有限公司', supplierConfirmed: false }),
        mk({ id: 'SA-2612-112', batch: 'BT-202612-002', state: '待供应商确认', pm: '管理员', sup: 'S002', supplierName: '西安数联标注科技有限公司', supplierConfirmed: false }),
      ])
      const m = await mountPanel()
      await click(m, '明细')
      await clickIn(drawer(m), '确认无误')
      const box = topOverlay(m)
      expect(box.textContent).toContain('成都云标数据服务有限公司')
      expect(box.textContent).toContain('西安数联标注科技有限公司')
      await clickIn(box, '确认无误')
      await tick()
      const rows = SETTLE_APPLIES.filter((x) => x.batch === 'BT-202612-002')
      expect(rows.every((x) => x.state === '待总经办审批')).toBe(true)
      expect(rows.every((x) => x.steps.filter((s) => s.node === '供应商确认').length === 1)).toBe(true)
      teardown(m)
    } finally {
      setSession(SESSION)
    }
  })
})

describe('W9 修改重提带整批行 + 草稿批编辑', () => {
  it('多家已回退批点「修改重提」: emit edit 带整批三行', async () => {
    const onEdit = vi.fn()
    seed(batch3({ state: '已回退', ver: 2, note: '请核数量' }))
    const m = await mountPanel({ onEdit })
    await click(m, '明细')
    await clickIn(drawer(m), '修改重提')
    expect(onEdit).toHaveBeenCalledTimes(1)
    const rows = onEdit.mock.calls[0]?.[0] as SettleApply[]
    expect(rows.map((r) => r.id)).toEqual(['SA-2611-101', 'SA-2611-102', 'SA-2611-103'])
    teardown(m)
  })

  it('单张已回退批沿用原单形态: emit edit 带一行', async () => {
    const onEdit = vi.fn()
    seed([mk({ id: 'SA-2611-190', state: '已回退', ver: 2 })])
    const m = await mountPanel({ onEdit })
    await click(m, '明细')
    await clickIn(drawer(m), '修改重提')
    expect(onEdit).toHaveBeenCalledTimes(1)
    const rows = onEdit.mock.calls[0]?.[0] as SettleApply[]
    expect(rows.map((r) => r.id)).toEqual(['SA-2611-190'])
    teardown(m)
  })

  it('草稿批编辑: emit editBatch 带整批三行', async () => {
    const onEditBatch = vi.fn()
    seed(batch3({ state: '草稿', steps: [] }))
    const m = await mountPanel({ onEditBatch })
    await click(m, '明细')
    await clickIn(drawer(m), '编辑')
    expect(onEditBatch).toHaveBeenCalledTimes(1)
    const rows = onEditBatch.mock.calls[0]?.[0] as SettleApply[]
    expect(rows.map((r) => r.id)).toEqual(['SA-2611-101', 'SA-2611-102', 'SA-2611-103'])
    teardown(m)
  })

  it('两处宿主 edit 通道带整批行; 已回退批不删旧行 (只草稿批删旧批)', () => {
    const read = (p: string): string => readFileSync(join(process.cwd(), p), 'utf8')
    const settle = read('src/views/settle/index.vue')
    expect(settle).toContain('function openEdit(rows: SettleApply[])')
    expect(settle).toContain('editBatch.value = rows.length > 1 ? rows : null')
    expect(settle).toContain('const dropOlds = !!olds?.length && olds.every((r) => r.state === APPLY_STATES.draft)')
    expect(settle).toContain('if (dropOlds && olds)')
    const project = read('src/views/project/index.vue')
    // 项目详情页并入主数据删除刀后贴近 800 行线: 同一份语义收成单入口 (drafts=true = 草稿批编辑, 单张也不走 exist) 与内联判断
    expect(project).toContain('function openSettleEdit(rows: SettleApply[], drafts = false)')
    expect(project).toContain('settleEditBatch.value = drafts || rows.length > 1 ? rows : null')
    expect(project).toContain('@edit-batch="openSettleEdit($event, true)"')
    expect(project).toContain('if (olds?.length && olds.every((r) => r.state === SETTLE_DRAFT))')
  })
})

describe('W12 提交硬前置与权限负例', () => {
  it('草稿批一家未开号: 弹「供应商未开通账号」点名该供应商, 整批留草稿', async () => {
    const rows = batch3({ state: '草稿', steps: [] })
    rows[0] = { ...rows[0]!, supAccount: true }
    rows[1] = { ...rows[1]!, sup: 'S-NOACC', supplierName: '未开号供应商', supAccount: false }
    rows[2] = { ...rows[2]!, supAccount: true }
    seed(rows)
    const m = await mountPanel()
    await click(m, '明细')
    await clickIn(drawer(m), '提交')
    expect(topOverlay(m).textContent).toContain('供应商未开通账号')
    expect(topOverlay(m).textContent).toContain('未开号供应商')
    expect(SETTLE_APPLIES.every((a) => a.state === '草稿')).toBe(true)
    teardown(m)
  })

  it('草稿批全部有号: 抽屉页脚提交整批到待商务审批', async () => {
    seed(batch3({ state: '草稿', steps: [], supAccount: true }))
    const m = await mountPanel()
    await click(m, '明细')
    await clickIn(drawer(m), '提交')
    expect(SETTLE_APPLIES.every((a) => a.state === '待商务审批')).toBe(true)
    teardown(m)
  })

  it('非发起人看待商务批: 不显撤回', async () => {
    setSession({ user: 'li', name: '李四', role: '商务专员', can: ['settle.apply', 'settle.bizApprove', 'settle.reject'] })
    try {
      seed(batch3({ state: '待商务审批', pm: '沈枭雄' }))
      const m = await mountPanel()
      await click(m, '明细')
      const btns = [...drawer(m).querySelectorAll('button')].map((b) => b.textContent?.trim() ?? '')
      expect(btns).toContain('商务通过')
      expect(btns).not.toContain('撤回')
      teardown(m)
    } finally {
      setSession(SESSION)
    }
  })

  it('不持 settle.reject 的会话: 不显驳回', async () => {
    setSession({ user: 'shenxiong', name: '沈枭雄', role: '项目经理', can: ['settle.apply', 'settle.bizApprove'] })
    try {
      seed(batch3({ state: '待商务审批', pm: '沈枭雄' }))
      const m = await mountPanel()
      await click(m, '明细')
      const btns = [...drawer(m).querySelectorAll('button')].map((b) => b.textContent?.trim() ?? '')
      expect(btns).toContain('撤回')
      expect(btns).toContain('商务通过')
      expect(btns).not.toContain('驳回')
      teardown(m)
    } finally {
      setSession(SESSION)
    }
  })
})

describe('按发起人隔离: 双/三标签 + 横幅 + 全状态 (按记录计)', () => {
  it('PM 两标签 + 默认标签: 待我处理有单就开它; 「我发起的」= 本人全状态', async () => {
    seed([
      mk({ id: 'SA-2612-401', pm: '赵一凡', state: '待商务审批', supplierName: '待我审批单' }),
      mk({ id: 'SA-2612-402', state: '草稿', supplierName: '我发起的单' }),
    ])
    const m = await mountPanel()
    expect(m.el.textContent).toContain('我发起的')
    expect(m.el.textContent).toContain('待我处理')
    expect(m.el.textContent).not.toContain('全部')
    expect(m.el.textContent).toContain('待我审批单')
    expect(m.el.textContent).not.toContain('我发起的单')
    expect(m.el.textContent).toContain('共 1 条')
    await clickTab(m, '我发起的')
    expect(m.el.textContent).toContain('我发起的单')
    expect(m.el.textContent).not.toContain('待我审批单')
    expect(m.el.textContent).toContain('共 1 条')
    teardown(m)
  })

  it('待我处理为空时默认开「我发起的」', async () => {
    seed([
      mk({ id: 'SA-2612-411', state: '草稿', supplierName: '本人草稿' }),
      mk({ id: 'SA-2612-412', pm: '钱二', state: '已结算', supplierName: '别人已结算' }),
    ])
    const m = await mountPanel()
    expect(m.el.textContent).toContain('本人草稿')
    expect(m.el.textContent).not.toContain('别人已结算')
    expect(m.el.textContent).toContain('共 1 条')
    teardown(m)
  })

  it('我发起的空状态 = 全部状态: 草稿/在途/已结算/已回退都出; 别人发起的已回退不可见', async () => {
    seed([
      mk({ id: 'SA-2612-421', state: '草稿', supplierName: '本人草稿' }),
      mk({ id: 'SA-2612-422', state: '待商务审批', supplierName: '本人在途' }),
      mk({ id: 'SA-2612-423', state: '已结算', supplierName: '本人已结算' }),
      mk({ id: 'SA-2612-424', state: '已回退', ver: 2, supplierName: '本人已回退' }),
      mk({ id: 'SA-2612-425', pm: '赵一凡', state: '已回退', ver: 2, supplierName: '别人已回退' }),
    ])
    const m = await mountPanel()
    expect(m.el.textContent).toContain('共 4 条')
    for (const s of ['本人草稿', '本人在途', '本人已结算', '本人已回退']) expect(m.el.textContent).toContain(s)
    expect(m.el.textContent).not.toContain('别人已回退')
    expect(m.el.textContent).not.toContain('SA-2612-425')
    teardown(m)
  })

  it('横幅只数有动作的记录: pending 全部 + mine 草稿/已回退, 单号去重; 行标同一判据', async () => {
    seed([
      mk({ id: 'SA-2612-501', state: '草稿', supplierName: '本人草稿' }),
      mk({ id: 'SA-2612-502', state: '已回退', ver: 2, supplierName: '本人已回退' }),
      mk({ id: 'SA-2612-503', pm: '赵一凡', state: '待商务审批', supplierName: '别人待办' }),
      mk({ id: 'SA-2612-504', state: '待商务审批', supplierName: '本人在途' }),
    ])
    const m = await mountPanel()
    const banner = m.el.querySelector('[role="alert"]')
    expect(banner?.textContent).toContain('有 3 张结算申请等待你处理')
    for (const id of ['SA-2612-501', 'SA-2612-502', 'SA-2612-503']) expect(countOf(banner?.textContent ?? '', id)).toBe(1)
    expect(banner?.textContent).not.toContain('SA-2612-504')
    await clickTab(m, '我发起的')
    expect(rowOf(m, '本人草稿')?.textContent).toContain('待你处理')
    expect(rowOf(m, '本人已回退')?.textContent).toContain('待你处理')
    expect(rowOf(m, '本人在途')?.textContent).not.toContain('待你处理')
    teardown(m)
  })

  it('签角标/状态选项/横幅按记录计: 一批 3 张草稿算 1 条记录', async () => {
    seed([...batch3({ state: '草稿', steps: [] }), mk({ id: 'SA-2612-520', state: '草稿', sup: 'S002', supplierName: '单张草稿' })])
    const m = await mountPanel()
    // 横幅: 2 条记录 (一批 3 张 + 单张 1 张) 而非 4 张
    expect(m.el.querySelector('[role="alert"]')?.textContent).toContain('有 2 张结算申请等待你处理')
    // 状态列分面选项按记录计
    expect(await supplyOptions(m)).toContain('草稿 (2)')
    // 签角标按记录计: 我发起的 = 2
    const mineTab = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith('我发起的'))
    expect(mineTab?.textContent ?? '').toContain('2')
    teardown(m)
  })

  it('管理员多「全部」签: 全部 = 所有记录', async () => {
    setSession(ADMIN)
    try {
      seed([
        mk({ id: 'SA-2612-601', pm: '管理员', state: '草稿', supplierName: '我的草稿' }),
        mk({ id: 'SA-2612-602', pm: '赵一凡', state: '待商务审批', supplierName: '别人的在途' }),
        mk({ id: 'SA-2612-603', pm: '钱二', state: '已结算', supplierName: '别人的已结算' }),
      ])
      const m = await mountPanel()
      expect(m.el.textContent).toContain('全部')
      await clickTab(m, '全部')
      expect(m.el.textContent).toContain('共 3 条')
      for (const s of ['我的草稿', '别人的在途', '别人的已结算']) expect(m.el.textContent).toContain(s)
      teardown(m)
    } finally {
      setSession(SESSION)
    }
  })

  it('跨标签点横幅开明细: 行不在当前桶也找得到 (openDetail 吃 union)', async () => {
    seed([
      mk({ id: 'SA-2612-701', state: '草稿', supplierName: '本人草稿' }),
      mk({ id: 'SA-2612-702', pm: '赵一凡', state: '待商务审批', supplierName: '别人待办' }),
    ])
    const m = await mountPanel()
    await click(m, 'SA-2612-701')
    expect(m.el.textContent).toContain('结算申请 SA-2612-701')
    teardown(m)
  })

  it('表头筛选优化: 状态多选 + 结算周期/付款月份分列筛选 + 重置本列与清空全部', async () => {
    seed([
      mk({ id: 'SA-2612-901', state: '草稿', month: '2026-07', payMonth: '2026-08', supplierName: '甲草稿' }),
      mk({ id: 'SA-2612-902', state: '已回退', ver: 2, month: '2026-08', payMonth: '2026-08', supplierName: '乙回退' }),
      mk({ id: 'SA-2612-903', state: '待商务审批', month: '2026-07', payMonth: '2026-09', supplierName: '丙待审' }),
      mk({ id: 'SA-2612-904', state: '已结算', month: '2026-08', payMonth: '2026-09', supplierName: '丁已结' }),
    ])
    const m = await mountPanel()
    try {
      // 极简顶栏: 无旧式列级下拉
      expect(m.el.querySelectorAll('.oas')).toHaveLength(0)
      expect(m.el.querySelectorAll('.ppk')).toHaveLength(0)

      // 状态多选: 同时选中「草稿」与「已回退」→ 命中甲、乙两行
      await pickColValues(m, 'state', ['草稿', '已回退'])
      expect(m.el.textContent).toContain('共 2 条')
      expect(rowOf(m, '甲草稿')).toBeTruthy()
      expect(rowOf(m, '乙回退')).toBeTruthy()
      expect(rowOf(m, '丙待审')).toBeUndefined()

      // 叠加「结算周期」筛选 2026-07 → 只剩甲草稿 (乙回退的结算周期是 2026-08)
      await pickColValues(m, 'month', ['2026-07'])
      expect(m.el.textContent).toContain('共 1 条')
      expect(rowOf(m, '甲草稿')).toBeTruthy()

      // 点击状态列浮层「重置本列」→ 只清状态，保留结算周期 2026-07 (命中甲草稿 + 丙待审)
      await clearColViaPopover(m, 'state')
      expect(m.el.textContent).toContain('共 2 条')

      // 点击极简顶栏「清空全部」按钮 → 全部筛选复位
      await click(m, '清空全部')
      expect(m.el.textContent).toContain('共 4 条')

      // 「付款月份」独立按 payMonth 筛选 2026-09 → 命中丙(month 07, payMonth 09) 与 丁(month 08, payMonth 09)
      await pickColValues(m, 'payMonth', ['2026-09'])
      expect(m.el.textContent).toContain('共 2 条')
      expect(rowOf(m, '丙待审')).toBeTruthy()
      expect(rowOf(m, '丁已结')).toBeTruthy()
      expect(rowOf(m, '甲草稿')).toBeUndefined()
      expect(rowOf(m, '乙回退')).toBeUndefined()

      // 再叠加「结算周期」2026-08 → 只剩丁已结
      await pickColValues(m, 'month', ['2026-08'])
      expect(m.el.textContent).toContain('共 1 条')
      expect(rowOf(m, '丁已结')).toBeTruthy()
    } finally {
      teardown(m)
    }
  })

  it('交叉分面联动: 关键词/状态/结算周期/付款月份候选与计数实时收窄，冲突条件保留并标琥珀色 (0)', async () => {
    seed([
      mk({ id: 'SA-2612-951', state: '草稿', month: '2026-07', payMonth: '2026-08', supplierName: '联动甲' }),
      mk({ id: 'SA-2612-952', state: '待商务审批', month: '2026-07', payMonth: '2026-09', supplierName: '联动乙' }),
      mk({ id: 'SA-2612-953', state: '已结算', month: '2026-09', payMonth: '2026-10', supplierName: '联动丙' }),
    ])
    const m = await mountPanel()
    try {
      // ① 选「结算周期 = 2026-07」→ 付款月份候选收窄到 2026-09/2026-08 (不含 2026-10)，状态计数同步收窄
      await pickColValues(m, 'month', ['2026-07'])
      const payOptsIn07 = await getColFacetTexts(m, 'payMonth')
      expect(payOptsIn07).toContain('2026-09 (1)')
      expect(payOptsIn07).toContain('2026-08 (1)')
      expect(payOptsIn07.some((t) => t.startsWith('2026-10'))).toBe(false)
      const statesIn07 = await supplyOptions(m)
      expect(statesIn07).toContain('草稿 (1)')
      expect(statesIn07).toContain('待商务审批 (1)')
      expect(statesIn07.some((t) => t.startsWith('已结算'))).toBe(false)

      // ② 再选「付款月份 = 2026-08」→ 只剩联动甲；此时 结算周期 排除自身只看到 2026-07
      await pickColValues(m, 'payMonth', ['2026-08'])
      expect(m.el.textContent).toContain('共 1 条')
      expect(rowOf(m, '联动甲')).toBeTruthy()
      expect(await getColFacetTexts(m, 'month')).toEqual(['2026-07 (1)'])

      // ③ 清空后按关键词搜索「联动甲」→ 结算周期/付款月份候选与状态计数同步收窄到联动甲
      await click(m, '清空全部')
      const kw = m.el.querySelector<HTMLInputElement>('input[placeholder^="搜索"]')!
      kw.value = '联动甲'
      kw.dispatchEvent(new Event('input'))
      kw.dispatchEvent(new Event('blur'))
      await tick()
      expect(await getColFacetTexts(m, 'month')).toEqual(['2026-07 (1)'])
      expect(await getColFacetTexts(m, 'payMonth')).toEqual(['2026-08 (1)'])
      expect(await supplyOptions(m)).toEqual(['草稿 (1)'])
    } finally {
      teardown(m)
    }
  })

  it('交叉分面冲突态: 组合出 0 条交集时保留已选条件并在顶栏胶囊标琥珀色 (0)', async () => {
    seed([
      mk({ id: 'SA-2612-961', state: '草稿', month: '2026-07', payMonth: '2026-08', supplierName: '搭配甲' }),
      mk({ id: 'SA-2612-962', state: '草稿', month: '2026-08', payMonth: '2026-09', supplierName: '搭配乙' }),
    ])
    const m = await mountPanel()
    try {
      // 先在 month=2026-07 (此时 payMonth 有 2026-08), 改为先选 payMonth=2026-09 再重开 month 选 2026-07?
      // 用多选: 先无过滤选 month=2026-07, 清掉不行 → 用 2026-08 搭配 2026-08:
      // 先不选其他列，同时选 month=2026-07,2026-08 → 选 payMonth=2026-09 → 再取消 month 里的 2026-08 留 2026-07
      await pickColValues(m, 'month', ['2026-07', '2026-08'])
      await pickColValues(m, 'payMonth', ['2026-09'])
      const monthPop = await openColPopover(m, 'month')
      const chk08 = [...monthPop.querySelectorAll<HTMLLabelElement>('label')]
        .find((l) => l.textContent?.startsWith('2026-08'))
        ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
      expect(chk08).toBeTruthy()
      chk08!.click()
      await tick()
      const okBtn = [...monthPop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!
      okBtn.click()
      await tick()
      expect(m.el.textContent).toContain('没有符合条件的结算申请')
      expect(m.el.textContent).toContain('(0)')
      expect(m.el.textContent).toContain('清空全部筛选')
    } finally {
      teardown(m)
    }
  })

  it('切标签 = 换行集: 表头筛选/排序与搜索随子标签切换清空并回第一页', async () => {
    seed([
      mk({ id: 'SA-2612-711', state: '草稿', month: '2026-07', payMonth: '2026-08', supplierName: '本人草稿甲' }),
      mk({ id: 'SA-2612-712', state: '草稿', month: '2026-08', payMonth: '2026-09', supplierName: '本人草稿乙' }),
      mk({ id: 'SA-2612-713', pm: '赵一凡', state: '待商务审批', month: '2026-09', payMonth: '2026-10', supplierName: '别人待办' }),
    ])
    const m = await mountPanel()
    await clickTab(m, '我发起的')
    expect(m.el.textContent).toContain('共 2 条')
    await pickState(m, '草稿')
    await pickColValues(m, 'payMonth', ['2026-08'])
    expect(m.el.textContent).toContain('共 1 条')
    expect(m.el.querySelectorAll('[data-testid="filter-chip-open"]')).toHaveLength(2)
    await clickTab(m, '待我处理')
    expect(m.el.textContent).toContain('别人待办')
    expect(m.el.textContent).not.toContain('本人草稿甲')
    expect(m.el.querySelectorAll('[data-testid="filter-chip-open"]')).toHaveLength(0)
    teardown(m)
  })
})

describe('项目详情入口旧口径不回归', () => {
  it('默认仅看已申请 (藏草稿/已回退), 切「显示草稿/已回退」后可按状态表头筛出已回退', async () => {
    const project = PROJECTS.find((p) => p.id === 'PRJ-D101')
    expect(project).toBeTruthy()
    seed([
      mk({ id: 'SA-2612-801', state: '草稿', proj: 'PRJ-D101' }),
      mk({ id: 'SA-2612-802', state: '待商务审批', proj: 'PRJ-D101' }),
      mk({ id: 'SA-2612-803', state: '已结算', proj: 'PRJ-D101' }),
      mk({ id: 'SA-2612-804', state: '已回退', ver: 2, proj: 'PRJ-D101' }),
      mk({ id: 'SA-2612-805', state: '待商务审批', proj: 'PRJ-X' }),
    ])
    const m = await mountPanel({ project: project ?? null })
    expect(m.el.textContent).not.toContain('我发起的')
    expect(m.el.textContent).not.toContain('待我处理')
    expect(m.el.textContent).toContain('共 2 条')
    expect(m.el.textContent).toContain('有 3 条结算申请等待你处理')
    await click(m, '显示草稿/已回退')
    expect(m.el.textContent).toContain('共 4 条')
    await pickState(m, '已回退')
    expect(m.el.textContent).toContain('共 1 条')
    teardown(m)
  })
})

describe('商务签 W1/W5/W6/W7/W8 (mock 轨按 projBizOwners 裁行)', () => {
  /** 记录模式签行文案 (去角标计数) */
  const tabLabelsOf = (el: HTMLElement): string[] => {
    const group = [...el.querySelectorAll<HTMLElement>('.inline-flex.bg-panel-2')][0]
    return group ? [...group.querySelectorAll('button')].map((b) => (b.textContent?.trim() ?? '').replace(/\s+\d+$/, '')) : []
  }

  it('W1 签序: 非 admin 三签 (商务签置末); 管理员末位多「全部」; 文案半角括号', async () => {
    seed([mk({ id: 'SA-2612-1031', state: '草稿', supplierName: '本人草稿' })])
    const m = await mountPanel()
    expect(tabLabelsOf(m.el)).toEqual(['我发起的', '待我处理', '我负责的(商务)'])
    teardown(m)
    setSession(ADMIN)
    try {
      const a = await mountPanel()
      expect(tabLabelsOf(a.el)).toEqual(['我发起的', '待我处理', '我负责的(商务)', '全部'])
      teardown(a)
    } finally {
      setSession(SESSION)
    }
  })

  it('W6 名单命中: 按项目商务负责人名单裁行, 全状态行均出 (含 legacy bizOwner 单值列)', async () => {
    setSession({ user: 'liqiang', name: '李强', role: '商务专员' })
    // legacy: 只有 bizOwner 单值列的老项目 (名单读法 nameList 兜成一人数组)
    const legacy = { id: 'PRJ-BIZ-LEGACY', name: '[测试]单值商务列项目', pm: '沈枭雄', state: '执行中', bizOwner: '李强' }
    PROJECTS.push(legacy as never)
    try {
      seed([
        mk({ id: 'SA-2612-1001', proj: 'PRJ-D104', state: '草稿', steps: [], supplierName: '名单草稿' }),
        mk({ id: 'SA-2612-1002', proj: 'PRJ-D104', pm: '赵一凡', state: '待商务审批', supplierName: '名单在途' }),
        mk({ id: 'SA-2612-1003', proj: 'PRJ-D104', pm: '赵一凡', state: '已结算', supplierName: '名单已结算' }),
        mk({ id: 'SA-2612-1004', proj: 'PRJ-D104', pm: '赵一凡', state: '已回退', ver: 2, supplierName: '名单已回退' }),
        mk({ id: 'SA-2612-1005', proj: 'PRJ-BIZ-LEGACY', pm: '赵一凡', state: '待商务审批', supplierName: '单值列行' }),
        mk({ id: 'SA-2612-1006', proj: 'PRJ-D101', pm: '赵一凡', state: '待商务审批', supplierName: '无名单项目行' }),
      ])
      const m = await mountPanel()
      await clickTab(m, '我负责的(商务)')
      for (const s of ['名单草稿', '名单在途', '名单已结算', '名单已回退', '单值列行']) {
        expect(m.el.textContent).toContain(s)
      }
      expect(m.el.textContent).not.toContain('无名单项目行')
      expect(m.el.textContent).toContain('共 5 条')
      teardown(m)
    } finally {
      PROJECTS.splice(PROJECTS.findIndex((p) => p.id === 'PRJ-BIZ-LEGACY'), 1)
      setSession(SESSION)
    }
  })

  it('W7 非名单: 是项目 PM 但不在商务负责人名单 → 不出行; 行项目查无 → 不命中', async () => {
    seed([
      mk({ id: 'SA-2612-1011', proj: 'PRJ-D104', pm: '沈枭雄', state: '待商务审批', supplierName: '本人PM非商务' }),
      mk({ id: 'SA-2612-1012', proj: 'PRJ-NOPE', pm: '沈枭雄', state: '待商务审批', supplierName: '查无项目行' }),
    ])
    const m = await mountPanel()
    await clickTab(m, '我负责的(商务)')
    expect(m.el.textContent).not.toContain('本人PM非商务')
    expect(m.el.textContent).not.toContain('查无项目行')
    expect(m.el.textContent).toContain('还没有你负责的商务结算申请')
    teardown(m)
  })

  it('W8 管理员未挂任何项目商务负责人: 商务签为空, 不做管理员全量豁免', async () => {
    setSession(ADMIN)
    try {
      seed([mk({ id: 'SA-2612-1021', proj: 'PRJ-D104', pm: '管理员', state: '待商务审批', supplierName: '管理员自己的行' })])
      const m = await mountPanel()
      expect(m.el.textContent).toContain('全部')
      await clickTab(m, '我负责的(商务)')
      expect(m.el.textContent).not.toContain('管理员自己的行')
      expect(m.el.textContent).toContain('还没有你负责的商务结算申请')
      teardown(m)
    } finally {
      setSession(SESSION)
    }
  })

  it('W5 空态: 商务签有筛选无命中 → 没有符合条件的结算申请 (区别于无行的商务空态)', async () => {
    setSession({ user: 'liqiang', name: '李强', role: '商务专员' })
    try {
      seed([mk({ id: 'SA-2612-1041', proj: 'PRJ-D104', pm: '赵一凡', state: '待商务审批', supplierName: '名单在途' })])
      const m = await mountPanel()
      await clickTab(m, '我负责的(商务)')
      expect(m.el.textContent).toContain('名单在途')
      const kw = m.el.querySelector<HTMLInputElement>('input[placeholder^="搜索"]')!
      kw.value = '查无此单'
      kw.dispatchEvent(new Event('input'))
      kw.dispatchEvent(new Event('blur'))
      await tick()
      expect(m.el.textContent).toContain('没有符合条件的结算申请')
      teardown(m)
    } finally {
      setSession(SESSION)
    }
  })
})


describe('批量操作条 (状态驱动提交/删除)', () => {
  function toggleBox(el: Element, checked = true): void {
    const input = el as HTMLInputElement
    input.checked = checked
    input.dispatchEvent(new Event('change'))
  }
  async function selectAll(m: { el: HTMLDivElement }): Promise<void> {
    toggleBox(m.el.querySelector('input[aria-label="全选"]')!)
    await tick()
  }
  function bar(m: { el: HTMLDivElement }): HTMLElement {
    const span = [...m.el.querySelectorAll('span')].find((x) => x.textContent?.includes('张申请'))
    const hit = span?.closest('div')
    if (!hit) throw new Error('找不到批量操作条')
    return hit as HTMLElement
  }
  function button(root: ParentNode, text: string): HTMLButtonElement {
    const b = [...root.querySelectorAll('button')].find((x) => x.textContent?.trim() === text)
    if (!b) throw new Error(`找不到按钮「${text}」`)
    return b
  }
  function secondBatchDraft(): SettleApply {
    return mk({
      id: 'SA-2611-201', batch: 'BT-202611-002', state: '草稿', steps: [], supAccount: true,
      sup: 'S001', supplierName: '成都云标数据服务有限公司',
    })
  }

  it('全选草稿批 → 操作条汇总批/张/金额 → 确认框 → 批量提交后清选择', async () => {
    seed([...batch3({ state: '草稿', steps: [], supAccount: true }), secondBatchDraft()])
    const m = await mountPanel()
    await selectAll(m)
    expect(bar(m).textContent).toContain('已选 2 批 · 4 张申请 · 合计 ¥320.00')
    expect(button(bar(m), '批量提交').disabled).toBe(false)
    expect(button(bar(m), '批量删除').disabled).toBe(false)
    expect(m.el.textContent).not.toContain('已选 2 项')
    await clickIn(bar(m), '批量提交')
    const modal = topOverlay(m)
    expect(modal.textContent).toContain('批量提交草稿')
    expect(modal.textContent).toContain('2 个批次')
    expect(modal.textContent).toContain('4 张申请')
    expect(modal.textContent).toContain('BT-202611-002')
    expect(modal.textContent).toContain('320.00')
    await clickIn(modal, '确认提交')
    await tick()
    expect(SETTLE_APPLIES.every((a) => a.state === '待商务审批')).toBe(true)
    expect(SETTLE_APPLIES.every((a) => a.steps[0]?.node === 'PM 提交')).toBe(true)
    expect(m.el.textContent).not.toContain('张申请')
    teardown(m)
  })

  it('批量提交前查全部缺账号供应商: 弹窗一次列全, 草稿全部保留', async () => {
    const a = batch3({ state: '草稿', steps: [], supAccount: true })
    a[0] = { ...a[0]!, sup: 'S-NO1', supplierName: '缺号供应商甲', supAccount: false }
    a[1] = { ...a[1]!, sup: 'S-NO2', supplierName: '缺号供应商乙', supAccount: false }
    const b = { ...secondBatchDraft(), sup: 'S-NO3', supplierName: '缺号供应商丙', supAccount: false }
    seed([...a, b])
    const m = await mountPanel()
    await selectAll(m)
    await clickIn(bar(m), '批量提交')
    const modal = topOverlay(m)
    expect(modal.textContent).toContain('供应商未开通账号')
    for (const name of ['缺号供应商甲', '缺号供应商乙', '缺号供应商丙']) expect(modal.textContent).toContain(name)
    expect(SETTLE_APPLIES.every((x) => x.state === '草稿')).toBe(true)
    teardown(m)
  })

  it('混合草稿 + 待商务审批 → 提交/删除均禁用并写明原因; 改筛选清空选择', async () => {
    seed([{ ...secondBatchDraft() }, ...batch3({ state: '待商务审批' })])
    const m = await mountPanel()
    await selectAll(m)
    const submit = button(bar(m), '批量提交')
    const del = button(bar(m), '批量删除')
    expect(submit.disabled).toBe(true)
    expect(del.disabled).toBe(true)
    expect(bar(m).textContent).toContain('所选含非草稿，不能批量提交')
    expect(bar(m).textContent).toContain('草稿与非草稿不能混合删除')
    await pickState(m, '草稿')
    expect(m.el.textContent).not.toContain('张申请')
    teardown(m)
  })

  it('批量删除走现有删除确认弹窗 (草稿多批同删) 并清空选择', async () => {
    seed([...batch3({ state: '草稿', steps: [], supAccount: true }), secondBatchDraft()])
    const m = await mountPanel()
    await selectAll(m)
    await clickIn(bar(m), '批量删除')
    const modal = topOverlay(m)
    expect(modal.textContent).toContain('删除草稿')
    for (const id of ['SA-2611-101', 'SA-2611-102', 'SA-2611-103', 'SA-2611-201']) expect(modal.textContent).toContain(id)
    await clickIn(modal, '删除')
    expect(SETTLE_APPLIES).toHaveLength(0)
    expect(m.el.textContent).not.toContain('张申请')
    teardown(m)
  })
})
