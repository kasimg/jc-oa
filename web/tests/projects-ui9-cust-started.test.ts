// UI9 项目列表客户表头筛选 + 开始时间列 (Ticket 01 演进: 客户筛选迁入表头，开始时间由统一引擎排序且空值恒压末尾)
import { readFileSync } from 'node:fs'
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PROJECTS_SEED } from '@/data/projects.seed'
import { CUSTOMER_DANGLING } from '@/data/projects'
import { sortTableRows, type FilterableCol } from '@/biz/tableFilter'

const read = (p: string): string => readFileSync(p, 'utf8')
const cell = (p: { id: string, customer: string, customerShort?: string }): string => {
  if (!p.customer || CUSTOMER_DANGLING.has(p.id)) return '—'
  return p.customerShort || '—'
}

describe('UI9 客户表头筛选 (projects/index.vue)', () => {
  const page = read('src/views/projects/index.vue')

  it('撤除旧顶栏客户下拉，迁入客户列表头筛选（悬空/缺失归一空串进（空白））', () => {
    expect(page).not.toContain('客户：全部')
    expect(page).not.toContain('v-model="fCust"')
    expect(page).toContain("key: 'customer'")
    expect(page).toContain('filterValue: customerRaw')
  })
  it('seed 摊平出的客户选项非空且去重 (演示档客户均有档)', () => {
    const opts = [...new Set(PROJECTS_SEED.map(cell).filter((s) => s !== '—'))]
    expect(opts.length).toBeGreaterThan(0)
    expect(opts.every((s) => !s.includes('（'))).toBe(true)
  })
})

describe('UI9 开始时间列 (projects/index.vue)', () => {
  const page = read('src/views/projects/index.vue')

  it('表头配置开始时间日期列，列位在结束时间前', () => {
    expect(page).toContain("key: 'started', title: '开始时间', filterType: 'date'")
    expect(page.indexOf('开始时间')).toBeGreaterThan(-1)
    expect(page.indexOf('开始时间')).toBeLessThan(page.indexOf('结束时间'))
  })
  it('单元格空档显「—」灰字 (cell-started 槽)', () => {
    expect(page).toContain("{{ row.started || '—' }}")
  })
  it('统一引擎 sortTableRows 语义: 开始时间有值恒前、空值恒压末尾，与 asc/desc 方向无关', () => {
    type R = { started: string }
    const cols: FilterableCol<R>[] = [{ key: 'started', title: '开始时间', filterType: 'date', filterValue: (r) => r.started }]
    const rows: R[] = [{ started: '' }, { started: '2026-01-01' }, { started: '' }, { started: '2025-06-01' }]
    expect(sortTableRows(rows, cols, { key: 'started', dir: 'asc' }).map((r) => !!r.started)).toEqual([true, true, false, false])
    expect(sortTableRows(rows, cols, { key: 'started', dir: 'desc' }).map((r) => !!r.started)).toEqual([true, true, false, false])
  })
})
