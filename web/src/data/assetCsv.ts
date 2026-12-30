// 资产域·批量导入解析与真轨文件端点 (刀D2 自 data/assets.ts 拆出, 纯搬移零行为变化)
// 覆盖: 台账 CSV 列头词 (与后端 ledgerHeaders 同序) + 整表 CSV 切分/列定位/日期数字字典归一 +
//   批量导入解析 (SRC biz/assetImport.js parseAssetRows 同判据, 编号人工化/判重/持有人可导) +
//   预览派生与「要建档的内容」人话串 + 真轨文件端点接线 (preview/file, xlsx 全交后端两轨同判据)。
// 落库段 applyImport 吃 hub 写动作 createAsset 留 hub; 台账/接线件住 assetStore, 词表住 assetVocab,
//   持有人哨兵归一住 assetDerived —— 全部单向消费零环。
// B8a 断奶口径: 前端禁拉项目主档拼显示; PROJECTS import 只剩导入表「项目名 → id」写侧解析 (落库存 id, 非显示拼装)。
import { upload } from '@/api/http'
import { unwrapVoid, type Envelope } from '@/data/helpers'
import { todayText } from '@/utils/format'
import { ASSET_STATES } from '@/biz/state-texts.gen'
import { PROJECTS } from '@/data/projects'
import { ASSET_ITEMS, applyBoth } from './assetStore'
import { ASSET_CONSUMABLES, ASSET_LEASES, ASSET_PUBLICS, assetDictRows, assetDueKey, catNameOf, orgNameOf, type AssetLease } from './assetVocab'
import { normalizeHolder } from './assetDerived'
import type { AssetItem } from './assets'

// ============================== 导出台账 / 批量导入 ==============================

/** 列名与批量导入模板一致 (原站: 「用导出台账得到的表格就是模板」); 尾部三列: 2026-10-21 起 当前持有人/起提日期
 *  随台账可导 (持有人非空 ⇒ 落库补记一条领用), 「状态」仍只导出不导入; AS2 折旧四列已下线, AS6 保修至列换
 *  是否租赁/到期时间 两列; AB4 增 是否易耗品 列; V330 增 是否公共 列 (表头词与导入一致, 后端 ledgerHeaders 同序 19 列) */
export const LEDGER_CSV_COLS = ['资产编号', '使用部门', '名称', '类别', '型号', '序列号SN', '购入日期', '价格', '是否租赁', '是否易耗品', '是否公共', '到期时间', '存放地', '使用区域', '使用项目', '备注']
export const LEDGER_CSV_ALL_COLS = [...LEDGER_CSV_COLS, '当前持有人', '起提日期', '状态']

// ============================== 批量导入解析 (SRC biz/assetImport.js parseAssetRows) ==============================

/** 表里这几列会被忽略 —— 它是算出来的, 不是填出来的 (后端 statusColOf 同语义);
 *  2026-10-21 铁律改口径: 「当前持有人」从忽略列升级为可导列 (补记领用), 只剩「状态」半句 */
const IMPORT_DERIVED = ['状态']

/** 整表 CSV 切分 (认引号内的逗号与换行; SRC :221-237) —— 导出的台账带引号包住的备注, 逐行切会截断 */
function parseCsvAll(text: string): string[][] {
  const rows: string[][] = []
  let row: string[] = []
  let cell = ''
  let quoted = false
  const s = String(text).replace(/^﻿/, '').replace(/\r\n?/g, '\n')
  for (let i = 0; i < s.length; i++) {
    const c = s[i]
    if (quoted) {
      if (c === '"') { if (s[i + 1] === '"') { cell += '"'; i++ } else quoted = false }
      else cell += c
    } else if (c === '"') quoted = true
    else if (c === ',') { row.push(cell); cell = '' }
    else if (c === '\n') { row.push(cell); rows.push(row); row = []; cell = '' }
    else cell += c
  }
  if (cell !== '' || row.length) { row.push(cell); rows.push(row) }
  return rows
}

