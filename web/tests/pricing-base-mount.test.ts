// @vitest-environment jsdom
// Ticket 03 Web 接线与行为测试:
//   - ProjPricingTab + ProjDetailBaseMountModal + ProjDetailPriceHistoryDrawer: 挂载/取消挂载基地、维护独立执行参考价、
//     首次报价免原因、改价必填原因、调价记录查询与锁定态展示
//   - ProjEditDrawer + ProjEditDetailCard: 仅挂载基地时可改类型/单位、禁删原因、改单位二次确认清空基地参考价
//   - pricinghistory/index.vue: 展示基地列与基地参考价记录
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import { createApp, h, nextTick, reactive } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ProjPricingTab from '@/components/ProjPricingTab.vue'
import ProjEditDrawer from '@/components/ProjEditDrawer.vue'
import PricingHistoryPage from '@/views/pricinghistory/index.vue'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, saveDetailBases, type Project } from '@/data/projects'
import { MOCK_PRICING_HISTORY, PRICING_HISTORY_ROWS, pricingHistoryRowOf, resetMockPricingHistory } from '@/data/pricingHistory'
import { PRICE_CHANGE_REASON_MSG } from '@/biz/pricing'
import { injectSystemDemo } from './fixtures/system-demo'

injectSystemDemo()

const flush = async (): Promise<void> => {
  for (let i = 0; i < 8; i++) {
    await nextTick()
    await Promise.resolve()
  }
}

beforeEach(() => {
  document.body.innerHTML = ''
  resetMockPricingHistory()
  PRICING_HISTORY_ROWS.splice(0, PRICING_HISTORY_ROWS.length)
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
    { id: '1', name: '标+检', stages: ['标'], sortNo: 1 })
  PRICING_CONFIG.operatingBases = [
    { id: '101', code: 'BS-A', name: '镇江基地' },
    { id: '102', code: 'BS-B', name: '马鞍山基地' },
  ]
})

afterEach(() => {
  document.body.innerHTML = ''
})

function makeProject(overrides: Partial<Project> = {}): Project {
  return {
    id: 'PRJ-BM-1', name: '基地挂载测试项目', pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['林川'],
    state: '执行中', customer: 'C101', started: '2026-12-01', deadline: '', accuracy: '',
    createdAt: '2026-12-01 10:00', tags: [], insiders: 0, stages: ['标'],
    customerStageIds: ['1'], customerStageNames: ['标+检'],
    pricing: [], parties: [], logs: [],
    pricingRows: [{
      id: 'CP-1', customerPricingId: 'CP-1', customerStageId: '1', customerStageName: '标+检',
      type: '语音转写', unit: '条', est: 100, people: 1,
      keyLocked: false, deleteLocked: false, deleteLockReasons: [],
      stages: [{
        stage: '标',
        details: [{
          id: 'D-1', comboId: 'D-1', type: '语音转写', unit: '条', ap: 5, doneManual: 0, done: 0,
          keyLocked: false, keyLockReasons: [],
          deleteLocked: false, deleteLockReasons: [],
          pricedSuppliers: [], mountedSuppliers: [],
          pricedBases: [], mountedBases: [], baseMounts: [],
        }],
      }],
    }],
    ...overrides,
  }
}

