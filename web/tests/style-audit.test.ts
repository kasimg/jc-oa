// 样式审计扫描器自检 (任务计划-组件判定与样式审计-2026-11-16 §3.2 不变量断言):
// ① 宇宙互校: 路由表单源推导 == fs 目录遍历 (新增 .vue 未进宇宙即红)
// ② 每规则 bite 自检: planted 必命中 + compliant 必不命中 (规则失效即红)
// ③ 全量扫描各文件各规则计数 ≤ baseline (基线只减不增)
// ④ tier=hard 规则不得出现在 baseline
// ⑤ ignore 白名单卫生: 每条豁免仍对应原始命中 (清零后不删条目 = 僵尸即红), 只减不增
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { RULES, buildUniverse, crossCheck, scanAll } from '../tools/style-audit.mjs'

const WEB = fileURLToPath(new URL('..', import.meta.url))
const baseline: {
  generatedFrom: string
  universe: Record<string, number>
  rules: Record<string, Record<string, number>>
} = JSON.parse(readFileSync(join(WEB, 'tests/style-audit.baseline.json'), 'utf8'))

describe('① 宇宙互校 (路由推导 vs fs 实数, 一个不漏)', () => {
  it('crossCheck 零问题 (新 views 目录不登记路由 / IMPLEMENTED 幽灵页都即红)', () => {
    expect(crossCheck(buildUniverse())).toEqual([])
  })

  it('三数有地板值 (路由解析断链时计数塌陷即红, 而非静默少扫)', () => {
    const u = buildUniverse()
    expect(u.counts.routerPages).toBeGreaterThanOrEqual(40)
    expect(u.counts.viewFiles).toBeGreaterThanOrEqual(50)
    expect(u.counts.total).toBeGreaterThanOrEqual(200)
  })
})

describe('② 规则 bite 自检 (planted 必命中 + compliant 必不命中)', () => {
  it.each(RULES)('$id', (rule) => {
    expect(rule.detect(rule.bite.planted)).toBeGreaterThan(0)
    expect(rule.detect(rule.bite.compliant)).toBe(0)
  })

  it('规则 id 唯一 (注册表无重复登记)', () => {
    expect(new Set(RULES.map((r) => r.id)).size).toBe(RULES.length)
  })

  it('ctrl.z-index 放行 z-[var(--z-...)] 语义令牌并拦截裸层级数值', () => {
    const rule = RULES.find((r) => r.id === 'ctrl.z-index')!
    expect(rule).toBeDefined()
    expect(rule.detect('<div class="fixed z-[var(--z-modal)]">弹窗</div>')).toBe(0)
    expect(rule.detect('<div class="fixed z-[var(--z-modal-popover)]">浮层</div>')).toBe(0)
    expect(rule.detect('<Drawer z-index="z-[var(--z-toast)]" />')).toBe(0)
    expect(rule.detect('<div class="fixed z-50">裸写</div>')).toBe(1)
    expect(rule.detect('<div class="fixed z-[60]">裸写</div>')).toBe(1)
    expect(rule.detect('<div class="fixed z-[100]">裸写</div>')).toBe(1)
  })
})

describe('③ 基线只减不增 (全量扫描各文件各规则计数 ≤ baseline)', () => {
  it('无任何超基线命中', () => {
    const bad = scanAll()
      .filter((f) => (baseline.rules[f.ruleId]?.[f.file] ?? 0) < f.count)
      .map((f) => `${f.ruleId} ${f.file}: ${f.count} > ${baseline.rules[f.ruleId]?.[f.file] ?? 0}`)
    expect(bad).toEqual([])
  })
})

describe('④ hard 规则零基线 (出现在 baseline = scanner 自身断言红)', () => {
  it('tier=hard 的规则在 baseline 中无条目', () => {
    const leaked = RULES.filter((r) => r.tier === 'hard')
      .map((r) => r.id)
      .filter((id) => Object.keys(baseline.rules[id] ?? {}).length > 0)
    expect(leaked).toEqual([])
  })
})

describe('⑤ ignore 白名单卫生 (豁免条目仍须咬住原始命中, 清零即删)', () => {
  const ignore: Record<string, Record<string, number[]>> = JSON.parse(
    readFileSync(join(WEB, 'tools/style-audit/ignore.json'), 'utf8'),
  )

  it('被豁免的规则都有 lines 方法 (机制一致性)', () => {
    const noLines = Object.keys(ignore).filter((id) => !RULES.find((r) => r.id === id)?.lines)
    expect(noLines).toEqual([])
  })

  it('每条豁免行仍在该规则的原始命中里 (僵尸条目即红)', () => {
    const stale: string[] = []
    for (const [ruleId, files] of Object.entries(ignore)) {
      const rule = RULES.find((r) => r.id === ruleId)
      if (!rule?.lines) continue
      for (const [file, lines] of Object.entries(files)) {
        const raw = rule.lines(readFileSync(join(WEB, file), 'utf8'))
        const dead = lines.filter((ln) => !raw.includes(ln))
        if (dead.length) stale.push(`${ruleId} ${file}: 行 ${dead.join(',')} 不在原始命中 ${JSON.stringify(raw)}`)
      }
    }
    expect(stale).toEqual([])
  })
})
