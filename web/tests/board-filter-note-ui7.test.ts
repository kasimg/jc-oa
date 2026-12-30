// @vitest-environment jsdom
// UI7 · 看板筛选副注面板渲染钉子（问题汇总 :105-109）：客户行尾「项目数量:n」、PM 行尾按状态分类 7 态全量；
// 长串省略 + title 悬浮全量（EllipsisText，与客户标签悬浮同组件）；搜索/全选/清空语义不动。
// （挂载收在唯一 createApp helper 里，vue/one-component-per-file 按调用点计数）
import { describe, expect, it, vi } from 'vitest'
import { createApp, nextTick, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import BoardFilterPanel from '@/components/BoardFilterPanel.vue'
import { custNote, custOptions, emptySel, pmNote, pmOptions, type BoardSel, type FilterGroup } from '@/data/boards'

function mountPanel(groups: FilterGroup[], sel: BoardSel = emptySel()): { host: HTMLElement, app: VueApp } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(BoardFilterPanel, { groups, modelValue: sel })
  app.mount(host)
  return { host, app }
}

function unmount(r: { host: HTMLElement, app: VueApp }): void {
  r.app.unmount()
  r.host.remove()
}

describe('BoardFilterPanel UI7 副注渲染', () => {
  it('客户/PM 行渲染 note 文本，PM 状态串带 title 悬浮（= 全量注记）', async () => {
    const groups: FilterGroup[] = [
      { key: 'cust', label: '客户', searchPh: '搜索客户', options: custOptions(), note: custNote },
      { key: 'pm', label: '项目经理', searchPh: '搜索项目经理', options: pmOptions(), note: pmNote },
    ]
    const r = mountPanel(groups)
    await nextTick()
    const text = r.host.textContent ?? ''
    expect(text).toContain('项目数量:')
    expect(text).toContain('试标中')
    expect(text).toContain('已终止') // 7 态全量展示，已终止计数 0 也在列
    const titles = [...r.host.querySelectorAll('[title]')].map((el) => el.getAttribute('title'))
    expect(titles).toContain(pmNote(pmOptions()[0]!))
    unmount(r)
  })
  it('无 note 的组（项目组）不渲染副注', async () => {
    const groups: FilterGroup[] = [
      { key: 'proj', label: '项目', searchPh: '搜索项目', options: ['PRJ-A'] },
    ]
    const r = mountPanel(groups)
    await nextTick()
    expect(r.host.querySelectorAll('[title]').length).toBe(0)
    unmount(r)
  })
})
