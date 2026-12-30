// UI8 项目筛选/详情页商务负责人与创建人口径 (Ticket 01 演进: 商务负责人筛选迁入表头多值分面)
import { readFileSync } from 'node:fs'
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PROJECTS_SEED } from '@/data/projects.seed'
import { projBizOwners } from '@/data/projects'

const read = (p: string): string => readFileSync(p, 'utf8')

describe('UI8 列表商务负责人表头多值筛选 (projects/index.vue)', () => {
  const page = read('src/views/projects/index.vue')

  it('撤除旧顶栏商务负责人下拉，迁入表头合并筛选（filterType: multi + filterValues: projBizOwners）', () => {
    expect(page).not.toContain('商务负责人：全部')
    expect(page).not.toContain('v-model="fBiz"')
    expect(page).toContain('header-filter')
    expect(page).toContain("key: 'biz'")
    expect(page).toContain("filterType: 'multi'")
    expect(page).toContain('filterValues: projBizOwners')
  })
  it('seed 摊平出的筛选选项非空 (D102-D105 四行带商务负责人演示)', () => {
    const opts = [...new Set(PROJECTS_SEED.flatMap(projBizOwners))]
    expect(opts).toEqual(['李强', '高明'])
  })
})

describe('UI8 详情页创建人 (project/index.vue)', () => {
  const page = read('src/views/project/index.vue')
  const kv = read('src/views/project/projBaseKv.ts')

  it('基础信息卡含创建人行, 空档显「—」; 商务负责人行钉住 (B6 起 baseKv 计算值, 已拆 projBaseKv.ts)', () => {
    expect(page).toContain('buildProjectBaseKv(')
    expect(kv).toContain("{ k: '创建人', v: v.createdBy || '—' }")
    expect(kv).toContain("'商务负责人', v: projBizOwners(v).join")
  })
})
