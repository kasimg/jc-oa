// @vitest-environment jsdom
// 项目供应商计价居中宽弹窗（ProjSupplierPricingWideModal + supplierPricingDraft）行为测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref, type App as VueApp } from 'vue'
import { createPinia, setActivePinia } from 'pinia'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ProjSupplierPricingWideModal from '@/components/ProjSupplierPricingWideModal.vue'
import {
  buildAllSupplierDrafts,
  planSupplierSave,
  validateSupplierGroup,
} from '@/biz/supplierPricingDraft'
import { PROJECTS, PROJ_HIDDEN_FIELDS, type Project } from '@/data/projects'
import { SUPPLIERS } from '@/data/suppliers'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

let mounted: { app: VueApp; host: HTMLElement } | null = null

function makeProject(withParties = true): Project {
  return {
    id: 'PR-WIDE-1',
    name: '多供应商宽弹窗项目',
    customer: 'C1',
    customerShort: '甲客户',
    customerName: '甲客户有限公司',
    pm: '测试员',
    pms: ['测试员'],
    biz: '测试员',
    bizOwners: ['测试员'],
    state: '执行中',
    stages: ['标注', '质检'],
    lines: [
      {
        id: 'L1',
        customerStageId: 'CS1',
        customerStageName: '交付一',
        type: '语音转写',
        unit: '条',
        ar: 20,
        est: 1000,
        combos: [
          { id: 'C1', stage: '标注', type: '语音转写', unit: '条', ap: 10, vals: {} },
          { id: 'C2', stage: '质检', type: '语音转写', unit: '条', ap: 5, vals: {} },
        ],
      },
    ],
    pricing: [
      { type: '语音转写', unit: '条', stage: '标注', ar: 20, ap: 10, est: 1000 },
      { type: '语音转写', unit: '条', stage: '质检', ar: 20, ap: 5, est: 1000 },
    ],
    parties: withParties
      ? [
          {
            sup: 'S-W1',
            items: [
              {
                comboId: 'C1',
                type: '语音转写',
                unit: '条',
                stage: '标注',
                ap: 9,
                done: 120,
                unmountLocked: true,
                unmountLockReasons: ['存在 1 笔待审批结算申请'],
                ranges: [
                  { from: '2026-01-01', to: '2026-06-30', ap: 8, ar: null, note: '上半年度价' },
                  { from: '2026-07-01', to: '2026-12-31', ap: 9, ar: null, note: '下半年度价' },
                ],
              },
            ],
          },
          {
            sup: 'S-W2',
            items: [
              {
                comboId: 'C1',
                type: '语音转写',
                unit: '条',
                stage: '标注',
                ap: 7.5,
                done: 30,
                ranges: [
                  { from: '2026-01-01', to: '2026-06-30', ap: 7.5, ar: null, note: '初始价' },
                ],
              },
            ],
          },
        ]
      : [],
    daily: [],
    logs: [],
    pricingLogs: [
      { at: '2026-06-20 10:00', act: '新增价格区间', who: '管理员', target: '星云标注', to: '语音转写 · 条 · 标注 · 2026-07-01 ~ 2026-12-31 @9' },
    ],
    urges: [],
    tags: [],
    createdAt: '2026-01-01',
    started: '2026-01-01',
    deadline: '2026-12-31',
  } as unknown as Project
}

beforeEach(() => {
  setActivePinia(createPinia())
  clearToasts()
  if (!SUPPLIERS.some((s) => s.id === 'S-W1')) {
    SUPPLIERS.push(
      { id: 'S-W1', name: '星云标注', status: '启用' } as never,
      { id: 'S-W2', name: '蓝鲸数据', status: '启用' } as never,
    )
  }
})

afterEach(() => {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
  const idx = PROJECTS.findIndex((p) => p.id === 'PR-WIDE-1')
  if (idx >= 0) PROJECTS.splice(idx, 1)
  document.body.innerHTML = ''
  clearToasts()
})

