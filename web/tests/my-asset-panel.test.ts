// @vitest-environment jsdom
// 我的资产面板 (员工中心刀2, 2026-11-15): 自有资产读面 + 行级报修(43)/归还(42) 按状态显隐 +
// 面板级领用(40)/租借(41) 快捷入口 + 发起弹窗预填资产编号。createApp 直挂 (仓内无 @vue/test-utils),
// mock @/api/http; 行状态仍走资产域日志现算 (statusOf), 台账由用例直接铺。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick } from 'vue'
import type { App } from 'vue'
import MyAssetPanel from '@/components/MyAssetPanel.vue'
import { vOaTip } from '@/components/oaTip'
import { get } from '@/api/http'
import { ASSET_ITEMS, ASSET_LOGS, SELF_ASSETS } from '@/data/assets'
import type { AssetItem } from '@/data/assets'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const IDLE_ROW = { id: 'AST-IDLE-1', name: '闲置显示器', cat: '显示器', projectName: '', at: '2026-10-01 09:00:00' }
const INUSE_ROW = { id: 'AST-INUSE-1', name: '在用投影仪', cat: '投影仪', projectName: '镇江基地', at: '2026-10-02 09:00:00' }
/** 在用状态的唯一输入: 一条「领用」流转 (statusOf 日志现算, 与台账同判据) */
const INUSE_LOG = { id: 'AL1', assetId: 'AST-INUSE-1', kind: '领用', who: '员工甲', at: '2026-10-03', note: '' }

let app: App | null = null
let host: HTMLElement

function stubGet(selfRows: Record<string, unknown>[]): void {
  getMock.mockImplementation(((url: string) => {
    const u = String(url)
    if (u === '/asset/self') return Promise.resolve(ok({ rows: selfRows, hiddenColumns: {} }) as never)
    if (u.startsWith('/assetItems')) return Promise.resolve(ok({ rows: [IDLE_ROW, INUSE_ROW], hiddenColumns: {} }) as never)
    if (u.startsWith('/assetLogs')) return Promise.resolve(ok({ rows: [INUSE_LOG], hiddenColumns: {} }) as never)
    // 发起弹窗类型清单单源 = customtype 行 (领用 40 / 租借 41 / 归还 42 / 维修 43 四型齐)
    if (u.startsWith('/approval/customtype')) {
      return Promise.resolve(ok({
        rows: [
          { id: 'p40', formType: 40, name: '物品领用', enabled: true, controls: [], meta: {}, component: 'assetIssue', preset: true, launchable: true, endRequired: false },
          { id: 'p41', formType: 41, name: '资产租借', enabled: true, controls: [], meta: {}, component: 'assetLoan', preset: true, launchable: true, endRequired: false },
          { id: 'p42', formType: 42, name: '资产归还', enabled: true, controls: [], meta: {}, component: 'assetReturn', preset: true, launchable: true, endRequired: false },
          { id: 'p43', formType: 43, name: '物品维修', enabled: true, controls: [], meta: {}, component: 'assetRepair', preset: true, launchable: true, endRequired: false },
        ],
        hiddenColumns: {},
      }) as never)
    }
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }) as never)
  }) as typeof get)
}

/** 面板把手 (ToolRow 退役后领用/租借钮住员工中心页头: 面板 defineExpose openApply) */
let handle: { openApply: (type: number) => void } | null = null

function mountPanel(): void {
  host = document.createElement('div')
  document.body.appendChild(host)
  const ref = { value: null as unknown as { openApply: (type: number) => void } }
  app = createApp({ render: () => h(MyAssetPanel, { ref: (c: unknown) => { ref.value = c as { openApply: (type: number) => void } } }) })
  app.directive('oa-tip', vOaTip) // OaTable 行钮/单元格 v-oa-tip
  app.mount(host)
  handle = ref.value
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

/** 行内按钮 (aria-label = 动作词面; OaTable 行钮纯图标) */
function rowActs(tr: Element | null | undefined): string[] {
  return [...(tr?.querySelectorAll('button') ?? [])].map((b) => b.getAttribute('aria-label') ?? '')
}

beforeEach(() => {
  getMock.mockReset()
  SELF_ASSETS.splice(0, SELF_ASSETS.length)
  // 台账与日志同铺: 行状态由 statusOf 从日志现算 (D1 口径), 不靠行上 status 字段
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...([IDLE_ROW, INUSE_ROW] as unknown as AssetItem[]).map((r) => ({ ...r })))
  ASSET_LOGS.splice(0, ASSET_LOGS.length, ...([INUSE_LOG] as unknown as typeof ASSET_LOGS).map((r) => ({ ...r })))
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  document.body.innerHTML = ''
})

