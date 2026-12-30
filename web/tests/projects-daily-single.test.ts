// 日报汇总单轨 web 侧 (2026-10-18 定案, D2): 弹窗收缩为单轨 + 展示收敛, 负钉防回潮。
// 供应商下拉/dfMixed 混填警示/供应商维度拆分与家数 全部收掉; 备注(remark)进弹窗与请求。
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码, readFileSync ENOENT)
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const MODAL = 'src/components/ProjDailyModal.vue'
const TAB = 'src/components/ProjDailyTab.vue'

describe('D2 · 弹窗收缩为汇总单轨', () => {
  it('供应商下拉零命中, 不许回潮 (state.sup / <select> / 按 sup 查 dfExist 全收)', () => {
    const src = read(MODAL)
    expect(src).not.toContain('<select')
    expect(src).not.toContain('state.sup')
    expect(src).not.toContain('props.sup')
    expect(src).not.toContain('supName(')
  })

  it('dfMixed 混填警示已删 (按供应商填报不存在, 混填不可能)', () => {
    const src = read(MODAL)
    expect(src).not.toContain('dfMixed')
    expect(src).not.toContain('算两遍')
  })

  it('备注输入框在场: label + v-model=state.remark + reload 带出原值 remark (覆盖含备注)', () => {
    const src = read(MODAL)
    expect(src).toContain('备注')
    expect(src).toContain('v-model="state.remark"')
    expect(src).toContain("state.remark = cur?.remark ?? ''")
    expect(src).toContain('state.remark.trim()')
  })

  it('「保存即覆盖」警示保留, 弹窗只剩单轨文案（2026-11-02 提示文案精简：汇总口径说明块已删）', () => {
    const src = read(MODAL)
    expect(src).toContain('保存即覆盖')
    expect(src).not.toContain('这家供应商')
  })
})

describe('D2 · addDaily 请求无 sup (哨兵只存在于读侧回显)', () => {
  it('apiRow daily-add 请求体逐字钉: id/date/quality/remark/items/heads, 无 sup 键', () => {
    const src = read('src/data/projects.ts')
    expect(src).toContain("'/project/daily-add', { id, date, quality, remark, items: rows, heads }")
    expect(src).not.toMatch(/daily-add'[^)]*\bsup\b/)
  })
})

describe('D2 · 展示收敛 (供应商维度拆分与家数收掉)', () => {
  it('daySummary 的 supCount/bySup 字段已删, biz/daily.ts 不许回潮', () => {
    const src = read('src/biz/daily.ts')
    expect(src).not.toContain('supCount')
    expect(src).not.toContain('bySup')
  })

  it('页签表无「填报供应商」列与 r.sups, 明细抽屉无「按供应商（日产量）」块', () => {
    const src = read(TAB)
    expect(src).not.toContain('填报供应商')
    expect(src).not.toContain('r.sups')
    expect(src).not.toContain('按供应商')
    expect(src).not.toContain('supCount')
    expect(src).toContain('{{ daySum.rows.length }} 条日报')
  })

  it('详情页概览 supLabel 保留 (读侧哨兵识别: 行 sup 恒 __ALL__ → 恒显「汇总填写」)', () => {
    const src = read('src/views/project/index.vue')
    expect(src).toContain('isDailyAll(sid) ? DAILY_ALL_NAME : supName(sid)')
  })

  it('概览按供应商完成量两处退役 (2026-11-11 三列同刀): 「供应商完成量」卡与完成情况卡按供应商行不许回潮', () => {
    const src = read('src/views/project/index.vue')
    expect(src).not.toContain('供应商完成量')
    expect(src).not.toContain('partyRows')
  })
})
