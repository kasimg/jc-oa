import { describe, expect, it } from 'vitest'
import { existsSync, readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'

// 红线总纲 E5 守卫 (2026-11-06 拍板「页面不出现提示信息」; 2026-11-11 存量清零后升全禁):
// 读源码文本断言, 零依赖。禁「教用户去哪操作」的指引词面 (请先/先到/点右上「X」/请联系… 族),
// 空态与警示的事实陈述不算 (G 章「显式空态」口径不变); toast 与行内错误反馈是写反馈通道,
// 不在本条范围。扫描面 = .vue <template> 渲染文案 (取根块剥 HTML 注释; script 不扫)。
// 全禁: 存量已清零 (BASELINE 空对象钉着孤儿自检), 任何新茬即红, 例外走评审改词表
// (拦「教人操作」, 不拦「陈述事实」)。

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码, readFileSync ENOENT)

const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const listFiles = (dir: string, ext: string): string[] => {
  const full = join(WEB, dir)
  return readdirSync(full, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? listFiles(`${dir}/${e.name}`, ext) : (e.name.endsWith(ext) ? [`${dir}/${e.name}`] : []),
  )
}

/** 根 <template> 块 (首尾 bare 标签夹取, 嵌套 <template #slot> 带属性不会误当根), 剥 HTML 注释 */
function templateOf(src: string): string {
  const a = src.indexOf('<template>')
  const b = src.lastIndexOf('</template>')
  if (a < 0 || b < 0) return ''
  return src.slice(a, b).replace(/<!--[\s\S]*?-->/g, '')
}

// 指引词面 (原生 lookbehind, Node/V8 直跑):
// · 请+动词(先/前往/到/进入/在/点/联系/去) —— 「请选择/请输入/请重试」类反馈与占位不在动词表
// · 到「/去「/在「/点(右上角…)?「 —— 指路别处或指认页面部位
// · (点|在|从|先用)+方位词; 可在…页/页签/抽屉; 联系管理员族; 先+动作; 「A → B」导航面包屑
const GUIDE_RE = /请(先|前往|到|进入|在|点|联系|去)|(?<![转回送收推进])到「|去「|(?<![不停留处])在「|(?<![地节站起终要网盘])点击?(右上角?|左侧|左边|右侧|右边|上方|下方)?「|(点击?|先用|在|从)(右上角?|左侧|左边|右侧|右边|上方|下方|上面|下面)|可(以)?在[^，。；\s]{0,12}(页|页签|详情|抽屉|里|中|上面|左边)|联系(管理员|管理端|HR|商务|人事|财务)|先(选|勾选|到|去|在|用)|「[^」]*→[^」]*」/

const hitsOf = (rel: string): string[] => {
  if (!existsSync(join(WEB, rel))) return []
  return templateOf(read(rel)).split('\n').filter((l) => GUIDE_RE.test(l))
}

// 2026-11-06 刀登记 123 行 / 89 文件, 只减不增; 2026-11-11 存量清理刀逐文件清零, 基线收空 ——
// 此后全禁: 新茬即红, 例外走评审改词表 (拦「教人操作」, 不拦「陈述事实」)
const BASELINE: Record<string, number> = {}

describe('E5 · 页面禁指引/提示文案 (template 渲染面, 存量清零后全禁)', () => {
  it('template 指引词面零命中 (全禁, 新茬即红)', () => {
    const bad: string[] = []
    for (const f of listFiles('src', '.vue')) {
      const n = hitsOf(f).length
      if (n > 0) bad.push(`${f} ${n} 处`)
    }
    expect(bad, `页面禁指引/提示文案 (红线总纲 E5 全禁): 改成事实陈述, 或评审后改词表 (review 可见):\n${bad.join('\n')}`).toEqual([])
  })

  it('基线保持空 — 评审例外条目清干净即删 (存量清零后不回填)', () => {
    const orphans = Object.keys(BASELINE).filter((f) => hitsOf(f).length === 0)
    expect(orphans, `基线已收零 (全禁), 例外走评审改词表而非回填基线; 清干净的条目即删:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('E5 · 脚本侧提示常量命名闸 (渲染进页面的 hint/guide 常量, 全禁)', () => {
  // script 里的提示文案常量静态扫不到词面, 按「名字以 Hint/Guide 收尾」钉: 新增即红。
  // 存量 8 个已随 2026-11-11 清理刀收编 (内容改事实陈述/更名, 名字不再撞闸), 基线收零;
  // 仅剩 2 个后端数据透传局部经审查放行 (ApprovalCustomCtrlFields 的 m?.hint /
  // PayrollMonthlyPanel 的 row?.hints —— 非硬编码提示文案, 字段名不归本条管)。
  const NAMED_BASELINE = [
    'src/components/ApprovalCustomCtrlFields.vue:hint',
    'src/components/PayrollMonthlyPanel.vue:statHints',
  ]

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    const re = /(?:const|let)\s+([A-Za-z_$][A-Za-z0-9_$]*)/g
    for (const f of listFiles('src', '.ts').concat(listFiles('src', '.vue'))) {
      for (const m of read(f).matchAll(re)) {
        if (/(?:HINTS?|GUIDES?|Hints?|Guides?|hints?|guides?)$/.test(m[1])) got.set(`${f}:${m[1]}`, m[1])
      }
    }
    return got
  }

  it('提示常量命名全禁 — 非放行项零命中', () => {
    const got = actual()
    const bad = [...got.keys()].filter((k) => !NAMED_BASELINE.includes(k))
    expect(bad, `页面提示常量 (*Hint/*Guide 收尾) 全禁 (红线总纲 E5): 内容改事实陈述并更名, 透传局部走评审点名:\n${bad.join('\n')}`).toEqual([])
  })

  it('命名基线无孤儿 — 放行项不存在即删条目', () => {
    const got = actual()
    const orphans = NAMED_BASELINE.filter((k) => !got.has(k))
    expect(orphans, `命名基线里的放行项已不存在, 删条目:\n${orphans.join('\n')}`).toEqual([])
  })
})
