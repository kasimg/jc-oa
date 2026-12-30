// 字典维护三态与行集单测 (F116, diff-R16 §7 · SRC biz/dict.js 转写)
// 覆盖: 普通字典校验链逐字与短路顺序 / keyed 字典 (W1 与 plain 并构: 标识可改+新增必填, 两位码轨退役) /
// 只改叫法型长度断言 / usedDictIds 行 id 集合判据 (W2 换 id 面) / 行集(付款主体排除+payWay 编码) / 视图接线扫描钉
import { describe, expect, it, vi } from 'vitest'

// 行集断言要读 DICT_ROWS 常量: stub 'mock' 关掉模块自挂的 bootstrap 预取 (不发真请求, 同 system-wiring 惯例)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import {
  DICT_ELSEWHERE,
  codedDictNext,
  isCodeBound,
  isKeyedDict,
  keyedDictNext,
  plainDictNext,
  plainDictRows,
  usedDictIds,
  type DictEditRow,
} from '@/biz/dict'
import { DICT_ROWS } from '@/data/system'

const R = (v: string, t: string, was = t, wasV = v): DictEditRow => ({ v, t, was, wasV })

describe('plainDictNext · 普通字典校验链 (SRC 逐字与短路顺序)', () => {
  it('空列表 → 至少保留 1 个枚举值', () => {
    expect(plainDictNext([])).toBe('至少保留 1 个枚举值')
  })
  it('有标识没名称 → 标识 X 那一行还没填名称', () => {
    expect(plainDictNext([R('EDU', '')])).toBe('标识 EDU 那一行还没填名称')
    expect(plainDictNext([R('', '')])).toBe('标识 （空） 那一行还没填名称')
  })
  it('CT4 翻案(:101 定案): 新增行标识可空 → 落空串按序号占位 (历史行同样可空)', () => {
    expect(plainDictNext([R('', '新项', '', '')])).toEqual({ names: ['新项'], keys: [''] })
    // 历史项没标识: was 非空, 补填可空
    expect(plainDictNext([R('', '老项', '老项', '')])).toEqual({ names: ['老项'], keys: [''] })
  })
  it('CT2 锁解除: 已存标识可改 (标识走 codes 轨, 后端来者不拒)', () => {
    expect(plainDictNext([R('NEW', '行业', '行业', 'OLD')]))
      .toEqual({ names: ['行业'], keys: ['NEW'] })
  })
  it('已存标识不能清空 (后端对空码按同名称保留原标识, 放行 = 界面与库静默不一致)', () => {
    expect(plainDictNext([R('', '行业', '行业', 'OLD')]))
      .toBe('「行业」的标识不能清空 —— 已存的标识只能改，不能删')
  })
  it('标识不合规 → 只能用英文字母、数字、- 和 _，最长 32 位', () => {
    expect(plainDictNext([R('a b!', '行业', '', '')]))
      .toBe('标识「a b!」不合规 —— 只能用英文字母、数字、- 和 _，最长 32 位')
    expect(plainDictNext([R('x'.repeat(33), '行业', '', '')]))
      .toBe('标识「xxx」不合规 —— 只能用英文字母、数字、- 和 _，最长 32 位'.replace('xxx', 'x'.repeat(33)))
  })
  it('标识重复 (大小写不敏感) / 名称重复', () => {
    expect(plainDictNext([R('edu', 'a', '', ''), R('EDU', 'b', '', '')])).toBe('标识 EDU 重复了')
    expect(plainDictNext([R('e1', '短视频', '', ''), R('e2', '短视频', '', '')])).toBe('名称「短视频」重复了')
  })
  it('通过 → 名称与标识两列产出; 未补标识项保持空 keys', () => {
    expect(plainDictNext([R('EDU', '教育', '', ''), R('', '行业', '行业', '')]))
      .toEqual({ names: ['教育', '行业'], keys: ['EDU', ''] })
  })
  it('plainDictRows: 历史项带标识 → wasV 留档 (CT2 可改); 空标识 → 可补填', () => {
    expect(plainDictRows(['a', 'b'], ['K1', ''])).toEqual([
      { v: 'K1', t: 'a', was: 'a', wasV: 'K1' },
      { v: '', t: 'b', was: 'b', wasV: '' },
    ])
  })
})

