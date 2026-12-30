/**
 * gen-state-texts.mjs — 状态常量生成链 (C2, 平台治理批 2026-10-16; app 份 2026-11-09 刀B2)。
 *
 * server/src/main/resources/constants/state-texts.json (C1 唯一源) → web/src/biz/state-texts.gen.ts + app/src/biz/state-texts.gen.ts。
 * 词面单源: 三端状态词改词只动 JSON, 重跑本生成器 (一次落 web/app 两份, 正文同一份、头注释按端);
 * 改 JSON 要重跑本生成器同步两份生成物 (web tests/state-texts.test.ts 钉生成物与 JSON 一致); 勿手改生成物。
 *
 * 用法:
 *   node web/tools/gen-state-texts.mjs          # 生成并落盘两份
 *
 * 消费方式 (同写进生成物头注释): web 现役常量文件 re-export 生成物导出 (存量门面, 总板「前端生成链转手导出专刀」在还);
 * app 消费方直引生成物, 不建转出门面。每族两形状 —— NAME 键值表 key→label (状态比较引键, web 红线 A8 / app 红线 C4)
 * + NAME_LIST 词面数组 (order 序 = 库序/链序, 下拉/筛选用)。value=null 的族 (库值即词面本身或读侧现算)
 * 键值表照常生成 —— 前端只消费词面, 库值码不进前端; 要纯词面吃 NAME_LIST。
 * settle.chain 族是 server 实序链数据 (财务链尾), C4 起即现役链单源: web biz/settle.ts 的
 * APPLY_NODES/SETTLE_FLOW 从本文件派生, 手抄链表已退役 (同源钉 tests/biz-settle-plan.test.ts)。
 */
import { readFileSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '../..')
/** JSON 唯一源 (仓根相对) */
export const SOURCE = 'server/src/main/resources/constants/state-texts.json'
/** 生成物落点 (仓根相对) */
export const TARGETS = {
  web: 'web/src/biz/state-texts.gen.ts',
  app: 'app/src/biz/state-texts.gen.ts',
}

/** family → [生成导出名(照 web 现役名, re-export 零改动), 形状 keyed|list|chain] */
const FAMILIES = [
  ['project.state', 'PROJECT_STATES', 'keyed'],
  ['settle.apply_state', 'APPLY_STATES', 'keyed'],
  ['settle.chain', 'SETTLE_CHAIN', 'chain'],
  ['settle.bill_state', 'BILL_KEYS', 'keyed'],
  ['settle.pay_way', 'WAYS', 'list'],
  ['supplier.status', 'SUPPLIER_STATES', 'keyed'],
  ['supplier.change_state', 'CHANGE_STATES', 'keyed'],
  ['customer.status', 'CUSTOMER_STATES', 'keyed'],
  ['reim.state', 'REIM_STATES', 'keyed'],
  ['reim.fee_type', 'REIM_FEE_TYPES', 'keyed'],
  ['asset.state', 'ASSET_STATES', 'keyed'],
  ['asset.kind', 'ASSET_KINDS', 'keyed'],
  ['asset.holder', 'ASSET_HOLDERS', 'keyed'],
  ['ar.state', 'AR_STATES', 'keyed'],
  ['ar.dun_way', 'AR_DUN_WAYS', 'list'],
  ['invoice.pay_state', 'PAY_STATES', 'keyed'],
  ['invoice.deduct', 'INV_DEDUCTS', 'keyed'],
  ['invoice.dir', 'INVOICE_DIRS', 'keyed'],
  ['bank.recon_state', 'RECON_STATES', 'keyed'],
  ['flow.instance_state', 'FLOW_STATES', 'keyed'],
  ['demand.state', 'DEMAND_STATES', 'keyed'],
  ['reconcile.check_state', 'RECON_CHECK_STATES', 'keyed'],
  ['reconcile.progress_state', 'RECON_PROGRESS_STATES', 'keyed'],
  ['reconcile.settlement_state', 'RECONCILE_SETTLEMENT_STATES', 'keyed'],
  ['reconcile.verify_state', 'RECONCILE_VERIFY_STATES', 'keyed'],
  ['reconcile.exception_kind', 'RECON_EXCEPTION_KINDS', 'keyed'],
  ['reconcile.exception_category', 'RECON_EXCEPTION_CATEGORIES', 'keyed'],
  ['inquiry.status', 'INQUIRY_STATES', 'keyed'],
  ['expense.kind', 'EXPENSE_KINDS', 'keyed'],
  ['project.accounting_state', 'ACCOUNTING_STATES', 'keyed'],
]

