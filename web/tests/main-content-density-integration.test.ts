// @vitest-environment jsdom
// Ticket 22 全站集成与回归守卫测试：
// 1) CENTER_TABS 全部中心均已切入 MIGRATED_CENTERS 且 CENTER_META[k].selfDrawn === true
// 2) web/src/views/ 中零残留 <CenterTabs 标签
// 3) 供应商门户 web/portal/ 与主站新壳/桥接严格隔离
// 4) railCollapse 三态偏好 (expanded / rails / minimal) 持久化生命周期与门户键独立
// 5) web/src/**/*.{ts,vue} 全部严格遵守 <= 800 行硬红线
import { readdirSync, readFileSync } from 'node:fs'
import { join, relative } from 'node:path'
import { beforeEach, describe, expect, it } from 'vitest'
import { CENTER_META, CENTER_TABS } from '@/router/centers'
import { MIGRATED_CENTERS } from '@/layouts/railLayout'
import {
  PORTAL_RAIL_COLLAPSED_KEY,
  RAIL_COLLAPSED_KEY,
  RAIL_LAYOUT_MODE_KEY,
  nextRailToggleMode,
  readRailCollapsed,
  readRailLayoutMode,
  writeRailCollapsed,
  writeRailLayoutMode,
} from '@/layouts/railCollapse'
import { hasFilterRailContent } from '@/components/filterRailBridge'

const WEB = process.cwd()

function walkFiles(dir: string, exts: string[]): string[] {
  const out: string[] = []
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = join(dir, entry.name)
    if (entry.isDirectory()) out.push(...walkFiles(full, exts))
    else if (exts.some((ext) => entry.name.endsWith(ext))) out.push(full)
  }
  return out
}

