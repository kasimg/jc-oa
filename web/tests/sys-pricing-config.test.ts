// @vitest-environment jsdom
// 环节计价配置面数据层行为钉 (环节计价配置大改刀② + 2026-12-16 配置面锁定/查重/重叠):
// mock 轨 (无 API) 下三块配置的读/写行为与配置页展示口径 (种子锁定、客户环节执行环节可重叠、保存校验)。
// 只测行为 (红线 I2): 经 data 层函数调用断言 PRICING_CONFIG 的内容与抛错文案, 不 mock 内部函数。
// mock 轨显式降轨 (data/pricingConfig 模块求值时读 SYSTEM_API_ON, 同 sys-job 测试惯例)
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, h, nextTick, reactive, type App } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import SysPricingComboDrawer from '@/components/SysPricingComboDrawer.vue'
import SysPricingConfigTab from '@/components/SysPricingConfigTab.vue'
import SysPricingFactorDrawer from '@/components/SysPricingFactorDrawer.vue'
import {
  PRICING_CONFIG,
  deleteComboTemplate,
  deleteCustomerStage,
  deleteFactor,
  loadPricingConfig,
  saveComboTemplate,
  saveCustomerStage,
  saveFactor,
  type PricingConfig,
} from '@/data/pricingConfig'
import { useAuthStore } from '@/stores/auth'

/** 种子快照: 台账是模块级 reactive 单例, 每例从同一初值起步 (用例间原地改动不互相污染) */
const SEED = JSON.parse(JSON.stringify({
  customerStages: PRICING_CONFIG.customerStages,
  factors: PRICING_CONFIG.factors,
  templates: PRICING_CONFIG.templates,
})) as PricingConfig

beforeEach(() => {
  PRICING_CONFIG.customerStages.splice(
    0, PRICING_CONFIG.customerStages.length,
    ...SEED.customerStages.map((r) => ({ ...r, stages: [...r.stages] })),
  )
  PRICING_CONFIG.factors.splice(
    0, PRICING_CONFIG.factors.length,
    ...SEED.factors.map((r) => ({ ...r })),
  )
  PRICING_CONFIG.templates.splice(
    0, PRICING_CONFIG.templates.length,
    ...SEED.templates.map((r) => ({ ...r, factorCodes: [...r.factorCodes] })),
  )
})

const LOCKED_MSG = '内置因子和默认模板不能删除或修改'

describe('环节计价配置面 · mock 轨读面', () => {
  it('loadPricingConfig 在 mock 轨不炸 (空操作, 台账留原样)', async () => {
    await expect(loadPricingConfig()).resolves.toBeUndefined()
    expect(PRICING_CONFIG.customerStages.length).toBe(SEED.customerStages.length)
    expect(PRICING_CONFIG.factors.length).toBe(SEED.factors.length)
    expect(PRICING_CONFIG.templates.length).toBe(SEED.templates.length)
  })

  it('种子客户环节执行环节互不重叠', () => {
    const seen = new Map<string, string>()
    for (const row of PRICING_CONFIG.customerStages) {
      for (const s of row.stages) {
        expect(seen.get(s), `执行环节「${s}」同时属于「${seen.get(s)}」与「${row.name}」`).toBeUndefined()
        seen.set(s, row.name)
      }
    }
  })

  it('种子因子 data_type/unit 与默认模板「数据类型×单位」带 locked=true, 其余不带锁', () => {
    expect(PRICING_CONFIG.factors.filter((f) => f.locked).map((f) => f.code)).toEqual(['data_type', 'unit'])
    expect(PRICING_CONFIG.templates.filter((t) => t.locked).map((t) => t.name)).toEqual(['数据类型×单位'])
  })
})

