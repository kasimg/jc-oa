import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { generateSeedStub, isMockBuild, shouldStripSeedModule } from '../tools/vite-strip-mock-seed'

const WEB = fileURLToPath(new URL('..', import.meta.url))
const DATA_DIR = join(WEB, 'src/data')

describe('ADR 0030 · 生产构建期条件剥离 seed/mock', () => {
  it('仅 VITE_API_DOMAINS=mock 判为 mock 构建', () => {
    expect(isMockBuild({})).toBe(false)
    expect(isMockBuild({ VITE_API_DOMAINS: '' })).toBe(false)
    expect(isMockBuild({ VITE_API_DOMAINS: 'all' })).toBe(false)
    expect(isMockBuild({ VITE_API_DOMAINS: 'mock' })).toBe(true)
    expect(isMockBuild({ VITE_API_DOMAINS: ' MOCK ' })).toBe(true)
  })

  it('精准命中 16 个纯 seed/mock 文件并排除 system.seed.ts', () => {
    const files = readdirSync(DATA_DIR).filter((f) => /\.seed\.(ts|json)$|Mock\.ts$/.test(f))
    const stripped = files.filter((f) => shouldStripSeedModule(`/repo/web/src/data/${f}`))
    const kept = files.filter((f) => !shouldStripSeedModule(`/repo/web/src/data/${f}`))

    expect(kept).toEqual(['system.seed.ts'])
    expect(stripped.length).toBe(16)
    expect(shouldStripSeedModule('/repo/web/src/data/suppliers.seed.json?import')).toBe(true)
    expect(shouldStripSeedModule('/repo/web/src/data/settleCustomerMock.ts')).toBe(true)
    expect(shouldStripSeedModule('/repo/web/src/data/acct.ts')).toBe(false)
  })

  it('为全部 16 个目标文件生成与原导出符号一致的空 stub', () => {
    const files = readdirSync(DATA_DIR).filter((f) => shouldStripSeedModule(`/repo/web/src/data/${f}`))
    for (const f of files) {
      const full = join(DATA_DIR, f)
      const src = readFileSync(full, 'utf8')
      const stub = generateSeedStub(full, src)
      if (f.endsWith('.json')) {
        expect(stub).toBe('[]')
        continue
      }
      const expected = [...src.matchAll(/^export\s+(?:async\s+)?(?:const|function)\s+([A-Za-z0-9_]+)/gm)].map((m) => m[1]!)
      expect(expected.length).toBeGreaterThan(0)
      for (const sym of expected) {
        expect(stub).toContain(sym)
      }
      if (f === 'settles.seed.ts') {
        expect(stub).toContain('export const settleAppliesSeed = () => []')
        expect(stub).toContain('export const settleBillsSeed = () => []')
        expect(stub).toContain('export const urgeLogsSeed = () => []')
      }
    }
  })
})
