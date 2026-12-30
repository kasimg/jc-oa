// 页面骨架一致性守卫 (2026-11-05 骨架刀) — 读源码文本断言, arch-guard 手法。
// 四条结构红线, 源起三件甲方实见的事故: ① 收款/付款页签渲染在标题上方 (全站唯一两页);
// ② projects 容器漏登记壳标题, TabCenter 兜底成「人力资源管理中心」与子页页头叠成双页头;
// ③ 固定资产统计头部一行一个数据 (divide-y 五行)。修过的骨架不许回潮:
//   R1 页签必须在页头下方 (容器壳子页豁免: 页头归 TabCenter);
//   R2 页面标题单源 PageHeader, 手写页头 (page-eyebrow/<h1>) 禁绝;
//   R3 容器注册三表对账 (CENTER_META/CENTER_CHILDREN/CENTER_TABS);
//   R4 统计块禁「一行一个数据」签名 (用 KpiStrip 一行多格)。
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import { CENTER_CHILDREN, CENTER_META, CENTER_TABS } from '@/router/centers'

// 定位 web 根 (照 arch-guard: 相对测试文件, worktree 中文路径也成立)
const WEB_ROOT = fileURLToPath(new URL('..', import.meta.url))

function read(p: string): string {
  return readFileSync(join(WEB_ROOT, p), 'utf8')
}

/** 递归列 .vue (相对 web 根, 正斜杠路径) */
function listVue(dir: string): string[] {
  const out: string[] = []
  const walk = (d: string): void => {
    for (const name of readdirSync(join(WEB_ROOT, d))) {
      const rel = join(d, name).split(/[\\/]/).join('/')
      if (statSync(join(WEB_ROOT, rel)).isDirectory()) walk(rel)
      else if (name.endsWith('.vue')) out.push(rel)
    }
  }
  walk(dir)
  return out
}

/** 容器壳子页名集 (页头归 TabCenter, R1 豁免) */
const CENTER_CHILD_NAMES = new Set(Object.values(CENTER_CHILDREN).flatMap((kids) => kids.map((k) => k.name)))

describe('骨架 R1: 页签必须在页头下方 (2026-11-05 收款/付款修序先例)', () => {
  it('带页签的页面必须先渲染 PageHeader; 无页头且非容器子页即红', () => {
    const bad: string[] = []
    for (const rel of listVue('src/views')) {
      if (!rel.endsWith('index.vue')) continue
      const dirName = rel.split('/')[2]
      const text = read(rel)
      if (!/<(Tabs|PageTabs)[\s>]/.test(text)) continue
      if (CENTER_CHILD_NAMES.has(dirName)) continue // 容器子页: 页头在 TabCenter 壳
      // 页头来源单形: <PageHeader 直挂 (ProjDetailHeader 已退役并入 PageHeader 详情形态, 样式统一刀2)
      const headerAt = Math.min(
        ...['<PageHeader'].map((s) => {
          const i = text.indexOf(s)
          return i === -1 ? Number.MAX_SAFE_INTEGER : i
        }),
      )
      const tabsAt = Math.min(
        ...['<Tabs', '<PageTabs'].map((s) => {
          const i = text.indexOf(s)
          return i === -1 ? Number.MAX_SAFE_INTEGER : i
        }),
      )
      if (headerAt === -1) bad.push(`${rel}: 页签页没有页头 (页头+页签是全站标准骨架)`)
      else if (headerAt > tabsAt) bad.push(`${rel}: 页签渲染在页头上方 (修序先例: views/ar、views/ap 2026-11-05)`)
    }
    expect(bad).toEqual([])
  })
})

describe('骨架 R2: 页面标题单源 PageHeader (2026-11-05 四详情页收编先例)', () => {
  // 豁免 = 页头组件本体; 清单只减不增, 孤儿自检钉住
  const HAND_HEADER_ALLOW = ['src/components/PageHeader.vue']

  it('views/components/layouts 禁手写页头 (page-eyebrow / <h1 只许住 PageHeader)', () => {
    const scan = [...listVue('src/views'), ...listVue('src/components'), ...listVue('src/layouts')]
    const bad = scan
      .filter((rel) => !HAND_HEADER_ALLOW.includes(rel))
      .filter((rel) => {
        const t = read(rel)
        return t.includes('page-eyebrow') || t.includes('<h1')
      })
    expect(bad).toEqual([])
  })

  it('豁免清单孤儿自检: PageHeader.vue 不再含签名即删条目', () => {
    const orphan = HAND_HEADER_ALLOW.filter((rel) => {
      const t = read(rel)
      return !t.includes('page-eyebrow') && !t.includes('<h1')
    })
    expect(orphan).toEqual([])
  })
})

describe('骨架 R3: 容器注册三表对账 (projects 漏 CENTER_META 双页头事故先例)', () => {
  it('CENTER_META 必须恰覆盖全部容器键 (漏登记 = 壳页头兜底文案 + 子页页头双页头)', () => {
    expect(Object.keys(CENTER_META).sort()).toEqual(Object.keys(CENTER_CHILDREN).sort())
  })

  it('CENTER_TABS 与 CENTER_CHILDREN 同键同序 (签行与子路由一一对应)', () => {
    for (const key of Object.keys(CENTER_CHILDREN)) {
      expect(CENTER_TABS[key]?.map((t) => t.name)).toEqual(CENTER_CHILDREN[key]?.map((c) => c.name))
    }
  })
})

