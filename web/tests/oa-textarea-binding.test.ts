// D3 守卫 (2026-11-26 审批流v2缺陷修复): OaTextarea 的 model 是 `defineModel<string>`,
// 旧 `:value + @input` 绑定把真实键入清空 —— value 不是声明 prop, 透传成 DOM attr 与内层
// v-model 打架, 键入后回渲染被 model 空串覆盖。正解 = `v-model` 或 `:model-value` +
// `@update:model-value`; 零豁免清单 (v-model 形态的 `@input` 属附加副作用, 写路径已收口, 计划§四不动)。
// 源码扫描形态照 arch-guard.test.ts:10-21 (fileURLToPath + readdirSync/readFileSync), 零依赖。
import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码)

function listVue(dir: string): string[] {
  const full = join(WEB, dir)
  return readdirSync(full, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? listVue(`${dir}/${e.name}`) : (e.name.endsWith('.vue') ? [`${dir}/${e.name}`] : []),
  )
}

/** 每个 `<OaTextarea … />` 标签片段 (到最近的 `>` 为止, 跨行) */
const TAG_RE = /<OaTextarea\b[^>]*>/g
/** `:model-value=` / `v-model:value=` 的 `value` 前有词符, 负向后行断言挡住误命中 */
const VALUE_RE = /(?<![-\w])(?::value=|v-bind:value=)/
const INPUT_RE = /(?<![-\w])@input=/
const V_MODEL_RE = /(?<![-\w])v-model=/

/** 违规 = 标签内有 `:value`/`v-bind:value` (单向透传), 或有 `@input` 而无 `v-model` (写路径缺失/旧式回写) */
function findViolations(src: string): { line: number; text: string }[] {
  const out: { line: number; text: string }[] = []
  for (const m of src.matchAll(TAG_RE)) {
    const tag = m[0]
    if (VALUE_RE.test(tag) || (INPUT_RE.test(tag) && !V_MODEL_RE.test(tag))) {
      out.push({ line: src.slice(0, m.index).split('\n').length, text: tag.replace(/\s+/g, ' ') })
    }
  }
  return out
}

describe('D3 守卫 · OaTextarea 禁 :value + @input 旧式绑定', () => {
  it('全仓 OaTextarea 标签零旧式绑定', () => {
    const files = listVue('src')
    expect(files.length).toBeGreaterThan(0) // 目录/正则空转即红
    const bad = files.flatMap((f) =>
      findViolations(readFileSync(join(WEB, f), 'utf8')).map((v) => `${f}:${v.line} 旧式绑定 → ${v.text}`),
    )
    expect(bad).toEqual([])
  })

  it('自检: 坏例必命中, 好例零命中', () => {
    const bad = '<template>\n  <OaTextarea\n    :value="form.note"\n    @input="onInput"\n  />\n</template>'
    const badHits = findViolations(bad)
    expect(badHits).toHaveLength(1)
    expect(badHits[0].line).toBe(2) // 行号 = 标签起始行

    const good = '<template>\n  <OaTextarea\n    :model-value="form.note"\n    @update:model-value="onChange"\n  />\n</template>'
    expect(findViolations(good)).toEqual([])

    // v-model 形态 + 附加 @input 副作用 (清错误态): v-model 已收口写路径, 不算旧式绑定
    const vmodel = '<OaTextarea v-model="reqReason" @input="reqErr = \'\'" />'
    expect(findViolations(vmodel)).toEqual([])
  })
})