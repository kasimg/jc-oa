// @vitest-environment jsdom
// 工单 07：全站看板筛选条件全量迁入左侧 FilterRail + 窄栏自绘日期/月份/区间控件
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: {} }),
}))

import { createPinia } from 'pinia'
import { createApp, h, nextTick, ref, type App as VueApp, type Component } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import FilterRail from '@/components/FilterRail.vue'
import {
  countFilterRailActive,
  provideFilterRail,
  type FilterRailConfig,
} from '@/components/filterRailBridge'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'
import BoardView from '@/views/board/index.vue'
import BoardFinView from '@/views/boardfin/index.vue'
import FinBoardPanel from '@/components/FinBoardPanel.vue'
import DemandStatsPanel from '@/views/demand/DemandStatsPanel.vue'
import StatAnnualView from '@/views/statannual/index.vue'

const mountedList: Array<{ app: VueApp; host: HTMLElement }> = []

afterEach(() => {
  for (const m of mountedList.splice(0)) {
    m.app.unmount()
    m.host.remove()
  }
  document.body.innerHTML = ''
})

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function makeRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: { template: '<div />' } },
      { path: '/board', component: BoardView },
      { path: '/boardfin', component: BoardFinView },
      { path: '/project/:id', component: { template: '<div />' } },
    ],
  })
}

async function mountWithRailHost(ViewComp: Component): Promise<{ host: HTMLElement }> {
  const router = makeRouter()
  const pinia = createPinia()
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp({
    setup() {
      const rail = provideFilterRail()
      provideTopbarActions()
      return () => {
        const cfg = rail.config.value
        return h('div', { class: 'flex' }, [
          cfg ? h(FilterRail, { config: cfg }) : null,
          h('main', { class: 'content-area flex-1' }, [h(ViewComp)]),
        ])
      }
    },
  })
  app.use(router)
  app.use(pinia)
  app.directive('oa-tip', vOaTip)
  app.mount(host)
  mountedList.push({ app, host })
  await tick()
  return { host }
}

describe('FilterRail 扩展：自绘日期/月份/区间共享筛选控件', () => {
  it('countFilterRailActive 计入 range 类型的起始/结束任意非空值', () => {
    const cfg: FilterRailConfig = {
      sharedFilters: [
        { key: 'span', label: '统计区间', kind: 'range', value: '2026-01-01', valueEnd: '' },
        { key: 'month', label: '统计月份', kind: 'month', value: '' },
      ],
    }
    expect(countFilterRailActive(cfg)).toBe(1)
  })

  it('sharedFilters kind=range 与 kind=month 均使用自绘控件且零原生 input[type=date|month]', async () => {
    const start = ref('2026-01-01')
    const end = ref('2026-03-31')
    const month = ref('2026-06')
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({
      setup() {
        return () => h(FilterRail, {
          config: {
            sharedFilters: [
              {
                key: 'span',
                label: '统计区间',
                kind: 'range',
                value: start.value,
                valueEnd: end.value,
                onUpdate: (v) => { start.value = v },
                onUpdateEnd: (v) => { end.value = v },
              },
              {
                key: 'month',
                label: '统计月份',
                kind: 'month',
                value: month.value,
                onUpdate: (v) => { month.value = v },
              },
            ],
          },
        })
      },
    })
    app.directive('oa-tip', vOaTip)
    app.mount(host)
    mountedList.push({ app, host })
    await tick()

    expect(host.querySelectorAll('input[type="date"], input[type="month"]')).toHaveLength(0)
    const rangeTrigger = host.querySelector<HTMLElement>('[data-testid="oa-range-trigger"]')
    expect(rangeTrigger).not.toBeNull()
    rangeTrigger!.click()
    await tick()
    const pop = document.body.querySelector('[data-testid="oa-range-popover"]')
    expect(pop?.getAttribute('data-mode')).toBe('compact')

    expect(host.querySelector('[data-shared-key="month"]')).not.toBeNull()
  })
})