/** 前 6 行里定位列 (去空白后等于或以键开头都算), 同时给出表头行 (SRC rosterParse findCol) */
function findCol(rows: string[][], ...keys: string[]): { col: number; headRow: number } {
  for (let ri = 0; ri < Math.min(6, rows.length); ri++) {
    const r = rows[ri] ?? []
    for (let c = 0; c < r.length; c++) {
      const t = String(r[c] ?? '').replace(/\s/g, '')
      if (keys.some((k) => t === k || t.startsWith(k))) return { col: c, headRow: ri }
    }
  }
  return { col: -1, headRow: -1 }
}

/** 日期归一 YYYY-MM-DD: Excel 序列号、2026/3/5 与 2026年10月3日 都认, 认不出返回 '' (SRC rosterParse toDate) */
export function importDate(v: string | null | undefined): string {
  const s = String(v ?? '').trim()
  if (!s) return ''
  const n = Number(s)
  // Excel 序列号 → UTC 日期 (刀D2: 原 toISOString().slice(0,10) 撞 check-web 规则⑦, 改 UTC 取值拼串, 输出逐字节等价)
  if (n && n > 1000 && n < 80000) {
    const dt = new Date(Date.UTC(1899, 11, 30) + n * 86400000)
    return `${dt.getUTCFullYear()}-${String(dt.getUTCMonth() + 1).padStart(2, '0')}-${String(dt.getUTCDate()).padStart(2, '0')}`
  }
  // 中文日期只认全格式 (缺日/缺年/夹空格不认 —— 宁报错不猜), 与后端 AssetCsvUtils 同构互校
  const m = s.match(/^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})/) ?? s.match(/^(\d{4})年(\d{1,2})月(\d{1,2})日/)
  return m ? `${m[1]}-${String(Number(m[2])).padStart(2, '0')}-${String(Number(m[3])).padStart(2, '0')}` : ''
}

/** 数字: 千分位/全角逗号/空格/「元」都剥掉; 空 → null, 认不出 → NaN */
function importNum(v: string | null | undefined): number | null {
  const s = String(v ?? '').trim().replace(/[,，\s元]/g, '')
  if (s === '') return null
  const n = Number(s)
  return Number.isFinite(n) ? n : Number.NaN
}

/** 字典行 id (W2 换 id 面): 表里写行 id / 英文标识 / 中文名都认 → 产行 id, 与后端归一三认
 *  (行 id 主 / dict_code / 中文名) 同构互为校验; 对不上字典返回 '' —— 猜一个最像的等于把这台机器
 *  编到别的类别里去。真轨上送形态不变 (csv 原文, 后端归一), 本地解析只做预览与校验 + mock 轨落库 */
function importDictId(list: { id: string; code: string; name: string }[], val: string | null | undefined): string {
  const s = String(val ?? '').trim()
  if (!s) return ''
  return list.find((x) => x.id === s)?.id ?? list.find((x) => x.code === s)?.id ?? list.find((x) => x.name === s)?.id ?? ''
}

export interface AssetImportRow {
  lineNo: number
  kind: '新增'
  id: string // 表里填的编号 (编号人工化: 必读必判重, mock 轨落库即用它)
  name: string
  patch: Partial<AssetItem> // 非空单元格增量 (lease 恒出, 购买也显式落库)
  changed: string[] // = patch 键序 (每行都是新建, 没有旧值可比)
  holder: string // 当前持有人 (「在库」已按空收; 非空 ⇒ mock 轨落库补记一条领用)
  firstOn: string // 起提日期 YYYY-MM-DD (holder 非空时必填, holder 空恒 '')
}

export interface AssetImportIssue { lineNo: number; name: string; why: string }

export interface AssetImportParsed {
  rows: AssetImportRow[]
  adds: number
  issues: AssetImportIssue[] // 有问题的行不导入, 其余照常 (编号判重命中也在此 —— 判重编码化后无独立 dups 桶)
  ignored: string[] // 表里出现过的派生列 (状态), 整表只提示一次
  warns: AssetImportIssue[] // 文件自相矛盾警示行 (持有人非空 + 状态列「闲置」), 行照常导只提示
}

