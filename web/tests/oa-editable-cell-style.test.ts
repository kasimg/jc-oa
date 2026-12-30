// 薪资档案人员筛选刀 (2026-11-29) · 去数字格浏览器微调钮的源码断言 (方案 §2.3):
// ① 样式段含去微调钮规则 (webkit 内外钮隐藏 + appearance: textfield);
// ② 行为未动 —— 输入框仍挂 @keydown (上下键走浏览器原生) 与数字 type 分支 (防顺手改行为)。
// 读源文本断言先例: web/tests/style-unify-d5.test.ts
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const WEB_ROOT = fileURLToPath(new URL('..', import.meta.url))
const SRC = readFileSync(join(WEB_ROOT, 'src/components/OaEditableCell.vue'), 'utf8')

describe('OaEditableCell 数字格去浏览器微调钮 (样式钉)', () => {
  it('样式段含去微调钮规则 (webkit 内外钮 + appearance: textfield)', () => {
    expect(SRC).toContain('::-webkit-inner-spin-button')
    expect(SRC).toContain('::-webkit-outer-spin-button')
    expect(SRC).toContain('appearance: textfield')
    expect(SRC).toContain(".oa-ecell-inp[type='number']")
  })

  it('行为未动: 输入框仍挂 @keydown 与数字 type 分支', () => {
    expect(SRC).toContain('@keydown="onKeydown"')
    expect(SRC).toContain("type === 'number' ? 'number' : 'text'")
  })
})