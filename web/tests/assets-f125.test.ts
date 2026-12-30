// 固定资产批量导入预览保真单测 (F125 · CSV 轨, diff-R16-fallback-sweep §9 · SRC biz/assetImport.js / Assets.vue)
// AS6 重写 (oa-src 2792ce9 ④ 只建不覆盖): 覆盖: 三类拒收 (字典外类别/使用部门、缺名称、负数) / 日期归一 /
// 判重 SN 优先+组合退路 (命中跳行不中止) / 派生列只提示一次 / importPreview 分桶 (坏行与重复行都不计入将新建数) /
// 弹窗文案逐字 (4 KPI 名、重复跳过 warn 块、成功 toast、要建档的内容表列名) —— 扫描钉。
// 编号人工化 (2026-10-20): 导入 CSV 编号列必读必判重 —— 新增用例 CSV 均带编号; 「保存时由系统发号」退役。
// 2026-10-21 铁律改口径: 持有人+起提日期可导 (mock 轨落库补记领用), 「状态」仍只导出; 缺编号列整表抛 AST-0030 同句。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import {
  assetDictRows,
  ASSET_ITEMS,
  ASSET_LOGS,
  applyImport,
  groupByHolder,
  holderFlagOf,
  holderOf,
  importDate,
  importPreview,
  issueAsset,
  normalizeHolder,
  parseImportCsv,
  previewVm,
  statusOf,
  type AssetItem,
} from '@/data/assets'
import {
  ASSET_HOLDERS,
  ASSET_STATES,
} from '@/biz/state-texts.gen'

// 2026-10-14 巨页拆分: 批量导入抽到 AssetImportModal, 扫描面=view+组件并集 (文案单源钉照旧)
const VIEW = readFileSync('src/views/assets/index.vue', 'utf8')
  + readFileSync('src/components/AssetImportModal.vue', 'utf8')
const ISSUE_MODAL = readFileSync('src/components/AssetIssueModal.vue', 'utf8')

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

const PRISTINE_ITEMS: AssetItem[] = JSON.parse(JSON.stringify(ASSET_ITEMS))
const PRISTINE_LOGS = JSON.parse(JSON.stringify(ASSET_LOGS))

beforeEach(() => {
  stubSession()
})
afterEach(() => {
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...JSON.parse(JSON.stringify(PRISTINE_ITEMS)))
  ASSET_LOGS.splice(0, ASSET_LOGS.length, ...JSON.parse(JSON.stringify(PRISTINE_LOGS)))
  vi.unstubAllGlobals()
})

describe('归一函数 (SRC assetImport.js toDate)', () => {
  it('日期: 2026/3/5 与 Excel 序列号都归一成 YYYY-MM-DD; 认不出给空串', () => {
    expect(importDate('2026/3/5')).toBe('2026-03-05')
    expect(importDate('46086')).toBe('2026-03-05')
    expect(importDate('明年某天')).toBe('')
  })
  it('中文日期: 只认全格式 Y年M月D日 (带时间后缀兼容); 缺日/缺年/夹空格不认', () => {
    expect(importDate('2026年10月3日')).toBe('2026-10-03')
    expect(importDate('2026年10月3日 14:30')).toBe('2026-10-03')
    expect(importDate('2026年10月3')).toBe('')
    expect(importDate('2026年10月')).toBe('')
    expect(importDate('2026 年 10 月 3 日')).toBe('')
  })
})

