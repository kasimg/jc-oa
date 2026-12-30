// @vitest-environment jsdom
// 催办面板内二级签契约 (样式统一刀4): 「未完成情况 / 催促记录」两签默认未完成;
// 深链 sub='records' 直开记录签, 未知值回默认; 内层切签只改本地态 (不动父页顶层签与地址栏);
// 记录签 = OaTable 五列 (月份/项目经理/催促方式/发送时间/操作人), 扁平留痕按 at 倒序。
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import { createPinia } from 'pinia'
import SettleUrgePanel from '@/components/SettleUrgePanel.vue'
import { URGE_LOGS } from '@/data/settles'
import { vOaTip } from '@/components/oaTip'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

interface Mounted {
  app: App
  el: HTMLDivElement
  state: Record<string, unknown>
  teardown: () => void
}

/** 仓内无 @vue/test-utils: createApp 直挂宿主壳 (照 style-unify.test.ts); props 走 reactive 台账验 watch 同步 */
function mount(props: Record<string, unknown> = {}): Mounted {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const state = reactive(props)
  const Shell = defineComponent(() => () => h(SettleUrgePanel, state))
  const app = createApp(Shell)
  app.use(createPinia())
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  return {
    app,
    el,
    state,
    teardown: () => {
      app.unmount()
      el.remove()
      document.body.innerHTML = ''
    },
  }
}

const tabBtn = (m: Mounted, label: string): HTMLButtonElement | undefined =>
  [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === label)
/** 签按钮激活态 (Tabs 视觉件: 激活签带 bg-bg 白底浮起) */
const isOn = (m: Mounted, label: string): boolean => tabBtn(m, label)?.classList.contains('bg-bg') ?? false
/** 表头文案 (记录签 = OaTable 五列) */
const heads = (m: Mounted): string[] =>
  [...m.el.querySelectorAll('thead th')].map((th) => th.textContent?.replace(/\s+/g, ' ').trim() ?? '')
/** 表体逐行逐格文案 (页面当前页可见行) */
const rows = (m: Mounted): string[][] =>
  [...m.el.querySelectorAll('tbody tr')].map((tr) =>
    [...tr.querySelectorAll('td')].map((td) => td.textContent?.replace(/\s+/g, ' ').trim() ?? ''))

/** 种子里唯一一条催促留痕; afterEach 复原, 各用例可自由增删 (数据层零改动, 只动 reactive 台账) */
const SEED_LOGS = URGE_LOGS.map((l) => ({ ...l }))
afterEach(() => {
  URGE_LOGS.splice(0, URGE_LOGS.length, ...SEED_LOGS.map((l) => ({ ...l })))
})

describe('SettleUrgePanel 面板内二级签', () => {
  it('默认开「未完成情况」签: 预警横幅与未完成表在, 催促记录表不在', () => {
    const m = mount()
    expect(isOn(m, '未完成情况')).toBe(true)
    expect(isOn(m, '催促记录')).toBe(false)
    expect(m.el.textContent).toContain('未完成情况（按项目经理）')
    expect(m.el.textContent).toContain('期望完成日为每月')
    expect(m.el.textContent).not.toContain('催促方式')
    m.teardown()
  })

  it('sub=records 直开「催促记录」签: OaTable 五列与行值齐, 旧分组头不在', () => {
    const m = mount({ sub: 'records' })
    expect(isOn(m, '催促记录')).toBe(true)
    expect(isOn(m, '未完成情况')).toBe(false)
    expect(heads(m)).toEqual(['月份', '项目经理', '催促方式', '发送时间', '操作人'])
    expect(rows(m)).toEqual([['2026-12', '白慧娟', '站内消息、企业微信', '2026-12-03 09:20', '周敏']])
    expect(m.el.textContent).not.toContain('白慧娟 · 2026-12')
    expect(m.el.textContent).not.toContain('还没有催促记录')
    expect(m.el.textContent).not.toContain('未完成情况（按项目经理）')
    m.teardown()
  })

  it('多行按 at 倒序: 扁平留痕的整体时序', () => {
    URGE_LOGS.splice(0, URGE_LOGS.length,
      { pm: '白慧娟', month: '2026-11', by: '周敏', at: '2026-11-20 10:00', channels: ['站内消息'], note: '' },
      { pm: '赵磊', month: '2026-12', by: '李娜', at: '2026-12-05 08:30', channels: ['站内消息'], note: '' },
      { pm: '白慧娟', month: '2026-12', by: '周敏', at: '2026-12-03 09:20', channels: ['站内消息', '企业微信'], note: '' },
    )
    const m = mount({ sub: 'records' })
    expect(rows(m).map((r) => [r[1], r[0], r[3]])).toEqual([
      ['赵磊', '2026-12', '2026-12-05 08:30'],
      ['白慧娟', '2026-12', '2026-12-03 09:20'],
      ['白慧娟', '2026-11', '2026-11-20 10:00'],
    ])
    m.teardown()
  })

  it('channels 为空显「—」(数据单源, 不写死渠道词面)', () => {
    URGE_LOGS.splice(0, URGE_LOGS.length,
      { pm: '赵磊', month: '2026-12', by: '李娜', at: '2026-12-05 08:30', channels: [], note: '' })
    const m = mount({ sub: 'records' })
    expect(rows(m)[0]?.[2]).toBe('—')
    m.teardown()
  })

  it('日志为空显空态「暂无催促记录」', () => {
    URGE_LOGS.splice(0, URGE_LOGS.length)
    const m = mount({ sub: 'records' })
    expect(rows(m)).toEqual([['暂无催促记录']])
    m.teardown()
  })

  it('未知 sub 回默认「未完成情况」, 不报错', () => {
    const m = mount({ sub: 'xxx' })
    expect(isOn(m, '未完成情况')).toBe(true)
    expect(m.el.textContent).toContain('未完成情况（按项目经理）')
    m.teardown()
  })

  it('内层切签只改本地态: 不动 prop、不写地址栏', async () => {
    const m = mount({ sub: 'records' })
    const before = window.location.search
    tabBtn(m, '未完成情况')?.click()
    await nextTick()
    expect(isOn(m, '未完成情况')).toBe(true)
    expect(m.el.textContent).toContain('未完成情况（按项目经理）')
    expect(m.el.textContent).not.toContain('催促方式')
    expect(m.state.sub).toBe('records')
    expect(window.location.search).toBe(before)
    m.teardown()
  })

  it('缓存期深链重入: prop 变化同步到生效签 (records ↔ 未知值回默认)', async () => {
    const m = mount()
    m.state.sub = 'records'
    await nextTick()
    expect(isOn(m, '催促记录')).toBe(true)
    m.state.sub = 'xxx'
    await nextTick()
    expect(isOn(m, '未完成情况')).toBe(true)
    m.teardown()
  })
})