describe('supplierPricingDraft 纯逻辑（校验、保留既有区间与边界平移排序）', () => {
  it('挂载同供应商新条目时为已有区间条目打上 preserveRanges=true，且不破坏其他区间', () => {
    const p = makeProject(true)
    const drafts = buildAllSupplierDrafts(p, (id) => (id === 'S-W1' ? '星云标注' : '蓝鲸数据'), () => [])
    const sup1 = drafts[0]!
    // 勾选第 2 个执行条目 C2 并设执行价 4.5
    sup1.rows[1]!.checked = true
    sup1.rows[1]!.ap = '4.5'
    // 同时修改 C1 的第 2 个区间价格
    sup1.rows[0]!.ranges[1]!.ap = '9.5'
    sup1.reason = '统一季度调价'

    expect(validateSupplierGroup(sup1, p.parties[0])).toBe('')
    const plan = planSupplierSave(sup1)!
    expect(plan.pricingSave).not.toBeNull()
    expect(plan.pricingSave!.items).toEqual([
      expect.objectContaining({ comboId: 'C1', preserveRanges: true }),
      expect.objectContaining({ comboId: 'C2', ap: 4.5 }),
    ])
    expect(plan.rangeEdits).toEqual([
      expect.objectContaining({ idx: 1, range: expect.objectContaining({ from: '2026-07-01', to: '2026-12-31', ap: 9.5 }) }),
    ])
  })

  it('区间重叠校验拦住重叠日期并放行首尾相接日期', () => {
    const p = makeProject(true)
    const drafts = buildAllSupplierDrafts(p, (id) => id, () => [])
    const sup2 = drafts[1]!
    // 已有 2026-01-01 ~ 2026-06-30，新增重叠区间 2026-06-15 ~ 2026-12-31
    sup2.rows[0]!.ranges.push({
      key: 'new-overlap',
      origIdx: null,
      from: '2026-06-15',
      to: '2026-12-31',
      ap: '8.2',
      ar: '',
      note: '重叠测试',
      deleted: false,
      editing: true,
    })
    sup2.reason = '调价'
    expect(validateSupplierGroup(sup2, p.parties[1])).toContain('重叠')

    // 改为首尾相接 2026-07-01 ~ 2026-12-31 → 通过校验
    sup2.rows[0]!.ranges[1]!.from = '2026-07-01'
    expect(validateSupplierGroup(sup2, p.parties[1])).toBe('')
  })

  it('同批相邻边界平移（区间 0 缩短 + 区间 1 前移）按无瞬时重叠顺序排定编辑次序', () => {
    const p = makeProject(true)
    const drafts = buildAllSupplierDrafts(p, (id) => id, () => [])
    const sup1 = drafts[0]!
    // 区间 1 故意放在区间 0 之前改，但范围前移到 2026-06-01（与区间 0 原 2026-06-30 重叠）
    sup1.rows[0]!.ranges[0]!.to = '2026-05-31'
    sup1.rows[0]!.ranges[1]!.from = '2026-06-01'
    sup1.reason = '切换生效月'
    const plan = planSupplierSave(sup1)!
    // 必须先执行 idx=0（缩短到 05-31），再执行 idx=1（前移到 06-01）
    expect(plan.rangeEdits.map((e) => e.idx)).toEqual([0, 1])
  })
})

