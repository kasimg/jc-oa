// CT4 字典就地新增快捷入口 (问题汇总 :98-99 + :101 UI 定案)
// 覆盖: dictAppend 校验链 / saveDictValues mock 轨联动 (新增后 findDictRow 现读可见) /
// 三消费点挂载与选项源扫描钉 (走查浏览器轨归 Z2 人工冒烟, 形态由本文件钉住)
import { describe, expect, it, vi } from 'vitest'

// 读 DICT_ROWS 常量: stub 'mock' 关掉模块自挂的 bootstrap 预取 (不发真请求, 同 system-wiring 惯例)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync, readdirSync } from 'node:fs'
import { DICT_CODE_EXHAUSTED, dictAppend, nextFreeDictCode } from '@/biz/dict'
import { DICT_ROWS, SYS_TAG_GROUPS, appendDictValue, findDictRow, saveDictValues } from '@/data/system'

describe('dictAppend · 就地追加校验链', () => {
  it('正常追加: 名称进 values, keys 下标对齐且既有标识原样保留', () => {
    expect(dictAppend(['a', 'b'], ['KA', ''], 'c', 'KC'))
      .toEqual({ values: ['a', 'b', 'c'], keys: ['KA', '', 'KC'] })
  })
  it('keys 缺省 (mock 种子行无 keys) → 按空串补齐; 标识留空自动取号 (T2, 首个即 01)', () => {
    expect(dictAppend(['a', 'b'], undefined, 'c', ''))
      .toEqual({ values: ['a', 'b', 'c'], keys: ['', '', '01'] })
  })
  it('名称必填', () => {
    expect(dictAppend(['a'], undefined, '  ', '')).toBe('名称不能为空')
  })
  it('名称不许与现有重复', () => {
    expect(dictAppend(['a', 'b'], undefined, ' a ', '')).toBe('名称「a」已经存在')
  })
  it('标识合规 (可空; 填了过 DICT_CODE_RE)', () => {
    expect(dictAppend(['a'], undefined, 'b', 'a b!'))
      .toBe('标识「a b!」不合规 —— 只能用英文字母、数字、- 和 _，最长 32 位')
    expect((dictAppend(['a'], undefined, 'b', ' K_1 ') as { keys: string[] }).keys).toEqual(['', 'K_1'])
  })
  it('标识留空自动取号 (T2): 01 起跳过已占, 忽略大小写', () => {
    expect((dictAppend(['a'], ['01'], 'b', '') as { keys: string[] }).keys).toEqual(['01', '02'])
    expect((dictAppend(['a'], ['x2'], 'b', '') as { keys: string[] }).keys).toEqual(['x2', '01'])
  })
  it('两位标识全占 → 报错文案 (两位封顶, 原站口径)', () => {
    const full = Array.from({ length: 99 }, (_, i) => String(i + 1).padStart(2, '0'))
    expect(dictAppend(['a'], full, 'b', '')).toBe(DICT_CODE_EXHAUSTED)
  })
})

