import { describe, expect, it } from 'vitest'
import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join, posix } from 'node:path'
import { BILL_STATES } from '@/biz/settle'
import { BILL_KEYS } from '@/biz/state-texts.gen'

// 红线总纲 A 章守卫 (拷问 Q5/Q12/Q17 定稿): 读源码文本断言, ArchUnit 的前端对应物, 零依赖。
// 豁免清单**只减不增** (web/AGENTS.md G2); 每张清单带孤儿自检 —— 豁免指向的 import/定义
// 消失后该条变孤儿即红, 提示顺手把豁免项删掉 (清单只减不增的机器半边)。

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码, readFileSync ENOENT)

const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const listFiles = (dir: string, ext: string): string[] => {
  const full = join(WEB, dir)
  return readdirSync(full, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? listFiles(`${dir}/${e.name}`, ext) : (e.name.endsWith(ext) ? [`${dir}/${e.name}`] : []),
  )
}

/** 语句级判 biz→data「值依赖」: 纯 `import type` 语句豁免; 混合语句剥掉 type 名后剩余即值名 */
function dataValueImports(src: string): { names: string; from: string }[] {
  const out: { names: string; from: string }[] = []
  for (const m of src.matchAll(/import\s+(type\s+)?(?:\{([^}]*)\}|(\w+))\s+from\s+['"]([^'"]+)['"]/g)) {
    const [, typeKw, braces, dflt, from] = m
    if (!/@\/data\/|\.\.\/data\//.test(from)) continue
    if (typeKw) continue
    const names = braces
      ? braces.split(',').map((s) => s.trim()).filter((s) => s && !/^type\s/.test(s)).sort().join(',')
      : dflt
    if (names) out.push({ names, from })
  }
  return out
}

