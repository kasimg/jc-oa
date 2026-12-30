// @vitest-environment jsdom
// 供应商完善闸 P2 (2026-10-18) + 材料过期闸 B4 (2026-10-19): 「供应商与量」行内「发起结算」按钮只对
// 「启用 ∧ 材料未过期」放行 —— party 行不带档案字段, join SUPPLIERS 的判定收在 data/suppliers.ts 单源
// (supEnabledOf / supMatExpiredOf / supUsableOf / settleBlockedTitle), 与结算弹窗下拉过滤、
// 后端 STL-0021/STL-0022 同一口径; 查无档案也算非启用/受限。
import { createApp, h, nextTick } from 'vue'
import { createPinia } from 'pinia'
import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ProjPartiesTab from '@/components/ProjPartiesTab.vue'
import { OA_TIP_DELAY, vOaTip } from '@/components/oaTip'
import { PROJECTS, type Project } from '@/data/projects'
import { SUPPLIERS, settleBlockedTitle, supEnabledOf, supMatExpiredOf, supUsableOf } from '@/data/suppliers'
import { SUPPLIER_STATES } from '@/biz/state-texts.gen'

const D101 = PROJECTS.find((p) => p.id === 'PRJ-D101') as Project

describe('单源判定 (data/suppliers.ts, 后端 PRJ-0031/PRJ-0034/STL-0021/STL-0022 同口径)', () => {
  it('supEnabledOf: 只有启用档为真; 待完善/停用/查无档案都算非启用', () => {
    const s = SUPPLIERS.find((x) => x.id === 'S003')!
    const keep = s.status
    try {
      s.status = SUPPLIER_STATES.active
      expect(supEnabledOf('S003')).toBe(true)
      s.status = SUPPLIER_STATES.pending
      expect(supEnabledOf('S003')).toBe(false)
      s.status = SUPPLIER_STATES.disabled
      expect(supEnabledOf('S003')).toBe(false)
      expect(supEnabledOf('S-9999')).toBe(false)
    } finally {
      s.status = keep
    }
  })
  it('supMatExpiredOf / supUsableOf: 任一材料源过期即受限, 未维护不拦; 查无档案视为受限', () => {
    const s = SUPPLIERS.find((x) => x.id === 'S001')!
    const keep = s.creditExp
    try {
      // S001 种子材料齐 (信用报告未维护 = none): 未过期不受影响
      expect(supMatExpiredOf('S001')).toBe(false)
      expect(supUsableOf('S001')).toBe(true)
      s.creditExp = '2026-01-01'
      expect(supMatExpiredOf('S001')).toBe(true)
      expect(supUsableOf('S001')).toBe(false)
      expect(supMatExpiredOf('S-9999')).toBe(true)
      expect(supUsableOf('S-9999')).toBe(false)
    } finally {
      s.creditExp = keep
    }
  })
  it('settleBlockedTitle: 材料过期 = STL-0022 逐字同句, 续期后空串; 非启用 = STL-0021 句式且状态闸先于材料闸 (照后端顺序); 查无档案借 PRJ-0031 的词', () => {
    const s = SUPPLIERS.find((x) => x.id === 'S003')!
    const s1 = SUPPLIERS.find((x) => x.id === 'S001')!
    const keep = s.status
    const keepIdExp = s.idExp
    const keepCredit = s1.creditExp
    try {
      // 启用 + 种子证件 (2026-08-28) 已过期 → 材料分支; 续期后回到空串
      s.status = SUPPLIER_STATES.active
      expect(settleBlockedTitle('S003')).toBe('供应商「黄敏（个人）」材料已过期，更新材料后再发起结算')
      s.idExp = '2030-01-01'
      expect(settleBlockedTitle('S003')).toBe('')
      // 状态闸先于材料闸: 待完善 + 材料也过期 → 仍是状态那句 (照后端 requireEnabledProfile 先查状态)
      s.status = SUPPLIER_STATES.pending
      expect(settleBlockedTitle('S003')).toBe('供应商「黄敏（个人）」待供应商完善，需完善信息并通过确认后再发起结算')
      s.idExp = keepIdExp
      expect(settleBlockedTitle('S003')).toBe('供应商「黄敏（个人）」待供应商完善，需完善信息并通过确认后再发起结算')
      expect(settleBlockedTitle('S-9999')).toBe('供应商「S-9999」档案不存在，需完善信息并通过确认后再发起结算')
      // 启用档材料过期同句 (信用报告源); 续期放行
      s1.creditExp = '2026-01-01'
      expect(settleBlockedTitle('S001')).toBe('供应商「成都云标数据服务有限公司」材料已过期，更新材料后再发起结算')
      s1.creditExp = '2030-01-01'
      expect(settleBlockedTitle('S001')).toBe('')
    } finally {
      s.status = keep
      s.idExp = keepIdExp
      s1.creditExp = keepCredit
    }
  })
})