describe('keyedDictNext · keyed 字典 (W1 与 plain 并构: 标识可改+新增必填, 两位码轨退役)', () => {
  it('新增行英文标识必填 (资产编号要用, 文案带行号)', () => {
    expect(keyedDictNext([R('ZGS', '总公司', '总公司', 'ZGS'), R('', '新公司', '', '')]))
      .toBe('第 2 项还没填英文标识 —— 资产编号要用')
    expect(keyedDictNext([R('', '', '', '')])).toBe('第 1 项还没填英文标识 —— 资产编号要用')
  })
  it('已存标识不能清空 (复用 plain 同款拦截, 文案逐字)', () => {
    expect(keyedDictNext([R('', '总公司', '总公司', 'ZGS')]))
      .toBe('「总公司」的标识不能清空 —— 已存的标识只能改，不能删')
  })
  it('改名 + 改标识同批通过 (已存标识可改, 名称随时改); 返回含 ids=行 id 透传 (S2b 行级 diff, 未附 id 出空串)', () => {
    expect(keyedDictNext([R('LAPTOP', '笔记本', '笔记本电脑', 'BJBDN')]))
      .toEqual({ names: ['笔记本'], keys: ['LAPTOP'], ids: [''] })
    expect(keyedDictNext([{ ...R('LAPTOP', '笔记本', '笔记本电脑', 'BJBDN'), id: '9002' }]))
      .toEqual({ names: ['笔记本'], keys: ['LAPTOP'], ids: ['9002'] })
  })
  it('标识合规 / 查重忽略大小写 / 名称重复走 plain 严格口径 (两位码轨「存量重名放行」退役)', () => {
    expect(keyedDictNext([R('a b!', 'x', '', '')]))
      .toBe('标识「a b!」不合规 —— 只能用英文字母、数字、- 和 _，最长 32 位')
    expect(keyedDictNext([R('edu', 'a', '', 'E1'), R('EDU', 'b', '', '')])).toBe('标识 EDU 重复了')
    expect(keyedDictNext([R('QT', '其他', '其他', 'QT'), R('MJGP', '其他', '门禁 / 工牌', 'MJGP')]))
      .toBe('名称「其他」重复了')
  })
  it('空列表 → 至少保留 1 个枚举值', () => {
    expect(keyedDictNext([])).toBe('至少保留 1 个枚举值')
  })
  it('致命回归钉 (刀2 → W1 翻新): 抽屉行 plainDictRows 构造 → 只改名称放行且标识原样 (was=原名称/wasV=原标识)', () => {
    expect(keyedDictNext(plainDictRows(['总集团'], ['ZGS'])))
      .toEqual({ names: ['总集团'], keys: ['ZGS'], ids: [''] })
    expect(plainDictRows(['总集团'], ['ZGS'])[0])
      .toEqual({ v: 'ZGS', t: '总集团', was: '总集团', wasV: 'ZGS' })
  })
})

describe('codedDictNext · 只改叫法型 (payWay)', () => {
  it('增删一项即拒绝 —— 文案逐字', () => {
    expect(codedDictNext(3, ['a', 'b']))
      .toBe('这本字典的枚举值带编码，只能改叫法、不能增删（原有 3 项，现在 2 项） —— 增删要连代码里认的那个编码一起改')
  })
  it('数量一致 → 只换名称', () => {
    expect(codedDictNext(2, [' 新名 ', 'b'])).toEqual(['新名', 'b'])
  })
})

describe('usedDictIds · badge 判据 (W2 换 id 面: 资产列现值=行 id 文本, 集合直比)', () => {
  it('org/cat 列现值 trim 后进集合, 空值不进; V62 未命中存量 (中文名) 自然不命中', () => {
    const items = [
      { id: 'ZGS-BJBDN-2026-00401-INIT', org: '9001', cat: '' },
      { id: 'AS0001', org: '', cat: '标注工位设备' }, // S3 未命中存量留原值 → 不占 badge
      { id: 'AS0002', org: ' 9001 ', cat: '9010' }, // trim 后与首行 org 同值, 集合去重 (判据大小写敏感, 照字符串原样)
    ]
    expect(usedDictIds(items, 'org')).toEqual(new Set(['9001']))
    expect(usedDictIds(items, 'cat')).toEqual(new Set(['标注工位设备', '9010']))
  })
})

