// @vitest-environment jsdom
// ADR 0011 计价配置双侧解耦锁定与发起结算条件 Web 端专项契约测试
import { createApp, h, nextTick, reactive } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ProjEditDrawer from '@/components/ProjEditDrawer.vue'
import ProjSupplierPricingModal from '@/components/ProjSupplierPricingModal.vue'
import ProjSettleInitModal from '@/components/ProjSettleInitModal.vue'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, type Project } from '@/data/projects'
import { injectSystemDemo } from './fixtures/system-demo'

injectSystemDemo()

const flush = async (): Promise<void> => {
  for (let i = 0; i < 6; i++) {
    await nextTick()
    await Promise.resolve()
  }
}

beforeEach(() => {
  document.body.innerHTML = ''
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
    { id: '1', name: '标+检', stages: ['标'], sortNo: 1 })
})

describe('ADR 0011 Web 专项契约', () => {
  it('ProjSupplierPricingModal: unmountLocked=true 的已挂载条目禁用取消勾选并提示原因', async () => {
    const project: Project = {
      id: 'PRJ-LCK-1', name: '解绑锁测试', pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['林川'],
      state: '执行中', customer: 'C101', started: '2026-12-01', deadline: '', accuracy: '',
      createdAt: '2026-12-01 10:00', tags: [], insiders: 0, stages: ['标'],
      pricing: [], logs: [],
      lines: [{ id: 'L1', stage: '标', templateId: '1', combos: [{ id: 'C1', vals: { data_type: '语音', unit: '条' }, est: 10, ap: 5 }] }],
      parties: [{
        sup: 'S004',
        supAccount: false,
        items: [{
          comboId: 'C1', type: '语音', unit: '条', stage: '标', ap: 3, done: 0,
          unmountLocked: true, unmountLockReasons: ['存在未完结结算申请（草稿），暂不可取消挂载'],
        }],
      }],
    }
    const el = document.createElement('div')
    document.body.appendChild(el)
    const props = reactive({ open: false, project, supId: 'S004' })
    createApp({ render: () => h(ProjSupplierPricingModal, props) }).mount(el)
    props.open = true
    await flush()

    const cb = el.querySelector<HTMLInputElement>('.pricing-row input[type=checkbox]')!
    expect(cb.checked).toBe(true)
    expect(cb.disabled).toBe(true)
    expect(el.textContent).toContain('存在未完结结算申请（草稿），暂不可取消挂载')
  })

  it('ProjSettleInitModal: 新建选到已终止项目弹确认框; supAccount=false 显示未开户警示', async () => {
    const target = PROJECTS.find((p) => p.state === '已终止' || p.state === '已收款')
    const running = PROJECTS.find((p) => p.state === '执行中')!
    expect(target).toBeTruthy()
    const prevBiz = running.bizOwners
    const prevAccts = running.parties.map((q) => q.supAccount)
    running.bizOwners = ['林川']
    running.parties.forEach((q) => { q.supAccount = false })
    try {
      const el = document.createElement('div')
      document.body.appendChild(el)
      const props = reactive({ open: false, project: running, supId: '' })
      createApp({ render: () => h(ProjSettleInitModal, props) }).mount(el)
      props.open = true
      await flush()
      expect(el.textContent).toContain('该供应商还没开通门户账号')

      const el2 = document.createElement('div')
      document.body.appendChild(el2)
      const props2 = reactive({ open: false, project: null, supId: '' })
      createApp({ render: () => h(ProjSettleInitModal, props2) }).mount(el2)
      props2.open = true
      await flush()
      const projBox = [...el2.querySelectorAll<HTMLElement>('.oas')].find((b) =>
        (b.parentElement?.firstElementChild?.textContent ?? '').trim().startsWith('项目'))!
      projBox.click()
      await flush()
      const termOpt = [...document.body.querySelectorAll<HTMLElement>('.oa-opt')]
        .find((o) => (o.textContent ?? '').includes(target!.name))!
      termOpt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
      await flush()
      expect(el2.textContent).toContain('项目状态确认')
      expect(el2.textContent).toContain(target!.name)
    } finally {
      running.bizOwners = prevBiz
      running.parties.forEach((q, i) => { q.supAccount = prevAccts[i] })
    }
  })

  it('ProjEditDrawer: 修改已挂载且已配价明细的计价单位时弹清价确认窗', async () => {
    const project: Project = {
      id: 'PRJ-RST-1', name: '改单位清价测试', pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['林川'],
      state: '执行中', customer: 'C101', started: '2026-12-01', deadline: '', accuracy: '',
      createdAt: '2026-12-01 10:00', tags: [], insiders: 0, stages: ['标'],
      customerStageIds: ['1'], customerStageNames: ['标+检'],
      pricing: [], parties: [], logs: [],
      pricingRows: [{
        id: 'CP1', customerPricingId: 'CP1', customerStageId: '1', customerStageName: '标+检',
        type: '语音', unit: '条', est: 10, people: 1,
        keyLocked: false, deleteLocked: true, deleteLockReasons: ['下属执行计价明细已被供应商挂载'],
        stages: [{
          stage: '标',
          details: [{
            id: 'D1', comboId: 'D1', type: '语音', unit: '条', ap: 5, doneManual: 0, done: 0,
            keyLocked: false, keyLockReasons: [],
            deleteLocked: true, deleteLockReasons: ['已被供应商「测试甲」挂载'],
            pricedSuppliers: ['测试甲'],
          }],
        }],
      }],
    }
    PROJECTS.push(project)
    const el = document.createElement('div')
    document.body.appendChild(el)
    const props = reactive({ open: false, project })
    createApp({ render: () => h(ProjEditDrawer, props) }).mount(el)
    props.open = true
    await flush()

    // 执行计价明细未生业务(keyLocked=false): 数据类型与计价单位仍为可编辑下拉
    const detailCards = [...el.querySelectorAll<HTMLElement>('[data-testid="proj-exec-table"] > div > div:not(:first-child)')]
    expect(detailCards.length).toBeGreaterThan(0)
    expect(detailCards[0]!.querySelectorAll('input[readonly]').length).toBe(0)
    expect(detailCards[0]!.textContent).toContain('已被供应商「测试甲」挂载')

    // 切到项目里已有单位项 (触发 unit !== initialUnit)
    const selects = [...detailCards[0]!.querySelectorAll<HTMLElement>('.oas')]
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
      expect(el.textContent).toContain('修改计价单位将清空供应商参考价')
      expect(el.textContent).toContain('测试甲')
    }
  })

  it('ProjEditDrawer: 截图场景(零量仅挂载) 客户行与执行明细均可编辑，且不再出现旧误报文案', async () => {
    const project: Project = {
      id: 'PRJ-SHOT-1', name: '截图标项目', pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['林川'],
      state: '执行中', customer: 'C101', started: '2026-12-01', deadline: '', accuracy: '',
      createdAt: '2026-12-01 10:00', tags: [], insiders: 0, stages: ['标'],
      customerStageIds: ['1'], customerStageNames: ['标+检'],
      pricing: [], parties: [], logs: [],
      pricingRows: [{
        id: 'CP-SHOT', customerPricingId: 'CP-SHOT', customerStageId: '1', customerStageName: '标+检',
        type: '默认', unit: '人月', est: 0, people: 0, remark: '0713+0731专业组长',
        keyLocked: false, keyLockReasons: [],
        deleteLocked: true, deleteLockReasons: ['下属执行计价明细已被供应商「测试甲」挂载'],
        stages: [{
          stage: '标',
          details: [{
            id: 'D-SHOT', comboId: 'D-SHOT', type: '默认', unit: '人天',
            ap: null, baseDone: 0, doneManual: 0, done: 0, remark: '0713+0731专业组长',
            keyLocked: false, keyLockReasons: [],
            deleteLocked: true, deleteLockReasons: ['已被供应商「测试甲」挂载'],
            pricedSuppliers: [],
          }],
        }],
      }] as Project['pricingRows'],
    }
    PROJECTS.push(project)
    const el = document.createElement('div')
    document.body.appendChild(el)
    const props = reactive({ open: false, project })
    createApp({ render: () => h(ProjEditDrawer, props) }).mount(el)
    props.open = true
    await flush()

    const rowCard = el.querySelector<HTMLElement>('[data-testid="proj-pricing-table"] > div > div:not(:first-child)')!
    const execCard = el.querySelector<HTMLElement>('[data-testid="proj-exec-table"] > div > div:not(:first-child)')!
    expect(rowCard.querySelectorAll('input[readonly]').length).toBe(0)
    expect(execCard.querySelectorAll('input[readonly]').length).toBe(0)
    expect(rowCard.querySelectorAll<HTMLElement>('.oas').length).toBe(2)
    expect(execCard.querySelectorAll<HTMLElement>('.oas').length).toBe(2)
    expect(el.textContent).toContain('已被供应商「测试甲」挂载')
    expect(el.textContent).not.toContain('该组合行已产生完成量或已结算')
  })

  it('ProjEditDrawer: 后端单源锁定态为真时关键字段只读且按真实原因提示', async () => {
    const project: Project = {
      id: 'PRJ-LCK-2', name: '锁定态字段测试', pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['林川'],
      state: '执行中', customer: 'C101', started: '2026-12-01', deadline: '', accuracy: '',
      createdAt: '2026-12-01 10:00', tags: [], insiders: 0, stages: ['标'],
      customerStageIds: ['1'], customerStageNames: ['标+检'],
      pricing: [], parties: [], logs: [],
      pricingRows: [{
        id: 'CP-L2', customerPricingId: 'CP-L2', customerStageId: '1', customerStageName: '标+检',
        type: '默认', unit: '人月', est: 0, people: 0,
        keyLocked: true, keyLockReasons: ['已被客户结算引用'],
        deleteLocked: true, deleteLockReasons: ['下属执行计价明细已有完成量'],
        stages: [{
          stage: '标',
          details: [{
            id: 'D-L2', comboId: 'D-L2', type: '默认', unit: '人天',
            ap: null, baseDone: 0, doneManual: 1, done: 1,
            keyLocked: true, keyLockReasons: ['已有完成量'],
            deleteLocked: true, deleteLockReasons: ['已被供应商「测试甲」挂载'],
            pricedSuppliers: [],
          }],
        }],
      }] as Project['pricingRows'],
    }
    PROJECTS.push(project)
    const el = document.createElement('div')
    document.body.appendChild(el)
    const props = reactive({ open: false, project })
    createApp({ render: () => h(ProjEditDrawer, props) }).mount(el)
    props.open = true
    await flush()

    const rowCard = el.querySelector<HTMLElement>('[data-testid="proj-pricing-table"] > div > div:not(:first-child)')!
    const execCard = el.querySelector<HTMLElement>('[data-testid="proj-exec-table"] > div > div:not(:first-child)')!
    const readonly = [...rowCard.querySelectorAll<HTMLInputElement>('input[readonly]'), ...execCard.querySelectorAll<HTMLInputElement>('input[readonly]')]
    expect(readonly.length).toBe(4)
    expect(readonly[0]!.title).toBe('已被客户结算引用')
    expect(readonly.some((i) => i.title === '已有完成量')).toBe(true)
    expect(el.textContent).not.toContain('该组合行已产生完成量或已结算')
    expect(el.textContent).toContain('已被客户结算引用')
    expect(el.textContent).toContain('已有完成量')
    expect(el.textContent).not.toContain('更换环节/类型/单位')
    expect(el.textContent).not.toContain('停用原项并新增')
  })
})