/** 头注释按端: 正文两份逐字同一, 只有消费口径与守卫落点不同 */
const HEADERS = {
  web: `// GENERATED — 改 JSON 别改本文件 (源: ../server/src/main/resources/constants/state-texts.json, C1 唯一源)
// 重跑: node web/tools/gen-state-texts.mjs (一次落 web/app 两份); 新鲜度由 tests/state-texts.test.ts 钉住。
// 消费: 现役常量文件 (biz/proj.ts, biz/settle.ts, data/settles.ts, ...) re-export 本文件的导出, 消费方引原名零改动。
// 形状: 每族两份 —— NAME 键值表 key→label (状态比较引键, 红线 A8) + NAME_LIST 词面数组 (order 序 = 库序/链序, 下拉/筛选用)。
// value=null 的族 (库值即词面本身或读侧现算: supplier.change_state / asset.state / bank.recon_state 部分) 键值表照常生成
// —— web 只消费词面, 库值码不进 web; 要纯词面数组吃 NAME_LIST。
// settle.chain 是 server 实序 (财务审批在链尾), C4 起即现役链单源: biz/settle.ts 的 APPLY_NODES 从
// SETTLE_CHAIN_NODES 派生、SETTLE_FLOW 随之, 手抄链表已退役, 别再另抄一份。
`,
  app: `// GENERATED — 改 JSON 别改本文件 (源: ../server/src/main/resources/constants/state-texts.json, C1 唯一源)
// 重跑: node web/tools/gen-state-texts.mjs (一次落 web/app 两份)。
// 消费: 页面 / data / biz 直接 import 本文件, 不建转出门面 (红线 C4); 状态比较引键 (APPLY_STATES.draft 式),
// 筛选词表吃 NAME_LIST, 色表等键表用计算键 ([BILL_KEYS.pay]: ...); 词面字面量回潮由 tests/arch-guard.test.ts 拦。
// 形状: 每族两份 —— NAME 键值表 key→label + NAME_LIST 词面数组 (order 序 = 库序/链序)。
// value=null 的族键值表照常生成 —— 前端只消费词面, 库值码不进前端。
// settle.chain 是 server 实序 (财务审批在链尾): SETTLE_CHAIN_NODES 的 node 字段即审批节点名, 别再另抄一份。
`,
}

const q = (s) => JSON.stringify(s)

export function build(jsonSrc, target = 'web') {
  const header = HEADERS[target]
  if (!header) throw new Error(`未知生成目标: ${target} (只认 ${Object.keys(TARGETS).join(' / ')})`)
  const byName = new Map(JSON.parse(jsonSrc).families.map((f) => [f.family, f]))
  const missing = FAMILIES.map(([fam]) => fam).filter((fam) => !byName.has(fam))
  if (missing.length) throw new Error(`state-texts.json 缺族: ${missing.join(', ')}`)
  let out = header
  for (const [fam, name, form] of FAMILIES) {
    const f = byName.get(fam)
    out += `\n// ${fam} —— ${f.storage}\n`
    if (form === 'chain') {
      const nodes = f.items
        .map((it) => `  { key: ${q(it.key)}, node: ${q(it.node)}, role: ${q(it.role)}, state: ${q(it.state)}, value: ${it.value} },`)
        .join('\n')
      out += `export const SETTLE_CHAIN_NODES = [\n${nodes}\n] as const\n`
      out += `export const SETTLE_CHAIN = ${JSON.stringify(f.chain)} as const\n`
      out += `export const SETTLE_CHAIN_OFF = ${JSON.stringify(f.offChain)} as const\n`
      out += `/** 结算单侧只读镜像节点 (ROLE_BY_NODE 含付款节点, 不占申请链位) */\nexport const SETTLE_CHAIN_PAY_MIRROR = { node: ${q(f.payMirror.node)}, role: ${q(f.payMirror.role)} } as const\n`
      continue
    }
    if (form === 'list') {
      out += `export const ${name}: string[] = [${f.items.map((it) => q(it.label)).join(', ')}]\n`
      continue
    }
    const kv = f.items.map((it) => `  ${it.key}: ${q(it.label)},`).join('\n')
    out += `export const ${name} = {\n${kv}\n} as const\n`
    out += `export const ${name}_LIST = [${f.items.map((it) => q(it.label)).join(', ')}] as const\n`
  }
  return out
}

/* 直接跑才落盘; 被测试 / 仓根检查脚本 import 时只算不写 */
if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const json = readFileSync(join(ROOT, SOURCE), 'utf8')
  for (const [target, rel] of Object.entries(TARGETS)) {
    const out = build(json, target)
    writeFileSync(join(ROOT, rel), out)
    console.log(`${rel}: ${FAMILIES.length} 族 → ${out.split('\n').length} 行`)
  }
}