/**
 * 批量导入解析 (CSV 轨; 真轨文件一律交后端 AssetImportParser, 两轨同判据互为校验)。
 * AS6 只建不覆盖 (oa-src 2792ce9 ④) + 编号人工化 (2026-10-20):
 * ① 编号列**必读必判重** —— 缺号 / 超 32 字符 / 与库内重 (含已删除的旧档占号) / 批内自重
 *   都整行进 issues 跳行, 其余照导, 合法行的编号原样落库; 整表没这列直接抛 AST-0030 同句;
 * ② 判重只用编号 (2026-10-22 编码化, 主动偏离 oa-src, 后端同判): 旧 SN/组合 (名称+型号+价格+购入日)
 *   判重退役 —— 组合键会把「真买了两张一样的桌子」误拦; 同 SN 异编号放行是明面代价;
 * ③ 解析不落库, 有问题的行整行不导入。
 * ④ 2026-10-21 铁律改口径 (后端 bindHolder 同判): 当前持有人可导 —— 「在库」按空收,
 *   超 100 字符拦; 填了持有人必填「起提日期」(非日期/晚于今天拦), 持有人空则日期整体忽略;
 *   mock 轨落库同事务补记一条「领用」(who=原文本, at=起提日期), 状态现算即非闲置。
 *   「状态」列仍不导入 (由流转记录算出来); 与持有人矛盾只进 warns 警示桶不拦。
 */