describe('mock 轨联动: 就地新增后选项现读可见 (reactive DICT_ROWS 原地覆写)', () => {
  it('saveDictValues 追加行业值 → findDictRow/DICT_ROWS 同一行立即可读', async () => {
    const row = findDictRow('industry')
    expect(row).toBeDefined()
    const before = row?.values.length ?? 0
    await saveDictValues('industry', [...(row?.values ?? []), 'CT4临时值'], [...(row?.keys ?? []), 'ct4tmp'])
    expect(findDictRow('industry')?.values).toContain('CT4临时值')
    expect(DICT_ROWS.find((d) => d.code === 'industry')?.keys?.at(-1)).toBe('ct4tmp')
    // 还原种子态, 不给别的用例留脏行
    await saveDictValues('industry', (row?.values ?? []).filter((v) => v !== 'CT4临时值'), row?.keys?.slice(0, before))
    expect(findDictRow('industry')?.values).not.toContain('CT4临时值')
  })
  it('tag_project 快捷追加 (三期翻案 F117): mock 轨落「项目标签」标签组聚合键, 标识留空自动取号', async () => {
    const group = SYS_TAG_GROUPS.find((g) => g.name === '项目标签')
    expect(group).toBeDefined()
    const seed = [...(group?.values ?? [])]
    const row = await appendDictValue('tag_project', 'CT4临时标签', 'ct4tmp')
    expect(row.values.at(-1)).toBe('CT4临时标签')
    expect(SYS_TAG_GROUPS.find((g) => g.name === '项目标签')?.values.at(-1)).toEqual({ v: 'ct4tmp', t: 'CT4临时标签' })
    await expect(appendDictValue('tag_project', 'CT4临时标签', '')).rejects.toThrow('名称「CT4临时标签」已经存在')
    await appendDictValue('tag_project', 'CT4临时标签2', '')
    expect(SYS_TAG_GROUPS.find((g) => g.name === '项目标签')?.values.at(-1)?.v)
      .toBe(nextFreeDictCode(seed.map((x) => x.v)))
    // 还原种子态 (标签组是活引用, 裁回不留脏行)
    const g = SYS_TAG_GROUPS.find((x) => x.name === '项目标签')
    if (g) g.values.splice(seed.length)
    expect(SYS_TAG_GROUPS.find((x) => x.name === '项目标签')?.values).toEqual(seed)
  })
})

describe('CT4 消费点挂载扫描钉 (统一组件覆盖已知缺口)', () => {
  const read = (p: string): string => readFileSync(p, 'utf8')
  const drawer = read('src/components/DictQuickAdd.vue')

  it('服务面注释钉 (T2 起 keyed 自动切必填模式; coded 仍不挂; tag_project 三期翻案已挂)', () => {
    expect(drawer).toContain('keyed 型 (assetOrg/assetCat) 由 isKeyedDict 自动切必填模式')
    expect(drawer).toContain('tag_project 三期翻案 F117: 二期「项目标签走标签管理轨 (标识符必填) 不挂本组件」判例已废')
  })
  it('权限闸 + keyed 警示 + 自动取号提示 (T2 源码钉, 行为钉在 dict-quick-add-t2)', () => {
    expect(drawer).toContain("auth?.hasAnyPoint([PT['dict.add'], PT['dict']])")
    expect(drawer).toContain('资产编号前两段直接取它')
    expect(drawer).toContain('标识（留空自动取号）')
  })
  it('客户抽屉: 行业接 industry 字典轨 + MultiSelect quickAdd (刀5 换装)', () => {
    const s = read('src/components/CustomerDrawer.vue')
    expect(s).toContain("findDictRow('industry')")
    expect(s).toContain("appendDictValue('industry', q)")
    expect(s).toContain('toggleIndustry(q)')
    expect(s).not.toContain('INDUSTRIES')
    expect(s).not.toContain('code="industry"')
  })
  it('客户列表: 行业已迁入表头 multi 筛选（无硬编码 INDUSTRIES，无 DictQuickAdd）', () => {
    const s = read('src/views/customers/index.vue')
    expect(s).toContain('header-filter')
    expect(s).toContain("filterType: 'multi'")
    expect(s).not.toContain('INDUSTRIES')
    expect(s).not.toContain('DictQuickAdd')
  })
  it.each([
    ['src/components/ProjNewModal.vue'],
    ['src/components/ProjEditDrawer.vue'],
  ])('%s: 客户环节吃配置面, 执行环节字典供手动添加预设外工序, 无 acceptStage 快速新增入口', (p) => {
    const s = read(p)
    expect(s).toContain('PRICING_CONFIG.customerStages')
    expect(s).toContain("findDictRow('acceptStage')")
    expect(s).not.toContain("appendDictValue('acceptStage', q)")
    expect(s).not.toContain('toggleStage(q)')
    expect(s).not.toContain('PROJ_STAGE_OPTIONS')
  })
  it('旧常量退役: mock 硬编码 INDUSTRIES/PROJ_STAGE_OPTIONS 全仓零残余', () => {
    expect(read('src/data/customers.ts')).not.toContain('INDUSTRIES')
    expect(read('src/data/projectDerived.ts')).toContain('已迁字典轨 acceptStage')
  })
})

