import { describe, expect, it } from 'vitest'
import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'

// MultiSelect 宽度守卫 (2026-11-18 宽度回归修复): MultiSelect 壳宽缺省 160px (样式统一刀2),
// 消费方 class 带 w-*/iw-* 宽度类才让位 —— 弹窗/抽屉表单里的调用点必须显式给宽度类,
// 否则窄壳 chip 塌陷。口径与组件 hasWidthClass 同源: 静态 class 拆词后至少一词以 w-/iw- 开头
// (min-w-0 整词不以 w- 开头, 不算); 本仓全是静态 class, 无 class 或无宽度词即红。

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码, readFileSync ENOENT)

const listFiles = (dir: string, ext: string): string[] => {
  const full = join(WEB, dir)
  return readdirSync(full, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? listFiles(`${dir}/${e.name}`, ext) : (e.name.endsWith(ext) ? [`${dir}/${e.name}`] : []),
  )
}

/** 一份 .vue 源码里的 <MultiSelect …/> 标签清单 [行号, 标签文本] (本仓该标签全自闭合) */
function multiSelectTags(src: string): { line: number; tag: string }[] {
  const out: { line: number; tag: string }[] = []
  for (const m of src.matchAll(/<MultiSelect\b[\s\S]*?\/>/g)) {
    const line = src.slice(0, m.index ?? 0).split('\n').length
    out.push({ line, tag: m[0] })
  }
  return out
}

/** 标签静态 class 是否带宽度词 (\sclass= 不吃 :class 绑定; 与组件 hasWidthClass 同口径) */
const hasWidthWord = (tag: string): boolean => {
  const cls = tag.match(/\sclass="([^"]*)"/)
  if (!cls) return false
  return (cls[1] ?? '').split(/\s+/).some((c) => c.startsWith('w-') || c.startsWith('iw-'))
}

describe('MultiSelect 调用点必须带宽度类 (壳宽缺省 160px, 无 w-*/iw-* 让位即窄壳塌陷)', () => {
  // 白名单按文件路径豁免, 只减不增:
  const WHITELIST = new Set([
    'src/components/lab/LabSelects.vue', // 演示页 (lab 样张, 刻意展示缺省壳宽形态)
  ])

  const scanAll = (): Map<string, { line: number; tag: string }[]> => {
    const out = new Map<string, { line: number; tag: string }[]>()
    for (const f of listFiles('src', '.vue')) {
      const tags = multiSelectTags(readFileSync(join(WEB, f), 'utf8'))
      if (tags.length) out.set(f, tags)
    }
    return out
  }

  it('白名单外每个 <MultiSelect 静态 class 至少一词以 w-/iw- 开头 (表单全宽补 class="w-full")', () => {
    const bad: string[] = []
    for (const [f, tags] of scanAll()) {
      if (WHITELIST.has(f)) continue
      for (const t of tags) if (!hasWidthWord(t.tag)) bad.push(`${f}:${t.line}`)
    }
    expect(bad, `以下 MultiSelect 调用点缺宽度类, 被缺省 160px 窄壳压塌 —— 补 class="w-full" 或按布局给 w-*/iw-*:\n${bad.join('\n')}`).toEqual([])
  })

  it('白名单无孤儿 —— 文件已无违规调用点即删条目 (只减不增)', () => {
    const got = scanAll()
    const orphans = [...WHITELIST].filter((f) => {
      const tags = got.get(f)
      return !tags || tags.every((t) => hasWidthWord(t.tag))
    })
    expect(orphans, `白名单条目已无违规调用点 (或文件不存在), 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})