describe('我的资产面板 · 列表', () => {
  it('进面板拉 /asset/self 并出行 (编号/名称/状态徽章/项目/领用日期)', async () => {    stubGet([IDLE_ROW, INUSE_ROW])
    mountPanel()
    await tick()
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain('/asset/self')
    const rows = [...host.querySelectorAll('tbody tr')]
    expect(rows).toHaveLength(2)
    expect(host.textContent).toContain('闲置显示器')
    expect(host.textContent).toContain('闲置')
    expect(host.textContent).toContain('在用')
    expect(host.textContent).toContain('镇江基地')
    // 领用日期取最近一次领用/调拨日; 无流转的闲置行占位
    expect(rows[1]?.textContent).toContain('2026-10-03')
    expect(rows[0]?.textContent).toContain('—')
    // 员工面不显示价格 (敏感列)
    expect(host.textContent).not.toContain('价格')
  })

  it('空态 = 事实陈述', async () => {
    stubGet([])
    mountPanel()
    await tick()
    expect(host.textContent).toContain('你名下暂无在册资产')
  })
})

describe('我的资产面板 · 行级动作可见性 (allowedFrom 同表)', () => {
  it('闲置行只出「报修」; 在用行「报修」「归还」都在', async () => {
    stubGet([IDLE_ROW, INUSE_ROW])
    mountPanel()
    await tick()
    const [idle, inuse] = [...host.querySelectorAll('tbody tr')]
    expect(rowActs(idle)).toEqual(['报修'])
    expect(rowActs(inuse)).toEqual(expect.arrayContaining(['报修', '归还']))
  })
})

describe('我的资产面板 · 发起审批弹窗', () => {
  it('点「领用」开弹窗且类型预选 40 (物品领用)', async () => {
    stubGet([IDLE_ROW])
    mountPanel()
    await tick()
    handle?.openApply(40)
    await tick()
    expect(host.textContent).toContain('发起审批')
    expect(host.querySelector('.oas-cur')?.textContent).toContain('物品领用')
  })

  it('点行级「报修」开弹窗且资产编号已预填、类型 43', async () => {
    stubGet([INUSE_ROW])
    mountPanel()
    await tick()
    const repair = [...host.querySelectorAll<HTMLButtonElement>('tbody button')]
      .find((b) => b.getAttribute('aria-label') === '报修')
    repair?.click()
    await tick()
    expect(host.textContent).toContain('发起审批')
    expect(host.textContent).toContain('物品维修')
    // 资产下拉回显编号本体 (台账候选里 label 前缀即编号)
    expect([...host.querySelectorAll('.oas-cur')].map((e) => e.textContent ?? '').join(' ')).toContain('AST-INUSE-1')
  })

  it('点行级「归还」开弹窗且类型 42', async () => {
    stubGet([INUSE_ROW])
    mountPanel()
    await tick()
    const back = [...host.querySelectorAll<HTMLButtonElement>('tbody button')]
      .find((b) => b.getAttribute('aria-label') === '归还')
    back?.click()
    await tick()
    expect(host.textContent).toContain('资产归还')
  })

  it('预填编号不在台账候选里 (刚领用尚未重拉): 下拉原样显示编号, 不阻塞', async () => {
    // self 行不在 /assetItems 名单里 → 资产下拉候选无此项 (statusOf 无日志 = 闲置, 报修钮在)
    const ghost = { id: 'AST-GHOST-1', name: '刚领的机器', cat: '', projectName: '', at: '2026-11-15 09:00:00' }
    stubGet([ghost])
    mountPanel()
    await tick()
    const repair = [...host.querySelectorAll<HTMLButtonElement>('tbody button')]
      .find((b) => b.getAttribute('aria-label') === '报修')
    repair?.click()
    await tick()
    // 首个 .oas-cur 是「审批类型」格, 资产格在其后 —— 全量拼接按值查
    const shown = [...host.querySelectorAll('.oas-cur')].map((e) => e.textContent ?? '').join(' ')
    expect(shown).toContain('AST-GHOST-1')
  })
})