describe('拒收 + 异常值 (AS6 只建不覆盖, 每行都是新建故全行要求)', () => {
  it('类别不在字典里 → 整行不导入, 可选值列出来', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别\nF125-K1,总公司,怪机器,时光机')
    expect(p.rows).toHaveLength(0)
    expect(p.issues[0].why).toBe(`类别「时光机」不在字典里 —— 可选：${assetDictRows('assetCat').map((c: { code: string; name: string }) => c.name).join(' / ')}`)
  })
  it('字典外的公司不进 patch, 整行拦下', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别\nF125-K2,外星公司,怪机器,显示器')
    expect(p.issues[0].why).toContain('使用部门「外星公司」不在字典里')
  })
  it('价格负数 → 「价格不能是负数」; 非数字 → 「不是数字」 (表头旧「原值」列名也认)', () => {
    const neg = parseImportCsv('资产编号,使用部门,名称,类别,价格\nF125-K3,总公司,怪机器,显示器,-5')
    expect(neg.issues[0].why).toBe('价格不能是负数')
    const txt = parseImportCsv('资产编号,使用部门,名称,类别,价格\nF125-K4,总公司,怪机器,显示器,八千')
    expect(txt.issues[0].why).toBe('价格「八千」不是数字')
    const legacy = parseImportCsv('资产编号,使用部门,名称,类别,原值\nF125-K5,总公司,怪机器,显示器,-5')
    expect(legacy.issues[0].why).toBe('价格不能是负数')
  })
  it('千分位与「元」照收 (8,000 元 = 8000)', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,价格\nF125-1,总公司,怪机器,显示器,"8,000 元"')
    expect(p.issues).toHaveLength(0)
    expect(p.rows[0].patch.price).toBe(8000)
  })
  it('没有「名称」列 → 抛整表级错误 (弹窗内显示)', () => {
    expect(() => parseImportCsv('资产编号,型号\nZC-2026-001,X1')).toThrow('没找到「名称」列 —— 请用「导出台账」得到的表格作为模板')
  })
  it('只有编号没有名称 → 拦下 (编号不作数了, 名称必填)', () => {
    const p = parseImportCsv('资产编号,使用部门,名称\nNEW-404,总公司,')
    expect(p.issues[0].why).toBe('新建资产必须有名称')
  })
  it('「是否租赁」写值域外的词 → 拦下 (它决定到期时间落哪个键)', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,是否租赁\nF125-K6,总公司,怪机器,显示器,代购')
    expect(p.issues[0].why).toBe('是否租赁「代购」只认 购买 / 租赁')
  })
  it('「到期时间」不是日期 → 拦下; 空着允许进', () => {
    const bad = parseImportCsv('资产编号,使用部门,名称,类别,到期时间\nF125-K7,总公司,怪机器,显示器,明年')
    expect(bad.issues[0].why).toBe('到期时间「明年」不是日期，认 2026-10-3 / 2026年10月3日')
    const ok = parseImportCsv('资产编号,使用部门,名称,类别\nF125-2,总公司,怪机器,显示器')
    expect(ok.issues).toHaveLength(0)
    expect(ok.rows[0].patch.useTo).toBeUndefined()
  })
  it('没有「资产编号」列 → 抛整表级错误 (与名称同闸, AST-0030 同句 2026-10-21)', () => {
    expect(() => parseImportCsv('公司,名称,类别\n总公司,怪机器,显示器'))
      .toThrow('没找到「资产编号」列 —— 请用「导出台账」得到的表格作为模板')
  })
})

