// @vitest-environment jsdom
// 计价项停用与恢复 (ticket 02): 抽屉启停操作留痕与提交、后端锁定态下仍可停用/恢复、
// 客户结算与供应商申请新候选按「父行未停用 AND 明细自身未停用」过滤且保留子项自身状态。
import { createPinia } from 'pinia'
import { createApp, h, nextTick, reactive } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ProjEditDrawer from '@/components/ProjEditDrawer.vue'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, type Project, type ProjPricingDetail, type ProjPricingRow } from '@/data/projects'
import { readSettleCustomer, resetMockSettleCustomers } from '@/data/settleCustomer'
import { settleCombos } from '@/data/settles'
import { comboAvailable } from '@/biz/pricing'

const PREFIX = 'PRJ-AVAIL-'

async function flush(): Promise<void> {
  for (let i = 0; i < 6; i += 1) {
    await nextTick()
    await Promise.resolve()
  }
}

beforeEach(() => {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
    { id: '1', name: '标+检', stages: ['标'], sortNo: 0 })
  resetMockSettleCustomers()
})

afterEach(() => {
  resetMockSettleCustomers()
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
  for (let i = PROJECTS.length - 1; i >= 0; i -= 1) {
    if (PROJECTS[i]!.id.startsWith(PREFIX)) PROJECTS.splice(i, 1)
  }
})

function detail(id: string, type: string, unit: string, extra: Partial<ProjPricingDetail> = {}): ProjPricingDetail {
  return {
    id, comboId: id, customerPricingId: 'CP-A', type, unit, ap: 1, doneManual: 0, done: 0,
    keyLocked: false, keyLockReasons: [], deleteLocked: false, deleteLockReasons: [], ...extra,
  }
}

function availProject(id: string, over: Partial<Project> = {}): Project {
  const rows: ProjPricingRow[] = [
    {
      id: 'CP-A', customerPricingId: 'CP-A', customerStageId: '1', customerStageName: '标+检',
      type: '内容审核', unit: '条', est: 10, people: 1, disabled: false,
      keyLocked: true, keyLockReasons: ['已被客户结算引用'],
      deleteLocked: true, deleteLockReasons: ['已被客户结算引用'],
      stages: [{ stage: '标', details: [
        detail('d1', '内容审核', '条', { keyLocked: true, keyLockReasons: ['已有完成量'], deleteLocked: true, deleteLockReasons: ['已有完成量'], doneManual: 1, done: 1 }),
        detail('d2', '违规归类', '条', { disabled: true }),
      ] }],
    },
    {
      id: 'CP-B', customerPricingId: 'CP-B', customerStageId: '1', customerStageName: '标+检',
      type: '语音采集', unit: '小时', est: 5, people: 1, disabled: true,
      stages: [{ stage: '标', details: [detail('d3', '语音采集', '小时')] }],
    },
  ]
  return {
    id, name: '可用性项目', pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['林川'],
    state: '执行中', customer: 'C101', started: '2026-12-01', deadline: '', accuracy: '',
    createdAt: '2026-12-01 10:00', tags: [], insiders: 0, stages: ['标'],
    customerStageIds: ['1'], customerStageNames: ['标+检'],
    pricing: [], pricingRows: rows, logs: [],
    parties: [{
      sup: 'S-T', items: [
        { comboId: 'd1', type: '内容审核', unit: '条', stage: '标', ap: 1, done: 0 },
        { comboId: 'd2', type: '违规归类', unit: '条', stage: '标', ap: 1, done: 0 },
        { comboId: 'd3', type: '语音采集', unit: '小时', stage: '标', ap: 1, done: 0 },
      ],
    }],
    ...over,
  }
}

async function mountDrawer(project: Project): Promise<{ app: ReturnType<typeof createApp>; el: HTMLElement; state: { open: boolean; project: Project | null } }> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const state = reactive<{ open: boolean; project: Project | null }>({ open: false, project: null })
  const app = createApp({
    setup() {
      return () => h(ProjEditDrawer as never, { open: state.open, project: state.project })
    },
  })
  app.use(createPinia())
  app.mount(el)
  state.project = project
  state.open = true
  await flush()
  return { app, el, state }
}

function btnOf(scope: HTMLElement, text: string): HTMLButtonElement {
  const b = [...scope.querySelectorAll<HTMLButtonElement>('button')].find((x) => (x.textContent ?? '').trim() === text)
  if (!b) throw new Error(`找不到按钮「${text}」; 实有: ${[...scope.querySelectorAll('button')].map((x) => (x.textContent ?? '').trim()).join(' / ')}`)
  return b
}

