// 列表统一刀② (2026-11-14): usePager 缺省每页 20 条是唯一真值 —— 各页一律不传第二参。
// 传 10/20 会让「同站两种每页条数」复发 (本刀清的 21 处即此症), 故全量拦死。
// 例外: 测试文件内为验参数语义显式传小值 (如 3), 不在射程。
import { describe, expect, it } from 'vitest'
import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'

const WEB = fileURLToPath(new URL('..', import.meta.url))

function listFiles(dir: string, ext: string): string[] {
  const full = join(WEB, dir)
  return readdirSync(full, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? listFiles(`${dir}/${e.name}`, ext) : e.name.endsWith(ext) ? [`${dir}/${e.name}`] : [],
  )
}

describe('usePager 缺省每页条数单源', () => {
  it('src 下无 usePager 显式传第二参 (10 / 20)', () => {
    const offenders: string[] = []
    for (const f of listFiles('src', '.vue').concat(listFiles('src', '.ts'))) {
      const text = readFileSync(join(WEB, f), 'utf8')
      // 只找 usePager( ... , 10) / , 20) 的收尾形态; 传 3 等测试用小值不在此列
      const hits = [...text.matchAll(/usePager\([^)]*,\s*(?:10|20)\)/g)]
      for (const h of hits) {
        const line = text.slice(0, h.index).split('\n').length
        offenders.push(`${f}:${line} — ${h[0].trim()}`)
      }
    }
    expect(offenders, `usePager 第二参须删 (吃缺省 20):\n${offenders.join('\n')}`).toEqual([])
  })

  it('usePager 缺省值 = 20 (单源)', () => {
    const src = readFileSync(join(WEB, 'src/composables/usePager.ts'), 'utf8')
    expect(src).toMatch(/export function usePager<T>\(rows: \(\) => T\[\], initialSize = 20\)/)
  })
})