describe('行集与字典形状 (F116)', () => {
  it('「付款主体」不入字典列表; DICT_ELSEWHERE 说明逐字', () => {
    expect(DICT_ROWS.some((d) => d.code === 'payer')).toBe(false)
    expect(DICT_ELSEWHERE.payer)
      .toBe('付款主体 = 打款公司的简称列表，随下方「打款公司」保存同步，不单独维护')
    expect(DICT_ELSEWHERE.tagVals).toContain('每个标签分类在上表单独一行')
  })
  it('21 本字典 (kbfileCat 随 V70+种子行入列); payWay 是唯一只改叫法型且带代码编码; assetOrg/assetCat 键值型已迁库 (AS3 起 mock keys=英文标识段, keyed 抽屉可达)', () => {
    expect(DICT_ROWS).toHaveLength(21)
    // kbfileCat: applyDict 回灌只覆写种子已有行, 缺行=后端键被丢 (2026-10-20 实测), 行必须在
    expect(DICT_ROWS.find((d) => d.code === 'kbfileCat')?.values)
      .toEqual(['制度定稿', '表单模板', '合同模板', 'VI 源文件', '扫描件', '其他'])
    expect(DICT_ROWS.find((d) => d.code === 'payWay')?.keys)
      .toEqual(['MONTHLY_MID', 'MONTHLY_END', 'HALF_HALF'])
    expect(DICT_ROWS.filter((d) => isKeyedDict(d.code)).map((d) => d.code)).toEqual(['assetOrg', 'assetCat'])
    expect(DICT_ROWS.find((d) => d.code === 'assetOrg')?.keys).toEqual(['ZGS'])
    expect(DICT_ROWS.find((d) => d.code === 'assetCat')?.keys)
      .toBeUndefined() // V76 全量替换后 mock 轨英文标识整体留空 (真轨 dict_code=NULL, 发号链已删)
    expect(isCodeBound('payWay')).toBe(true)
    expect(isCodeBound('unit')).toBe(false)
    expect(isKeyedDict('assetOrg')).toBe(true)
    expect(isKeyedDict('assetCat')).toBe(true)
  })
  it('tagItems 序号占位已废 (T2 翻案): biz/dict 重复份已删, 规则单源 biz/tags (钉在 system-tags-f117), 字典列表 chips 唯一出口 dictChipText', () => {
    const view = readFileSync('src/components/SysDictTab.vue', 'utf8')
    expect(view).not.toContain('tagItems')
    expect(view).toContain('dictChipText')
  })
})

describe('视图接线扫描钉 (防止回退成单态抽屉)', () => {
  // M1 起字典页签住 SysDictTab 组件 (页签容器变更, 接线钉意图不变)
  const view = readFileSync('src/components/SysDictTab.vue', 'utf8')
  const drawer = readFileSync('src/components/SysDictDrawer.vue', 'utf8')
  it('字典行集含 tagVals.<分类> 行并按名称 zh 排序; chips 走 dictChipText (T2: tagItems 重复份删除)', () => {
    expect(view).toContain('tagVals.${g.name}')
    expect(view).toContain("localeCompare(b.name, 'zh')")
    expect(view).toContain('dictEntries(row).map(dictChipText)')
    expect(view).toContain('chipTexts(row)')
  })
  it('tagVals 行维护行内直弹标签抽屉, 不进字典抽屉 (标签管理页签 2026-11-04 裁撤)', () => {
    expect(view).toContain("row.code.startsWith('tagVals.')")
    expect(view).toContain("tagEdit.value = row.code.slice('tagVals.'.length)")
    expect(view).toContain('<SysTagDrawer')
  })
  it('普通字典态: 末行删除钮禁用 + 新行 placeholder「标识（可空），如 EDU」(CT4 :101 标识不必填)', () => {
    expect(drawer).toContain(':disabled="items.length <= 1"')
    expect(drawer).toContain("it.was ? '补填标识（可空）' : '标识（可空），如 EDU'")
  })
  it('keyed 态: 英文标识可改 (新增必填 placeholder) + 新行移除 / 已存 badge·不可删除 三形态齐备 (W1)', () => {
    expect(drawer).toContain('已被资产引用')
    expect(drawer).toContain('移除')
    expect(drawer).toContain('items.splice(i, 1)')
    expect(drawer).toContain('不可删除')
    expect(drawer).toContain("it.wasV ? '英文标识' : '英文标识（必填），如 BJBDN'")
    expect(drawer).toContain("usedIds.has(it.id ?? '')") // W2 换 id 面: badge 判据=行 id
  })
  it('只改叫法态: 编码只读列 + 保存不带 keys (编码保留原值)', () => {
    expect(drawer).toContain('dict.keys?.[i]')
    expect(drawer).toContain('codedDictNext')
  })
})