export function parseImportCsv(text: string): AssetImportParsed {
  const raw = parseCsvAll(text)
  const C = {
    id: findCol(raw, '资产编号', '编号'),
    org: findCol(raw, '使用部门'), // 2026-11-02 改名: 旧名「公司」不再认 (后端 AssetColumnEnum 同口径, 旧表明报错)
    name: findCol(raw, '名称', '资产名称'),
    cat: findCol(raw, '类别', '资产类别'),
    model: findCol(raw, '型号'),
    sn: findCol(raw, '序列号SN', '序列号', 'SN'),
    buyOn: findCol(raw, '购入日期', '购入时间', '购置日期'),
    price: findCol(raw, '价格', '原值', '金额', 'purchase'),
    lease: findCol(raw, '是否租赁', '租赁与购买', '取得方式'),
    consumable: findCol(raw, '是否易耗品'),
    isPublic: findCol(raw, '是否公共'),
    due: findCol(raw, '到期时间', '租赁到期时间', '使用到期时间', '到期日'),
    place: findCol(raw, '存放地', '存放位置', '位置'),
    dept: findCol(raw, '使用区域'), // 旧名「使用部门」已是 org 主名, 不能留给 dept (撞车)
    project: findCol(raw, '使用项目', '项目'),
    note: findCol(raw, '备注'),
    holder: findCol(raw, '当前持有人'),
    firstOn: findCol(raw, '起提日期', '起用日期'),
  }
  if (C.name.col < 0) throw new Error('没找到「名称」列 —— 请用「导出台账」得到的表格作为模板')
  // 编号每行必读 —— 列缺失逐行报等于慢速失败, 与名称同闸整表拒 (后端 AST-0030 同句, 2026-10-21)
  if (C.id.col < 0) throw new Error('没找到「资产编号」列 —— 请用「导出台账」得到的表格作为模板')
  const head = C.name.headRow
  const get = (r: string[], k: keyof typeof C): string => (C[k].col >= 0 ? String(r[C[k].col] ?? '').trim() : '')
  // 编号判重的两个集合 (编号人工化): 库内全量号 (mock 轨无软删模型, 真轨后端含软删占号同判)
  // + 批内已见号 —— 两行同号第二行跳, 与库内重同句
  const takenCodes = new Set(ASSET_ITEMS.map((a) => a.id))
  const seenCodes = new Set<string>()
  const rows: AssetImportRow[] = []
  const issues: AssetImportIssue[] = []
  const warns: AssetImportIssue[] = []
  const ignored = IMPORT_DERIVED.filter((k) => findCol(raw, k).col >= 0)
  // 「状态」列不导入 (由日志现算) —— 留列号供逐行矛盾警示 (后端 statusColOf 同语义)
  const statusCol = findCol(raw, '状态').col

  for (let i = head + 1; i < raw.length; i++) {
    const r = raw[i] ?? []
    const name = get(r, 'name')
    const id = get(r, 'id')
    if (!name && !id) continue // 空行 / 合计行
    const lineNo = i + 1
    const label = name || id
    if (!name) {
      issues.push({ lineNo, name: label, why: '新建资产必须有名称' })
      continue
    }

    const patch: Partial<AssetItem> = {}
    const set = (k: keyof AssetItem, v: unknown): void => { if (v !== '' && v != null) (patch as Record<string, unknown>)[k] = v }
    let bad = ''
    set('name', name)
    const catRaw = get(r, 'cat')
    const catId = importDictId(assetDictRows('assetCat'), catRaw)
    if (catRaw && !catId) bad = `类别「${catRaw}」不在字典里 —— 可选：${assetDictRows('assetCat').map((c) => c.name).join(' / ')}`
    set('cat', catId)
    const orgRaw = get(r, 'org')
    const orgId = importDictId(assetDictRows('assetOrg'), orgRaw)
    if (orgRaw && !orgId) bad = bad || `使用部门「${orgRaw}」不在字典里 —— 可选：${assetDictRows('assetOrg').map((c) => c.name).join(' / ')}`
    set('org', orgId)
    set('model', get(r, 'model'))
    set('sn', get(r, 'sn'))
    set('place', get(r, 'place'))
    set('note', get(r, 'note'))
    set('dept', get(r, 'dept'))
    // 本仓 project 存 id (SRC 存名), 表里写项目名或 id 都认
    const projRaw = get(r, 'project')
    if (projRaw) set('project', PROJECTS.find((p) => p.name === projRaw)?.id ?? projRaw)
    const buyOnRaw = get(r, 'buyOn')
    if (buyOnRaw) {
      const d = importDate(buyOnRaw)
      if (!d) bad = bad || `购入日期「${buyOnRaw}」不是日期，认 2026-10-3 / 2026年10月3日`
      else set('buyOn', d)
    }
    const priceRaw = get(r, 'price')
    if (priceRaw !== '') {
      const n = importNum(priceRaw)
      if (n == null || !Number.isFinite(n)) bad = bad || `价格「${priceRaw}」不是数字`
      else if (n < 0) bad = bad || '价格不能是负数'
      else set('price', n)
    }
    // 「是否租赁」空着按购买收 (存量老资产也是这么理解); 写了别的拦下 —— 它决定到期时间落哪个键
    const leaseRaw = get(r, 'lease')
    if (leaseRaw && !(ASSET_LEASES as readonly string[]).includes(leaseRaw)) bad = bad || `是否租赁「${leaseRaw}」只认 ${ASSET_LEASES.join(' / ')}`
    const lease: AssetLease = leaseRaw === '租赁' ? '租赁' : '购买'
    set('lease', lease === '租赁')
    // 「是否易耗品」三支路 (AB4, 前后端同判据): 是→true / 否与空→false (存量按否同一口径) /
    // 值域外整行拦 —— 归一只有两值, 猜半截等于把非标物资混进固定资产
    const conRaw = get(r, 'consumable')
    if (conRaw && conRaw !== ASSET_CONSUMABLES.yes && conRaw !== ASSET_CONSUMABLES.no) {
      bad = bad || `是否易耗品「${conRaw}」只认 ${ASSET_CONSUMABLES.yes} / ${ASSET_CONSUMABLES.no}`
    }
    set('consumable', conRaw === ASSET_CONSUMABLES.yes)
    // 「是否公共」三支路 (V330, 前后端同判据): 是/公共→true, 否与空→false, 值域外整行拦
    const pubRaw = get(r, 'isPublic')
    if (pubRaw && pubRaw !== ASSET_PUBLICS.yes && pubRaw !== ASSET_PUBLICS.no && pubRaw !== '公共') {
      bad = bad || `是否公共「${pubRaw}」只认 ${ASSET_PUBLICS.yes} / ${ASSET_PUBLICS.no} / 公共`
    }
    set('isPublic', pubRaw === ASSET_PUBLICS.yes || pubRaw === '公共')
    // 到期时间一个日期框, 库里分两个键存 (口径见 assetDueKey); 空着允许进
    const dueRaw = get(r, 'due')
    if (dueRaw) {
      const d = importDate(dueRaw)
      if (!d) bad = bad || `到期时间「${dueRaw}」不是日期，认 2026-10-3 / 2026年10月3日`
      else set(assetDueKey(lease), d)
    }
    // 当前持有人+起提日期可导 (2026-10-21, 后端 bindHolder 同判据): 「在库」按空收 (回导自洽),
    // 「公共」哨兵归一落常量 (2026-11-02, 与人名同路补记领用); 超 100 字符拦 (撞日志列宽 = 整批回滚,
    // 必须拦在应用层); 填持有人必填起提日期 (宁拦不猜), 非日期/晚于今天拦; 持有人空 ⇒ 起提日期单元格整体忽略
    const holder = normalizeHolder(get(r, 'holder'))
    let firstOn = ''
    if (holder) {
      if (holder.length > 100) bad = bad || `当前持有人「${holder}」超过 100 个字符`
      const firstRaw = get(r, 'firstOn')
      if (!firstRaw) bad = bad || '填了持有人必须填「起提日期」—— 线下第一次领用那一天'
      else {
        const d = importDate(firstRaw)
        if (!d) bad = bad || `起提日期「${firstRaw}」不是日期，认 2026-10-3 / 2026年10月3日`
        else if (d > todayText()) bad = bad || `起提日期「${firstRaw}」晚于今天 —— 线下领用不可能发生在未来`
        else firstOn = d
      }
    }
    // 编不出号就不能建: 编号必读 (编号人工化), 使用部门 / 类别每行都是新建故全行要求
    if (!bad && !id) bad = '新建资产必须填「编号」'
    else if (!bad && id.length > 32) bad = `编号「${id}」超过 32 个字符`
    if (!bad && !(patch as Record<string, unknown>).org) bad = '新建资产必须填「使用部门」'
    else if (!bad && !(patch as Record<string, unknown>).cat) bad = '新建资产必须填「类别」'
    if (bad) { issues.push({ lineNo, name: label, why: bad }); continue }

    // 编号判重 (编号人工化): 与库内重 (含软删占号) 或批内自重都进 issues 跳行, 其余照导
    if (takenCodes.has(id) || seenCodes.has(id)) {
      issues.push({ lineNo, name: label, why: `编号「${id}」已经有一件了 —— 已删除的旧档也占号，请换一个` })
      continue
    }
    seenCodes.add(id)

    rows.push({ lineNo, kind: '新增', id, name, patch, changed: Object.keys(patch), holder, firstOn })
    // 文件自相矛盾 (持有人非空 + 状态列「闲置」): 只警不拦 —— 补记领用后状态现算是在用
    if (statusCol >= 0 && holder && String(r[statusCol] ?? '').replace(/\s/g, '') === ASSET_STATES.idle) {
      warns.push({ lineNo, name: label, why: `状态列填了「${ASSET_STATES.idle}」与持有人矛盾 —— 导入按持有人补记领用，显示为在用` })
    }
  }
  return { rows, adds: rows.length, issues, ignored, warns }
}

