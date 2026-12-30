// 弹层关闭契约钉 (2026-11-12, 计划档 docs/任务计划-弹层关闭契约钉-2026-11-12.md)
// 来由: PayrollSiPanel 5 抽屉 × 关不上 —— 不是单点 bug, 是「关闭接线靠消费方自觉, 漏一个成死钮」这一类结构漏绑。
// 刀A 已把壳层根治 (Drawer × 先写 model 再 emit), 这里钉住剩下唯一还能产生死钮的入口: 消费点漏接 + 绕过共享壳自绘。
// 手法同 arch-guard / drawer-consumer: 读源码文本断言, 零依赖零挂载。存量实测零违规, 故零豁免基线 —— 新增即红。
import { readdirSync, readFileSync, statSync } from 'node:fs'
import { join, relative, sep } from 'node:path'
import { describe, expect, it } from 'vitest'

// vitest 运行目录 = web/ (jsdom 环境 import.meta.url 非 file://, 不能用 URL 手法)
const WEB = process.cwd()

function collectVue(dir: string): string[] {
  const out: string[] = []
  for (const name of readdirSync(dir)) {
    const p = join(dir, name)
    if (statSync(p).isDirectory()) out.push(...collectVue(p))
    else if (name.endsWith('.vue')) out.push(p)
  }
  return out
}

// 相对路径归一 POSIX 分隔符 (2026-12-16 Windows 兼容修: 原 replace(`${WEB}/`) 剥不掉
// 反斜杠前缀 → 共享壳自身被误判违例; relative+sep 归一两平台同形)
const FILES = collectVue(join(WEB, 'src')).map((p) => ({ path: relative(WEB, p).split(sep).join('/'), src: readFileSync(p, 'utf8') }))

/** 取组件开标签 (属性值里的 > 不算收口; 自闭合也算一个用点) */
function openTags(src: string, name: string): { line: number, tag: string }[] {
  const out: { line: number, tag: string }[] = []
  const re = new RegExp(`<${name}(?=[\\s>/])`, 'g')
  for (const m of src.matchAll(re)) {
    let i = m.index + m[0].length
    let quote: string | null = null
    for (; i < src.length; i += 1) {
      const ch = src[i]
      if (quote) {
        if (ch === quote) quote = null
      } else if (ch === '"' || ch === "'") {
        quote = ch
      } else if (ch === '>') {
        break
      }
    }
    out.push({ line: (src.slice(0, m.index).match(/\n/g)?.length ?? 0) + 1, tag: src.slice(m.index, i + 1) })
  }
  return out
}

/** 裸属性名 (不吃 :x / @x 前缀) */
function hasAttr(tag: string, name: string): boolean {
  return new RegExp(`(^|\\s)${name}\\s*=`).test(tag)
}

function attrText(tag: string, name: string): string | null {
  const m = new RegExp(`(^|\\s)${name}\\s*=\\s*"([^"]*)"`).exec(tag)
  return m ? m[2] : null
}

const where = (file: string, line: number): string => `${file}:${line}`

describe('弹层关闭契约 (2026-11-12 PayrollSiPanel 死钮教训)', () => {
  it('① 遮罩唯一性: fixed inset-0 只许在共享壳与命令面板', () => {
    // MenuSearch = 顶栏命令面板 (非弹层, 遮罩不挂点击符合红线 F1), 放行
    const ALLOWED = new Set(['src/components/Drawer.vue', 'src/components/ConfirmBox.vue', 'src/components/MenuSearch.vue'])
    const hits = FILES.filter((f) => /fixed\s+inset-0/.test(f.src)).map((f) => f.path)
    expect(hits.filter((p) => !ALLOWED.has(p))).toEqual([])
  })

  it('② 弹层组件必过共享壳: *Modal/*Drawer/*ConfirmBox 内部要有 <Drawer、<SettleWideModal 或 <ConfirmBox', () => {
    const SHELLS = new Set(['src/components/Drawer.vue', 'src/components/ConfirmBox.vue'])
    const popups = FILES.filter((f) => /(Modal|Drawer|ConfirmBox)\.vue$/.test(f.path) && !SHELLS.has(f.path))
    expect(popups.length, '弹层组件枚举为空 = 解析器坏了, 不是全绿').toBeGreaterThan(100)
    const bare = popups
      .filter((f) => openTags(f.src, 'Drawer').length === 0 && openTags(f.src, 'SettleWideModal').length === 0 && openTags(f.src, 'ConfirmBox').length === 0)
      .map((f) => f.path)
    expect(bare).toEqual([])
  })

  it('③ Drawer / SettleWideModal 用点必有关闭接线 (@close 或 v-model:open)', () => {
    const sites = FILES.flatMap((f) => [
      ...openTags(f.src, 'Drawer').map((t) => ({ ...t, path: f.path })),
      ...openTags(f.src, 'SettleWideModal').map((t) => ({ ...t, path: f.path })),
    ])
    expect(sites.length, 'Drawer 用点枚举为空 = 解析器坏了, 不是全绿').toBeGreaterThan(100)
    const dead = sites
      .filter((s) => !hasAttr(s.tag, '@close') && !hasAttr(s.tag, 'v-model:open'))
      .map((s) => where(s.path, s.line))
    expect(dead).toEqual([])
  })

  it('④ ConfirmBox 用点必有 @ok, 且取消钮在场时必有 @close', () => {
    const sites = FILES.flatMap((f) => openTags(f.src, 'ConfirmBox').map((t) => ({ ...t, path: f.path })))
    expect(sites.length, 'ConfirmBox 用点枚举为空 = 解析器坏了, 不是全绿').toBeGreaterThan(50)
    const bad: string[] = []
    for (const s of sites) {
      if (!hasAttr(s.tag, '@ok')) bad.push(`${where(s.path, s.line)} 缺 @ok (确认钮点了没反应)`)
      // cancel-text 不写 = 默认「再想想」非空; 显式空串 = 单钮纯提示形态, 无取消钮
      const cancel = attrText(s.tag, 'cancel-text')
      if (cancel !== '' && !hasAttr(s.tag, '@close')) bad.push(`${where(s.path, s.line)} 取消钮在场却缺 @close (点了关不掉)`)
    }
    expect(bad).toEqual([])
  })
})