describe('忽略列与预览分桶 (SRC Assets.vue:221-231,654 · 2026-10-21 持有人可导版)', () => {
  it('只剩「状态」列整表提示一次; 持有人+起提日期进类型化字段不进 patch', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人,起提日期,状态\nF125-3,总公司,新机器,显示器,李四,2026-08-01,在用')
    expect(p.ignored).toEqual(['状态'])
    expect(p.rows[0].holder).toBe('李四')
    expect(p.rows[0].firstOn).toBe('2026-08-01')
    expect(p.rows[0].patch).not.toHaveProperty('holder')
    expect(p.rows[0].patch).not.toHaveProperty('status')
  })
  it('「在库」按空收 + 起提日期整体忽略 (导出台账回导自洽)', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人,起提日期\nF125-H1,总公司,闲置机,显示器,在库,2026-08-01')
    expect(p.issues).toHaveLength(0)
    expect(p.rows[0].holder).toBe('')
    expect(p.rows[0].firstOn).toBe('')
  })
  it('填了持有人没填起提日期 → 整行拦 (宁拦不猜); 非日期拦; 晚于今天拦; 超 100 字符拦', () => {
    const noOn = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人\nF125-H2,总公司,缺日期机,显示器,李四')
    expect(noOn.issues[0].why).toBe('填了持有人必须填「起提日期」—— 线下第一次领用那一天')
    const badOn = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人,起提日期\nF125-H3,总公司,烂日期机,显示器,李四,明年')
    expect(badOn.issues[0].why).toBe('起提日期「明年」不是日期，认 2026-10-3 / 2026年10月3日')
    const future = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人,起提日期\nF125-H4,总公司,未来机,显示器,李四,2999-01-01')
    expect(future.issues[0].why).toBe('起提日期「2999-01-01」晚于今天 —— 线下领用不可能发生在未来')
    const long = parseImportCsv(`资产编号,使用部门,名称,类别,当前持有人,起提日期\nF125-H5,总公司,长名机,显示器,${'名'.repeat(101)},2026-08-01`)
    expect(long.issues[0].why).toBe(`当前持有人「${'名'.repeat(101)}」超过 100 个字符`)
  })
  it('持有人非空 + 状态列「闲置」→ warns 警示桶, 行照常导不拦', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人,起提日期,状态\nF125-H6,总公司,矛盾机,显示器,李四,2026-08-01,闲置')
    expect(p.rows).toHaveLength(1)
    expect(p.issues).toHaveLength(0)
    expect(p.warns[0].why).toBe('状态列填了「闲置」与持有人矛盾 —— 导入按持有人补记领用，显示为在用')
  })
  it('有问题的行不计入将新建数; 同款异编号放行 (判重编码化 2026-10-22)', () => {
    const p = parseImportCsv([
      '资产编号,使用部门,名称,类别,型号,购入日期,价格',
      'F125-4,总公司,新显示器,显示器,,,3000',
      'F125-5,总公司,荣耀笔记本电脑,显示器,35435435435,2026-09-22,5888',
      'F125-6,总公司,坏类别,时光机,,,1',
    ].join('\n'))
    const pv = importPreview(p)
    expect(pv.total).toBe(2) // 解析到 = 进 rows 的行数 (问题行不在; F125-5 与种子同款, 异编号照进)
    expect(pv.bad).toBe(1)
    expect(pv.add).toBe(2)
    expect(pv.changed).toHaveLength(2)
  })
  it('applyImport mock 轨: 只建不覆盖, 计数 {created, skipped}', async () => {
    const before = ASSET_ITEMS.map((a) => a.id)
    const p = parseImportCsv([
      '资产编号,使用部门,名称,类别,序列号SN',
      'F125-7,总公司,纯新建甲,显示器,SN-NEW-1',
      'F125-8,总公司,纯新建乙,显示器,THINKPAD X1 CARBON', // SN 撞种子 ZC-2026-001 → 异编号照建 (判重编码化)
      'F125-9,总公司,缺类别,时光机,', // 坏行 → skipped
    ].join('\n'))
    const r = await applyImport(p)
    expect(r).toEqual({ created: 2, skipped: 1 })
    expect(ASSET_ITEMS.filter((a) => !before.includes(a.id))).toHaveLength(2)
  })
  it('applyImport mock 轨补记领用 (2026-10-21): 持有人非空 ⇒ 落库一条「领用」, 状态现算即在用', async () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人,起提日期,状态\nF125-H7,总公司,线下已领机,显示器,李四,2026-08-01,闲置')
    const r = await applyImport(p)
    expect(r.created).toBe(1)
    const a = byName('线下已领机')
    expect(a).toBeDefined()
    expect(holderOf(a as AssetItem)).toBe('李四')
    expect(statusOf(a as AssetItem)).toBe(ASSET_STATES.inUse) // 「闲置」列没导进来, 持有人在 ⇒ 不可能闲置
    const log = ASSET_LOGS.find((l) => l.assetId === 'F125-H7' && l.kind === '领用')
    expect(log?.who).toBe('李四')
    expect(log?.at).toBe('2026-08-01')
    expect(log?.note).toBe('批量导入补记（线下首次领用）')
  })
})

describe('previewVm: mock 解析结果折算统一预览模型 (一套渲染吃两轨)', () => {
  it('计数与 changed.detail 人话串 (编号单列, 名称不入 detail)', () => {
    const p = parseImportCsv([
      '资产编号,使用部门,名称,类别,序列号SN',
      'PV-1,总公司,预览甲,显示器,SN-PV-1',
      'PV-2,总公司,坏类别,时光机',
    ].join('\n'))
    const vm = previewVm(p)
    expect(vm.add).toBe(1)
    expect(vm.bad).toBe(1)
    expect(vm.warns).toHaveLength(0)
    expect(vm.changed).toHaveLength(1)
    const row = vm.changed[0]
    expect(row.code).toBe('PV-1')
    expect(row.name).toBe('预览甲')
    expect(row.detail).not.toContain('name：') // 名称列单显, 不进明细串 (importDiffText 滤 name)
    expect(row.detail).toContain('sn：SN-PV-1')
  })
  it('持有人行 detail 尾部出「当前持有人/起提日期」 (真轨 patchOf 声明序同源)', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人,起提日期\nPV-3,总公司,预览丙,显示器,王五,2026-09-02')
    const vm = previewVm(p)
    expect(vm.changed[0].detail).toContain('当前持有人：王五')
    expect(vm.changed[0].detail).toContain('起提日期：2026-09-02')
  })
})