describe('客户环节字典 · saveCustomerStage / deleteCustomerStage', () => {
  it('新建: 追加一行, 名称去首尾空白, stages 原样落库', async () => {
    await saveCustomerStage({ name: '  清洗+返修  ', stages: ['数据清洗', '返修'] })
    const row = PRICING_CONFIG.customerStages.find((r) => r.name === '清洗+返修')
    expect(row?.stages).toEqual(['数据清洗', '返修'])
    expect(PRICING_CONFIG.customerStages.length).toBe(SEED.customerStages.length + 1)
  })

  it('改名: 带 id 时原地换名换环节, 不新增行', async () => {
    const target = PRICING_CONFIG.customerStages[0]
    await saveCustomerStage({ id: target.id, name: '改名后环节', stages: ['数据清洗'] })
    const row = PRICING_CONFIG.customerStages.find((r) => r.id === target.id)
    expect(row?.name).toBe('改名后环节')
    expect(row?.stages).toEqual(['数据清洗'])
    expect(PRICING_CONFIG.customerStages.length).toBe(SEED.customerStages.length)
  })

  it('执行环节为空拒 (文案原句)', async () => {
    await expect(saveCustomerStage({ name: '空环节', stages: ['', '  '] })).rejects.toThrow('执行环节至少选一个')
    expect(PRICING_CONFIG.customerStages.some((r) => r.name === '空环节')).toBe(false)
  })

  it('客户环节执行环节可重叠（全局唯一已取消）: 新增与编辑都允许共享执行环节', async () => {
    await saveCustomerStage({ name: '重叠环节', stages: ['标注'] })
    expect(PRICING_CONFIG.customerStages.find((r) => r.name === '重叠环节')?.stages).toEqual(['标注'])
    const second = PRICING_CONFIG.customerStages[1]
    await saveCustomerStage({ id: second?.id, name: '质检+标注（改）', stages: ['质检', '标注'] })
    expect(PRICING_CONFIG.customerStages[1]?.stages).toEqual(['质检', '标注'])
    expect(PRICING_CONFIG.customerStages[1]?.name).toBe('质检+标注（改）')
  })

  it('deleteCustomerStage 缺失 id 拒 (文案原句)', async () => {
    await expect(deleteCustomerStage('不存在-id')).rejects.toThrow('客户环节不存在或已删除')
    expect(PRICING_CONFIG.customerStages.length).toBe(SEED.customerStages.length)
  })
})

describe('因子池 · saveFactor / deleteFactor', () => {
  it('新建: 追加一行, 缺省 active=true, locked=false', async () => {
    await saveFactor({ code: 'difficulty', label: '难度', dictType: 'dataType' })
    const row = PRICING_CONFIG.factors.find((r) => r.code === 'difficulty')
    expect(row?.label).toBe('难度')
    expect(row?.dictType).toBe('dataType')
    expect(row?.active).toBe(true)
    expect(row?.locked).toBe(false)
    expect(PRICING_CONFIG.factors.length).toBe(SEED.factors.length + 1)
  })

  it('改 label: 非种子因子带 id 时原地换文案, 标识不动', async () => {
    await saveFactor({ code: 'scene', label: '场景', dictType: 'dataType' })
    const target = PRICING_CONFIG.factors.find((r) => r.code === 'scene')
    await saveFactor({ id: target?.id, code: 'scene', label: '场景（改）', dictType: 'dataType', active: false })
    const row = PRICING_CONFIG.factors.find((r) => r.code === 'scene')
    expect(row?.label).toBe('场景（改）')
    expect(row?.active).toBe(false)
    expect(PRICING_CONFIG.factors.length).toBe(SEED.factors.length + 1)
  })

  it('重复 code 拒 (文案原句)', async () => {
    await expect(saveFactor({ code: 'unit', label: '重复标识', dictType: 'unit' })).rejects.toThrow('因子标识已存在')
    expect(PRICING_CONFIG.factors.length).toBe(SEED.factors.length)
  })

  it('种子因子 data_type / unit 改拒 (PRJ-0064 同口径)', async () => {
    for (const code of ['data_type', 'unit']) {
      const target = PRICING_CONFIG.factors.find((r) => r.code === code)
      await expect(saveFactor({ id: target?.id, code, label: '改名', dictType: 'dataType' }))
        .rejects.toThrow(LOCKED_MSG)
      expect(PRICING_CONFIG.factors.find((r) => r.code === code)?.label).not.toBe('改名')
    }
  })

  it('种子因子 data_type / unit 删拒 (PRJ-0064 同口径)', async () => {
    for (const code of ['data_type', 'unit']) {
      const target = PRICING_CONFIG.factors.find((r) => r.code === code)
      await expect(deleteFactor(target?.id ?? '')).rejects.toThrow(LOCKED_MSG)
      expect(PRICING_CONFIG.factors.some((r) => r.code === code)).toBe(true)
    }
  })

  it('deleteFactor 被组合模板引用拒 (文案原句)', async () => {
    await saveFactor({ code: 'scene', label: '场景', dictType: 'dataType' })
    const target = PRICING_CONFIG.factors.find((r) => r.code === 'scene')
    await saveComboTemplate({ name: '含场景模板', factorCodes: ['scene'] })
    await expect(deleteFactor(target?.id ?? '')).rejects.toThrow('因子被组合模板引用，不可删除')
    expect(PRICING_CONFIG.factors.some((r) => r.code === 'scene')).toBe(true)
  })

  it('deleteFactor 未被引用可删', async () => {
    await saveFactor({ code: 'scene', label: '场景', dictType: 'dataType' })
    const target = PRICING_CONFIG.factors.find((r) => r.code === 'scene')
    await deleteFactor(target?.id ?? '')
    expect(PRICING_CONFIG.factors.some((r) => r.code === 'scene')).toBe(false)
  })
})

