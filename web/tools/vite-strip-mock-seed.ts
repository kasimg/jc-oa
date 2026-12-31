import { readFileSync } from 'node:fs'
import type { Plugin } from 'vite'

/**
 * 生产构建期条件剥离 pure seed/mock 数据模块（ADR 0030）。
 *
 * 约定：
 * - 仅在 `command === 'build'` 且 `VITE_API_DOMAINS !== 'mock'` 时生效；
 *   `serve`、Vitest 与 `VITE_API_DOMAINS=mock` 构建完全透传原文件。
 * - `system.seed.ts` 持有真轨运行期依赖的静态字典/流程/消息模板基线，刻意排除不剥离。
 */

const STRIP_EXCLUDE_RE = /(?:^|\/)system\.seed\.ts$/
const STRIP_TARGET_RE = /(?:^|\/)src\/data\/(?:[^/]+\.seed\.(?:ts|json)|settleCustomerMock\.ts)$/

export function isMockBuild(env: Record<string, string | undefined> = process.env): boolean {
  return (env.VITE_API_DOMAINS ?? '').trim().toLowerCase() === 'mock'
}

export function shouldStripSeedModule(id: string): boolean {
  const clean = id.split('?', 1)[0]!.replace(/\\/g, '/')
  if (STRIP_EXCLUDE_RE.test(clean)) return false
  return STRIP_TARGET_RE.test(clean)
}

export function generateSeedStub(filePath: string, source: string): string {
  const clean = filePath.split('?', 1)[0]!.replace(/\\/g, '/')
  if (clean.endsWith('.json')) {
    return '[]'
  }
  const lines: string[] = ['/* stripped mock/seed stub (ADR 0030) */']
  const fnRe = /^export\s+(?:async\s+)?function\s+([A-Za-z0-9_]+)/gm
  const constRe = /^export\s+const\s+([A-Za-z0-9_]+)\s*=\s*(.*)$/gm
  const typedConstRe = /^export\s+const\s+([A-Za-z0-9_]+)\s*:/gm

  const emitted = new Set<string>()

  for (const m of source.matchAll(fnRe)) {
    const name = m[1]!
    if (emitted.has(name)) continue
    emitted.add(name)
    lines.push(`export function ${name}() { throw new Error('mock disabled in production build') }`)
  }
  for (const m of source.matchAll(constRe)) {
    const name = m[1]!
    const rhs = m[2]!.trim()
    if (emitted.has(name)) continue
    emitted.add(name)
    if (/^\([^)]*\)\s*(?::[^=]+)?=>/.test(rhs)) {
      lines.push(`export const ${name} = () => []`)
    } else {
      lines.push(`export const ${name} = []`)
    }
  }
  for (const m of source.matchAll(typedConstRe)) {
    const name = m[1]!
    if (emitted.has(name)) continue
    emitted.add(name)
    lines.push(`export const ${name} = []`)
  }

  return `${lines.join('\n')}\n`
}

export function stripMockSeedPlugin(env: Record<string, string | undefined> = process.env): Plugin {
  let active = false
  return {
    name: 'jc-oa-strip-mock-seed',
    enforce: 'pre',
    configResolved(config) {
      active = config.command === 'build' && !isMockBuild(env)
    },
    load(id) {
      if (!active || !shouldStripSeedModule(id)) return null
      const clean = id.split('?', 1)[0]!
      const source = readFileSync(clean, 'utf8')
      return generateSeedStub(clean, source)
    },
  }
}
