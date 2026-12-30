// 顶栏装饰钮撤除钉 (2026-11-07 假入口清账同类): 「搜索 ⌘K」/ 书签「数据管理」/「最近访问」三枚
// 骨架期装饰钮全都没有点击事件, 摆在顶栏就是三个点了没反应的按钮 —— 已从 MainLayout 撤除。
// 本钉 = 读源码文本断言 (arch-guard 手法, 零依赖): 词面回潮即红。
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

const src = (): string => readFileSync(join(process.cwd(), 'src/layouts/MainLayout.vue'), 'utf8')

describe('顶栏零装饰钮 (2026-11-07 撤「搜索 ⌘K」/「数据管理」书签/「最近访问」)', () => {
  it('三枚装饰钮词面与图标 import 不回潮; 顶栏余下的 icon-btn 都带点击动作', () => {
    const s = src().replace(/<!--[\s\S]*?-->/g, '').replace(/\/\/[^\n]*/g, '') // 剥 HTML 注释与行注再扫, 免本钉自咬
    expect(s).not.toContain('⌘K')
    expect(s).not.toContain('aria-label="数据管理"')
    expect(s).not.toContain('aria-label="最近访问"')
    expect(s).not.toMatch(/import \{[^}]*\b(Search|Bookmark|Clock)\b[^}]*\} from 'lucide-vue-next'/)
    // 现役 icon-btn (铃铛/退出) 逐一核对仍带 @click
    const iconBtns = [...s.matchAll(/<button[^>]*class="icon-btn[^"]*"[^>]*>/g)].map((m) => m[0])
    expect(iconBtns.length).toBeGreaterThan(0)
    for (const tag of iconBtns) expect(tag, tag).toContain('@click')
  })
})