/** 行内按钮渲染: 弹窗不真开, 只看「发起结算」那枚的 disabled/悬浮提示 (mock 轨 hasPoint 恒放行) */
async function mountTab(project: Project): Promise<HTMLDivElement> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  createApp({ render: () => h(ProjPartiesTab, { project }) }).use(createPinia()).directive('oaTip', vOaTip).mount(el)
  await nextTick()
  await nextTick()
  return el
}
function settleBtns(el: HTMLDivElement): HTMLButtonElement[] {
  // 行钮是图标方钮 (列表优化刀 2026-11-12): 全称文案落 aria-label
  return [...el.querySelectorAll('button')].filter((b) => b.getAttribute('aria-label') === '发起结算') as HTMLButtonElement[]
}

/** 悬浮钮的提示文案 (v-oa-tip, 图标统一刀 刀A 替原生 title): fake timer 推进延时后读 .oa-tip */
function hoverTip(btn: HTMLButtonElement): string {
  btn.dispatchEvent(new MouseEvent('mouseenter'))
  vi.advanceTimersByTime(OA_TIP_DELAY)
  const text = document.querySelector('.oa-tip')?.textContent ?? ''
  btn.dispatchEvent(new MouseEvent('mouseleave'))
  return text
}

describe('行内「发起结算」按钮禁用 (ProjPartiesTab)', () => {
  const s2 = SUPPLIERS.find((x) => x.id === 'S002')!
  const keep = s2.status

  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] }) // hoverTip 推进悬浮延时用
    document.body.innerHTML = ''
  })
  afterEach(() => { vi.useRealTimers() })
  afterAll(() => { s2.status = keep })

  it('种子态: 未过期的 S001 可点无提示; S002 主档执照 (2026-09-05) 已过期 → 禁用 + STL-0022 同句提示', async () => {
    const el = await mountTab(D101)
    const btns = settleBtns(el)
    expect(btns.length).toBe(D101.parties.length)
    expect(btns[0]!.disabled).toBe(false)
    expect(hoverTip(btns[0]!)).toBe('') // 工单 01: 文字行钮无补充说明不出重复浮层
    expect(btns[1]!.disabled).toBe(true)
    expect(hoverTip(btns[1]!)).toBe('供应商「西安数联标注科技有限公司」材料已过期，更新材料后再发起结算')
  })
  it('材料续期后该行按钮即恢复可点 (未过期不受影响)', async () => {
    const keep = s2.licenseExp
    try {
      s2.licenseExp = '2030-01-01'
      const el = await mountTab(D101)
      const btns = settleBtns(el)
      expect(btns[1]!.disabled).toBe(false)
      expect(hoverTip(btns[1]!)).toBe('')
    } finally {
      s2.licenseExp = keep
    }
  })
  it('第二家翻待供应商完善: 该行按钮禁用且提示与 STL-0021 同句式, 启用行不受牵连, 催办/计价明细不闸', async () => {
    s2.status = SUPPLIER_STATES.pending
    const el = await mountTab(D101)
    const btns = settleBtns(el)
    expect(btns[0]!.disabled).toBe(false)
    expect(btns[1]!.disabled).toBe(true)
    expect(hoverTip(btns[1]!)).toBe('供应商「西安数联标注科技有限公司」待供应商完善，需完善信息并通过确认后再发起结算')
    const others = [...el.querySelectorAll('button')].map((b) => b.textContent?.trim() || (b.getAttribute('aria-label') ?? ''))
    expect(others).toContain('催办')
    expect(others).toContain('计价明细')
    expect(others).toContain('移除供应商')
    const removeBtns = [...el.querySelectorAll('button')].filter((b) => b.getAttribute('aria-label') === '移除供应商')
    expect(removeBtns.length).toBe(D101.parties.length)
    expect(removeBtns.every((b) => b.className.includes('danger'))).toBe(true)
  })
})
