/**
 * 生成 docs/MAP.md —— 「功能 → 文件」的索引。
 *
 * 为什么机器生成而不手写（照 SRC/tools/gen-map.mjs 的纪律）：手写的地图第一天准，
 * 第二周开始骗人，而一份骗人的地图比没有地图更糟 —— 它会让人跳过搜索直接改错文件。
 * 所以它从代码里长出来，并有一条断言（tests/map.test.ts）盯着它：
 * 改了路由、页面或 data 引用却没重新生成，测试先红。
 *
 * 本仓的链条（与 SRC 同构，载体换成 data 层）：
 *   src/menus.ts 的中文标题（侧边栏那个词）+ 路由 path
 *     → 实页组件 src/views/<name>/index.vue（IMPLEMENTED 决定实页/占位）
 *     → 页面（及其一层子组件 @/components/*.vue）import 的 @/data/*
 *     → 哪个 tests/*.test.ts import 了这个 data 模块（断言在哪）
 */
import { readFileSync, writeFileSync, readdirSync, existsSync } from 'node:fs'
import { join, dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const read = (rel) => readFileSync(join(ROOT, rel), 'utf8')

/* 一个 .vue / .ts 源码里引到的 @/data/<mod> 模块名集合 (杂项修复刀起 data 允许子目录, 如 filters/payroll) */
const dataRefs = (text) => [...text.matchAll(/@\/data\/([\w.-]+(?:\/[\w.-]+)*)/g)].map((m) => m[1])

/* 一个视图引到的共享组件文件（相对 src 的路径），用于向下递归一层 */
const childComponents = (text) =>
  [...text.matchAll(/@\/components\/([\w.-]+\.vue)/g)].map((m) => m[1])

export function build() {
  /* ── 1. 菜单树：分组标题 + item(名称, 中文标题, 图标, 路径?)，按文档顺序 ──
     两条分组标记：MENU_GROUPS 的 `title: '组名', items:` 与 HIDDEN_PAGES 的 `group: '组名'`
     （不进侧边栏的实页自带组名，不然它会挂着上一个组的名字出稿）。 */
  const menusText = read('src/menus.ts')
  const menuItems = []
  let group = ''
  for (const m of menusText.matchAll(
    /title:\s*'([^']+)'\s*,\s*items:|group:\s*'([^']+)'|item\(\s*'([^']+)'\s*,\s*'([^']+)'\s*,\s*[A-Za-z0-9_]+\s*(?:,\s*'([^']+)')?\s*\)/g,
  )) {
    if (m[1] !== undefined || m[2] !== undefined) {
      group = m[1] ?? m[2] ?? ''
      continue
    }
    const name = m[3]
    menuItems.push({ group, name, title: m[4], path: m[5] || `/${name}`, detail: false })
  }

  /* ── 2. 路由：IMPLEMENTED 集合 + 非菜单的详情子路由（path 带 :参数） ── */
  const routerText = read('src/router/index.ts')
  const implBlock = routerText.match(/const IMPLEMENTED = new Set\(\[([^\]]*)\]\)/)
  const implemented = new Set(
    (implBlock ? [...implBlock[1].matchAll(/'([^']+)'/g)].map((m) => m[1]) : []),
  )
  // 列表菜单名 → 分组，供详情页归组（supplier 详情挂在 suppliers 列表的组下）
  const groupByName = new Map(menuItems.map((i) => [i.name, i.group]))
  const detailItems = []
  for (const m of routerText.matchAll(
    /\{\s*path:\s*'([^']*:\w+)',\s*name:\s*'([^']+)',\s*component:\s*\(\)\s*=>\s*import\('@\/views\/([^/]+)\/index\.vue'\),\s*meta:\s*\{\s*title:\s*'([^']+)'/g,
  )) {
    const [, path, , dir, title] = m
    detailItems.push({
      group: groupByName.get(`${dir}s`) ?? '—',
      name: dir,
      title,
      path,
      detail: true,
    })
  }

  /* ── 3. 页面（含一层子组件）→ data 模块 ── */
  // 同构页别名 (V333 保密区薪酬管理复用薪酬管理页组件, 路由 props 传 zone)
  const VIEW_ALIAS = { 'payroll-confidential': 'payroll' }
  const dataOfView = (dir) => {
    const viewDir = VIEW_ALIAS[dir] ?? dir
    const main = `src/views/${viewDir}/index.vue`
    const set = new Set()
    let text
    try {
      text = read(main)
    } catch {
      return { missing: true, modules: [] }
    }
    for (const d of dataRefs(text)) set.add(d)
    // 递归一层子组件：视图常把 data 读取藏在 @/components/*.vue 里，只扫主页会安静漏一半
    for (const c of childComponents(text)) {
      const cp = `src/components/${c}`
      if (existsSync(join(ROOT, cp))) for (const d of dataRefs(read(cp))) set.add(d)
    }
    return { missing: false, modules: [...set].sort() }
  }

  /* ── 4. data 模块 → 覆盖它的测试文件 ── */
  const testDir = 'tests'
  const data2test = {}
  for (const f of readdirSync(join(ROOT, testDir)).filter((x) => x.endsWith('.test.ts'))) {
    for (const d of dataRefs(read(join(testDir, f)))) (data2test[d] ||= new Set()).add(f)
  }

  /* ── 5. 逐行组装 ── */
  const esc = (s) => (s || '').replace(/\|/g, '\\|')
  const rows = []
  for (const it of [...menuItems, ...detailItems]) {
    if (!it.detail && !implemented.has(it.name)) {
      rows.push({ ...it, page: '', modules: [], tests: [], placeholder: true })
      continue
    }
    const { modules } = dataOfView(it.name)
    const tests = [...new Set(modules.flatMap((d) => [...(data2test[d] || [])]))].sort()
    // 页签容器 (personnelrel/stats): 实页组件是 center/TabCenter (路由级子页在 CENTER_CHILDREN)
    // existsSync 锚 ROOT 绝对路径 (2026-11-11): 裸相对路径依赖 cwd=web/, 从仓根跑会整批误判占位落错版 MAP.md
    const viewDir = VIEW_ALIAS[it.name] ?? it.name
    const page = implemented.has(it.name) && existsSync(join(ROOT, `src/views/${viewDir}/index.vue`))
      ? `src/views/${viewDir}/index.vue`
      : 'src/views/center/TabCenter.vue'
    rows.push({ ...it, page, modules, tests, placeholder: false })
  }

  /* ── 5b. 供应商门户 (portal/src, 拷问 Q22: harness 门禁全含 portal, 地图不许缺半张) ──
     portal 路由自带中文 meta.title, 全实页无占位; 页面文件列存 web/ 相对全路径。 */
  const portalText = read('portal/src/router.ts')
  const portalRows = []
  for (const m of portalText.matchAll(
    /\{\s*path:\s*'([^']*)',\s*(?:name:\s*'[^']*',\s*)?component:\s*\(\)\s*=>\s*import\('\.\/views\/([\w-]+\/[\w-]+)\.vue'\),\s*meta:\s*\{\s*title:\s*'([^']+)'/g,
  )) {
    const [, path, file, title] = m
    let text
    try {
      text = read(`portal/src/views/${file}.vue`)
    } catch {
      continue
    }
    const modules = [...new Set(dataRefs(text))].sort()
    const tests = [...new Set(modules.flatMap((d) => [...(data2test[d] || [])]))].sort()
    portalRows.push({
      group: '供应商门户',
      title,
      // login/invite 是顶层路由（path 带前导 /，不在 /portal 下），其余 children 拼 /portal 前缀
      path: path.startsWith('/') ? path : `/portal${path ? `/${path}` : ''}`,
      page: `portal/src/views/${file}.vue`,
      modules,
      tests,
      placeholder: false,
    })
  }
  rows.push(...portalRows)

  /* ── 6. 出稿 ── */
  let out = `# MAP —— 功能在哪个文件

> **这份文件由 \`node tools/gen-map.mjs\` 从代码生成，不要手改。**
> 改了路由、页面或 \`@/data\` 引用之后重新跑一次；\`tests/map.test.ts\`
> 会盯着它，忘了重新生成测试就红。
>
> **怎么用**：在下表按功能的中文名（侧边栏上那个词）搜一次，拿到页面文件和数据模块，
> 直接读那两个 —— 不要全局扫。数据模块（\`src/data/\`）放形状与读写，口径规则在 \`src/biz/\`。
> 「改这个模块会炸哪些测试」到第二张表按模块名查（第一张的覆盖测试列只给计数，防一行 60 名没法用）。

## 功能索引

| 功能 | 分组 | 路由 | 页面文件 | 数据模块（src/data/） | 覆盖测试 |
| --- | --- | --- | --- | --- | --- |
`
  for (const r of rows) {
    const page = r.placeholder ? '—（占位）' : `\`${r.page}\``
    out += `| ${esc(r.title)} | ${esc(r.group)} | \`${r.path}\` | ${page} | ${
      r.modules.length ? r.modules.map((d) => `\`${d}.ts\``).join(' ') : '—'
    } | ${r.tests.length ? `${r.tests.length} 个（查下表）` : '—'} |\n`
  }

  out += `
