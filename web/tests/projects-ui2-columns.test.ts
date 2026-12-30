// UI2 项目列表列改造 (问题汇总 :47-48 列改造 + :56 省略悬浮公共组件)
// 覆盖: 列头/筛选文案扫描钉 / EllipsisText 组件形状钉 / seed 演示档 createdBy / 接口键 (走查浏览器轨归 Z2)
import { readFileSync } from 'node:fs'
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PROJECTS_SEED } from '@/data/projects.seed'

const read = (p: string): string => readFileSync(p, 'utf8')

describe('UI2 列表列改造扫描钉 (projects/index.vue)', () => {
  const page = read('src/views/projects/index.vue')

  it('「负责人」列改名「项目负责人」, 新增「商务负责人」「创建人」列 (OaTable 列配置 title 锚, 刀3批1)', () => {
    expect(page).toContain("{ key: 'pm', title: '项目负责人'")
    expect(page).toContain("{ key: 'biz', title: '商务负责人'")
    expect(page).toContain("{ key: 'createdBy', title: '创建人'")
    expect(page).not.toContain('<th>负责人</th>')
  })
  it('旧顶栏负责人下拉已随表头合并筛选退场', () => {
    expect(page).not.toContain('项目负责人：全部')
    expect(page).not.toContain('>负责人：全部')
  })
  it('名称列走 cell-name 槽 EllipsisText 单源; 商务负责人/创建人截断+悬浮 (truncate tdClass + tip)', () => {
    // 名称不做单独链接 (rowclick-policy): EllipsisText 纯文本, class 透传在 :text 之前
    expect(page).toMatch(/<EllipsisText[\s\S]{0,160}?:text="row\.name"/)
    expect(page).toContain("tdClass: 'max-w-[150px] truncate'")
    expect(page).toContain("tdClass: 'max-w-[100px] truncate'")
    expect(page).toContain("tip: (p) => pmText(p)") // 悬浮全量接 OaTable tip 单源 (原 EllipsisText title 同语义)
  })
})

describe('EllipsisText 公共组件 (客户标签列 UI5/UI6 接同一件)', () => {
  const comp = read('src/components/EllipsisText.vue')

  it('truncate + title 悬浮全量; 空值显示「—」不挂 title', () => {
    expect(comp).toContain('block truncate')
    expect(comp).toContain(':title="text || undefined"')
    expect(comp).toContain("{{ text || '—' }}")
  })
  it('默认槽可换富内容 (名称列详情链接悬浮仍出全量名称)', () => {
    expect(comp).toContain('<slot>')
  })
})

describe('seed 演示档 createdBy (抓包档照抄不带)', () => {
  it('六个演示档带创建人, 与创建留痕 who 同人; 四行带商务负责人演示 (D101/D106 留空档 — settle「未指定」提示与 people 留痕「— →」两夹具语义不动)', () => {
    const demo = PROJECTS_SEED.filter((p) => p.id.startsWith('PRJ-D'))
    expect(demo).toHaveLength(6)
    for (const p of demo) {
      expect(p.createdBy, p.id).toBeTruthy()
      const created = p.logs.find((l) => l.act === '创建项目')
      expect(created?.who, p.id).toBe(p.createdBy)
    }
    const withBiz = demo.filter((p) => (p.bizOwners?.length ?? 0) > 0).map((p) => p.id)
    expect(withBiz).toEqual(['PRJ-D102', 'PRJ-D103', 'PRJ-D104', 'PRJ-D105'])
  })
  it('原站抓包档不带 createdBy (照抄原则)', () => {
    expect(PROJECTS_SEED.filter((p) => p.id.startsWith('PMU')).every((p) => p.createdBy === undefined))
      .toBe(true)
  })
})