describe('Ticket 03 基地挂载与参考价 Web 契约', () => {
  it('数据层 saveDetailBases: 首次报价免原因, 改价/取消挂载已有报价必填原因并写调价历史', async () => {
    const p = makeProject()
    PROJECTS.push(p)
    try {
      await saveDetailBases(p.id, 'D-1', [
        { baseId: '101', baseCode: 'BS-A', baseName: '镇江基地', ap: 2.3456 },
        { baseId: '102', baseCode: 'BS-B', baseName: '马鞍山基地', ap: null },
      ])
      const detail = p.pricingRows![0]!.stages[0]!.details![0]!
      expect(detail.mountedBases).toEqual(['镇江基地', '马鞍山基地'])
      expect(detail.pricedBases).toEqual(['镇江基地'])
      expect(detail.deleteLocked).toBe(true)

      await expect(saveDetailBases(p.id, 'D-1', [
        { baseId: '101', baseCode: 'BS-A', baseName: '镇江基地', ap: 2.9 },
        { baseId: '102', baseCode: 'BS-B', baseName: '马鞍山基地', ap: null },
      ])).rejects.toThrow(PRICE_CHANGE_REASON_MSG)

      await saveDetailBases(p.id, 'D-1', [
        { baseId: '101', baseCode: 'BS-A', baseName: '镇江基地', ap: 2.9 },
        { baseId: '102', baseCode: 'BS-B', baseName: '马鞍山基地', ap: 1.8 },
      ], '基地调价')
      expect(MOCK_PRICING_HISTORY.some((h) => h.baseName === '镇江基地' && h.priceBefore === '2.3456' && h.priceAfter === '2.9' && h.changeReason === '基地调价')).toBe(true)
    } finally {
      PROJECTS.splice(PROJECTS.indexOf(p), 1)
    }
  })

  it('ProjPricingTab: 展示基地挂载汇总、锁定态并支持打开挂载基地抽屉与调价记录抽屉', async () => {
    const p = makeProject({
      pricingRows: [{
        id: 'CP-1', customerPricingId: 'CP-1', customerStageId: '1', customerStageName: '标+检',
        type: '语音转写', unit: '条', est: 100, people: 1,
        keyLocked: false, deleteLocked: true, deleteLockReasons: ['下属执行计价明细已被基地「镇江基地」挂载'],
        stages: [{
          stage: '标',
          details: [{
            id: 'D-1', comboId: 'D-1', type: '语音转写', unit: '条', ap: 5, doneManual: 0, done: 0,
            keyLocked: false, keyLockReasons: [],
            deleteLocked: true, deleteLockReasons: ['已被基地「镇江基地」挂载'],
            pricedSuppliers: [], mountedSuppliers: [],
            pricedBases: ['镇江基地'], mountedBases: ['镇江基地'],
            baseMounts: [{ baseId: '101', baseCode: 'BS-A', baseName: '镇江基地', ap: '2.50' }],
          }],
        }],
      }],
    })
    PROJECTS.push(p)
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp({ render: () => h(ProjPricingTab, { project: p }) })
    app.use(createPinia())
    app.mount(el)
    await flush()

    expect(el.textContent).toContain('基地执行参考价')
    expect(el.textContent).toContain('镇江基地')
    expect(el.textContent).toContain('2.50')
    expect(el.textContent).toContain('仅挂载禁删')

    const mountBtn = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('维护参考价 / 解绑') || b.textContent?.includes('挂载基地'))!
    expect(mountBtn).toBeTruthy()
    mountBtn.click()
    await flush()
    expect(document.body.textContent).toContain('挂载基地与执行参考价')
    expect(document.body.textContent).toContain('马鞍山基地')

    const histBtn = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('调价记录'))!
    histBtn.click()
    await flush()
    expect(document.body.textContent).toContain('调价记录')

    app.unmount()
    PROJECTS.splice(PROJECTS.indexOf(p), 1)
  })

  it('ProjEditDrawer: 仅挂载基地时可改类型/单位，改单位弹清空基地参考价二次确认，已关联基地任务时只读锁定', async () => {
    const p = makeProject({
      id: 'PRJ-BM-EDIT',
      pricingRows: [{
        id: 'CP-E1', customerPricingId: 'CP-E1', customerStageId: '1', customerStageName: '标+检',
        type: '语音转写', unit: '条', est: 10, people: 1,
        keyLocked: false, deleteLocked: true, deleteLockReasons: ['下属执行计价明细已被基地「镇江基地」挂载'],
        stages: [{
          stage: '标',
          details: [{
            id: 'D-E1', comboId: 'D-E1', type: '语音转写', unit: '条', ap: 5, doneManual: 0, done: 0,
            keyLocked: false, keyLockReasons: [],
            deleteLocked: true, deleteLockReasons: ['已被基地「镇江基地」挂载'],
            pricedSuppliers: [], mountedSuppliers: [],
            pricedBases: ['镇江基地'], mountedBases: ['镇江基地'],
            baseMounts: [{ baseId: '101', baseCode: 'BS-A', baseName: '镇江基地', ap: '2.50' }],
          }],
        }],
      }],
    })
    PROJECTS.push(p)
    const el = document.createElement('div')
    document.body.appendChild(el)
    const props = reactive({ open: false, project: p })
    const app = createApp({ render: () => h(ProjEditDrawer, props) })
    app.use(createPinia())
    app.mount(el)
    props.open = true
    await flush()

    const detailCard = el.querySelector<HTMLElement>('[data-testid="proj-exec-table"] > div > div:not(:first-child)')!
    expect(detailCard.querySelectorAll('input[readonly]').length).toBe(0)
    expect(detailCard.textContent).toContain('已被基地「镇江基地」挂载')

    const selects = [...detailCard.querySelectorAll<HTMLElement>('.oas')]
    expect(selects.length).toBe(2)
    selects[1]!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await flush()
    const otherOpt = [...document.body.querySelectorAll<HTMLElement>('.oa-opt')]
      .find((o) => o.textContent?.trim() && o.textContent.trim() !== '条')
    if (otherOpt) {
      otherOpt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
      await flush()
      const saveBtn = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '保存')!
      saveBtn.click()
      await flush()
      expect(el.textContent).toContain('修改计价单位将清空基地参考价')
      expect(el.textContent).toContain('镇江基地')
    }
    app.unmount()

    // 已生业务 (基地任务/内部结算引用): keyLocked=true 且 readonly 展示原因
    const lockedProj = makeProject({
      id: 'PRJ-BM-LOCK',
      pricingRows: [{
        id: 'CP-L', customerPricingId: 'CP-L', customerStageId: '1', customerStageName: '标+检',
        type: '语音转写', unit: '条', est: 10, people: 1,
        keyLocked: false, deleteLocked: true, deleteLockReasons: ['下属执行计价明细已关联未删除的基地任务'],
        stages: [{
          stage: '标',
          details: [{
            id: 'D-L', comboId: 'D-L', type: '语音转写', unit: '条', ap: 5, doneManual: 0, done: 0,
            keyLocked: true, keyLockReasons: ['已关联未删除的基地任务'],
            deleteLocked: true, deleteLockReasons: ['已关联未删除的基地任务'],
            pricedBases: ['镇江基地'], mountedBases: ['镇江基地'],
            baseMounts: [{ baseId: '101', baseCode: 'BS-A', baseName: '镇江基地', ap: '2.50' }],
          }],
        }],
      }],
    })
    PROJECTS.push(lockedProj)
    const el2 = document.createElement('div')
    document.body.appendChild(el2)
    const props2 = reactive({ open: false, project: lockedProj })
    const app2 = createApp({ render: () => h(ProjEditDrawer, props2) })
    app2.use(createPinia())
    app2.mount(el2)
    props2.open = true
    await flush()
    const detailCard2 = el2.querySelector<HTMLElement>('[data-testid="proj-exec-table"] > div > div:not(:first-child)')!
    expect(detailCard2.querySelectorAll('input[readonly]').length).toBe(2)
    expect(detailCard2.textContent).toContain('已关联未删除的基地任务')
    app2.unmount()
    PROJECTS.splice(PROJECTS.indexOf(p), 1)
    PROJECTS.splice(PROJECTS.indexOf(lockedProj), 1)
  })

  it('pricinghistory 页面展示基地列与基地参考价记录', async () => {
    PRICING_HISTORY_ROWS.splice(0, PRICING_HISTORY_ROWS.length, pricingHistoryRowOf({
      id: 'ph-b1', side: 'execution', sideText: '执行侧', entryKind: 'base_reference',
      entryKindText: '基地参考价', bizDate: '2026-12-10', projectCode: 'PRJ-BM-1',
      baseId: '101', baseName: '镇江基地', execRefPrice: '2.9', changeReason: '基地工价调整',
      operatorName: '林川', missing: [],
    }))
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/:pathMatch(.*)*', component: { render: () => h('div') } }],
    })
    await router.push('/pricinghistory')
    await router.isReady()
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(PricingHistoryPage)
    app.use(createPinia())
    app.use(router)
    app.mount(el)
    await flush()
    expect(el.textContent).toContain('基地')
    expect(el.textContent).toContain('镇江基地')
    expect(el.textContent).toContain('基地参考价')
    expect(el.textContent).toContain('2.9')
    app.unmount()
  })
})