describe('A1 · biz 禁 import data 的值 (分层方向, 拆 flow⇄flows 环时定基线 2026-10-14)', () => {
  // 拷问 Q5-A 定基线 10 处; Q21-② (2026-10-14) 瘦身到 3 处; UI1 (2026-10-15) PM_OPTIONS(删常量即孤儿)
  // 换 DIRECTORY(bootstrap 目录真状态); 2026-11-06 assistantOptions 同换 DIRECTORY,
  // roleName import 退场 → people 条目瘦身 (只减); 2026-11-07 人员入口统一刀 pm/custBiz 池
  // 换 PERSON_ACCOUNTS(personSource 账号域真状态) → people 条目 +1; 2026-11-08 SYS_ACCOUNTS
  // 退役刀 approver/supplierPersons 换 APPROVAL_USERS(approval.ts 候选台账, V162 行扩) → 条目换靶 —— 净 4 条
  const EXEMPT = [
    'src/biz/people.ts:APPROVAL_USERS',
    'src/biz/people.ts:DIRECTORY',
    'src/biz/people.ts:PERSON_ACCOUNTS',
  ]

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of listFiles('src/biz', '.ts')) {
      for (const v of dataValueImports(read(f))) got.set(`${f}:${v.names}`, v.from)
    }
    return got
  }

  it('biz 全目录无非豁免的 data 值依赖', () => {
    const got = actual()
    const bad = [...got.keys()].filter((k) => !EXEMPT.includes(k))
    expect(bad, `以下 biz→data 值依赖未登记豁免 (把规则函数的活挪去 biz, 或评审后进 EXEMPT 只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删豁免项 (只减不增)', () => {
    const got = actual()
    const orphans = EXEMPT.filter((k) => !got.has(k))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('A2 · data/helpers 零业务知识 (它自己的头注释自述, 钉住防漂移)', () => {
  it('helpers.ts 不 import 任何域模块 (data/biz/stores/views/components); 基建 (vue/http/apiDomains) 合法', () => {
    const src = read('src/data/helpers.ts')
    const bad = [...src.matchAll(/from\s+['"]([^'"]+)['"]/g)]
      .map((m) => m[1])
      .filter((from) => /@\/(data|biz|stores|views|components)\//.test(from) || /^\.\.\/(data|biz|stores)\//.test(from))
    expect(bad, `helpers 长出了域依赖, 违反其零业务知识契约:\n${bad.join('\n')}`).toEqual([])
  })
})

// ═══ 域边界从严刀 (2026-11-07, 仓根规则「规则从严」) —— data 层环/转手导出/公共层借道/views 互引 ═══

/** data 模块名解析: 别名 / 同目录相对 / 上级 data 相对三形态 → 模块名 (含 .seed 段)。
 * 注释别写字面 import 路径示例 —— tools/gen-map 按 @-data 路径正则扫测试文件, 示例会生出伪数据模块行 */
function dataModOf(from: string): string | null {
  const m = from.match(/^(?:@\/data\/|\.\/|\.\.\/data\/)([\w.-]+)$/)
  return m ? m[1]! : null
}

/** 一份 data 源码的「值依赖」data 模块清单: 纯 `import type` 语句不算, 混合语句剥掉 type 名后剩余才算
 * (A1 dataValueImports 同口径 —— 运行时环才炸 TDZ/初始化序); export {...} from 转出也算依赖边 */
function dataValueEdges(src: string): string[] {
  const out: string[] = []
  for (const m of src.matchAll(/import\s+(type\s+)?(?:\{([^}]*)\}|(\w+))\s+from\s+['"]([^'"]+)['"]/g)) {
    const [, typeKw, braces, dflt, from] = m
    const mod = dataModOf(from ?? '')
    if (!mod) continue
    if (typeKw) continue
    const hasValue = dflt !== undefined || (braces ?? '').split(',').some((s) => s.trim() && !/^type\s/.test(s.trim()))
    if (hasValue) out.push(mod)
  }
  for (const m of src.matchAll(/export\s*(?:type\s+)?\{[^}]*\}\s*from\s*['"]([^'"]+)['"]/g)) {
    const mod = dataModOf(m[1] ?? '')
    if (mod) out.push(mod)
  }
  return out
}

/** data 层值依赖图中找环 (DFS 三色), 返回环路径 (canonical: 最小模块名旋到首位) */
function findDataCycles(): string[][] {
  const mods = listFiles('src/data', '.ts').map((f) => f.replace(/^src\/data\//, '').replace(/\.ts$/, ''))
  const modSet = new Set(mods)
  const edges = new Map<string, Set<string>>()
  for (const mod of mods) {
    edges.set(mod, new Set(dataValueEdges(read(`src/data/${mod}.ts`)).filter((t) => t !== mod && modSet.has(t))))
  }
  const cycles = new Set<string>()
  const state = new Map<string, 0 | 1 | 2>()
  const stack: string[] = []
  const visit = (u: string): void => {
    state.set(u, 1)
    stack.push(u)
    for (const v of edges.get(u) ?? []) {
      const s = state.get(v) ?? 0
      if (s === 0) visit(v)
      else if (s === 1) {
        const at = stack.indexOf(v)
        const ring = [...stack.slice(at), v]
        let min = 0
        ring.forEach((n, i) => { if (n < ring[min]!) min = i })
        cycles.add([...ring.slice(min), ...ring.slice(0, min)].join('→'))
      }
    }
    stack.pop()
    state.set(u, 2)
  }
  for (const mod of mods) if ((state.get(mod) ?? 0) === 0) visit(mod)
  return [...cycles].map((c) => c.split('→'))
}

/** data 模块的转手导出: ① export {...} from 直接转出 ② import 进来的名字再 export ③ export const X = <导入名> 别名式。
 * 例外: 源是本域自己的 *.seed.ts / *.seed.json 不算「别的模块」(种子即本域数据文件, 域台账声明 `export const 台账 = 种子`
 * 与 `reactive(seedRows(...))` 同型 —— SYS_FLOWS 先例), 只拦把别的域/公共层绑定转出成自己名下的假象 */
function dataReexports(src: string): string[] {
  const out: string[] = []
  const fromSeed = (from: string): boolean => /[\w.-]+\.seed(\.json)?$/.test(from)
  for (const m of src.matchAll(/export\s*(?:type\s+)?\{([^}]*)\}\s*from\s*['"]([^'"]+)['"]/g)) {
    if (fromSeed(m[2] ?? '')) continue
    out.push(`export { ${m[1]!.split(',').map((s) => s.trim()).filter(Boolean).join(', ')} } from …`)
  }
  const importedFrom = new Map<string, string>()
  for (const m of src.matchAll(/import\s+(?:type\s+)?([\w{}*,\s]+?)\s+from\s+['"]([^'"]+)['"]/g)) {
    for (const piece of m[1]!.split(',')) {
      if (piece.includes('*')) continue
      const p = piece.trim().replace(/[{}]/g, ' ').replace(/^type\s+/, '').trim()
      const n = p.split(/\s+as\s+/)[0]!.trim()
      if (/^\w+$/.test(n)) importedFrom.set(n, m[2] ?? '')
    }
  }
  const foreign = (n: string): boolean => importedFrom.has(n) && !fromSeed(importedFrom.get(n) ?? '')
  for (const m of src.matchAll(/export\s*(?:type\s+)?\{([^}]*)\}\s*(?![^;\n]*from)/g)) {
    const hit = m[1]!.split(',').map((s) => s.trim().split(/\s+as\s+/)[0]!.trim()).filter(foreign)
    if (hit.length) out.push(`export { ${hit.join(', ')} } ← import 再导出`)
  }
  for (const m of src.matchAll(/export\s+const\s+(\w+)(?:\s*:\s*[^=\n]+)?=\s*([A-Za-z_$][\w$]*)\s*(?:\/\/.*)?$/gm)) {
    if (foreign(m[2]!)) out.push(`export const ${m[1]} = ${m[2]} ← 别名再导出`)
  }
  return out
}

describe('域边界 · data 层模块依赖必须无环 (域边界从严刀 2026-11-07: projects⇄receivables、settles⇄settles.seed 两环拆解先例 —— 共享口径/工厂下沉到不成环一侧)', () => {
  // 口径: 只算值依赖 (纯 import type 不算, *.seed.ts ⇄ 本域模块的 type 回指不在此射程); export {...} from 转出同算依赖边。
  it('src/data (含 *.seed.ts) 值依赖图零环', () => {
    const cycles = findDataCycles()
    expect(cycles.map((c) => c.join(' → ')), `data 层出现模块环 —— 把共享口径/工厂下沉到不成环的一侧 (projectAr 迁 receivables、step 迁 biz/settle 先例):\n${cycles.map((c) => c.join(' → ')).join('\n')}`).toEqual([])
  })
})

describe('域边界 · data/biz 层禁转手导出别的模块的绑定 (域边界从严刀 2026-11-07, 二期射程扩到 biz/: 转手导出造「本域拥有别域东西」的假象, 6 域借道 projects 拿 nowStr/sessionName 即病根)', () => {
  // 口径: export {...} from、import 进来再 export、export const X = <导入名> 别名式, 三种形态都算。
  // 例外: 源是本域自己的 *.seed 不算别的模块 (data 层, 见 dataReexports 注释)。
  // 豁免 = C2 词面生成链 facade (钦定设计: state-texts.gen 是物理源, 现役常量文件 re-export 保「A8 单源位」读法,
  // state-texts.test ③ 专钉 re-export 断链 —— 断链即「某文件揣着第二份词面」); 收编另刀, 收一刀减一条。
  const EXEMPT: Record<string, string> = {
    'src/data/org.ts': '刀D1 巨文件拆分: 同域子模块 (orgPosition/orgGrade/orgWorkplace/orgLabel/orgChart/orgSetting/orgExcel) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
    'src/data/approval.ts': '刀D1 巨文件拆分: 同域子模块 (approvalFlowShape/approvalComponents/approvalCustom/approvalLists/approvalPreview) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
    'src/data/assets.ts': '刀D2 拆分: 同域子模块 (assetStore/assetVocab/assetDerived/assetRepair/assetCsv) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
    'src/data/suppliers.ts': '刀D2 拆分: 同域子模块 (supStore/supFields/supFiles/supChecks) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
    'src/data/recruitment.ts': '刀D3 拆分: 同域子模块 (recruitmentStages 词表/recruitmentRows 行形状) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
    'src/data/projects.ts': '刀D3 拆分: 同域子模块 (projectDerived 纯派生块) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
    'src/data/attendanceconfig.ts': '刀D3 拆分: 同域子模块 (attendanceconfigVocab 词表与日期工具) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
    'src/data/system.ts': '刀D3 拆分: 同域子模块 (systemMsgTpl 消息模板) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
    'src/data/attendance.ts': '刀D4 拆分: 同域子模块 (attendanceVocab 词表) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
    'src/data/settles.ts': '刀D2 拆分: 同域子模块 (settleStore/settleUrge/settlePay) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
    'src/biz/settle.ts': '刀D1 拆分: 同域子模块 (settleBill/settleAmounts/settleDocs) 转发是域入口常驻形态, 不在生成链 facade 清欠射程',
  }

  const actual = (): Map<string, string[]> => {
    const got = new Map<string, string[]>()
    for (const f of listFiles('src/data', '.ts').concat(listFiles('src/biz', '.ts'))) {
      const hits = dataReexports(read(f))
      if (hits.length) got.set(f, hits)
    }
    return got
  }

  it('data/biz 全目录无非豁免的转手导出', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下 data 模块转手导出别的模块的绑定 —— 删转出、消费方直接引源头 (utils/format 或 biz 或绑定所属模块):\n${[...bad.map((f) => `${f}: ${(got.get(f) ?? []).join(' | ')}`)].join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 —— 转出消失即删豁免项 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的转出已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('域边界 · composables 与无域前缀组件禁 import 域 data 模块 (域边界从严刀 2026-11-07: 公共层是全站地基, 单域私货借公共名藏身 = useAssetBoardJump/DeptTreeChecks 先例)', () => {
  // 口径:
  // ① 「域 data 模块」= src/data/ 除基建外的一切模块 (含 *.seed.ts), 值和类型 import 都算;
  //    基建 = helpers.ts (A2 钉死的零业务知识机械样板)。system.ts 按 B9a 是「全站显示源」但仍属 system 域地盘,
  //    真公共件吃它走豁免 (DictQuickAdd 先例), 不整域除名。
  // ② 「域前缀」组件 = 名字以域前缀开头的域私有件, 不在本钉射程 —— 吃自家域 data 是本职, 跨域显示由 QC 主档钉把守;
  //    单域独用组件一律起域前缀名再住公共层 (OrgDeptTreeChecks/EntryFormFieldControl/SupplierOcrFillButton/ApPayDetailDrawer 先例);
  //    反向同理: 跨域复用的公共件不许顶域前缀名躲射程 (BoardDonut→DonutChart 先例, 资产看板同挂);
  //    My* = 员工自助域私有件 (三自助页主体, 路由壳 views/my*), 二期三页下沉时入表。
  //    Oa* 是设计系统公共件, 不是域前缀; 新域开张先在下表登记前缀 (review 可见)。
  const INFRA = ['helpers']
  const DOMAIN_PREFIX = /^(AdminAsset|Approval|Ap[A-Z]|Ar[A-Z]|Asset|Attendance|Bank|Base|Board|Contract|Cust|Econtract|Entry|Fin|Flow|Invoice|KbFile|My|Org|Payroll|Personnel|Proj|Reim|Recruitment|Report|Settle|Social|Supplier|Sys|WorkReport)/
  const EXEMPT: Record<string, string> = {
    'src/components/DictQuickAdd.vue': '真公共件 (客户/项目/供应商/资产/知识库/coacct 多域写侧字典快捷新增), 吃 B9a 钦定字典单源 system.ts',
    'src/components/AttachPicker.vue': '真公共件 (样式统一刀5 附件选择唯一件, 审批/汇报/合同/明细行四处同吃), 吃跨域上传通道 data/attach',
  }

  const actual = (): Map<string, string[]> => {
    const got = new Map<string, string[]>()
    const files = listFiles('src/composables', '.ts').concat(listFiles('src/components', '.vue'))
    for (const f of files) {
      const base = f.split('/').pop() ?? ''
      if (f.startsWith('src/components/') && DOMAIN_PREFIX.test(base)) continue
      const mods = [...read(f).matchAll(/from\s+['"](?:@\/data\/|\.\.\/data\/)([\w.-]+)['"]/g)]
        .map((m) => m[1]!)
        .filter((mod) => !INFRA.includes(mod))
      if (mods.length) got.set(f, mods)
    }
    return got
  }

  it('composables 与无域前缀组件无非豁免的域 data import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下公共层文件 import 域 data 模块 —— 迁回域目录 / 改域前缀名 / 解耦 (类型下沉 biz 先例) 或评审后进 EXEMPT:\n${[...bad.map((f) => `${f}: ${(got.get(f) ?? []).join(', ')}`)].join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 —— import 消失即删豁免项 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('域边界 · views/<A>/ 禁 import views/<B>/ 文件 (域边界从严刀 2026-11-07: 跨域复用的组件下沉 components/, 别拿别域页面目录当零件库; 二期员工中心三签豁免收编 —— 三自助页主体下沉 components/My*Panel, 双侧改引组件)', () => {
  // 口径: 跨目录 views 互引一律红; 页签容器聚合别域「路由页组件」是产品形态的, 把主体下沉 components/ 双侧同引。
  const EXEMPT: Record<string, string> = {}

  const actual = (): Map<string, string[]> => {
    const got = new Map<string, string[]>()
    for (const f of listFiles('src/views', '.vue')) {
      const own = f.split('/')[2] ?? ''
      const dirs = new Set<string>()
      for (const m of read(f).matchAll(/from\s+['"]@\/views\/([A-Za-z-]+)\//g)) {
        if (m[1] !== own) dirs.add(m[1]!)
      }
      for (const m of read(f).matchAll(/from\s+['"]\.\.\/([A-Za-z-]+)\//g)) {
        if (m[1] !== own) dirs.add(m[1]!) // views/<A>/x.vue 的 '../<dir>/' 即跨目录; '../../' 已出 views 不匹配
      }
      if (dirs.size) got.set(f, [...dirs])
    }
    return got
  }

  it('views 目录间无非豁免的跨目录 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => (got.get(f) ?? []).some((d) => !(`${f}:${d}` in EXEMPT)))
    expect(bad, `以下页面 import 了别的 views 目录 —— 复用件下沉 src/components/ 或评审后进 EXEMPT:\n${[...bad.map((f) => `${f}: ${(got.get(f) ?? []).join(', ')}`)].join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 —— 跨目录引用消失即删豁免项 (只减不增)', () => {
    const got = actual()
    const alive = new Set([...got.entries()].flatMap(([f, ds]) => ds.map((d) => `${f}:${d}`)))
    const orphans = Object.keys(EXEMPT).filter((k) => !alive.has(k))
    expect(orphans, `豁免项指向的跨目录引用已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

// ═══ A16 api 分层闸 (2026-11-07 web api 分层刀, 与 App 红线 A1「src/api 仅被 data 引用」同口径) ═══

/** 一份源码里落进 src/api/ 的 import 说明符: 别名 (@/api/…) 与相对路径 (按文件所在目录解析) 同算;
 * import type / export … from / 动态 import() / 副作用 import 同算 —— 形状也不许借 api 层的名 */
function apiImportsOf(file: string, src: string): string[] {
  const out: string[] = []
  for (const m of src.matchAll(/(?:\bfrom\s*|\bimport\s*\(\s*|^\s*import\s+)['"]([^'"]+)['"]/gm)) {
    const spec = m[1] ?? ''
    const target = spec.startsWith('@/')
      ? `src/${spec.slice(2)}`
      : spec.startsWith('.') ? posix.join(posix.dirname(file), spec) : ''
    if (target === 'src/api' || target.startsWith('src/api/')) out.push(spec)
  }
  return out
}

describe('A16 · 视图层 (views/components) 与 biz 等非 data 层不得直连 api 层, 须经 data (2026-11-07 web api 分层刀, 与 App 红线 A1 同口径, 零例外)', () => {
  // 扫描面 = src 下 data/、api/ 两层之外的全部 .ts/.vue —— views/components/biz 是主面, composables/layouts/
  // router/stores/utils 同罩 (现零命中, 防新层借道); 根目录入口 main.ts 注入 401 出口 (setUnauthorizedHandler)
  // 是接线层本职, 与 App 端入口同不在扫描面。
  // 零例外硬闸 (与 App 同, 不设豁免清单): 立闸时 14 文件欠账已随刀清零 —— 纯函数搬 utils/file, get 直发收编
  // data/base·data/appParams·人员候选单源, 上传/识别收编 data/attach; 新增直连一律先收编进 data 层再交。
  const actual = (): Map<string, string[]> => {
    const got = new Map<string, string[]>()
    const files = listFiles('src', '.ts').concat(listFiles('src', '.vue'))
      .filter((f) => !/^src\/(data|api)\//.test(f) && f !== 'src/main.ts')
    // 2026-11-07 恢复门户在扫描面: 供应商门户 web/portal 共享主站 @/api, 同闸;
    // 门户数据层 = portal/src/data.ts (视图只许经它与主站 @/data 取数), 入口 main.ts 同豁免
    const portalFiles = listFiles('portal/src', '.ts').concat(listFiles('portal/src', '.vue'))
      .filter((f) => f !== 'portal/src/data.ts' && f !== 'portal/src/main.ts')
    for (const f of [...files, ...portalFiles]) {
      const hits = apiImportsOf(f, read(f))
      if (hits.length) got.set(f, hits)
    }
    return got
  }

  it('非 data 层零 api 直连 (IO 一律经 data 模块; 拼地址/常量走 utils; 主站与供应商门户同闸)', () => {
    const got = actual()
    expect([...got.keys()], `以下文件直连 src/api —— 请求挪进就近域 data 模块, 纯函数挪 utils (红线 A16: src/api 只许 data 层引用):\n${[...got.entries()].map(([f, specs]) => `${f}: ${specs.join(', ')}`).join('\n')}`).toEqual([])
  })

  it('咬合自检: 别名/相对/type/动态/转出/副作用六形态判真, 近名与非 src/api 的相对路径判假 (扫描器活着, 判法不许钝掉)', () => {
    expect(apiImportsOf('src/views/x/index.vue', "import { get } from '@/api/http'")).toEqual(['@/api/http'])
    expect(apiImportsOf('src/components/X.vue', "import { get } from '../api/http'")).toEqual(['../api/http'])
    expect(apiImportsOf('src/views/x/index.vue', "import type { UploadMeta } from '../../api/upload'")).toEqual(['../../api/upload'])
    expect(apiImportsOf('src/biz/x.ts', "const m = await import('@/api/ocr')")).toEqual(['@/api/ocr'])
    expect(apiImportsOf('src/biz/x.ts', "export { get } from '@/api/http'")).toEqual(['@/api/http'])
    expect(apiImportsOf('src/components/X.vue', "import '@/api/http'")).toEqual(['@/api/http'])
    expect(apiImportsOf('src/components/X.vue', "import { domainOn } from '@/utils/apiDomains'")).toEqual([])
    expect(apiImportsOf('src/components/X.vue', "import { fileUrl } from '@/utils/file'")).toEqual([])
    expect(apiImportsOf('src/views/x/index.vue', "import Y from './api/Y.vue'")).toEqual([]) // views/x/api/ 不是 src/api
  })
})

describe('A17 · ToolRow 默认槽必须为空 (纯动作行, 形态三退役 2026-11-16)', () => {
  // 口径: ToolRow = 纯动作行, 动作只走 #actions (两个摆法: 无签页=标题正下横幅之下 / 有签页=签内容第一行);
  // 筛选归 ListPane 筛选卡, 计数归 TablePager, 说明归 Banner / v-oa-tip。默认槽仅存量兼容, 基线只减不增。
  // 判据: ToolRow 起标签之后、`<template`/`</ToolRow` 之前出现任意非空白即违规 (自闭合不算);
  // (`\s*(?!<template|<\/ToolRow)(?=\S)` = 空白吃尽后仍非空, `(?=\S)` 防 `\s*` 回溯漏判)。
  const RE = /<ToolRow\b([^>]*?)(\/?)>\s*(?!<template|<\/ToolRow)(?=\S)/g
  // 存量基线 (2026-11-16 实跑 22 文件; 2026-11-17 切片 2b 列表签迁移删 6 条; 切片 2c 页头与按钮归位删 2 条;
  // 2026-11-18 刀3 切片 3 基地任务签 ListPane 化删 1 条; 刀5 切片 1 花名册筛选行换 div 壳删 1 条;
  // 刀5 切片 2 departure/intent 双槽换 div 壳删 2 条; 刀5 切片 3 考勤筛选行换 div 壳删 1 条;
  // 刀5 切片 4 recruitment 三签 ToolRow 全退役 (面试签视角切换换 div 双槽壳) 删 1 条;
  // 刀5 切片 5 OrgPositionPanel 筛选排换 div 双槽壳删 1 条 —— A17 基线清零):
  const BASELINE: string[] = []

  const actual = (): Set<string> => {
    const got = new Set<string>()
    for (const f of listFiles('src', '.vue')) {
      const bad = [...read(f).matchAll(RE)].filter((m) => m[2] !== '/')
      if (bad.length) got.add(f)
    }
    return got
  }

  it('基线外无 ToolRow 默认槽内容', () => {
    const got = actual()
    const bad = [...got].filter((f) => !BASELINE.includes(f))
    expect(bad, `ToolRow = 纯动作行, 默认槽禁放任何内容 —— 动作进 #actions, 筛选进 ListPane 筛选卡 (红线总纲 A17):\n${bad.join('\n')}`).toEqual([])
  })

  it('基线条目无孤儿 — 左槽迁空即删条目', () => {
    const got = actual()
    const orphans = BASELINE.filter((f) => !got.has(f))
    expect(orphans, `条目所指文件的 ToolRow 默认槽已迁空, 从 BASELINE 删条目 (只减不增):\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('QC · 应付域禁 import 客户/供应商/项目主档拼显示 (QC 第 10 组 增钉, Q-C 跨域显示铁律: AP 付款聚合吃结算/报销/发票行是本职不算违规, 显示一律吃行内服务端解析字段, 禁拉三主档拼名)', () => {
  // 扫描面 = /ap 页目录 + components/Ap* 族 (ApPayDetailDrawer 前身 PayDetailDrawer 已随域边界从严刀改域前缀名, Ap[A-Z] 同罩)。
  // 白名单只减不增; 每条带理由, 依赖消失即删条目 (孤儿自检同款)。
  const EXEMPT: Record<string, string> = {}

  const apFiles = (): string[] =>
    listFiles('src/views/ap', '.vue')
      .concat(listFiles('src/components', '.vue').filter((f) => /\/Ap[A-Z]/.test(f)))

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of apFiles()) {
      for (const m of read(f).matchAll(/import\s+(?:type\s+)?(?:\{[^}]*\}|\w+)\s+from\s+['"](?:@\/data\/(?:customers|suppliers|projects)|\.\.\/data\/(?:customers|suppliers|projects)|\.\/(?:customers|suppliers|projects))['"]/g)) {
        got.set(f, m[0])
      }
    }
    return got
  }

  it('应付域文件零三主档 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下应付域文件 import 客户/供应商/项目主档模块, 断奶改吃行字段或评审后进 EXEMPT (只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('A3 · vue 组件禁定义状态标签映射 (拷问 Q17: 业务语义常量单源 data/biz, 视图常量不收)', () => {
  // 形态: XX_LABELS / XX_LABEL / XX_TEXTS 映射表与 labelOf 查值函数; 存量 1 处豁免
  const EXEMPT = [
    'src/components/MultiSelect.vue:labelOf', // 组件 props 选项的标签回退, 无状态机语义
    'src/views/payroll/index.vue:CREATE_LABEL', // 「新建项目/新建模板」页头新建钮文案, 属视图常量 (A3 明文不收编; 薪资组签随合组刀退役后剩两枚)
  ]

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of listFiles('src', '.vue')) {
      const src = read(f)
      for (const m of src.matchAll(/(?:const|function)\s+([A-Za-z_0-9]*(?:_LABELS?|_TEXTS?)\b|labelOf)\b/g)) {
        got.set(`${f}:${m[1]}`, m[0])
      }
    }
    return got
  }

  it('vue 全树无非豁免的状态标签映射定义', () => {
    const got = actual()
    const bad = [...got.keys()].filter((k) => !EXEMPT.includes(k))
    expect(bad, `状态标签映射只许住 data/biz 层 (红线总纲 A3):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿', () => {
    const got = actual()
    const orphans = EXEMPT.filter((k) => !got.has(k))
    expect(orphans, `豁免项指向的定义已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('A3b · vue 组件禁定义状态色档映射 (列表控件统一刀 2026-11-09: 取色单源 data/biz, OaTable 列配置 tone 只注入函数)', () => {
  // 形态: *Tone / *Badge 函数与 *_TONE / *_BADGE 映射表。A3 正则只认 _LABELS/labelOf, 色档函数此前不在射程 ——
  // .vue 本地取色散落, 已出主站/门户同状态两套配色 (biz/settle billTone vs 门户 billBadge) 与两份逐字重复 STATUS_TONE。
  // FORM_EXEMPT = 名字撞形态但非色档映射, 长期保留; BASELINE = 存量真映射, 随刀2/3 各页迁 OaTable 时下沉 data/biz 清零 (只减不增)。
  const FORM_EXEMPT = [
    'src/layouts/MainLayout.vue:supBadge', // 侧栏「供应商管理」数字气泡的计数 computed, 非色档
    'src/views/personneldetail/index.vue:statusBadge', // computed 转发 data 层 statusBadgeClass, 映射本体已在 data
  ]
  const BASELINE = [
    'src/components/ApprovalFormCanvas.vue:fieldBadge',
    'src/components/BoardDrillModal.vue:stateBadge',
    // ProjDetailHeader 已退役并入 PageHeader 详情形态 (样式统一刀2), stateBadge 基线条随之销号
    'src/components/SysMsgTplTab.vue:tplBadge',
    'src/views/board/index.vue:KPI_TONE',
    'src/views/projects/index.vue:stateBadge',
    // report/statdistribution 两份逐字重复 STATUS_TONE 已收敛 data/personnelRoster statusBarClass (刀3批5 顺修, 4 档按徽标口径灰)
    // portal 两枚已收敛 biz 单源 (刀3批6 顺修): projects stateBadge → biz/proj PROJECT_BADGE 直连, settle billBadge → biz/settleBill billTone
  ]

  const actual = (): Set<string> => {
    const got = new Set<string>()
    for (const f of listFiles('src', '.vue').concat(listFiles('portal/src', '.vue'))) {
      for (const m of read(f).matchAll(/(?:const|function)\s+([A-Za-z_0-9]*(?:Tone|Badge|_TONE|_BADGE))\b/g)) {
        got.add(`${f}:${m[1]}`)
      }
    }
    return got
  }

  it('vue 全树 (主站 + 门户) 无基线外的色档映射定义', () => {
    const bad = [...actual()].filter((k) => !FORM_EXEMPT.includes(k) && !BASELINE.includes(k))
    expect(bad, `状态色档映射只许住 data/biz 层, 页面经 OaTable 列配置 tone 注入 (红线总纲 A3):\n${bad.join('\n')}`).toEqual([])
  })

  it('基线与形态豁免无孤儿 — 下沉即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = [...FORM_EXEMPT, ...BASELINE].filter((k) => !got.has(k))
    expect(orphans, `条目指向的定义已不存在, 从 BASELINE/FORM_EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('A6 · >1000 行 vue 清单只减不增 (拷问 Q18 定稿 2026-10-14)', () => {
  // 巨页基线清零 (2026-10-14): reim/system/ap/bank/assets/ar/settle/supplier 八页全拆出线, 条目全删; 基线只减不增语义保留 —— 新巨页加行即红 —— 新页面级功能拆子组件,
  // 降下来的文件删条目 (孤儿自检同款)。正当理由加行须显式下调基线数字 (review 可见)。
  const BASELINE: Record<string, number> = {
  }
  const LIMIT = 1000

  const lineCount = (rel: string): number => read(rel).split('\n').length

  it('基线内文件行数只减不增, 降到线下即删条目', () => {
    for (const [rel, base] of Object.entries(BASELINE)) {
      const n = lineCount(rel)
      expect(n, `${rel} ${n} > 基线 ${base} —— 拆子组件或显式下调基线 (review 可见)`).toBeLessThanOrEqual(base)
      expect(n, `${rel} 已降到 ${n} ≤ ${LIMIT}, 从 BASELINE 删条目`).toBeGreaterThan(LIMIT)
    }
  })

  it('无新晋 >1000 行巨页 (主站 src + 供应商门户 portal/src)', () => {
    // 2026-11-07 恢复门户扫描: 30693dea 摘面时误以为 portal/ 全退役, 实际 web/portal/src
    // (供应商门户) 还在; 仓根 portal/ (员工门户) 确已删, 自助视图落 web/src
    const got = listFiles('src', '.vue').concat(listFiles('portal/src', '.vue'))
    const over = got.filter((f) => !(f in BASELINE) && lineCount(f) > LIMIT)
    expect(over, `新巨页不许再长 (红线总纲 A6), 先拆再交:\n${over.join('\n')}`).toEqual([])
  })
})

describe('QC · 项目域禁 import 客户主档模块 (B3 断奶, Q-C 跨域显示铁律: 客户显示一律吃 projects 行内 customerName/customerShort 服务端解析字段)', () => {
  // 扫描面 = 项目域页面四目录 + 项目域数据模块两文件 + components/Proj* 表单组件。
  // 白名单只减不增 (bootstrap退役计划 §三.3); 每条带理由, 依赖消失即删条目 (孤儿自检同款)。
  const EXEMPT: Record<string, string> = {
    // 写侧表单: 新建/编辑选客户下拉需全量主档选项 + 商务负责人候选吃主档 bizOwners + 撞名提醒名单 (行字段只有已挂项目的客户, 替代不了选客户)
    'src/components/ProjNewModal.vue': '写侧表单: 客户下拉全量选项 + 商务负责人候选主档依赖',
    'src/components/ProjEditDrawer.vue': '写侧表单: 客户下拉(可换客户) + 商务负责人候选主档依赖',
    // 看板客户域规模统计两卡 (新增客户量/历史客户总量) 已删卡退役 (2026-10-18 用户裁决), 白名单条随之删除
  }

  const projectFiles = (): string[] =>
    ['src/views/projects/', 'src/views/project/', 'src/views/board/', 'src/views/boardfin/']
      .flatMap((d) => listFiles(d, '.vue'))
      .concat(['src/data/projects.ts', 'src/data/boards.ts'])
      .concat(listFiles('src/components', '.vue').filter((f) => /\/Proj[A-Z]/.test(f)))

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of projectFiles()) {
      const src = read(f)
      for (const m of src.matchAll(/import\s+(?:type\s+)?(?:\{[^}]*\}|\w+)\s+from\s+['"](?:@\/data\/customers|\.\.\/data\/customers|\.\/customers)['"]/g)) {
        got.set(f, m[0])
      }
    }
    return got
  }

  it('项目域文件无非豁免的客户主档 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下项目域文件 import 客户主档模块, 断奶改吃行字段或评审后进 EXEMPT (只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('QC · 资产+流程域禁 import 客户/供应商/项目主档拼显示 (B8a 增钉, Q-C 跨域显示铁律: /assets、/assetboard 与 flowrec 显示面只吃本域读端点行; assetItems.projectName 服务端解析, 结算待办卡吃行内 supplierName)', () => {
  // 扫描面 = 资产两页面目录 + 流程四页面目录 + 资产/流程三数据模块 + components/Asset* 与 Flow* 面板弹窗。
  // 白名单只减不增 (bootstrap退役计划 §三.3); 每条带理由, 依赖消失即删条目 (孤儿自检同款)。
  // org/cat 字典名解析走 system.ts DICT (B9a 裁决: 端点化后统一字典水单源 assetDictRows/findDictRow,
  // 下拉/导入校验/显示名三用同源不拆两路; system DICT 非跨域主档 join, B7b 同域字典豁免先例), 不在本钉词表。
  const EXEMPT: Record<string, string> = {
    // 刀D2 拆分随迁 (2026-11-09): parseImportCsv 住 assetCsv.ts, 豁免条目随之, 理由同源
    'src/data/assetCsv.ts': '写侧: parseImportCsv 导入表「项目名→id」解析 (落库存 id, 非显示拼装)',
    'src/components/AssetFormModal.vue': '写侧: 新建/编辑资产「使用项目」下拉候选 (PROJECTS 行)',
    // (原 FlowRecPanel「工具借用 sessionName」条随域边界从严刀 2026-11-07 删除: sessionName 改直引 utils/format)
  }

  const domainFiles = (): string[] =>
    ['src/views/assets'] // /assetboard 与 /flowrec 独立页 2026-11-04 退役 (内容分别住 assets 页签与 components/FlowRecPanel)
      .flatMap((d) => listFiles(d, '.vue'))
      .concat(['src/data/assets.ts', 'src/data/assetCsv.ts', 'src/data/assetboard.ts', 'src/data/flows.ts'])
      .concat(listFiles('src/components', '.vue').filter((f) => /\/(Asset|Flow)[A-Z]/.test(f)))

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of domainFiles()) {
      const src = read(f)
      for (const m of src.matchAll(/import\s+(?:type\s+)?(?:\{[^}]*\}|\w+)\s+from\s+['"](?:@\/data\/(?:customers|suppliers|projects)|\.\.\/data\/(?:customers|suppliers|projects)|\.\/(?:customers|suppliers|projects))['"]/g)) {
        got.set(f, m[0])
      }
    }
    return got
  }

  it('资产+流程域文件无非豁免的主档 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下资产/流程域文件 import 客户/供应商/项目主档模块, 断奶或评审后进 EXEMPT (只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('QC · AR 域禁 import 客户主档拼显示 (B5 断奶, Q-C 跨域显示铁律: 客户显示一律吃 receivables/invoices/custMap 行内 customerShort 服务端解析字段)', () => {
  // 扫描面 = AR 两页面目录 + AR 三数据模块 (receivables/invoices/finboard) + components/Ar* 与映射/汇总面板。
  // 白名单只减不增 (bootstrap退役计划 §三.3); 每条带理由, 依赖消失即删条目 (孤儿自检同款)。
  const EXEMPT: Record<string, string> = {
    // 写侧表单: 开票弹窗选客户下拉 + 开票抬头候选项吃客户主档 invoices[].title (行字段只有简称, 替代不了抬头选择)
    'src/components/ArInvoiceModal.vue': '写侧表单: 客户下拉全量选项 + 开票抬头候选吃主档 invoices[].title',
    // 写侧表单: 手动录入弹窗选客户下拉 (新应收挂客户, 行字段只有已挂单客户, 替代不了选客户)
    'src/components/ArManualModal.vue': '写侧表单: 客户下拉全量选项',
    // 写侧表单: 映射新增/编辑的关联客户下拉 + 新增缺省取 CUSTOMERS[0]?.id (显示名已断奶吃行内 customerShort)
    'src/components/CustMapPanel.vue': '写侧表单: 关联客户下拉全量选项 + 新增缺省 id',
  }

  const arFiles = (): string[] =>
    ['src/views/ar/', 'src/views/invoices/']
      .flatMap((d) => listFiles(d, '.vue'))
      .concat(['src/data/receivables.ts', 'src/data/invoices.ts', 'src/data/finboard.ts'])
      .concat(
        listFiles('src/components', '.vue')
          .filter((f) => /\/(Ar[A-Z]|CustMapPanel|InvoiceSummaryPanel)/.test(f)),
      )

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of arFiles()) {
      const src = read(f)
      for (const m of src.matchAll(/import\s+(?:type\s+)?(?:\{[^}]*\}|\w+)\s+from\s+['"](?:@\/data\/customers|\.\.\/data\/customers|\.\/customers)['"]/g)) {
        got.set(f, m[0])
      }
    }
    return got
  }

  it('AR 域文件无非豁免的客户主档 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下 AR 域文件 import 客户主档模块, 断奶改吃行字段或评审后进 EXEMPT (只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('QC · 银行域禁 import 项目主档拼显示 (B7a 断奶, Q-C 跨域显示铁律: 流水行项目归属显示一律吃 bankFlows 行内 projName 服务端解析字段)', () => {
  // 扫描面 = /bank 页目录 + 银行域数据模块 + components/Bank* 四件。
  // 白名单只减不增 (bootstrap退役计划 §三.3); 每条带理由, 依赖消失即删条目 (孤儿自检同款)。
  const EXEMPT: Record<string, string> = {
    // 写侧: 无单据核销「手工指定项目归属」下拉需全量主档选项 (行字段只有已核销行的归属, 替代不了选项目);
    // 同文件 projName 字典仅剩核销候选归属提示的写侧链消费, 流水行显示已吃行内 projName
    'src/views/bank/index.vue': '写侧: 无单据核销手工指定项目下拉全量选项 + 候选归属提示',
  }

  const bankFiles = (): string[] =>
    listFiles('src/views/bank', '.vue')
      .concat(['src/data/banks.ts'])
      .concat(listFiles('src/components', '.vue').filter((f) => /\/Bank[A-Z]/.test(f)))

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of bankFiles()) {
      const src = read(f)
      for (const m of src.matchAll(/import\s+(?:type\s+)?(?:\{[^}]*\}|\w+)\s+from\s+['"](?:@\/data\/projects|\.\.\/data\/projects|\.\/projects)['"]/g)) {
        got.set(f, m[0])
      }
    }
    return got
  }

  it('银行域文件无非豁免的项目主档 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下银行域文件 import 项目主档模块, 断奶改吃行字段或评审后进 EXEMPT (只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('QC · 结算域禁 import 供应商主档拼显示 (B6 断奶, Q-C 跨域显示铁律: 供应商显示一律吃 settleApplies/settleBills 行内 supplierName 服务端解析字段)', () => {
  // 扫描面 = 结算页目录 + 结算域数据模块 (含 2026-11-07 起的表格导出列 settleExport) + components/Settle* 与项目侧结算两件。
  // 白名单只减不增 (bootstrap退役计划 §三.3); 每条带理由, 依赖消失即删条目 (孤儿自检同款)。
  const EXEMPT: Record<string, string> = {
    // 写侧+mock 轨: 框架协议号取档案当前值 (supOf) + 门户打款通知收件账号 (accountOf)
    // + mock 轨演示件名与项目留痕 (supName) + 写侧选供应商下拉经 supName (ProjSettleInitModal 等
    // 项目域写侧, 断奶归项目域批); 结算显示链已全改吃行内 supplierName
    'src/data/settles.ts': '写侧协议号快照 (supOf) + mock 轨演示件名与项目留痕 (supName); 显示链已吃行内 supplierName',
    // 刀D2 拆分随迁 (2026-11-09): 原 settles.ts 写侧消费按子域落位, 网面同步扩, 理由同源
    'src/data/settleStore.ts': 'mock 轨演示件名/项目留痕与名称解析 (supName 读主档), 显示链仍吃行内 supplierName',
    'src/data/settlePay.ts': '门户打款通知收件账号 (accountOf, 写侧非显示拼装)',
    // 供应商门户本人档案 (2026-11-07 恢复登记: web/portal/src/views/settle 供应商看自己的资料/账户,
    // rec=本人档非跨域拼显示); 原第三条随 30693dea 误摘 (误以为门户全退役), 随门户扫描恢复一并回
    'portal/src/views/settle/index.vue': '门户本人档案 (who/账户) 消费, 非跨域拼显示',
  }

  const settleFiles = (): string[] =>
    ['src/views/settle/']
      .flatMap((d) => listFiles(d, '.vue'))
      .concat(['src/data/settles.ts', 'src/data/settleStore.ts', 'src/data/settlePay.ts', 'src/data/settleExport.ts'])
      .concat(['portal/src/views/settle/index.vue'])
      .concat(listFiles('src/components', '.vue').filter((f) => /\/(Settle[A-Z]|ProjSettleTab)/.test(f)))

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of settleFiles()) {
      const src = read(f)
      for (const m of src.matchAll(/import\s+(?:type\s+)?(?:\{[^}]*\}|\w+)\s+from\s+['"](?:@\/data\/suppliers|..\/data\/suppliers|.\/suppliers)['"]/g)) {
        got.set(f, m[0])
      }
    }
    return got
  }

  it('结算域文件无非豁免的供应商主档 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下结算域文件 import 供应商主档模块, 断奶改吃行字段或评审后进 EXEMPT (只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('QC · 成本五键域禁 import 客户/供应商/项目主档拼显示 (B7b 增钉, Q-C 跨域显示铁律: /cost、/exptree、/coacct、/finboard 显示面只吃本域九读端点行; expTree→costs 同域字典 join 豁免 —— E 编码→名派生收在 data 层 costledger/exptree 单源函数, B7a 先例「fin 本域键不算跨域落点」)', () => {
  // 扫描面 = 成本域四页面目录 + 成本域三数据模块 + components/Fin* 两面板。
  // 白名单只减不增 (bootstrap退役计划 §三.3); 每条带理由, 依赖消失即删条目 (孤儿自检同款)。
  // B7b 勘察零命中 (写侧字典下拉走 system.ts DICT; B9a 起 DICT 已端点化, 统一字典水单源, 不在本钉词表)。
  const EXEMPT: Record<string, string> = {}

  const costFiles = (): string[] =>
    ['src/views/cost/', 'src/views/exptree/', 'src/views/coacct/', 'src/views/finboard/']
      .flatMap((d) => listFiles(d, '.vue'))
      .concat(['src/data/costledger.ts', 'src/data/exptree.ts', 'src/data/coaccts.ts'])
      .concat(listFiles('src/components', '.vue').filter((f) => /\/Fin[A-Z]/.test(f)))

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of costFiles()) {
      const src = read(f)
      for (const m of src.matchAll(/import\s+(?:type\s+)?(?:\{[^}]*\}|\w+)\s+from\s+['"](?:@\/data\/(?:customers|suppliers|projects)|\.\.\/data\/(?:customers|suppliers|projects)|\.\/(?:customers|suppliers|projects))['"]/g)) {
        got.set(f, m[0])
      }
    }
    return got
  }

  it('成本域文件无非豁免的主档 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下成本域文件 import 客户/供应商/项目主档模块, 断奶或评审后进 EXEMPT (只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('QC · 报销+消息域禁 import 客户/供应商/项目主档拼显示 (B8b 增钉, Q-C 跨域显示铁律: 报销行项目显示吃 reimbursements 行内 projName 服务端解析字段; messages 行 title/body 全为服务端下发原文, API 轨零前端拼装)', () => {
  // 扫描面 = 报销/消息两页面目录 + 两数据模块 + components/Reim* (报销写侧族);
  // AP 族 (Ap* / ApPayDetailDrawer, 前身 PayDetailDrawer) 自域边界从严刀 2026-11-07 起归 QC 第 10 组应付域钉。
  // 白名单只减不增 (bootstrap退役计划 §三.3); 每条带理由, 依赖消失即删条目 (孤儿自检同款)。
  const EXEMPT: Record<string, string> = {
    // mock 轨「去处理」演示种子拼装 (seedRows 仅 mock 轨执行): 超期提醒客户简称现查 CUSTOMERS
    'src/data/messages.ts': "mock 轨演示种子拼装 (seedRows): 超期提醒客户简称现查, API 轨行显示全吃服务端下发 title/body",
    // (reimbursements.ts/reim/index.vue/ReimDetailDrawer.vue 三条写侧 PROJECTS 豁免随刀3切片②
    //  写端点退役删——只读轨项目显示吃行内 projName, import 消失即删条目)
  }

  const domainFiles = (): string[] =>
    ['src/views/reim', 'src/views/messages']
      .flatMap((d) => listFiles(d, '.vue'))
      .concat(['src/data/reimbursements.ts', 'src/data/messages.ts'])
      .concat(listFiles('src/components', '.vue').filter((f) => /\/Reim[A-Z]/.test(f)))

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of domainFiles()) {
      const src = read(f)
      for (const m of src.matchAll(/import\s+(?:type\s+)?(?:\{[^}]*\}|\w+)\s+from\s+['"](?:@\/data\/(?:customers|suppliers|projects)|\.\.\/data\/(?:customers|suppliers|projects)|\.\/(?:customers|suppliers|projects))['"]/g)) {
        got.set(f, m[0])
      }
    }
    return got
  }

  it('报销+消息域文件无非豁免的主档 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下报销/消息域文件 import 客户/供应商/项目主档模块, 断奶改吃行字段或评审后进 EXEMPT (只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('QC · 供应商域禁 import 客户/项目主档拼显示 (B8b 增钉, Q-C 跨域显示铁律: 供应商主档自身无跨域显示键零落点; SUPPLIERS 为本域主档不在词表)', () => {
  // 扫描面 = 供应商页目录 + 供应商数据模块 + components/Supplier* 六件。
  // 白名单只减不增 (bootstrap退役计划 §三.3); 每条带理由, 依赖消失即删条目 (孤儿自检同款)。
  const EXEMPT: Record<string, string> = {
    // (原 data/suppliers.ts「工具借用 nowStr」条随域边界从严刀 2026-11-07 删除: nowStr 改直引 utils/format)
    // 能力标签派生: 「由参与项目的项目标签派生」(BR-SUP 能力标签双源) —— 项目 tags 是标签数据源
    // 非名称反查拼显示, B8b 勘察报备 (断奶=服务端新解析格或功能删除, 超出显示名铁律范畴待裁决)
    'src/views/suppliers/index.vue': '能力标签派生数据源: derivedCapTags 吃项目 tags (业务规则现算, 非显示名拼装)',
    // 计价现算: 结算页签吃 itemApNow 现算区间价 (业务规则, 项目 pricing 是取价数据源)
    'src/components/SupplierSettleTab.vue': '计价现算: itemApNow 吃项目 pricing 区间 (取价数据源, 非显示名拼装)',
    // 能力标签页签: 派生标签+参与项目清单 (业务规则现算, 同 index.vue 派生链)
    'src/components/SupplierTagsTab.vue': '能力标签派生数据源: derivedCapTags/supplierTagProjects 吃项目 tags (业务规则现算)',
    // 项目参与记录页签 (2026-11-01 巨页续拆自 views/supplier/index.vue 搬入, import 随迁):
    // projLogRows 遍历项目 parties/daily 现算完成量与累计结算 (业务规则现算, 非显示名拼装)
    'src/components/SupplierProjLogTab.vue': '参与记录汇总: 参与期间/完成量/累计结算吃项目 daily+结算申请 现算 (业务规则现算)',
  }

  const domainFiles = (): string[] =>
    listFiles('src/views/suppliers', '.vue')
      .concat(['src/data/suppliers.ts'])
      .concat(listFiles('src/components', '.vue').filter((f) => /\/Supplier[A-Z]/.test(f)))

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of domainFiles()) {
      const src = read(f)
      for (const m of src.matchAll(/import\s+(?:type\s+)?(?:\{[^}]*\}|\w+)\s+from\s+['"](?:@\/data\/(?:customers|projects)|\.\.\/data\/(?:customers|projects)|\.\/(?:customers|projects))['"]/g)) {
        got.set(f, m[0])
      }
    }
    return got
  }

  it('供应商域文件无非豁免的客户/项目主档 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下供应商域文件 import 客户/项目主档模块, 断奶改吃行字段或评审后进 EXEMPT (只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('QC · system 域禁 import 客户/供应商/项目主档拼显示 (B9a 增钉, Q-C 跨域显示铁律: 字典/标签/渠道/系统参数配置面是全站显示源, 本域零跨域显示拼装; 资产 org/cat、coacct 下拉等字典消费面 B9a 起统一吃 GET /api/DICT 端点水的 system.ts 单源)', () => {
  // 扫描面 = system 数据模块 + sysadmin 页目录 + components/Sys* 配置页族。
  // 白名单只减不增 (bootstrap退役计划 §三.3); 每条带理由, 依赖消失即删条目 (孤儿自检同款)。
  const EXEMPT: Record<string, string> = {
    // 写侧引用判定: 标签「N 处在用」badge+删除拦截吃 tagUsage(PROJECTS, SUPPLIERS) 计数, 非显示名拼装
    'src/components/SysTagDrawer.vue': '写侧引用判定: tagUsage(PROJECTS, SUPPLIERS) 标签在用计数+删除拦截',
  }

  const domainFiles = (): string[] =>
    ['src/data/system.ts']
      .concat(listFiles('src/views/sysadmin', '.vue'))
      .concat(listFiles('src/components', '.vue').filter((f) => /\/Sys[A-Z]/.test(f)))

  const actual = (): Map<string, string> => {
    const got = new Map<string, string>()
    for (const f of domainFiles()) {
      const src = read(f)
      for (const m of src.matchAll(/import\s+(?:type\s+)?(?:\{[^}]*\}|\w+)\s+from\s+['"](?:@\/data\/(?:customers|suppliers|projects)|\.\.\/data\/(?:customers|suppliers|projects)|\.\/(?:customers|suppliers|projects))['"]/g)) {
        got.set(f, m[0])
      }
    }
    return got
  }

  it('system 域文件无非豁免的主档 import', () => {
    const got = actual()
    const bad = [...got.keys()].filter((f) => !(f in EXEMPT))
    expect(bad, `以下 system 域文件 import 客户/供应商/项目主档模块, 断奶或评审后进 EXEMPT (只减不增):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — import 消失即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(EXEMPT).filter((f) => !got.has(f))
    expect(orphans, `豁免项指向的 import 已不存在, 从 EXEMPT 删掉:\n${orphans.join('\n')}`).toEqual([])
  })
})

describe('B9b · 聚合入口防复活 (bootstrap 退役终批: GET /api/bootstrap 与 helpers 三函数已删, 全仓禁重建同名聚合水读法)', () => {
  const BOOTSTRAP_READ_RE = /import\s*\{[^}]*(bootstrapTables|bootstrapTopKey|bootOnce)[^}]*\}\s*from|['"]\/bootstrap['"]/  // bootOnce: hros 沙箱并入词

  it('主站 src 全树零 bootstrapTables/bootstrapTopKey import、零 /bootstrap 请求字面', () => {
    const got: string[] = []
    for (const f of listFiles('src', '.ts').concat(listFiles('src', '.vue'))) {
      if (BOOTSTRAP_READ_RE.test(read(f))) got.push(f)
    }
    expect(got, `以下文件出现聚合水读法 (函数已删, 复活=重建已退役的聚合入口; 读一律走各域 GET 端点):\n${got.join('\n')}`).toEqual([])
  })

  it('门户 portal/src 同钉 (共享主站 src 数据模块, 聚合侧道同禁; 2026-11-07 恢复 —— 供应商门户 web/portal 仍在)', () => {
    const got: string[] = []
    for (const f of listFiles('portal/src', '.ts').concat(listFiles('portal/src', '.vue'))) {
      if (BOOTSTRAP_READ_RE.test(read(f))) got.push(f)
    }
    expect(got, `门户侧出现聚合水读法:\n${got.join('\n')}`).toEqual([])
  })
})

describe('A8 · 状态比较不散字面量 (拷问 Q25 定稿 2026-10-14: 六域状态机收编 biz 常量)', () => {
  // 已收编域与各自的常量单源: AR→biz/receivables(AR_STATES) / 报销→biz/reim(REIM_STATES) /
  // 通用流程→biz/flowView(FLOW_STATES) / 结算申请+结算单+工资→biz/settle(APPLY_STATES/BILL_KEYS/PAYROLL_STATES/PAY_GROUPS) /
  // 银行核销→biz/bank(RECON_STATES) / 供应商档案+变更单→biz/supplier(SUPPLIER_STATES/CHANGE_STATES) /
  // 客户→data/customers(CUSTOMER_STATES) / 客户合同在架态→biz/contracts(CONTRACT_ACTIVE) /
  // 二期(同日): 变更单域收编, 原 supplier 视图基线 4 处清零删条。
  const STATE_WORDS = [
    '整理中', '已录入', '已回款',
    '待财务审批', '待总经办审批', '待付款', '已付款', '已驳回',
    '审批中', '已通过', '已撤回',
    '草稿', '待商务审批', '待供应商确认', '已结算', '已回退',
    '待供应商上传确认', '待财务确认', '支付成功', '支付失败', '已退回',
    '待打款', '打款成功', '打款失败',
    '生效',
    '待核销', '已核销', '已剔除', '已落表',
    '待供应商完善', '待商务确认', '待人事确认', '启用', '停用', '生效中',
    // 三期 (2026-10-14): 项目域七态 + 发票收款三态 + 变更单生效态; 扫描面扩到 switch case 标签
    '试标中', '执行中', '已验收', '已对账', '已开票', '已终止',
    '已收款', '未收款', '红冲', '已生效',
    // 词表批二 (2026-10-14): AP 付款待办三业务类型 (PAY_KINDS, settles 单源)
    '结算付款', '报销付款', '工资付款',
    '权责发生', '现金流',
    '在用', '闲置', '维修中', '已报废', '已丢失',
    '收入', '支出',
    // 词表批二末刀: 费用类型三词 (REIM_FEE_TYPES) + 消息分类专一词 (MSG_KINDS);
    // 月/季/年/结算/站内消息 太泛或多义不进词表 (扫描面只认 ===/!==/case 精确形式)
    '项目费用', '研发项目', '非项目费用', '公告', '催促', '催收',
  ]
  // 基线已清零(二期收编变更单域后无残余); 新域收编前若有同词异义残余, 在此登记只减不增
  const BASELINE: Record<string, number> = {}
  const DEFINITION_FILES = [
    'src/biz/receivables.ts', 'src/biz/reim.ts', 'src/biz/flowView.ts', 'src/biz/settle.ts',
    'src/biz/bank.ts', 'src/biz/supplier.ts',
    'src/data/customers.ts', 'src/biz/contracts.ts',
    'src/biz/proj.ts', 'src/data/invoices.ts', 'src/data/projects.ts', 'src/data/settles.ts',
    'src/data/assets.ts', 'src/data/banks.ts', 'src/data/finboard.ts',
    // 平台治理 C2 生成链生成物 (server state-texts.json 的 TS 镜像, 词面全住这里)
    'src/biz/state-texts.gen.ts',
  ]
  // 扫描面 (批二后补): ===/!==/case 之外, includes('词') 同样是词表比较位 —— 收编时漏过 (ASSET_RETIRED 前身)
  const re = new RegExp(`(?:===|!==|case|\\.includes\\()\\s*'(${STATE_WORDS.join('|')})'`, 'g')

  const actual = (): Map<string, number> => {
    const got = new Map<string, number>()
    for (const f of listFiles('src', '.ts').concat(listFiles('src', '.vue'))) {
      if (f.endsWith('.seed.ts') || DEFINITION_FILES.includes(f)) continue
      // 剥注释再扫, 防止说明文字里的示例比较误报; 字符串含注释符的遮蔽可接受 (自家的守卫, 不防自己)
      const src = read(f).replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/[^\n]*/g, '').replace(/<!--[\s\S]*?-->/g, '')
      const n = [...src.matchAll(re)].length
      if (n) got.set(f, n)
    }
    return got
  }

  it('全 src 无非豁免的状态比较字面量, 基线文件只减不增', () => {
    const got = actual()
    const bad = [...got.entries()]
      .filter(([f, n]) => !(f in BASELINE) || n > BASELINE[f])
      .map(([f, n]) => `${f}: ${n} 处`)
    expect(bad, `状态比较引常量键 (AR_STATES.paid 式), 不许再散字面量 (红线总纲 A8):\n${bad.join('\n')}`).toEqual([])
  })

  it('豁免清单无孤儿 — 清零即删条目 (只减不增)', () => {
    const got = actual()
    const orphans = Object.keys(BASELINE).filter((f) => !got.has(f))
    expect(orphans, `基线文件已无状态比较字面量, 从 BASELINE 删条目:\n${orphans.join('\n')}`).toEqual([])
  })

  it('BILL_KEYS 与 BILL_STATES 全集一致 (两份形状互为表里, 漂移即红; C2 后 BILL_KEYS 是生成链 re-export, 断言改引运行值)', () => {
    const kv = Object.values(BILL_KEYS).map(String).sort()
    const sv = BILL_STATES.map((s) => s as string).sort()
    expect(kv).toEqual(sv)
  })
})

describe('A8 · hros 已交付域状态比较禁散词面字面量 (沙箱版: 词面单源在 data 各域 *_OPTIONS/*_STATUSES)', () => {
  // 沙箱已交付 hros 域比较一律引码常量键 (APPROVAL_STATES.approved / ASSET_STATUSES.inUse 式);
  // 词面只许出现在 data 定义处的 label 位 —— 本钉扫的是比较位 (===/!==/case/includes 后跟词面)。
  // 词表 = 沙箱各域 *_OPTIONS 现词 (新增域状态族须在此追词, 追词后残留比较即红)。
  const STATE_WORDS = [
    '审批中', '已通过', '已驳回', '已撤销', '已撤回', // approval
    '迟到', '早退', '缺卡', '旷工', '请假', // attendance 日结
    '在用', '闲置', '报废', // adminasset
    '欠缴', '已停缴', // social (「正常」太泛不进词表, 由码常量纪律约束)
    '履行中', '即将到期', '已到期', '已解除', // econtract
    '待初筛', '初筛通过', '初筛淘汰', '面试中', '已发待接受', '已接受', '已拒绝', '已入职', // recruitment
    '待计算', '已计算', '已确认锁定', // payroll 月算
    '未录', // personnel
  ]
  const re = new RegExp(`(?:===|!==|case|\\.includes\\()\\s*'(${STATE_WORDS.join('|')})'`, 'g')

  // 扫描面 = hros 已交付域页面目录 + 域组件 (骨架继承的 jc-oa 域「不作数」, 不在此钉射程)
  const files = (): string[] =>
    // src/views/apps 已随 2026-11-05 应用目录并签退役 (目录删除, 扫描项随之摘除)
    // src/views/dashboard 已随 2026-11-15 工作台全退役删除 (视图/data/workbench 三件一并删)
    ['src/views/org', 'src/views/orgpositions', 'src/views/personnel', 'src/views/approval',
      'src/views/attendance', 'src/views/recruitment', 'src/views/payroll', 'src/views/econtract',
      'src/views/social', 'src/views/adminasset', 'src/views/report']
      .flatMap((d) => listFiles(d, '.vue'))
      .concat(listFiles('src/components', '.vue').filter((f) => /\/(Org|Personnel|Approval|Attendance|Recruitment|Payroll|Econtract|Social|AdminAsset)[A-Z]/.test(f)))

  it('hros 域视图/组件零词面比较字面量 (比较引 *_STATUSES 码常量键)', () => {
    const bad: string[] = []
    for (const f of files()) {
      const src = read(f).replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/[^\n]*/g, '').replace(/<!--[\s\S]*?-->/g, '')
      const hits = [...src.matchAll(re)].map((m) => m[1])
      if (hits.length) bad.push(`${f}: ${hits.join(', ')}`)
    }
    expect(bad, `状态比较引码常量键 (APPROVAL_STATES.approved 式), 不许散词面字面量 (红线总纲 A8):\n${bad.join('\n')}`).toEqual([])
  })
})

describe('H · Vue 写法基线七钉 (vuejs-ai skills 全站审计刀 2026-11-01 钉住防回潮; app 侧 b3dc2551 同源先例「可机拦的进 A 章」)', () => {
  // 法源 Vue 最佳实践 (reactivity/sfc/component-data-flow), 红线总纲 H 章逐条对应。
  // H1 基线 995 = 审计刀收编公共层后的存量实测 (998−3); 只清不加, 清零后把 LIMIT 收到 0 即全禁。
  const PRIMITIVE_REF_LIMIT = 995

  const srcFiles = (): string[] => listFiles('src', '.ts').concat(listFiles('src', '.vue'))

  it('H1 原始值 ref 字面量总量 ≤ 基线 (新代码一律 shallowRef, 只减不增)', () => {
    const re = /\bref\(\s*(?:"[^"]*"|'[^']*'|[-+]?\d+(?:\.\d+)?|true|false|null|undefined)\s*[,)]/g
    let total = 0
    for (const f of srcFiles()) total += [...read(f).matchAll(re)].length
    expect(total, `原始值一律 shallowRef (reactivity.md: 原始值无深代理, ref 纯开销; 现存 ${total} > 基线 ${PRIMITIVE_REF_LIMIT}, 禁新增只随改随清)`).toBeLessThanOrEqual(PRIMITIVE_REF_LIMIT)
  })

  it('H2 零手写 update:modelValue emit 调用 (v-model 一律 defineModel, defineEmits 类型声明键不算)', () => {
    const re = /\b(?:emit|\$emit)\(\s*['"]update:modelValue['"]/
    const bad = srcFiles().filter((f) => re.test(read(f)))
    expect(bad, `组件 v-model 用 defineModel<T>() (Vue 3.4+, 一句顶手写对):\n${bad.join('\n')}`).toEqual([])
  })

  it('H3 defineEmits 零运行时形态 (一律泛型, A5 同族)', () => {
    const re = /defineEmits\(\s*[[\]'"]/
    const bad = srcFiles().filter((f) => re.test(read(f)))
    expect(bad, `defineEmits<T>() 泛型形态 (与 A5 defineProps 同规):\n${bad.join('\n')}`).toEqual([])
  })

  it('H4 零 const {…} = props 解构 (丢响应; Vue 3.5 reactive props destructure } = defineProps<T>() 合法)', () => {
    const re = /const\s*\{[^{}]*\}\s*=\s*props\b/
    const bad = srcFiles().filter((f) => re.test(read(f)))
    expect(bad, `props 解构丢响应, 用 props.x 或 3.5 defineProps 解构 (传 watch/composable 须 getter 包):\n${bad.join('\n')}`).toEqual([])
  })

  it('H5 SFC 段序 script 必须第一块 (纯 template 例外, App.vue)', () => {
    const bad: string[] = []
    for (const f of listFiles('src', '.vue')) {
      const src = read(f)
      if (!/<script[\s>]/.test(src)) continue
      const at = (b: string): number => { const m = src.match(new RegExp(`<${b}[\\s>]`)); return m?.index ?? Number.MAX_SAFE_INTEGER }
      if (at('template') < at('script') || at('style') < at('script')) bad.push(f)
    }
    expect(bad, `SFC 段序 script→template→style (sfc.md):\n${bad.join('\n')}`).toEqual([])
  })

  it('H6 模板零内联 filter/sort 派生 (进 computed; v-for 行内按行派生照 rows computed 预挂字段先例)', () => {
    const re = /v-for="[^"]*\.(?:filter|sort)\(|\{\{[^}]*\.(?:filter|sort)\(/
    const bad = listFiles('src', '.vue').filter((f) => re.test(read(f)))
    expect(bad, `列表过滤/排序派生进 computed (reactivity.md BAD 语义):\n${bad.join('\n')}`).toEqual([])
  })

  it('H7 视图零裸 watch(() => route.query...) 与数组形 (KeepAlive 失活页串扰防回潮, 一律走 useSelfQueryWatch)', () => {
    // 边界说明：正则仅钉直接调用 watch(() => route.query...) 与 watch(() => [route.query...]) 两种字面形态；
    // 别名重写（如 const w = watch）等变体由代码审查兜底。
    const re = /\bwatch\(\s*\(\)\s*=>\s*(?:\[[^\]]*\broute\.query\b[^\]]*|route\.query\b)/
    const stripComments = (src: string): string =>
      src.replace(/<!--[\s\S]*?-->|\/\*[\s\S]*?\*\/|^\s*\/\/.*$/gm, '')
    // 正/反例自检：拦截单值形与数组形，不误报普通 watch、注释示例或 useSelfQueryWatch
    expect(re.test(stripComments('watch(() => route.query, fn)'))).toBe(true)
    expect(re.test(stripComments('watch(() => route.query.focus, fn)'))).toBe(true)
    expect(re.test(stripComments('watch(() => [route.query.id, route.query.billId], fn)'))).toBe(true)
    expect(re.test(stripComments('// watch(() => route.query, fn)'))).toBe(false)
    expect(re.test(stripComments('/* watch(() => [route.query.id], fn) */'))).toBe(false)
    expect(re.test(stripComments('watch(() => props.open, fn)'))).toBe(false)
    expect(re.test(stripComments('useSelfQueryWatch("settle", () => [route.query.id], fn)'))).toBe(false)
    const bad = listFiles('src/views', '.vue').filter((f) => re.test(stripComments(read(f))))
    expect(bad, `KeepAlive 缓存页监听 route.query 一律用 useSelfQueryWatch:\n${bad.join('\n')}`).toEqual([])
  })
})