describe('组合模板库 · saveComboTemplate / deleteComboTemplate', () => {
  it('新建: 追加一行, factorCodes 原样落库, locked=false', async () => {
    await saveComboTemplate({ name: '单位×难度', factorCodes: ['unit', 'data_type'] })
    const row = PRICING_CONFIG.templates.find((r) => r.name === '单位×难度')
    expect(row?.factorCodes).toEqual(['unit', 'data_type'])
    expect(row?.locked).toBe(false)
    expect(PRICING_CONFIG.templates.length).toBe(SEED.templates.length + 1)
  })

  it('因子集为空拒 (文案原句)', async () => {
    await expect(saveComboTemplate({ name: '空模板', factorCodes: [] })).rejects.toThrow('模板因子至少选一个')
    expect(PRICING_CONFIG.templates.some((r) => r.name === '空模板')).toBe(false)
  })

  it('默认模板「数据类型×单位」改拒 (PRJ-0064 同口径)', async () => {
    const target = PRICING_CONFIG.templates.find((t) => t.name === '数据类型×单位')
    await expect(saveComboTemplate({ id: target?.id, name: '默认模板改名', factorCodes: ['unit'] }))
      .rejects.toThrow(LOCKED_MSG)
    expect(PRICING_CONFIG.templates.find((t) => t.id === target?.id)?.name).toBe('数据类型×单位')
  })

  it('默认模板「数据类型×单位」删拒 (PRJ-0064 同口径)', async () => {
    const target = PRICING_CONFIG.templates.find((t) => t.name === '数据类型×单位')
    await expect(deleteComboTemplate(target?.id ?? '')).rejects.toThrow(LOCKED_MSG)
    expect(PRICING_CONFIG.templates.some((t) => t.name === '数据类型×单位')).toBe(true)
  })

  it('deleteComboTemplate 删除非种子一行', async () => {
    await saveComboTemplate({ name: '待删模板', factorCodes: ['unit'] })
    const target = PRICING_CONFIG.templates.find((r) => r.name === '待删模板')
    await deleteComboTemplate(target?.id ?? '')
    expect(PRICING_CONFIG.templates.some((r) => r.name === '待删模板')).toBe(false)
    expect(PRICING_CONFIG.templates.length).toBe(SEED.templates.length)
  })
})

// ──── 配置页展示面 (组件挂载行为钉) ────
interface Mounted {
  app: App
  el: HTMLElement
}

