/**
 * 路由与数据模块索引守卫（由 tools/gen-map.mjs 实时解析，不落盘 MAP.md）。
 */
import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { build } from '../tools/gen-map.mjs'

const read = (rel: string): string => readFileSync(fileURLToPath(new URL(rel, import.meta.url)), 'utf8').replace(/\r\n/g, '\n')

describe('路由与数据模块索引完整性', () => {
  it('实页数量有地板值（解析没断链）', () => {
    const real = build().rows.filter((r) => !r.placeholder)
    // 32 = 22 菜单实页 + 3 详情路由 + 7 门户路由；掉下去说明某页 import/data 解析断链了
    expect(real.length).toBeGreaterThanOrEqual(32)
    // 门户半张图不许丢：portal 行解析断链（路由正则失配）会静默缩水，单独钉
    expect(real.filter((r) => r.group === '供应商门户').length).toBeGreaterThanOrEqual(7)
  })

  it('每条实页/数据模块/覆盖测试都指到真实存在的文件', () => {
    for (const r of build().rows) {
      if (r.placeholder) continue
      expect(() => read(`../${r.page}`), r.page).not.toThrow()
      for (const m of r.modules) expect(() => read(`../src/data/${m}.ts`), m).not.toThrow()
      for (const t of r.tests) expect(() => read(`../tests/${t}`), t).not.toThrow()
    }
  })
})
