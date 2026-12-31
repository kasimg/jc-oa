// 第二轮 Slice C 回归测试 (ADR 0029):
// 1. 全站 handwritten-search 清零，且真实违规仍会被 rules/table.mjs 拦截；
// 2. 考勤与薪酬面板无 page.kanban-tab / table-card-padding 命中，且真实看板混表仍会被拦截；
// 3. FinCostPanel 与 PayrollReportPanel 页面级筛选收口到 FilterRail。
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { RULES, scanAll } from '../tools/style-audit.mjs'

const WEB = fileURLToPath(new URL('..', import.meta.url))
const read = (rel: string) => readFileSync(join(WEB, rel), 'utf8')
const ruleOf = (id: string) => {
  const rule = RULES.find((r) => r.id === id)
  if (!rule) throw new Error(`missing rule: ${id}`)
  return rule
}

describe('Slice C · style-audit 零命中与规则精度', () => {
  it('handwritten-search 全站清零 (0 文件 / 0 处)', () => {
    const hits = scanAll(['handwritten-search'])
    expect(hits).toEqual([])
  })

  it('考勤与薪酬组件无 page.kanban-tab / table-card-padding 命中', () => {
    const kanban = scanAll(['page.kanban-tab']).map((f) => f.file)
    const pad = scanAll(['table-card-padding']).map((f) => f.file)
    for (const target of [
      'src/components/AttendanceMonthlyDetailDrawer.vue',
      'src/components/PayrollReportPanel.vue',
      'src/components/AttendanceBalancePanel.vue',
      'src/components/AttendanceMatrixPanel.vue',
    ]) {
      expect(kanban).not.toContain(target)
      expect(pad).not.toContain(target)
    }
  })

  it('handwritten-search 仍拦截真实手写搜索与非表单 OaSelect 筛选条，放行 Drawer/表单/行内单元格', () => {
    const rule = ruleOf('handwritten-search')
    // 仍拦截：裸搜索 input + OaTable
    expect(rule.detect('<input placeholder="搜索员工" /><OaTable :cols="c" :rows="r" />')).toBeGreaterThan(0)
    // 仍拦截：抽屉内裸搜索 input + OaTable（弹窗内也必须换 OaSearch）
    expect(rule.detect('<template><Drawer><input placeholder="搜索" /><OaTable :cols="c" :rows="r" /></Drawer></template>')).toBeGreaterThan(0)
    // 仍拦截：非抽屉筛选条 OaSelect + OaTable
    expect(rule.detect('<template><div><OaSelect v-model="q" :options="o" /><OaTable :cols="c" :rows="r" /></div></template>')).toBeGreaterThan(0)
    // 放行：根元素为 Drawer 的表单/表格抽屉
    expect(rule.detect('<template>\n  <Drawer :open="open"><OaSelect v-model="x" /><OaTable :cols="c" :rows="r" /></Drawer>\n</template>')).toBe(0)
    // 放行：OaTable 主表 + 独立子 Drawer 内的 OaSelect 表单
    expect(rule.detect('<template><div><OaTable :cols="c" :rows="r" /><Drawer :open="open"><OaSelect v-model="x" /></Drawer></div></template>')).toBe(0)
    // 放行：#cell-* 槽内的行内 OaSelect 开关
    expect(rule.detect('<template><OaTable :cols="c" :rows="r"><template #cell-enabled="{ row }"><OaSelect :model-value="row.enabled" /></template></OaTable></template>')).toBe(0)
  })

  it('page.kanban-tab 仍拦截看板混表，放行根元素为 Drawer 的详情抽屉', () => {
    const rule = ruleOf('page.kanban-tab')
    expect(rule.detect('<template><div><KpiStrip :items="k" /><OaTable :cols="c" :rows="r" /></div></template>')).toBeGreaterThan(0)
    expect(rule.detect('<template>\n  <Drawer :open="open"><KpiStrip :items="k" /><OaTable :cols="c" :rows="r" /></Drawer>\n</template>')).toBe(0)
  })
})

describe('Slice C · 页面级筛选收口至 FilterRail 与报表表格拆分', () => {
  it('FinCostPanel 使用 useFilterRail 托管粒度/期间筛选且不含内联 OaSelect 筛选条', () => {
    const s = read('src/components/FinCostPanel.vue')
    expect(s).toContain('useFilterRail(')
    expect(s).not.toContain('<OaSelect')
  })

  it('PayrollReportPanel 使用 useFilterRail 托管年度筛选，拆出 PayrollReportTables 且无混表', () => {
    const s = read('src/components/PayrollReportPanel.vue')
    expect(s).toContain('useFilterRail(')
    expect(s).not.toContain('<OaSelect')
    expect(s).not.toContain('<OaTable')
    expect(s).toContain('PayrollReportTables')
    expect(s).toContain('exportMonthly')
    expect(s).toContain('exportTax')
    expect(s).toContain('exportDept')
  })
})