describe('ProjSupplierPricingWideModal 居中宽弹窗交互', () => {
  function mountModal(project: Project) {
    PROJECTS.push(project)
    const open = ref(false)
    const saved = vi.fn()
    const closed = vi.fn(() => { open.value = false })
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp(defineComponent({
      setup: () => () => h(ProjSupplierPricingWideModal, {
        open: open.value,
        project: PROJECTS.find((p) => p.id === project.id) ?? project,
        onClose: closed,
        onSaved: () => {
          saved()
          open.value = false
        },
      }),
    }))
    app.directive('oa-tip', {})
    app.mount(host)
    mounted = { app, host }
    return { open, saved, closed, host }
  }

  it('无挂载供应商时显示事实空态且禁用保存', async () => {
    const m = mountModal(makeProject(false))
    m.open.value = true
    await flushPromises()
    await nextTick()

    expect(document.body.querySelector('[data-test="sup-pricing-empty"]')?.textContent)
      .toContain('当前项目尚未挂载供应商')
    const saveBtn = document.body.querySelector('[data-test="sup-pricing-save"]') as HTMLButtonElement
    expect(saveBtn.disabled).toBe(true)
  })

  it('在同一居中宽弹窗纵向分组展示全部已挂载供应商，同时修改两家计价与区间并保存重开回读最新状态', async () => {
    const m = mountModal(makeProject(true))
    m.open.value = true
    await flushPromises()
    await nextTick()

    const groups = [...document.body.querySelectorAll<HTMLElement>('[data-test="sup-pricing-group"]')]
    expect(groups.map((g) => g.dataset.supId)).toEqual(['S-W1', 'S-W2'])

    const g1 = groups[0]!
    const g2 = groups[1]!

    // 1) 已有区间条目只读展示当前生效价，不渲染平铺改价框；解挂锁禁止取消勾选
    const g1Item1 = g1.querySelector('[data-test="sup-pricing-item"][data-item-key="C1"]') as HTMLElement
    expect(g1Item1.querySelector('[data-test="sup-item-effective-price"]')).not.toBeNull()
    expect(g1Item1.querySelector('[data-test="sup-item-flat-ap"]')).toBeNull()
    const lockCheck = g1Item1.querySelector('[data-test="sup-item-check"]') as HTMLInputElement
    expect(lockCheck.disabled).toBe(true)

    // 展开星云标注调价留痕
    ;(g1.querySelector('[data-test="sup-logs-toggle"]') as HTMLButtonElement).click()
    await nextTick()
    expect(g1.querySelector('[data-test="sup-pricing-logs"]')?.textContent).toContain('新增价格区间')

    // 2) 编辑星云标注第 2 个区间价格为 9.8，且给星云标注挂载第 2 个条目 C2 (AP=4.2)
    const g1EditBtns = [...g1Item1.querySelectorAll<HTMLButtonElement>('[data-test="range-edit-btn"]')]
    expect(g1EditBtns.length).toBe(2)
    g1EditBtns[1]!.click()
    await nextTick()
    const g1ApInput = g1Item1.querySelector('[data-test="range-ap"]') as HTMLInputElement
    g1ApInput.value = '9.8'
    g1ApInput.dispatchEvent(new Event('input'))

    const g1Item2 = g1.querySelector('[data-test="sup-pricing-item"][data-item-key="C2"]') as HTMLElement
    ;(g1Item2.querySelector('[data-test="sup-item-check"]') as HTMLInputElement).click()
    await nextTick()
    const g1Flat2 = g1Item2.querySelector('[data-test="sup-item-flat-ap"]') as HTMLInputElement
    g1Flat2.value = '4.2'
    g1Flat2.dispatchEvent(new Event('input'))

    // 3) 同时给蓝鲸数据新增一个接续区间（默认 2026-07-01 ~ 2099-12-31），改价为 8.6
    const g2Item1 = g2.querySelector('[data-test="sup-pricing-item"][data-item-key="C1"]') as HTMLElement
    ;(g2Item1.querySelector('[data-test="sup-item-add-range"]') as HTMLButtonElement).click()
    await nextTick()
    const g2RangeAp = g2Item1.querySelector('[data-test="range-ap"]') as HTMLInputElement
    g2RangeAp.value = '8.6'
    g2RangeAp.dispatchEvent(new Event('input'))

    // 4) 未填原因先点保存 → 失败保窗且保留两家未保存输入
    ;(document.body.querySelector('[data-test="sup-pricing-save"]') as HTMLButtonElement).click()
    await flushPromises()
    await nextTick()
    expect(m.saved).not.toHaveBeenCalled()
    expect(g1.querySelector('[data-test="sup-pricing-error"]')?.textContent).toContain('原因')
    expect((g1Item1.querySelector('[data-test="range-ap"]') as HTMLInputElement).value).toBe('9.8')
    expect((g2Item1.querySelector('[data-test="range-ap"]') as HTMLInputElement).value).toBe('8.6')

    // 5) 补齐两家调价原因再点保存 → 成功关闭
    const g1Reason = g1.querySelector('input[placeholder*="调价原因"], textarea') as HTMLInputElement
    g1Reason.value = '星云下半年调价并挂质检'
    g1Reason.dispatchEvent(new Event('input'))
    const g2Reason = g2.querySelector('input[placeholder*="调价原因"], textarea') as HTMLInputElement
    g2Reason.value = '蓝鲸新增下半年接续区间'
    g2Reason.dispatchEvent(new Event('input'))
    await nextTick()

    ;(document.body.querySelector('[data-test="sup-pricing-save"]') as HTMLButtonElement).click()
    await flushPromises()
    await nextTick()
    expect(m.saved).toHaveBeenCalledTimes(1)

    // 6) 重新打开弹窗回读最新持久化结果：星云保留未改区间 8 + 更新区间 9.8 + 新挂 C2；蓝鲸有 2 个区间
    m.open.value = true
    await flushPromises()
    await nextTick()

    const reopened = PROJECTS.find((p) => p.id === 'PR-WIDE-1')!
    const p1 = reopened.parties.find((q) => q.sup === 'S-W1')!
    expect(p1.items).toHaveLength(2)
    expect(p1.items[0]!.ranges).toHaveLength(2)
    expect(p1.items[0]!.ranges![0]!.ap).toBe(8)
    expect(p1.items[0]!.ranges![1]!.ap).toBe(9.8)
    expect(p1.items[1]!.comboId).toBe('C2')
    expect(p1.items[1]!.ap).toBe(4.2)

    const p2 = reopened.parties.find((q) => q.sup === 'S-W2')!
    expect(p2.items[0]!.ranges).toHaveLength(2)
    expect(p2.items[0]!.ranges![0]!.ap).toBe(7.5)
    expect(p2.items[0]!.ranges![1]!.ap).toBe(8.6)
    expect(p2.items[0]!.ranges![1]!.from).toBe('2026-07-01')
  })

  it('复用 SettleWideModal 关闭与判脏协议：未改直接关，已改点关闭弹确认框，并遵循字段权限隐藏承接价 AR', async () => {
    const p = makeProject(true)
    PROJ_HIDDEN_FIELDS[p.id] = ['ar']
    try {
      const m = mountModal(p)
      m.open.value = true
      await flushPromises()
      await nextTick()

      // 未修改时点右上 × 直接关闭且不弹确认框
      const closeBtn = document.body.querySelector('button[aria-label="关闭"]') as HTMLButtonElement
      expect(closeBtn).not.toBeNull()
      closeBtn.click()
      await nextTick()
      expect(m.closed).toHaveBeenCalledTimes(1)
      expect(m.open.value).toBe(false)

      // 重开后展开区间编辑：确认 AR 字段受 PROJ_HIDDEN_FIELDS 隐藏，修改 AP 后点 × 弹出判脏确认框
      m.open.value = true
      await flushPromises()
      await nextTick()
      const editBtn = document.body.querySelector('[data-test="range-edit-btn"]') as HTMLButtonElement
      editBtn.click()
      await nextTick()
      expect(document.body.querySelector('[data-test="range-ar"]')).toBeNull()
      const apInput = document.body.querySelector('[data-test="range-ap"]') as HTMLInputElement
      apInput.value = '8.5'
      apInput.dispatchEvent(new Event('input'))
      await nextTick()

      ;(document.body.querySelector('button[aria-label="关闭"]') as HTMLButtonElement).click()
      await nextTick()
      expect(document.body.textContent).toContain('放弃未保存的修改')
      expect(m.open.value).toBe(true)
    } finally {
      delete PROJ_HIDDEN_FIELDS[p.id]
    }
  })
})
