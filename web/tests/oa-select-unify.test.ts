// 体验统一守卫 (2026-11-07 拍板, 红线总纲 E7/E8) — 两把刀钉防回潮:
//   E7 OaSelect 打字搜索唯一基线: searchable 开关 prop 已退役 (打字框常驻, 固定值也走搜索),
//      模板禁 `:searchable` / `searchable` 属性回潮; 清空一律走组件 ❌ 钮。
//   E8 「全部」不作为下拉选项: options 数组禁字面空值槽 `{ v:'', t:'…全部…' }` (静态/模板内联/
//      computed 首元素三形态同禁); 词面搬 placeholder (占位含「全部」合法), 清空回全集走 ❌。
// 存量零基线 (清零当刀完成); 动态 helper 造槽形态不在正则射程, 人工按同语义拦 (E8 注)。
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const WEB_ROOT = fileURLToPath(new URL('..', import.meta.url))

function listFiles(dir: string, exts: string[]): string[] {
  const out: string[] = []
  const walk = (d: string): void => {
    for (const name of readdirSync(join(WEB_ROOT, d))) {
      const rel = join(d, name).split(/[\\/]/).join('/')
      if (statSync(join(WEB_ROOT, rel)).isDirectory()) walk(rel)
      else if (exts.some((e) => name.endsWith(e))) out.push(rel)
    }
  }
  walk(dir)
  return out
}

/** E7: OaSelect 开标签里不得再出现 searchable 属性 (绑定/静态两形态; 属性一行的仓内格式下
 *  `[^>]*?` 恰好覆盖跨行标签, 不会吞到下一个标签 —— > 是标签边界) */
const E7_SEARCHABLE = /<OaSelect\b[^>]*?\b(?::searchable|searchable)=/

/** E8: 字面空值槽 = v 空串 + t 词面含「全部」(单双引号/反引号同禁; 两个键须同对象字面量相邻);
 *  哨兵形态同禁 (2026-11-07 人员入口统一刀补): v 值是哨兵串 ('All'/'全部') 且词面含「全部」 */
const E8_ALL_SLOT = /v:\s*(['"`])\s*\1\s*,\s*t:\s*(['"`])[^'"`]*全部[^'"`]*\2/
const E8_ALL_SENTINEL = /v:\s*(['"])(?:All|全部)\1\s*,\s*t:\s*(['"`])[^'"`]*全部[^'"`]*\2/

describe('体验统一守卫 (E7/E8)', () => {
  it('E7 全仓 OaSelect 模板零 searchable 属性', () => {
    const bad = listFiles('src', ['.vue']).flatMap((f) => {
      const src = readFileSync(join(WEB_ROOT, f), 'utf8')
      return [...src.matchAll(new RegExp(E7_SEARCHABLE.source, 'g'))]
        .map((m) => `${f} E7 ${src.slice(0, m.index).split('\n').length} 行 searchable 属性回潮`)
    })
    expect(bad).toEqual([])
  })

  it('E8 全仓 options 字面空值槽零「全部」词面 (含哨兵形态)', () => {
    const bad = listFiles('src', ['.vue', '.ts']).flatMap((f) => {
      const src = readFileSync(join(WEB_ROOT, f), 'utf8')
      return [...src.matchAll(new RegExp(E8_ALL_SLOT.source, 'g'))]
        .map((m) => `${f} E8 ${src.slice(0, m.index).split('\n').length} 行 字面「全部」空值槽回潮`)
        .concat([...src.matchAll(new RegExp(E8_ALL_SENTINEL.source, 'g'))]
          .map((m) => `${f} E8 ${src.slice(0, m.index).split('\n').length} 行 「全部」哨兵选项回潮`))
    })
    expect(bad).toEqual([])
  })

  it('反例咬合: E7/E8 违规形态都报, 合规样本零报', () => {
    const e7bad = `<template>
  <OaSelect
    v-model="x"
    :searchable="false"
    :options="opts"
  />
  <OaSelect searchable="false" />
</template>`
    expect(E7_SEARCHABLE.test(e7bad)).toBe(true)

    const e8bad = `
const a = [{ v: '', t: '全部部门' }, ...deps]
const b = [{ v: "", t: "状态：全部" }, ...rows]
const c = [{ v: '', t: \`全部\${x.name}\` }, ...xs]
const d = [{ v: 'All', t: '类别：全部' }, ...cs]
const e = [{ v: '全部', t: '流程：全部' }, ...fs]
`
    expect(E8_ALL_SLOT.test(e8bad)).toBe(true)
    expect(E8_ALL_SENTINEL.test(e8bad)).toBe(true)

    const good = `<template>
  <OaSelect
    v-model="x"
    placeholder="全部部门"
    :options="opts"
  />
</template>
<script setup lang="ts">
const opts = [...deps.map((d) => ({ v: d.id, t: d.name }))]
const picked = shallowRef('')
</script>`
    expect(E7_SEARCHABLE.test(good)).toBe(false)
    expect(E8_ALL_SLOT.test(good)).toBe(false)
  })
})