describe('ProjEditDrawer: 计价项停用与恢复', () => {
  it('已发生业务锁定关键字段下仍可停用/恢复行与明细, 保存提交 disabled 且子项自身状态不丢', async () => {
    const project = availProject(`${PREFIX}drawer-1`)
    PROJECTS.push(project)
    const { app, el, state } = await mountDrawer(project)
    const rowCard = (): HTMLElement => el.querySelector<HTMLElement>('[data-testid="proj-pricing-table"] > div > div:not(:first-child)')!
    const detailCards = (): HTMLElement[] => [...el.querySelectorAll<HTMLElement>('[data-testid="proj-exec-table"] > div > div:not(:first-child)')]
    // 历史引用保护: 锁定关键字段只读、不可删除, 但停用入口仍可用
    expect(rowCard().querySelectorAll('input[readonly]').length).toBeGreaterThan(0)
    expect(detailCards()[0]!.querySelectorAll('input[readonly]').length).toBe(2)
    expect(el.textContent).not.toContain('删除本条计价行')
    btnOf(rowCard(), '停用').click()
    await flush()
    expect(rowCard().textContent).toContain('已停用')
    expect(el.querySelector('[data-testid="proj-exec-table"]')?.textContent).toContain('父行已停用')
    btnOf(el, '保存').click()
    await flush()
    const saved = PROJECTS.find((x) => x.id === project.id)!
    expect(saved.pricingRows?.[0]?.disabled).toBe(true)
    expect(saved.pricingRows?.[0]?.stages[0]?.details?.[0]?.disabled).toBe(false)
    expect(saved.pricingRows?.[0]?.stages[0]?.details?.[1]?.disabled).toBe(true)
    // 重新打开读取已保存状态并恢复父行; 明细自身停用标记保持
    state.open = false
    await flush()
    state.open = true
    await flush()
    expect(rowCard().textContent).toContain('已停用')
    btnOf(rowCard(), '恢复').click()
    await flush()
    btnOf(el, '保存').click()
    await flush()
    const restored = PROJECTS.find((x) => x.id === project.id)!
    expect(restored.pricingRows?.[0]?.disabled).toBe(false)
    expect(restored.pricingRows?.[0]?.stages[0]?.details?.[1]?.disabled).toBe(true)
    // 单独停用/恢复子项
    btnOf(detailCards()[0]!, '停用').click()
    await flush()
    btnOf(el, '保存').click()
    await flush()
    expect(PROJECTS.find((x) => x.id === project.id)?.pricingRows?.[0]?.stages[0]?.details?.[0]?.disabled).toBe(true)
    state.open = false
    await flush()
    state.open = true
    await flush()
    btnOf(detailCards()[0]!, '恢复').click()
    await flush()
    btnOf(el, '保存').click()
    await flush()
    const final = PROJECTS.find((x) => x.id === project.id)!
    expect(final.pricingRows?.[0]?.disabled).toBe(false)
    expect(final.pricingRows?.[0]?.stages[0]?.details?.[0]?.disabled).toBe(false)
    expect(final.pricingRows?.[0]?.stages[0]?.details?.[1]?.disabled).toBe(true)
    app.unmount()
    el.remove()
  })
})

describe('停用状态驱动新结算候选过滤与状态组合', () => {
  it('可用性过滤同时校验自身 available 标记 (与 App 端一致)', async () => {
    const project = availProject(`${PREFIX}available-1`)
    const rows = project.pricingRows!
    rows[0]!.stages[0]!.details![0]!.disabled = false
    rows[0]!.stages[0]!.details![0]!.available = false
    rows[0]!.stages[0]!.details![1]!.disabled = false
    rows[0]!.stages[0]!.details![1]!.available = true
    PROJECTS.push(project)
    expect(comboAvailable(project, 'd1')).toBe(false)
    expect(comboAvailable(project, 'd2')).toBe(true)
    expect(settleCombos(project.id, 'S-T', '2026-12').map((c) => c.comboId)).toEqual(['d2'])
  })

  it('停用父行排除该行及全部明细; 单独停用明细不影响客户行与兄弟明细; 恢复父行保留子项自身停用', async () => {
    const project = availProject(`${PREFIX}cand-1`)
    PROJECTS.push(project)
    const initial = await readSettleCustomer(project.id, '2026-12')
    expect(initial.lines.map((l) => l.customerPricingId)).toEqual(['CP-A'])
    expect(initial.lines[0]?.details?.map((d) => d.detailId)).toEqual(['d1'])
    expect(settleCombos(project.id, 'S-T', '2026-12').map((c) => c.comboId)).toEqual(['d1'])

    // 单独停用 d1: 客户侧仍可见 CP-A 且兄弟 d2 仍可用 (d2 本已停用 -> 改为可用验证)
    const rows = project.pricingRows!
    rows[0]!.stages[0]!.details![1]!.disabled = false
    rows[0]!.stages[0]!.details![0]!.disabled = true
    const childOff = await readSettleCustomer(project.id, '2026-12')
    expect(childOff.lines.map((l) => l.customerPricingId)).toEqual(['CP-A'])
    expect(childOff.lines[0]?.details?.map((d) => d.detailId)).toEqual(['d2'])
    expect(settleCombos(project.id, 'S-T', '2026-12').map((c) => c.comboId)).toEqual(['d2'])

    // 停用父行: CP-A 与全部明细退出候选
    rows[0]!.disabled = true
    expect((await readSettleCustomer(project.id, '2026-12')).lines).toEqual([])
    expect(settleCombos(project.id, 'S-T', '2026-12')).toEqual([])

    // 恢复父行: 原先可用的 d2 恢复, 单独停用的 d1 保持停用
    rows[0]!.disabled = false
    const parentOn = await readSettleCustomer(project.id, '2026-12')
    expect(parentOn.lines.map((l) => l.customerPricingId)).toEqual(['CP-A'])
    expect(parentOn.lines[0]?.details?.map((d) => d.detailId)).toEqual(['d2'])
    expect(settleCombos(project.id, 'S-T', '2026-12').map((c) => c.comboId)).toEqual(['d2'])
    expect(rows[0]!.stages[0]!.details![0]!.disabled).toBe(true)
    expect(rows[0]!.stages[0]!.details![1]!.disabled).toBe(false)
  })
})