/** 预览派生值 (SRC Assets.vue:221-231 impPreview): 有问题的行不计入将新建数 */
export interface AssetImportPreview {
  total: number
  bad: number
  add: number
  changed: AssetImportRow[]
}

export function importPreview(p: AssetImportParsed): AssetImportPreview {
  const bad = new Set(p.issues.map((i) => i.lineNo))
  const changed = p.rows.filter((r) => !bad.has(r.lineNo))
  return { total: p.rows.length, bad: bad.size, add: changed.length, changed }
}

/** 导入预览「要建档的内容」列 (AssetImportModal 单消费): 每行都是新建, 只列要落的键值
 *  (编号列除外 —— 保存时由系统发号); org/cat 两键 W2 起落字典行 id, 预览经反查转显示名
 *  (未命中存量回退原值) —— 裸 id 直出人看不懂是哪类; 尾部追加 当前持有人/起提日期
 *  (真轨 patchOf 声明序同源落在 patch 尾部, mock 由类型化字段现拼补上) */
export function importDiffText(r: AssetImportRow): string {
  const parts = Object.entries(r.patch)
    .filter(([k]) => k !== 'name')
    .map(([k, v]) => {
      if (k === 'org') return `${k}：${orgNameOf({ org: String(v) })}`
      if (k === 'cat') return `${k}：${catNameOf(String(v))}`
      return `${k}：${String(v)}`
    })
  if (r.holder) parts.push(`当前持有人：${r.holder}`)
  if (r.firstOn) parts.push(`起提日期：${r.firstOn}`)
  return parts.join('；')
}

