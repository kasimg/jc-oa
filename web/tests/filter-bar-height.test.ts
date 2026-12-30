// 筛选条等高守卫 (2026-11-06 筛选条等高刀) — 模板 AST 断言, 不靠正则猜标签边界 (本仓属性一行一个)。
// 源起: 资产筛选条「搜索框 36px + 下拉 32px」差 4px 甲方实见; 全站实扫两套筛选条高度并存
// (h-8 搜索 + sm 下拉 / h-9 搜索 + md 下拉) 外加 5 行错配。拍板 36px 一档 (多数派 + 统一工具条新页口径 +
// 与表单输入同高), 本守卫钉「同排等高」不许回潮:
//   F1 「搜索框 + 下拉」同排的行里, 搜索框高 = h-9 (36px; 裸 input.inp / 放大镜包层 / 手搓 label 框三种形态都认);
//   F2 同一行里的 OaSelect 必须显式 size="md" (缺省是 sm=32px 紧凑档, 漏写即矮一截);
//   F3 同一行里的 MultiSelect 不许再带 size (32px 档已退役; 单行档 2026-11-16 已翻默认, 无需 single-line)。
// 只认「搜索框与下拉同排」= 筛选条最硬的签名; 表单行 (值输入 + 下拉)、分页器小下拉、单独的搜索框不在此列。
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import { parse } from 'vue/compiler-sfc'

const WEB_ROOT = fileURLToPath(new URL('..', import.meta.url))

/** 模板 AST 最小结构面 (compiler-core 类型不是本仓直接依赖, 只取用到的字段) */
interface AstProp {
  type: number
  name: string
  value?: { content: string }
}
interface AstNode {
  type: number
  tag?: string
  props?: AstProp[]
  children?: AstNode[]
  branches?: AstNode[]
  loc: { start: { line: number } }
}

const ELEMENT = 1
const ATTRIBUTE = 6

function staticAttr(n: AstNode, name: string): string | null {
  const p = (n.props ?? []).find((x) => x.type === ATTRIBUTE && x.name === name)
  return p ? (p.value?.content ?? '') : null
}
function elementKids(n: AstNode): AstNode[] {
  return (n.children ?? []).filter((c) => c.type === ELEMENT)
}
function isSearchInput(n: AstNode): boolean {
  if (n.tag !== 'input') return false
  const cls = staticAttr(n, 'class') ?? ''
  // pl-9 = 样式统一刀6 收口后的唯一档; 旧两档留在签名里, 存量漏网才认得出
  return /\bpl-9\b|\bpl-8\b|pl-\[31px\]/.test(cls) || /搜/.test(staticAttr(n, 'placeholder') ?? '')
}
/** 行内的「搜索框单元」→ 承载高度类的那个元素 (手搓 label 框高度在 label 上, 其余在 input 上) */
function searchUnit(n: AstNode): AstNode | null {
  if (isSearchInput(n)) return n
  if (n.tag === 'label' || (n.tag === 'div' && /\brelative\b/.test(staticAttr(n, 'class') ?? ''))) {
    const inp = elementKids(n).find(isSearchInput)
    if (inp) return n.tag === 'label' ? n : inp
  }
  return null
}

/** 一份 SFC 的违规清单 (行号 + 说明), 空 = 合规 */
function filterBarViolations(src: string): string[] {
  const ast = parse(src).descriptor.template?.ast as unknown as AstNode | undefined
  if (!ast) return []
  const out: string[] = []
  const walk = (n: AstNode): void => {
    const kids = elementKids(n)
    const units = kids.map(searchUnit).filter((u): u is AstNode => u !== null)
    // 只判「搜索框 + 下拉」同排的行: 单独的搜索框 (组织树侧栏定位框等) 不和谁比高, 也免得在
    // 放大镜包层 / label 框那一层把里面的 input 再判一遍
    if (units.length && kids.some((k) => k.tag === 'OaSelect' || k.tag === 'MultiSelect')) {
      for (const u of units) {
        if (!/\bh-9\b/.test(staticAttr(u, 'class') ?? '')) out.push(`L${u.loc.start.line} F1 搜索框不是 h-9`)
      }
      for (const k of kids) {
        if (k.tag === 'OaSelect' && staticAttr(k, 'size') !== 'md') out.push(`L${k.loc.start.line} F2 同排 OaSelect 不是 size="md"`)
        if (k.tag === 'MultiSelect' && staticAttr(k, 'size') !== null) out.push(`L${k.loc.start.line} F3 同排 MultiSelect 带了 size`)
      }
    }
    for (const c of n.children ?? []) walk(c)
    for (const b of n.branches ?? []) walk(b)
  }
  walk(ast)
  return out
}

function listVue(dir: string): string[] {
  const out: string[] = []
  const walk = (d: string): void => {
    for (const name of readdirSync(join(WEB_ROOT, d))) {
      const rel = join(d, name).split(/[\\/]/).join('/')
      if (statSync(join(WEB_ROOT, rel)).isDirectory()) walk(rel)
      else if (name.endsWith('.vue')) out.push(rel)
    }
  }
  walk(dir)
  return out
}

describe('筛选条等高 (F1-F3)', () => {
  it('全仓「搜索框 + 下拉」同排的行: 搜索框 h-9 + 下拉 md + 多选不带 size', () => {
    const bad = listVue('src').flatMap((f) =>
      filterBarViolations(readFileSync(join(WEB_ROOT, f), 'utf8')).map((v) => `${f} ${v}`))
    expect(bad).toEqual([])
  })

  it('反例咬合: 三种违规形态都报, 合规样本零报', () => {
    const bad = `<template>
  <div class="flex">
    <div class="relative">
      <input class="inp h-8 w-[280px] pl-8" placeholder="搜索…">
    </div>
    <OaSelect size="sm" />
    <OaSelect class="w-28" />
    <MultiSelect size="sm" />
    <label class="flex h-[32px]"><input class="w-[150px]" placeholder="搜索…"></label>
  </div>
</template>`
    const v = filterBarViolations(bad)
    expect(v.filter((x) => x.includes('F1'))).toHaveLength(2) // 放大镜包层 + 手搓 label
    expect(v.filter((x) => x.includes('F2'))).toHaveLength(2) // 显式 sm + 缺省
    expect(v.filter((x) => x.includes('F3'))).toHaveLength(1)

    const good = `<template>
  <div class="flex">
    <div class="relative">
      <input class="inp h-9 w-[280px] pl-8" placeholder="搜索…">
    </div>
    <OaSelect size="md" />
    <MultiSelect />
  </div>
  <div class="flex"><OaSelect class="w-16" size="sm" /></div>
</template>`
    expect(filterBarViolations(good)).toEqual([]) // 不和搜索框同排的紧凑下拉 (分页器) 不管
  })
})