describe('弹窗文案与结构 (AS6 只建不覆盖版; 2026-11-02 提示文案精简后规则解释分句退役)', () => {
  const cases: [string, string][] = [
    ['KPI: 解析到', '解析到'],
    ['KPI: 将新建', '将新建'],
    ['KPI: 有问题不导入 + 其余行照常导入', '其余行照常导入'],
    ['忽略列提示 (简化句)', '列会被忽略。'],
    ['警示块: 状态列自相矛盾', '<b>下列行的「状态」列与持有人自相矛盾</b>，照常导入（按持有人补记领用，显示为在用）：'],
    ['问题行清单标题', '<b>下列行不会导入</b>，其余行照常导入：'],
    ['问题行溢出', '…另有 {{ preview.issues.length - 12 }} 条'],
    ['diff 表列名', '要建档的内容'],
    ['新建行编号列', 'text: (r) => r.code'],
    ['diff 表溢出', '行，确认后一并导入'],
    ['无可导入行', '表里没有可导入的行'],
    ['错误: 未选文件', 'importErr.value = \'请先选择文件\''],
    ['成功回显', '导入完成：新增 ${out.created} 件'],
    ['成功回显: 问题行尾注', '${out.skipped} 行有问题未导入'],
    ['规则块保留上传格式一句 (模板=导出台账列名, xlsx/csv 都收)', '<b>规则</b>：模板 = 导出台账的列名，<b>xlsx / csv 都收</b>。'],
  ]
  for (const [name, text] of cases) {
    it(name, () => {
      expect(VIEW.includes(text)).toBe(true)
    })
  }
  it('更新资料口径整体退役', () => {
    expect(VIEW).not.toContain('更新资料')
    expect(VIEW).not.toContain('更新 ${out.updated}')
    expect(VIEW).not.toContain('r.kind === \'新增\' ? \'（按规则生成）\' : r.id')
  })
})

describe('公共持有人哨兵 (2026-11-02): 存储与流转同人名, 读面特判按人查看/硬筛选', () => {
  it('归一: 去空白等于「公共」落常量; 「在库」按空; 变体词原样当人名不猜', () => {
    expect(normalizeHolder(' 公 共 ')).toBe(ASSET_HOLDERS.public)
    expect(normalizeHolder('在库')).toBe('')
    expect(normalizeHolder('共用')).toBe('共用')
    expect(normalizeHolder(' 李四 ')).toBe('李四')
  })
  it('导入填「公共」+ 起提日期 → 补记一条领用: 持有人=公共、状态在用; 缺起提日期照旧整行拦', async () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人,起提日期\nPUB-1,总公司,会议室空调,显示器,公共,2026-08-01')
    expect(p.issues).toHaveLength(0)
    expect(p.rows[0].holder).toBe(ASSET_HOLDERS.public)
    await applyImport(p)
    const a = byName('会议室空调')
    expect(a).toBeDefined()
    expect(holderOf(a as AssetItem)).toBe(ASSET_HOLDERS.public)
    expect(statusOf(a as AssetItem)).toBe(ASSET_STATES.inUse)
    const noOn = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人\nPUB-2,总公司,走廊空调,显示器,公共')
    expect(noOn.issues[0].why).toBe('填了持有人必须填「起提日期」—— 线下第一次领用那一天')
  })
  it('按人查看不列「公共」组, 组标恒不标离职/查无此人', async () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,当前持有人,起提日期\nPUB-3,总公司,大厅空调,显示器,公共,2026-08-01')
    await applyImport(p)
    expect(groupByHolder().some((g) => g.who === ASSET_HOLDERS.public)).toBe(false)
    expect(holderFlagOf(ASSET_HOLDERS.public)).toEqual({ left: false, unknown: false })
  })
  it('手动分配使用人填「公共」→ 同一条领用路 (mock 轨)', async () => {
    const idle = ASSET_ITEMS.find((a) => statusOf(a) === ASSET_STATES.idle) as AssetItem
    await issueAsset({ assetCode: idle.id, who: ' 公共 ', issueOn: '2026-08-02', note: '' })
    expect(holderOf(idle)).toBe(ASSET_HOLDERS.public)
    expect(statusOf(idle)).toBe(ASSET_STATES.inUse)
  })
  it('文案钉: 台账「当前持有人」表头多值筛选与分配弹窗公共设备勾选', () => {
    expect(VIEW).toContain("key: 'holder'")
    expect(VIEW).toContain("filterType: 'multi'")
    expect(VIEW).toContain('holderOf(a) || ASSET_HOLDERS.inStock')
    expect(ISSUE_MODAL).toContain('data-test="asset-issue-public"')
    expect(ISSUE_MODAL).toContain('公共设备（空调等，不落到人；持有人记为「{{ ASSET_HOLDERS.public }}」）')
  })
})

function byName(name: string): AssetItem | undefined {
  return ASSET_ITEMS.find((a) => a.name === name)
}