describe('全站看板筛选条件迁入左侧 FilterRail', () => {
  it('/board 经营看板移除顶部 BoardFilterPanel 与日期框，筛选走 FilterRail 且保留图卡排序切换', async () => {
    const { host } = await mountWithRailHost(BoardView)
    const rail = host.querySelector('[data-test="filter-rail"]')
    expect(rail).not.toBeNull()
    expect(rail!.querySelector('[data-shared-key="span"]')).not.toBeNull()
    expect(rail!.querySelector('[data-shared-key="seg"]')).not.toBeNull()
    const colKeys = Array.from(rail!.querySelectorAll('[data-test="filter-rail-col"]')).map((n) =>
      n.getAttribute('data-col-key'),
    )
    expect(colKeys).toEqual(['proj', 'cust', 'pm'])

    const main = host.querySelector('main.content-area')!
    expect(main.querySelector('[data-testid="oa-range-trigger"]')).toBeNull()
    expect(main.querySelector('input[placeholder="搜索项目"]')).toBeNull()
    expect(main.textContent).not.toContain('清空筛选')
    // 图卡内自身的排序切换器保留在对应图表头部
    expect(main.textContent).toContain('降序')
    expect(main.textContent).toContain('升序')
  })

  it('/boardfin 项目收支看板移除顶部 BoardFilterPanel 与口径分段条，筛选全部归入 FilterRail', async () => {
    const { host } = await mountWithRailHost(BoardFinView)
    const rail = host.querySelector('[data-test="filter-rail"]')
    expect(rail).not.toBeNull()
    expect(rail!.querySelector('[data-shared-key="span"]')).not.toBeNull()
    expect(rail!.querySelector('[data-shared-key="basis"]')).not.toBeNull()
    expect(rail!.querySelector('[data-shared-key="seg"]')).not.toBeNull()
    const colKeys = Array.from(rail!.querySelectorAll('[data-test="filter-rail-col"]')).map((n) =>
      n.getAttribute('data-col-key'),
    )
    expect(colKeys).toEqual(['proj', 'cust', 'pm'])

    const main = host.querySelector('main.content-area')!
    expect(main.querySelector('input[placeholder="搜索项目"]')).toBeNull()
    expect(main.textContent).not.toContain('清空筛选')
  })

  it('FinBoardPanel 财务看板移除顶部筛选卡片，粒度/期间/口径迁入 FilterRail 且联动更新标题', async () => {
    const { host } = await mountWithRailHost(FinBoardPanel)
    const rail = host.querySelector('[data-test="filter-rail"]')
    expect(rail).not.toBeNull()
    const granSel = rail!.querySelector<HTMLSelectElement>('[data-shared-key="gran"]')
    expect(granSel).not.toBeNull()
    expect(rail!.querySelector('[data-shared-key="period"]')).not.toBeNull()
    expect(rail!.querySelector('[data-shared-key="basis"]')).not.toBeNull()

    const main = host.querySelector('main.content-area')!
    expect(main.querySelectorAll('.oas')).toHaveLength(0)
    expect(main.textContent).toContain('已开票信息：月 × 客户')

    granSel!.value = '季'
    granSel!.dispatchEvent(new Event('change'))
    await tick()
    expect(main.textContent).toContain('已开票信息：季 × 客户')
  })

  it('DemandStatsPanel 需求统计看板移除内容区月份/受理人筛选控件，迁入 FilterRail', async () => {
    const { host } = await mountWithRailHost(DemandStatsPanel)
    const rail = host.querySelector('[data-test="filter-rail"]')
    expect(rail).not.toBeNull()
    expect(rail!.querySelector('[data-shared-key="month"]')).not.toBeNull()

    const main = host.querySelector('main.content-area')!
    expect(main.querySelectorAll('input[type="month"], input[type="date"], .oas')).toHaveLength(0)
  })

  it('/statannual 年度分析移除内容区年份 OaSelect，迁入 FilterRail', async () => {
    const { host } = await mountWithRailHost(StatAnnualView)
    const rail = host.querySelector('[data-test="filter-rail"]')
    expect(rail).not.toBeNull()
    expect(rail!.querySelector('[data-shared-key="year"]')).not.toBeNull()

    const main = host.querySelector('main.content-area')!
    expect(main.querySelectorAll('.oas')).toHaveLength(0)
  })
})