// ──── 真轨文件端点接线 (xlsx/xls/csv 全交后端; mock 轨留本地 CSV) ────

/** 弹窗统一预览模型 —— 真轨 AssetImportPreviewView 与 mock AssetImportParsed 都折算成它, 一套渲染吃两轨;
 *  changed 行的 detail 是真轨后端算好的「字段：值」人话串 (mock 由 importDiffText 现拼), 编号列单显 */
export interface ImportIssueRow { lineNo: number; name: string; why: string }
export interface ImportChangedRow { lineNo: number; code: string; name: string; detail: string }
export interface ImportPreviewVM {
  add: number
  bad: number
  ignored: string[]
  issues: ImportIssueRow[]
  warns: ImportIssueRow[]
  changed: ImportChangedRow[]
}

/** mock 轨本地解析结果折算 VM (importPreview 已剔坏行, changed 即好行) */
export function previewVm(p: AssetImportParsed): ImportPreviewVM {
  const pv = importPreview(p)
  return {
    add: pv.add,
    bad: pv.bad,
    ignored: p.ignored,
    issues: p.issues.map((i) => ({ lineNo: i.lineNo, name: i.name, why: i.why })),
    warns: p.warns.map((i) => ({ lineNo: i.lineNo, name: i.name, why: i.why })),
    changed: pv.changed.map((r) => ({ lineNo: r.lineNo, code: r.id, name: r.name, detail: importDiffText(r) })),
  }
}

interface ImportRowViewDto { lineNo?: unknown; code?: unknown; name?: unknown; detail?: unknown }
interface IssueViewDto { lineNo?: unknown; name?: unknown; why?: unknown }
interface PreviewViewDto {
  rows?: ImportRowViewDto[] | null
  issues?: IssueViewDto[] | null
  ignored?: string[] | null
  warns?: IssueViewDto[] | null
}
interface ImportViewDto { assetItems?: unknown; assetLogs?: unknown; created?: unknown; skipped?: unknown }

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function toIssue(r: IssueViewDto): ImportIssueRow {
  return { lineNo: num(r.lineNo), name: text(r.name), why: text(r.why) }
}

/** 真轨预览 (只解析不落库): 文件 POST /asset/import/preview, 后端 rows/issues/ignored/warns 折算 VM
 *  (xlsx 前端读不了, 预览必须后端算; csv/txt 也同轨走后端保证前后端同判据) */
export async function assetImportPreview(file: File): Promise<ImportPreviewVM> {
  const form = new FormData()
  form.append('file', file)
  const env = await upload<Envelope<PreviewViewDto>>('/asset/import/preview', form)
  unwrapVoid(env, '解析')
  const d = env.data ?? {}
  const rows = d.rows ?? []
  return {
    add: rows.length,
    bad: (d.issues ?? []).length,
    ignored: d.ignored ?? [],
    issues: (d.issues ?? []).map(toIssue),
    warns: (d.warns ?? []).map(toIssue),
    changed: rows.map((r) => ({ lineNo: num(r.lineNo), code: text(r.code), name: text(r.name), detail: text(r.detail) })),
  }
}

/** 真轨落库 (同文件 POST /asset/import/file, 与 CSV 轨同解析器同落库段): 吃「写后整键」重注 + 计数 */
export async function assetImportFile(file: File): Promise<{ created: number; skipped: number }> {
  const form = new FormData()
  form.append('file', file)
  const env = await upload<Envelope<ImportViewDto>>('/asset/import/file', form)
  unwrapVoid(env, '批量导入')
  applyBoth(env.data)
  const d = env.data ?? {}
  return { created: num(d.created), skipped: num(d.skipped) }
}