describe('骨架 R4: 统计块禁「一行一个数据」(2026-11-05 固定资产 KpiStrip 收编先例)', () => {
  it('禁 card divide-y 统计块签名 (label 左值右一行一个; 多数据一行用 KpiStrip)', () => {
    const scan = [...listVue('src/views'), ...listVue('src/components')]
    const bad = scan.filter((rel) => read(rel).includes('class="card divide-y'))
    expect(bad).toEqual([])
  })
})

describe('骨架 R5: PageHeader 禁 #actions 具名槽 (2026-11-06 基地三页按钮集体隐身事故先例)', () => {
  // PageHeader 动作区从来只有默认槽 (<slot />); <template #actions> 指向不存在的槽,
  // Vue 静默丢弃整块内容 —— 基地管理「新建基地」/基地任务「换负责人」就是这么隐身的。
  // 动作按钮一律落成 PageHeader 直接子元素 (suppliers/index.vue 为范本);
  // ToolRow 等真有 #actions 槽的组件不在本条范围 (只扫 PageHeader 区间)。

  it('全仓 .vue 的 PageHeader 开闭区间内不得出现 #actions', () => {
    const scan = [...listVue('src/views'), ...listVue('src/components'), ...listVue('src/layouts')]
    const bad = scan
      .filter((rel) => hasHeaderActions(read(rel)))
      .map((rel) => `${rel}: PageHeader 动作区只有默认槽, 按钮落直接子元素 (范本 suppliers/index.vue), 删 #actions 壳`)
    expect(bad).toEqual([])
  })

  it('咬合自检: 反例判真 / 自闭合判假 (扫描器活着, 修过的判法不许钝掉)', () => {
    expect(hasHeaderActions('<PageHeader title="Y"><template #actions><button>z</button></template></PageHeader>')).toBe(true)
    expect(hasHeaderActions('<PageHeader title="Y" />')).toBe(false)
    // 自闭合 PageHeader 后文的 ToolRow #actions 是合法槽, 不得误伤
    expect(hasHeaderActions('<PageHeader title="Y" />\n<ToolRow><template #actions><button>z</button></template></ToolRow>')).toBe(false)
  })
})

/** R5 判定: 文本里存在成对 <PageHeader …>…</PageHeader> 且区间内出现 #actions 即真 */
function hasHeaderActions(text: string): boolean {
  let at = text.indexOf('<PageHeader')
  while (at !== -1) {
    const end = openTagEnd(text, at)
    if (end === -1) return false
    if (text[end - 1] === '/') {
      at = text.indexOf('<PageHeader', end) // 自闭合: 无子内容, 无区间可言
      continue
    }
    const close = text.indexOf('</PageHeader>', end)
    if (close === -1) return false
    if (text.slice(end + 1, close).includes('#actions')) return true
    at = text.indexOf('<PageHeader', close)
  }
  return false
}

/** open 标签尾 '>' 下标; 属性值引号内的 '>' 不计入 (R5 扫描口径, 防 title="A>B" 断错) */
function openTagEnd(text: string, start: number): number {
  let quote: string | null = null
  for (let i = start; i < text.length; i++) {
    const ch = text[i]
    if (quote) {
      if (ch === quote) quote = null
    } else if (ch === '"' || ch === '\'' || ch === '`') {
      quote = ch
    } else if (ch === '>') {
      return i
    }
  }
  return -1
}

describe('骨架 R6: 中心子页自绘骨架 (2026-11-17 TabCenter 退役迁移守卫)', () => {
  // 中心壳 TabCenter 退役后 26 个子页自绘: 签条 = CenterTabs, 标题 = PageHeader。
  // 只画签条不带页头 = 切签后页面没有标题 (2026-11-05 双页头事故的反面: 这次是零页头)。

  it('含 <CenterTabs 的 src/views/**/index.vue 必须同时含 <PageHeader (迁移正确性)', () => {
    const bad = listVue('src/views')
      .filter((rel) => rel.endsWith('index.vue'))
      .filter((rel) => needsHeaderWithCenterTabs(read(rel)))
      .map((rel) => `${rel}: 用了 CenterTabs 却没自绘 PageHeader (中心壳退役后页头归子页)`)
    expect(bad).toEqual([])
  })

  it('咬合自检: 只有 CenterTabs 判真 / 两者齐备判假 (扫描器活着)', () => {
    expect(needsHeaderWithCenterTabs('<CenterTabs center="org" />')).toBe(true)
    expect(needsHeaderWithCenterTabs('<PageHeader title="组织架构" />\n<CenterTabs center="org" />')).toBe(false)
    expect(needsHeaderWithCenterTabs('<PageHeader title="X" />')).toBe(false)
  })
})

/** R6 判定: 文本含 <CenterTabs 且不含 <PageHeader 即真 (缺页头) */
function needsHeaderWithCenterTabs(text: string): boolean {
  return text.includes('<CenterTabs') && !text.includes('<PageHeader')
}
