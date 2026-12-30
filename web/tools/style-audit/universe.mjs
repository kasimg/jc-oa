// 文件宇宙推导 (任务计划-组件判定与样式审计-2026-11-16 §3.4; 判据语义权威档 =
// docs/归档/任务计划-样式全量审计-2026-11-16.md §3.3/§3.4):
// 单源 = router/index.ts IMPLEMENTED + centers.ts CENTER_CHILDREN (容器子页名/容器键)
// + 详情路由字面 import; fs 目录遍历双推互校 —— 新增 .vue 未进宇宙即红
// (tests/style-audit.test.ts ①)。lab 双目录 (views/lab、components/lab) 排除在
// 业务判据射程外 (审计线切片 0 既定); 容器壳页 TabCenter 与公开页 login/entry 不进宇宙。
// 照抄先例: tools/gen-map.mjs 的路由推导 + tests/page-skeleton.test.ts 的 listVue。
import { existsSync, readFileSync, readdirSync, statSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const WEB = resolve(dirname(fileURLToPath(import.meta.url)), '..', '..')
const read = (rel) => readFileSync(join(WEB, rel), 'utf8')

/** 递归列 .vue (相对 web/ 根, 正斜杠路径; 照 page-skeleton.test.ts) */
function listVue(dir) {
  const out = []
  const walk = (d) => {
    for (const name of readdirSync(join(WEB, d))) {
      const rel = `${d}/${name}`
      if (statSync(join(WEB, rel)).isDirectory()) walk(rel)
      else if (name.endsWith('.vue')) out.push(rel)
    }
  }
  walk(dir)
  return out.sort()
}

/** 路由表三源解析: IMPLEMENTED 集合 / CENTER_CHILDREN 子页名与容器键 / 详情路由文件 */
function parseRouter() {
  const routerText = read('src/router/index.ts')
  const implBlock = routerText.match(/const IMPLEMENTED = new Set\(\[([^\]]*)\]\)/)
  const implemented = [...(implBlock?.[1] ?? '').matchAll(/'([^']+)'/g)].map((m) => m[1])
  const centersText = read('src/router/centers.ts')
  const childBlock = centersText.slice(
    centersText.indexOf('export const CENTER_CHILDREN'),
    centersText.indexOf('export const CENTER_META'),
  )
  // name 键只抓子路由名 (suffix/title 不含 name 词形; CENTER_TABS 在块外)
  const childNames = [...childBlock.matchAll(/name:\s*'([^']+)'/g)].map((m) => m[1])
  const containerKeys = [...childBlock.matchAll(/^  (\w+): \[$/gm)].map((m) => m[1])
  // 详情路由: path 带 :参数 + 字面 import('@/views/…') (gen-map 同款 regex, 放开 index.vue 限定以收 base/detail.vue)
  const detailFiles = [...routerText.matchAll(
    /\{\s*path:\s*'([^']*:\w+[^']*)',\s*name:\s*'([^']+)',\s*component:\s*\(\)\s*=>\s*import\('@\/views\/([^']+)'\)/g,
  )].map((m) => `src/views/${m[3]}`)
  return { implemented, childNames, containerKeys, detailFiles }
}

/**
 * 构建审计宇宙。
 * - routePageFiles: 路由可达页面文件 (IMPLEMENTED ∪ 容器子页名 − 纯容器键/lab + 详情路由)
 * - skeletonPages: 页骨架判据射程 (再减容器子页 —— 页头归 TabCenter 壳, page-skeleton R1 同口径)
 * - files: 全宇宙 = views+components+layouts+portal 的 .vue (lab 双目录排除)
 */
export function buildUniverse() {
  const { implemented, childNames, containerKeys, detailFiles } = parseRouter()
  const childSet = new Set(childNames)
  const names = [...new Set([...implemented, ...childNames])]
    .filter((n) => n !== 'lab') // lab 工具页排除
    .filter((n) => !(!childSet.has(n) && containerKeys.includes(n))) // 纯容器键 (stats) 壳无页面文件
  // 同构页别名 (V333 保密区薪酬管理复用薪酬管理页组件, 路由 props 传 zone; 无独立 views 目录)
  const VIEW_ALIAS = { 'payroll-confidential': 'payroll' }
  const routePageFiles = [...new Set([...names.map((n) => `src/views/${VIEW_ALIAS[n] ?? n}/index.vue`), ...detailFiles])].sort()
  const skeletonPages = routePageFiles.filter((f) => !childSet.has(f.split('/')[2] ?? ''))

  const viewFiles = listVue('src/views').filter((f) => !f.startsWith('src/views/lab/'))
  const componentFiles = listVue('src/components').filter((f) => !f.startsWith('src/components/lab/'))
  const layoutFiles = listVue('src/layouts')
  const portalFiles = listVue('portal/src')
  const files = [...viewFiles, ...componentFiles, ...layoutFiles, ...portalFiles]
  const counts = {
    routerPages: routePageFiles.length,
    viewFiles: viewFiles.length,
    componentFiles: componentFiles.length,
    layoutsFiles: layoutFiles.length,
    portalFiles: portalFiles.length,
    total: files.length,
  }
  return { routePageFiles, skeletonPages, viewFiles, componentFiles, layoutFiles, portalFiles, files, counts }
}

/** 双推互校: 路由表推导 vs 目录遍历; 返回问题清单 (空 = 咬合) */
export function crossCheck(u) {
  const problems = []
  // 推导 → fs: 路由页文件必须真实存在 (IMPLEMENTED 登记了幽灵页即红)
  for (const f of u.routePageFiles) {
    if (!existsSync(join(WEB, f))) problems.push(`路由页推导缺文件: ${f} (IMPLEMENTED/详情路由登记与 views 目录不符)`)
  }
  // fs → 推导: views 顶层目录 (排除 lab/login/entry/center) 必须都在路由推导内
  // —— 新增 views/<dir>/index.vue 不登记路由 = 逃逸宇宙即红
  const routedDirs = new Set(u.routePageFiles.map((f) => f.split('/')[2]))
  const EXEMPT_DIRS = new Set(['lab', 'login', 'entry', 'center'])
  const fsDirs = new Set(u.viewFiles.filter((f) => f.split('/').length === 4).map((f) => f.split('/')[2]))
  for (const d of fsDirs) {
    if (!EXEMPT_DIRS.has(d) && !routedDirs.has(d)) problems.push(`views/${d} 不在路由推导内 (新页须登记 router IMPLEMENTED 或详情路由)`)
  }
  return problems
}

/** 打印三数 (路由页 / views 文件 / 全量) */
export function printSummary(u) {
  const c = u.counts
  console.log(`宇宙三数: 路由页 ${c.routerPages} / views 文件 ${c.viewFiles} / 全量 ${c.total}`)
  console.log(`  (components ${c.componentFiles} + layouts ${c.layoutsFiles} + portal ${c.portalFiles}; lab 双目录已排除)`)
}

if (process.argv[1] && process.argv[1].endsWith('universe.mjs')) {
  const u = buildUniverse()
  printSummary(u)
  const problems = crossCheck(u)
  if (problems.length) {
    console.error(problems.join('\n'))
    process.exit(1)
  }
  console.log('互校咬合: 路由推导 == fs 实数')
}