## 数据模块 → 直接覆盖测试

> 「改这个数据模块会炸哪些测试」按模块直查（只列 import 它的测试，传递依赖不计）。

| 数据模块 | 直接覆盖测试 |
| --- | --- |
`
  for (const d of Object.keys(data2test).sort()) {
    const ts = [...data2test[d]].sort()
    out += `| \`${d}.ts\` | ${ts.map((t) => `\`${t}\``).join(' ')} |\n`
  }

  out += `
## 约定

- 菜单/路由唯一真相是 \`src/menus.ts\`；实页 vs 占位由 \`src/router/index.ts\` 的 \`IMPLEMENTED\` 集合决定。
  新页面三步：建 \`src/views/<name>/index.vue\` → 加进 \`IMPLEMENTED\` → 路由自动生成。
- 供应商门户行来自 \`portal/src/router.ts\` 的 \`meta.title\`（分组「供应商门户」，页面列是 portal/ 下全路径）。
- 页面数据放 \`src/data/*.ts\`（形状 + 读写）；口径与状态机规则放 \`src/biz/*.ts\`（纯函数, 数据由调用方传进来）——改规则先改 biz + 断言，再接界面。
- 设计令牌在 \`src/assets/main.css\` 的 \`@theme\`（原 \`docs/shots/ref-*.png\` 验收基准图已随 2026-10-22 退役刀删除）。
`
  return { out, rows }
}

/* 直接 node 跑才落盘；被测试 import 时只算不写 */
if (process.argv[1] && process.argv[1].endsWith('gen-map.mjs')) {
  const { out, rows } = build()
  writeFileSync(join(ROOT, 'docs/MAP.md'), out)
  const real = rows.filter((r) => !r.placeholder).length
  console.log(`docs/MAP.md: ${rows.length} 条（实页 ${real} / 占位 ${rows.length - real}）→ ${out.split('\n').length} 行`)
}
