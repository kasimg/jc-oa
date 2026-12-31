import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { RULES } from '../tools/style-audit.mjs'

const WEB = fileURLToPath(new URL('..', import.meta.url))
const findRule = (id: string) => {
  const r = RULES.find((x) => x.id === id)
  if (!r) throw new Error(`missing rule: ${id}`)
  return r
}
const read = (rel: string) => readFileSync(join(WEB, rel), 'utf8')

describe('Round 2 Slice D — 样式审计规则精度与清零门禁', () => {
  it('page.btn-sunk 识别 useTopbarActions 作为合法页面级动作宿主', () => {
    const r = findRule('page.btn-sunk')
    expect(
      r.detect(
        "<script setup>\nimport ListPane from '@/components/ListPane.vue'\nuseTopbarActions(() => [{ id: 'a', label: '登记资产', onClick: () => {} }])\n</script>\n<template><PageHeader title='资产' /><ListPane /></template>",
      ),
    ).toBe(0)
    expect(r.detect(r.bite.planted)).toBeGreaterThan(0)
  })

  it('page.list-pane 豁免使用 useDetailHeader 的详情页抽屉内表', () => {
    const r = findRule('page.list-pane')
    expect(
      r.detect(
        "<script setup>\nuseDetailHeader(() => ({ title: '项目' }))\n</script>\n<template><Drawer><OaTable :cols='c' :rows='r' /></Drawer></template>",
      ),
    ).toBe(0)
    expect(r.detect(r.bite.planted)).toBeGreaterThan(0)
  })

  it('page.tree-sign 排除 MainLayout 外壳且清零四个组织视图命中', () => {
    const r = findRule('page.tree-sign')
    const picked = r.pick({
      viewFiles: [],
      componentFiles: [],
      layoutFiles: [join(WEB, 'src/layouts/MainLayout.vue')],
      routePageFiles: [],
      skeletonPages: [],
      portalFiles: [],
      files: [],
      counts: { routerPages: 0, viewFiles: 0, componentFiles: 0, layoutsFiles: 1, portalFiles: 0, total: 1 },
    })
    expect(picked).toEqual([])
    for (const f of [
      'src/views/org/index.vue',
      'src/views/orgchart/index.vue',
      'src/views/orgpositions/index.vue',
      'src/views/orgworkplace/index.vue',
    ]) {
      expect(r.detect(read(f)), f).toBe(0)
    }
  })

  it('count-outside-pager 在 TaskDetailDrawer 清零', () => {
    const r = findRule('count-outside-pager')
    expect(r.detect(read('src/views/task/TaskDetailDrawer.vue'))).toBe(0)
  })

  it('AP/Bank 目标组件 page.kanban-tab 与 table-card-padding 清零', () => {
    const kanban = findRule('page.kanban-tab')
    const pad = findRule('table-card-padding')
    for (const f of [
      'src/components/ApFundPlan.vue',
      'src/components/ApInvoiceTab.vue',
      'src/components/ApReimList.vue',
      'src/components/BankWriteoffPanel.vue',
    ]) {
      expect(kanban.detect(read(f)), `kanban ${f}`).toBe(0)
    }
    for (const f of [
      'src/components/ApFundPlan.vue',
      'src/components/BankWriteoffPanel.vue',
    ]) {
      expect(pad.detect(read(f)), `pad ${f}`).toBe(0)
    }
  })
})