async function settle(): Promise<void> {
  for (let i = 0; i < 3; i += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

function cleanup(m: Mounted): void {
  m.app.unmount()
  m.el.remove()
}

function mountShell(view: () => ReturnType<typeof h>, can: string[] = ['dict']): Mounted {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const pinia = createPinia()
  const app = createApp({ render: view })
  app.use(pinia)
  useAuthStore(pinia).account = { user: 'tester', name: '测试', role: '测试', can }
  app.mount(el)
  return { app, el }
}

async function mountConfigTab(): Promise<Mounted> {
  const m = mountShell(() => h(SysPricingConfigTab))
  await settle()
  return m
}

async function mountDrawer(row: unknown, drawer: 'factor' | 'combo'): Promise<Mounted> {
  const state = reactive({ open: true })
  const comp = drawer === 'factor' ? SysPricingFactorDrawer : SysPricingComboDrawer
  const m = mountShell(() => h(comp as never, {
    row,
    open: state.open,
    'onUpdate:open': (v: boolean) => { state.open = v },
  }))
  await settle()
  return m
}

/** 含指定文案的表格数据行 (OaTable tbody tr) */
function rowByText(root: HTMLElement, text: string): HTMLTableRowElement | undefined {
  return [...root.querySelectorAll<HTMLTableRowElement>('tbody tr')]
    .find((r) => (r.textContent ?? '').includes(text))
}

function buttonByText(root: ParentNode, text: string): HTMLButtonElement | undefined {
  return [...root.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes(text))
}

describe('配置页 · 种子锁定入口隐藏', () => {
  it('种子因子与默认模板行不渲染改删按钮; 非种子行仍有维护/删除', async () => {
    await saveFactor({ code: 'scene', label: '场景', dictType: 'dataType' })
    await saveComboTemplate({ name: '自定义模板', factorCodes: ['unit'] })
    const m = await mountConfigTab()

    for (const text of ['data_type', 'unit']) {
      const row = rowByText(m.el, text)
      expect(row, `因子行 ${text} 不在场`).toBeTruthy()
      expect(row?.querySelectorAll('button').length, `种子因子 ${text} 不应有改删入口`).toBe(0)
    }
    const seedTpl = rowByText(m.el, '数据类型×单位')
    expect(seedTpl?.querySelectorAll('button').length, '默认模板不应有改删入口').toBe(0)

    const customFactor = rowByText(m.el, '场景')
    expect(customFactor?.querySelectorAll('button').length).toBe(2)
    const customTpl = rowByText(m.el, '自定义模板')
    expect(customTpl?.querySelectorAll('button').length).toBe(2)
    cleanup(m)
  })
})

describe('配置页 · 客户环节执行环节可共享', () => {
  it('共享执行环节不再显示旧的存量重叠警示', async () => {
    PRICING_CONFIG.customerStages.push({ id: '9', name: '重叠客户环节', stages: ['标注'], sortNo: 9 })
    const m = await mountConfigTab()
    expect(m.el.textContent).not.toContain('存量客户环节存在执行环节重叠')
    cleanup(m)
  })
})

describe('抽屉 · 锁定行无保存入口且字段置灰', () => {
  it('种子因子抽屉: 隐藏保存钮、输入全禁、显示锁定说明', async () => {
    const m = await mountDrawer(PRICING_CONFIG.factors[0], 'factor')
    expect(buttonByText(m.el, '保存'), '锁定因子不应有保存入口').toBeUndefined()
    expect([...m.el.querySelectorAll('input')].every((i) => i.disabled), '锁定因子输入应全部置灰').toBe(true)
    expect(m.el.textContent).toContain('种子因子已锁定')
    cleanup(m)
  })

  it('默认模板抽屉: 隐藏保存钮、输入禁用、显示锁定说明', async () => {
    const m = await mountDrawer(PRICING_CONFIG.templates[0], 'combo')
    expect(buttonByText(m.el, '保存'), '锁定模板不应有保存入口').toBeUndefined()
    expect([...m.el.querySelectorAll('input')].every((i) => i.disabled), '锁定模板输入应全部置灰').toBe(true)
    expect(m.el.textContent).toContain('默认模板已锁定')
    cleanup(m)
  })

  it('非种子行抽屉仍有保存入口', async () => {
    await saveFactor({ code: 'scene', label: '场景', dictType: 'dataType' })
    const m = await mountDrawer(PRICING_CONFIG.factors.find((f) => f.code === 'scene'), 'factor')
    expect(buttonByText(m.el, '保存')).toBeTruthy()
    cleanup(m)
  })
})