describe('T3 挂载扫描钉: 全仓挂点 = 白名单 (2026-12-15 V297 三层双刀后 6 处 / 5 文件: 资产/银行/coacct/知识库), 只减不增', () => {
  const read = (p: string): string => readFileSync(p, 'utf8')
  /** 递归收 src 下全部 .vue, 抽每个 DictQuickAdd 挂载的 code —— 新挂点必须显式入白名单才过闸 */
  function walk(dir: string): string[] {
    return readdirSync(dir, { withFileTypes: true }).flatMap((e) => {
      const p = `${dir}/${e.name}`
      return e.isDirectory() ? walk(p) : (p.endsWith('.vue') ? [p] : [])
    })
  }
  // 白名单顺序 = T3 任务单; 一处一行 (文件 → 字典码)。payer 不进字典 (F116) / payWay coded 不可
  // 增删 (标签轨同批), 永不在册 —— 扫到即炸, 无需单独负向钉
  // 2026-12-15 V297 三层刀: 维护抽屉的 dataType/unit 快速新增随平铺计价行一起退役
  // (因子值域现吃因子池 dictType 对应字典, 因子本身只在配置面改) → 两条目删, 白名单只减不增
  // 2026-12-15 V297 补刀: 新建弹窗也改三层, dataType/unit 平铺行快速新增同批退役 → 余下两条目也删
  // 2026-12-17 固资数据权限刀: 使用部门 org 改引组织树 (字典 assetOrg 退役), AssetFormModal 的 assetOrg 挂点删 → 白名单只减不增
  const WHITELIST = [
    'src/components/AssetFormModal.vue → assetCat',
    'src/components/SupplierAccountFields.vue → bankList',
    'src/views/coacct/index.vue → acctKind',
    'src/views/coacct/index.vue → bankList',
    'src/views/kbfiles/KbFileFormDrawer.vue → kbfileCat',
  ]
  it('全仓扫描: DictQuickAdd 挂点集合与白名单逐一相等', () => {
    const mounts: string[] = []
    for (const f of walk('src')) {
      for (const m of read(f).matchAll(/<DictQuickAdd\b[^>]*?code="([^"]+)"/g)) mounts.push(`${f} → ${m[1]}`)
    }
    expect(mounts.sort()).toEqual([...WHITELIST].sort())
  })
  it('行锁降级: 资产编辑态 cat 锁定 = 只读降级无入口 (org 已解编辑锁, 切片3 后端同口径); 维护抽屉组合行有量即因子只读 (PRJ-0044)', () => {
    expect(read('src/components/ProjPricingWorkspace.vue')).toContain('item.detail.keyLocked === true')
    expect(read('src/components/ProjPricingWorkspace.vue')).toContain('const rowKeyLocked')
    // org 编辑态已解锁 (V306 部门改引组织树 + 切片3 后端编辑分支收 org), 仅 cat 保留 :disabled 锁定
    expect(read('src/components/AssetFormModal.vue')).toContain(':disabled="!!editId"')
  })
  it('coacct 选项 reactive 现读: dictLabels 快照会吃掉就地新增的值, 必须 computed 包', () => {
    const s = read('src/views/coacct/index.vue')
    expect(s).toContain("computed(() => dictVals('bankList'))")
    expect(s).toContain("computed(() => dictVals('acctKind'))")
  })
})

describe('执行环节字典值禁加号 (acceptStage)', () => {
  it('saveDictValues / appendDictValue 拒绝 + 与全角 ＋，台账不动', async () => {
    const before = JSON.stringify(findDictRow('acceptStage')?.values ?? [])
    await expect(saveDictValues('acceptStage', ['标注', '标+检'])).rejects.toThrow('执行环节不能带 + 或 ＋')
    await expect(saveDictValues('acceptStage', ['标注', '标＋检'])).rejects.toThrow('执行环节不能带 + 或 ＋')
    await expect(appendDictValue('acceptStage', '标+检')).rejects.toThrow('执行环节不能带 + 或 ＋')
    expect(JSON.stringify(findDictRow('acceptStage')?.values ?? [])).toBe(before)
  })
})