describe('Ticket 22 · 全站主内容密度集成守卫', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('所有 CENTER_TABS 中心均已切入 MIGRATED_CENTERS 且标记 selfDrawn: true', () => {
    const centerKeys = Object.keys(CENTER_TABS)
    expect(centerKeys.length).toBeGreaterThanOrEqual(5)
    for (const key of centerKeys) {
      expect(MIGRATED_CENTERS.has(key), `中心 ${key} 未加入 MIGRATED_CENTERS`).toBe(true)
      expect(CENTER_META[key]?.selfDrawn, `中心 ${key} 未标记 selfDrawn: true`).toBe(true)
    }
  })

  it('web/src/views/ 中零残留 <CenterTabs 标签', () => {
    const viewFiles = walkFiles(join(WEB, 'src/views'), ['.vue'])
    const hits: string[] = []
    for (const f of viewFiles) {
      const content = readFileSync(f, 'utf8')
      if (/<CenterTabs[\s/>]/.test(content)) {
        hits.push(relative(WEB, f))
      }
    }
    expect(hits).toEqual([])
  })

  it('供应商门户 web/portal/ 与主站新壳/桥接严格隔离', () => {
    const portalFiles = walkFiles(join(WEB, 'portal'), ['.ts', '.vue'])
    expect(portalFiles.length).toBeGreaterThan(0)
    const forbidden = [
      'filterRailBridge',
      'topbarActionsBridge',
      'subTabsBridge',
      'DualRailNav',
      'FilterRail',
    ]
    const leaks: string[] = []
    for (const f of portalFiles) {
      const content = readFileSync(f, 'utf8')
      for (const token of forbidden) {
        if (content.includes(token)) {
          leaks.push(`${relative(WEB, f)} -> ${token}`)
        }
      }
    }
    expect(leaks).toEqual([])
  })

  it('railCollapse 三态布局偏好持久化生命周期且与门户键独立', () => {
    expect(readRailLayoutMode()).toBe('expanded')
    writeRailLayoutMode('rails')
    expect(localStorage.getItem(RAIL_LAYOUT_MODE_KEY)).toBe('rails')
    expect(readRailLayoutMode()).toBe('rails')
    expect(readRailCollapsed(RAIL_COLLAPSED_KEY)).toBe(false)

    writeRailLayoutMode('minimal')
    expect(readRailLayoutMode()).toBe('minimal')
    expect(readRailCollapsed(RAIL_COLLAPSED_KEY)).toBe(true)

    writeRailCollapsed(true, PORTAL_RAIL_COLLAPSED_KEY)
    writeRailLayoutMode('expanded')
    expect(readRailLayoutMode()).toBe('expanded')
    expect(readRailCollapsed(RAIL_COLLAPSED_KEY)).toBe(false)
    expect(readRailCollapsed(PORTAL_RAIL_COLLAPSED_KEY)).toBe(true)
  })

  it('web/src/**/*.{ts,vue} 全部严格遵守 <= 800 行硬红线', () => {
    const files = walkFiles(join(WEB, 'src'), ['.ts', '.vue'])
    const over: string[] = []
    for (const f of files) {
      const lines = readFileSync(f, 'utf8').split(/\r?\n/).length
      if (readFileSync(f, 'utf8').endsWith('\n')) {
        if (lines - 1 > 800) over.push(`${relative(WEB, f)}: ${lines - 1}`)
      } else if (lines > 800) {
        over.push(`${relative(WEB, f)}: ${lines}`)
      }
    }
    expect(over).toEqual([])
  })

  it('四个桥接文件均复用 layoutBridge.ts，避免 KeepAlive 语义重复实现', () => {
    const bridges = [
      'src/components/filterRailBridge.ts',
      'src/components/subTabsBridge.ts',
      'src/components/topbarActionsBridge.ts',
      'src/components/detailRailBridge.ts',
    ]
    for (const rel of bridges) {
      const content = readFileSync(join(WEB, rel), 'utf8')
      expect(content, `${rel} 应从 layoutBridge 导入`).toContain("from '@/components/layoutBridge'")
    }
  })

  it('hasFilterRailContent 对空配置/仅操作列/全不可筛选返回 false，有任一有效内容返回 true', () => {
    expect(hasFilterRailContent(null)).toBe(false)
    expect(hasFilterRailContent({})).toBe(false)
    expect(hasFilterRailContent({ scopes: [], searchEnabled: false, cols: [] })).toBe(false)
    expect(hasFilterRailContent({
      searchEnabled: false,
      cols: [
        { key: 'op', title: '操作', type: 'actions' },
        { key: 'note', title: '备注', filterable: false },
      ],
    })).toBe(false)

    expect(hasFilterRailContent({ scopes: [{ key: 'all', label: '全部' }] })).toBe(true)
    expect(hasFilterRailContent({ searchEnabled: true })).toBe(true)
    expect(hasFilterRailContent({ cols: [{ key: 'name', title: '名称' }] })).toBe(true)
  })

  it('nextRailToggleMode 极简态切换记住进入前非极简态并在下次点击原样恢复', () => {
    // expanded -> minimal -> expanded
    const step1 = nextRailToggleMode('expanded', 'expanded')
    expect(step1).toEqual({ mode: 'minimal', lastNonMinimal: 'expanded' })
    expect(nextRailToggleMode(step1.mode, step1.lastNonMinimal)).toEqual({
      mode: 'expanded',
      lastNonMinimal: 'expanded',
    })

    // rails -> minimal -> rails
    const step2 = nextRailToggleMode('rails', 'expanded')
    expect(step2).toEqual({ mode: 'minimal', lastNonMinimal: 'rails' })
    expect(nextRailToggleMode(step2.mode, step2.lastNonMinimal)).toEqual({
      mode: 'rails',
      lastNonMinimal: 'rails',
    })

    // 刷新直接处于 minimal 时默认恢复 expanded
    expect(nextRailToggleMode('minimal', 'expanded')).toEqual({
      mode: 'expanded',
      lastNonMinimal: 'expanded',
    })
  })

  it('MainLayout 接线：判空筛选栏、记住极简前状态与按 route.fullPath 恢复滚动位置', () => {
    const content = readFileSync(join(WEB, 'src/layouts/MainLayout.vue'), 'utf8')
    expect(content).toContain('hasFilterRailContent')
    expect(content).toContain('nextRailToggleMode')
    expect(content).toContain('scrollPositions')
    expect(content).toContain('ref="mainEl"')
    expect(content).toContain('router.beforeEach')
    expect(content).toContain('stopScrollGuard()')
  })
})
