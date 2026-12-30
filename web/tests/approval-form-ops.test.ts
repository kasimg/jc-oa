// 刀3 审批表单设计器: 控件池词表 + 发起载荷拼装 + 快照解析 纯函数钉行为 (照后端
// ApprovalCustomCtrlSupport / ApprovalCustomTypeMapping 同判据; 保存与提交闸以后端复核)。
// 多实例刀: 实例 id = <type> 首例 (与存量键一致) / <type>#<n> 续例, 类型分派取 # 前段。
import { afterEach, describe, expect, it } from 'vitest'
import {
  APPROVAL_CTRL_POOL, APPROVAL_TEMPLATES, CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_ASSET, CUSTOM_CONTROL_ATTACH,
  CUSTOM_CONTROL_BASE, CUSTOM_CONTROL_CO_ACCOUNT,
  CUSTOM_CONTROL_DATE, CUSTOM_CONTROL_DEPT, CUSTOM_CONTROL_DICT_PICK, CUSTOM_CONTROL_LEAVE_TYPE,
  CUSTOM_CONTROL_LINES, CUSTOM_CONTROL_MEMBER, CUSTOM_CONTROL_NOTE,
  CUSTOM_CONTROL_NUMBER, CUSTOM_CONTROL_PROJECT, CUSTOM_CONTROL_TEXT, CUSTOM_CONTROL_TEXTAREA,
  REPEATABLE_LINES_CHILD, SINGLE_LINES_CHILD,
  buildCustomCtrlsPayload, componentFieldSetting, ctrlDefaultName, ctrlInstanceName, ctrlRepeatable, ctrlTypeId,
  ctrlLinesSum, ctrlTypeOf, ctrlValueMax, entityValueJson, linesAmountOf,
  nextChildInstanceId, nextCtrlInstanceId,
  parseCtrlSnapshot, parseEntityValue, parseLinesBlocks, parseLinesSnapshot,
  type ApprovalCtrlChild, type ApprovalCtrlMeta, type ApprovalCustomTypeRow,
} from '../src/data/approval'
import { lineAttachFiles } from '../src/data/approvalComponents'

const META: Record<string, ApprovalCtrlMeta> = {
  [CUSTOM_CONTROL_TEXT]: { name: '合同编号', required: true, hint: '请输入编号', content: '' },
  [CUSTOM_CONTROL_NUMBER]: { name: '数量', required: false, hint: '', content: '' },
  [CUSTOM_CONTROL_DATE]: { name: '到期日', required: false, hint: '', content: '' },
}

describe('控件池词表', () => {
  it('池 = 十五件 (通用六 + 绑定三 + 段 B 五 + 基地), 类型形态齐; project/coAccount/base 归业务页签', () => {
    expect(APPROVAL_CTRL_POOL.map((c) => c.key)).toEqual([
      CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_TEXT, CUSTOM_CONTROL_TEXTAREA,
      CUSTOM_CONTROL_NUMBER, CUSTOM_CONTROL_DATE, CUSTOM_CONTROL_NOTE,
      CUSTOM_CONTROL_MEMBER, CUSTOM_CONTROL_DEPT, CUSTOM_CONTROL_LEAVE_TYPE,
      CUSTOM_CONTROL_DICT_PICK, CUSTOM_CONTROL_ATTACH, CUSTOM_CONTROL_LINES,
      CUSTOM_CONTROL_PROJECT, CUSTOM_CONTROL_CO_ACCOUNT, CUSTOM_CONTROL_BASE,
    ])
    expect(ctrlTypeOf(CUSTOM_CONTROL_TEXTAREA)).toBe('textarea')
    expect(ctrlTypeOf(CUSTOM_CONTROL_NOTE)).toBe('note')
    expect(ctrlTypeOf(CUSTOM_CONTROL_MEMBER)).toBe('member')
    expect(ctrlTypeOf(CUSTOM_CONTROL_DEPT)).toBe('dept')
    expect(ctrlTypeOf(CUSTOM_CONTROL_LEAVE_TYPE)).toBe('leaveType')
    expect(ctrlTypeOf(CUSTOM_CONTROL_DICT_PICK)).toBe('dictPick')
    expect(ctrlTypeOf(CUSTOM_CONTROL_LINES)).toBe('lines')
    expect(ctrlTypeOf(CUSTOM_CONTROL_BASE)).toBe('base')
    expect(ctrlTypeOf('ghost')).toBe('text')
    const bizKeys = APPROVAL_CTRL_POOL.filter((c) => c.biz).map((c) => c.key)
    expect(bizKeys).toEqual([CUSTOM_CONTROL_PROJECT, CUSTOM_CONTROL_CO_ACCOUNT, CUSTOM_CONTROL_BASE])
  })

  it('默认名兜底: 池内折默认名, 池外折原键', () => {
    expect(ctrlDefaultName(CUSTOM_CONTROL_AMOUNT)).toBe('金额')
    expect(ctrlDefaultName(CUSTOM_CONTROL_NOTE)).toBe('说明文字')
    expect(ctrlDefaultName(CUSTOM_CONTROL_MEMBER)).toBe('成员')
    expect(ctrlDefaultName(CUSTOM_CONTROL_DEPT)).toBe('部门')
    expect(ctrlDefaultName(CUSTOM_CONTROL_LEAVE_TYPE)).toBe('假期类型')
    expect(ctrlDefaultName(CUSTOM_CONTROL_DICT_PICK)).toBe('字典单选')
    expect(ctrlDefaultName(CUSTOM_CONTROL_ATTACH)).toBe('附件')
    expect(ctrlDefaultName(CUSTOM_CONTROL_LINES)).toBe('明细')
    expect(ctrlDefaultName(CUSTOM_CONTROL_PROJECT)).toBe('项目')
    expect(ctrlDefaultName(CUSTOM_CONTROL_CO_ACCOUNT)).toBe('公司账户')
    expect(ctrlDefaultName(CUSTOM_CONTROL_BASE)).toBe('基地')
    expect(ctrlDefaultName('ghost')).toBe('ghost')
  })

  it('填写长度上限: 单行 200 / 多行 2000 / 数字 20 / 其余 200', () => {
    expect(ctrlValueMax(CUSTOM_CONTROL_TEXT)).toBe(200)
    expect(ctrlValueMax(CUSTOM_CONTROL_TEXTAREA)).toBe(2000)
    expect(ctrlValueMax(CUSTOM_CONTROL_NUMBER)).toBe(20)
    expect(ctrlValueMax(CUSTOM_CONTROL_DATE)).toBe(200)
    expect(ctrlValueMax(CUSTOM_CONTROL_BASE)).toBe(300)
  })
})

describe('buildCustomCtrlsPayload (发起载荷拼装)', () => {
  const CONTROLS = [CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_TEXT, CUSTOM_CONTROL_NUMBER,
    CUSTOM_CONTROL_DATE, CUSTOM_CONTROL_NOTE]

  it('按清单序收值控件; 金额/说明不收; 全空 = 空串 (请求不带 ext)', () => {
    const soft: Record<string, ApprovalCtrlMeta> = {
      [CUSTOM_CONTROL_TEXT]: { name: '备注', required: false, hint: '', content: '' },
    }
    expect(buildCustomCtrlsPayload([CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_TEXT,
      CUSTOM_CONTROL_NOTE], soft, {})).toBe('')
    expect(buildCustomCtrlsPayload(CONTROLS, META,
      { [CUSTOM_CONTROL_TEXT]: 'HT-001', [CUSTOM_CONTROL_NUMBER]: '3' },
    )).toBe(JSON.stringify({ ctrls: [
      { k: CUSTOM_CONTROL_TEXT, v: 'HT-001' },
      { k: CUSTOM_CONTROL_NUMBER, v: '3' },
    ] }))
  })

  it('必填缺填拒 (控件名上屏), 选填缺折掉', () => {
    expect(() => buildCustomCtrlsPayload(CONTROLS, META, {})).toThrow('请填写「合同编号」')
  })

  it('长度/数字/日期格式前置闸与后端 APR-1099 同口径', () => {
    expect(() => buildCustomCtrlsPayload(CONTROLS, META,
      { [CUSTOM_CONTROL_TEXT]: 'x'.repeat(201) })).toThrow('过长（至多 200 字）')
    expect(() => buildCustomCtrlsPayload(CONTROLS, META,
      { [CUSTOM_CONTROL_TEXT]: 'ok', [CUSTOM_CONTROL_NUMBER]: '3.5.5' })).toThrow('「数量」须填写数字')
    expect(() => buildCustomCtrlsPayload(CONTROLS, META,
      { [CUSTOM_CONTROL_TEXT]: 'ok', [CUSTOM_CONTROL_DATE]: '2026/01/02' })).toThrow('须为合法日期')
    expect(buildCustomCtrlsPayload(CONTROLS, META,
      { [CUSTOM_CONTROL_TEXT]: 'ok', [CUSTOM_CONTROL_DATE]: '2026-01-02' },
    )).toContain(CUSTOM_CONTROL_DATE)
  })

  it('值修剪 (两端空白折掉; 纯空白 = 未填走必填判)', () => {
    expect(buildCustomCtrlsPayload(CONTROLS, META,
      { [CUSTOM_CONTROL_TEXT]: '  HT-1  ' })).toBe(JSON.stringify({ ctrls: [
      { k: CUSTOM_CONTROL_TEXT, v: 'HT-1' },
    ] }))
  })
})

// v5 切片 A: 金额并入控件区 —— 值仍落单据顶层 amount 列, 载荷 ctrls 永不含 amount 条目;
// 必填缺填与其余控件同句拒因 (前端与后端同口径)
describe('buildCustomCtrlsPayload · 金额控件并入控件区 (v5)', () => {
  const AMOUNT_META: Record<string, ApprovalCtrlMeta> = {
    [CUSTOM_CONTROL_TEXT]: { name: '申请事由', required: false, hint: '', content: '' },
    [CUSTOM_CONTROL_AMOUNT]: { name: '费用金额', required: true, hint: '用于审批分档', content: '' },
  }

  it('金额必填缺填 → 拒 (控件名上屏)', () => {
    expect(() => buildCustomCtrlsPayload([CUSTOM_CONTROL_TEXT, CUSTOM_CONTROL_AMOUNT], AMOUNT_META,
      { [CUSTOM_CONTROL_TEXT]: '合同审批' })).toThrow('请填写「费用金额」')
  })

  it('金额填值 → 载荷不含 amount 条目 (值走单据顶层 amount 列)', () => {
    expect(buildCustomCtrlsPayload([CUSTOM_CONTROL_TEXT, CUSTOM_CONTROL_AMOUNT], AMOUNT_META,
      { [CUSTOM_CONTROL_TEXT]: '合同审批', [CUSTOM_CONTROL_AMOUNT]: '120.5' },
    )).toBe(JSON.stringify({ ctrls: [{ k: CUSTOM_CONTROL_TEXT, v: '合同审批' }] }))
    // 只有金额一项时 = 空串 (请求不带 ext)
    expect(buildCustomCtrlsPayload([CUSTOM_CONTROL_AMOUNT], AMOUNT_META,
      { [CUSTOM_CONTROL_AMOUNT]: '120.5' })).toBe('')
  })

  it('金额选填缺填 → 不抛 (空值折掉)', () => {
    expect(buildCustomCtrlsPayload([CUSTOM_CONTROL_AMOUNT],
      { [CUSTOM_CONTROL_AMOUNT]: { name: '费用金额', required: false, hint: '', content: '' } }, {}))
      .toBe('')
  })
})

// v5 切片 C: 内置型组件描述字段设置归一 —— 名字/必填/提示读模板当前行; required 含 requiredLocked
// 回退 (锁定字段改不了勾选); 缺行/缺键折空, 调用方回退现标签与现提示
describe('componentFieldSetting (内置型字段设置归一)', () => {
  const row = (over: Partial<ApprovalCustomTypeRow>): ApprovalCustomTypeRow => ({
    id: 'p42', formType: 42, name: '资产归还', remark: '', enabled: true,
    controls: [],
    meta: {},
    component: 'assetReturn', preset: true, controlsFirst: false, launchable: true, retired: false, endRequired: false,
    ...over,
  })

  afterEach(() => {
    Object.keys(APPROVAL_TEMPLATES).forEach((k) => delete APPROVAL_TEMPLATES[k])
  })

  it('模板行 meta 有名字/必填/提示 → 原样返回', () => {
    APPROVAL_TEMPLATES['42'] = row({
      meta: { note: { name: '备注', required: true, hint: '留空即无说明', content: '' } },
      fields: [{ key: 'note', name: '归还说明', renameable: true, requiredLocked: false, input: true }],
    })
    expect(componentFieldSetting(42, 'note')).toEqual({ name: '备注', required: true, hint: '留空即无说明' })
  })

  it('meta.required 缺省但字段 requiredLocked=true → required 折 true', () => {
    APPROVAL_TEMPLATES['42'] = row({
      meta: { note: { name: '', required: false, hint: '', content: '' } },
      fields: [{ key: 'note', name: '归还说明', renameable: true, requiredLocked: true, input: true }],
    })
    expect(componentFieldSetting(42, 'note').required).toBe(true)
  })

  it('无行/无该键/无类型 → 空名 + 非必填 + 空提示 (调用方回退现标签)', () => {
    expect(componentFieldSetting(42, 'note')).toEqual({ name: '', required: false, hint: '' })
    APPROVAL_TEMPLATES['42'] = row({ meta: {} })
    expect(componentFieldSetting(42, 'note')).toEqual({ name: '', required: false, hint: '' })
    expect(componentFieldSetting(null, 'note')).toEqual({ name: '', required: false, hint: '' })
  })
})

describe('parseCtrlSnapshot (详情/重提快照解析)', () => {
  it('标准快照直出; 非对象/坏 JSON/缺键行折空', () => {
    const ext = JSON.stringify({ ctrls: [
      { k: CUSTOM_CONTROL_TEXT, n: '合同编号', t: CUSTOM_CONTROL_TEXT, v: 'HT-1' },
      { k: CUSTOM_CONTROL_DATE, n: '到期日', t: CUSTOM_CONTROL_DATE, v: '2026-01-02' },
    ] })
    expect(parseCtrlSnapshot(ext)).toEqual([
      { k: CUSTOM_CONTROL_TEXT, n: '合同编号', t: CUSTOM_CONTROL_TEXT, v: 'HT-1' },
      { k: CUSTOM_CONTROL_DATE, n: '到期日', t: CUSTOM_CONTROL_DATE, v: '2026-01-02' },
    ])
    expect(parseCtrlSnapshot('')).toEqual([])
    expect(parseCtrlSnapshot('not-json')).toEqual([])
    expect(parseCtrlSnapshot(JSON.stringify({ ctrls: 'x' }))).toEqual([])
    expect(parseCtrlSnapshot(JSON.stringify({ ctrls: [
      { k: 'x', n: '', t: '', v: '' },
      'junk',
    ] }))).toEqual([])
  })
})

describe('控件多实例 (实例 id = <type> 首例 / <type>#<n> 续例)', () => {
  const MULTI: Record<string, ApprovalCtrlMeta> = {
    text: { name: '借款事由', required: true, hint: '', content: '' },
    'text#2': { name: '收款账户', required: true, hint: '', content: '' },
  }

  it('实例 id 派生: 类型取 # 前段; 首例默认名不带尾号 (存量口径), 续例带序号', () => {
    expect(ctrlTypeId('text')).toBe('text')
    expect(ctrlTypeId('text#2')).toBe('text')
    expect(ctrlTypeOf('textarea#3')).toBe('textarea')
    expect(ctrlTypeOf('ghost#2')).toBe('text')
    expect(ctrlInstanceName('text')).toBe('单行输入')
    expect(ctrlInstanceName('text#2')).toBe('单行输入2')
    expect(ctrlInstanceName('date#12')).toBe('日期12')
    // 非规范序号防御: 不带尾号 (形状闸在服务端保存口)
    expect(ctrlInstanceName('text#x')).toBe('单行输入')
    expect(ctrlValueMax('textarea#2')).toBe(2000)
    expect(ctrlValueMax('number#2')).toBe(20)
  })

  it('金额/假期类型 + attach/lines/project/coAccount/base 恒单例, 其余含 dictPick 可重复', () => {
    expect(APPROVAL_CTRL_POOL.filter((c) => !ctrlRepeatable(c.key)).map((c) => c.key))
      .toEqual([CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_LEAVE_TYPE,
        CUSTOM_CONTROL_ATTACH, CUSTOM_CONTROL_LINES,
        CUSTOM_CONTROL_PROJECT, CUSTOM_CONTROL_CO_ACCOUNT, CUSTOM_CONTROL_BASE])
  })

  it('加控件的实例 id: 首例裸键, 续例取最小未用序号; 单例型已有 = 不可再加', () => {
    expect(nextCtrlInstanceId([], 'text')).toBe('text')
    expect(nextCtrlInstanceId(['text'], 'text')).toBe('text#2')
    expect(nextCtrlInstanceId(['text', 'text#2', 'date'], 'text')).toBe('text#3')
    // 删过中间实例: 补最小空位 (首例删了回裸键, 续例空位回填)
    expect(nextCtrlInstanceId(['text#2'], 'text')).toBe('text')
    expect(nextCtrlInstanceId(['text', 'text#3'], 'text')).toBe('text#2')
    expect(nextCtrlInstanceId([], CUSTOM_CONTROL_AMOUNT)).toBe(CUSTOM_CONTROL_AMOUNT)
    expect(nextCtrlInstanceId([CUSTOM_CONTROL_AMOUNT], CUSTOM_CONTROL_AMOUNT)).toBeNull()
    expect(nextCtrlInstanceId([CUSTOM_CONTROL_LEAVE_TYPE], CUSTOM_CONTROL_LEAVE_TYPE)).toBeNull()
  })

  it('字典单选放开多栏: 续例 dictPick#2, 默认名带序号; 存量单栏行为不变', () => {
    expect(nextCtrlInstanceId([], CUSTOM_CONTROL_DICT_PICK)).toBe(CUSTOM_CONTROL_DICT_PICK)
    expect(nextCtrlInstanceId([CUSTOM_CONTROL_DICT_PICK], CUSTOM_CONTROL_DICT_PICK))
      .toBe('dictPick#2')
    expect(nextCtrlInstanceId([CUSTOM_CONTROL_DICT_PICK, 'dictPick#2'], CUSTOM_CONTROL_DICT_PICK))
      .toBe('dictPick#3')
    expect(ctrlInstanceName(CUSTOM_CONTROL_DICT_PICK)).toBe('字典单选')
    expect(ctrlInstanceName('dictPick#2')).toBe('字典单选2')
    expect(ctrlTypeId('dictPick#2')).toBe(CUSTOM_CONTROL_DICT_PICK)
    expect(ctrlRepeatable(CUSTOM_CONTROL_DICT_PICK)).toBe(true)
  })

  it('载荷: 同型两实例各自收值 (k = 实例 id); 说明文字续例不收值', () => {
    expect(buildCustomCtrlsPayload(['text', 'text#2', 'note', 'note#2', 'date#2'], MULTI,
      { text: '周转', 'text#2': '6222', 'note#2': '不该收', 'date#2': '2026-03-01' },
    )).toBe(JSON.stringify({ ctrls: [
      { k: 'text', v: '周转' },
      { k: 'text#2', v: '6222' },
      { k: 'date#2', v: '2026-03-01' },
    ] }))
  })

  it('续例闸: 必填/长度/数字/日期按 # 前段类型同样生效; 缺名拒因带序号默认名', () => {
    // 首例填了不顶替续例必填
    expect(() => buildCustomCtrlsPayload(['text', 'text#2'], MULTI, { text: 'a' }))
      .toThrow('请填写「收款账户」')
    expect(() => buildCustomCtrlsPayload(['text#2'], {}, { 'text#2': 'x'.repeat(201) }))
      .toThrow('「单行输入2」过长（至多 200 字）')
    expect(() => buildCustomCtrlsPayload(['number#2'], {}, { 'number#2': '3.5.5' }))
      .toThrow('「数字2」须填写数字')
    expect(() => buildCustomCtrlsPayload(['date#2'], {}, { 'date#2': '2026/01/02' }))
      .toThrow('「日期2」须为合法日期')
    // 多行续例走 2000 上限 (不误落单行 200)
    expect(buildCustomCtrlsPayload(['textarea#2'], {}, { 'textarea#2': 'x'.repeat(201) }))
      .toContain('textarea#2')
  })

  it('快照解析: 多实例两行 k 不同 t 同, 原样直出', () => {
    const rows = [
      { k: 'text', n: '借款事由', t: 'text', v: '周转' },
      { k: 'text#2', n: '收款账户', t: 'text', v: '6222' },
    ]
    expect(parseCtrlSnapshot(JSON.stringify({ ctrls: rows }))).toEqual(rows)
  })
})

describe('段 B 新五件 (dictPick/attach/lines/project/coAccount) + 基地', () => {
  it('恒单实例判: attach/lines/project/coAccount/base 不可重复, dictPick/text 可重复', () => {
    for (const t of [CUSTOM_CONTROL_ATTACH, CUSTOM_CONTROL_LINES,
      CUSTOM_CONTROL_PROJECT, CUSTOM_CONTROL_CO_ACCOUNT, CUSTOM_CONTROL_BASE]) {
      expect(ctrlRepeatable(t)).toBe(false)
    }
    expect(ctrlRepeatable(CUSTOM_CONTROL_DICT_PICK)).toBe(true)
    expect(ctrlRepeatable(CUSTOM_CONTROL_TEXT)).toBe(true)
    expect(nextCtrlInstanceId([CUSTOM_CONTROL_LINES], CUSTOM_CONTROL_LINES)).toBeNull()
    expect(nextCtrlInstanceId([CUSTOM_CONTROL_BASE], CUSTOM_CONTROL_BASE)).toBeNull()
    expect(ctrlValueMax(CUSTOM_CONTROL_PROJECT)).toBe(300)
    expect(ctrlValueMax(CUSTOM_CONTROL_CO_ACCOUNT)).toBe(300)
    expect(ctrlValueMax(CUSTOM_CONTROL_BASE)).toBe(300)
  })

  it('attach/lines 不进 ctrls 快照; lines 值拆 ext.lines (行内必填前置闸)', () => {
    const meta: Record<string, ApprovalCtrlMeta> = {
      lines: { name: '费用明细', required: false, hint: '', content: '', children: [
        { t: 'text', name: '品名', required: true },
        { t: 'amount', name: '金额', required: false },
      ] },
    }
    const rows = [{ text: '甲', amount: '12.5' }]
    expect(buildCustomCtrlsPayload(['attach', 'lines'], meta,
      { lines: JSON.stringify(rows) }))
      .toBe(JSON.stringify({ lines: [{ k: 'lines', rows }] }))
    // 空行 = 拒 (启用即须至少一行)
    expect(() => buildCustomCtrlsPayload(['lines'], meta, {}))
      .toThrow('「费用明细」须至少填写一行明细')
    // 行内必填列缺填 = 拒 (带行号列名)
    expect(() => buildCustomCtrlsPayload(['lines'], meta,
      { lines: JSON.stringify([{ text: '', amount: '1' }]) }))
      .toThrow('「费用明细」第 1 行的「品名」未填写')
    // 未填格不落键
    expect(buildCustomCtrlsPayload(['lines'], meta,
      { lines: JSON.stringify([{ text: '乙' }]) }))
      .toBe(JSON.stringify({ lines: [{ k: 'lines', rows: [{ text: '乙' }] }] }))
  })

  it('行内字典必填: 空白格拒, 选中值放行 (前端与后端 ApprovalLinesCtrlSupport 同口径)', () => {
    const meta: Record<string, ApprovalCtrlMeta> = {
      lines: { name: '费用明细', required: false, hint: '', content: '', children: [
        { t: 'dictPick', name: '费用类型', required: true, dictType: 'expense_type' },
        { t: 'amount', name: '金额', required: false },
      ] },
    }
    expect(() => buildCustomCtrlsPayload(['lines'], meta,
      { lines: JSON.stringify([{ dictPick: '  ', amount: '1' }]) }))
      .toThrow('「费用明细」第 1 行的「费用类型」未填写')
    expect(() => buildCustomCtrlsPayload(['lines'], meta,
      { lines: JSON.stringify([{ amount: '1' }]) }))
      .toThrow('「费用明细」第 1 行的「费用类型」未填写')
    expect(buildCustomCtrlsPayload(['lines'], meta,
      { lines: JSON.stringify([{ dictPick: '差旅费', amount: '1' }]) }))
      .toContain('差旅费')
  })

  it('行内附件必填: 缺格/空数组同拒, 有文件放行 (与后端 TEXT_LINES_CELL_REQUIRED 同口径)', () => {    const meta: Record<string, ApprovalCtrlMeta> = {
      lines: { name: '费用明细', required: false, hint: '', content: '', children: [
        { t: 'text', name: '品名', required: true },
        { t: 'attach', name: '票据', required: true },
      ] },
    }
    const file = [{ name: '票据.pdf', path: 'approval/1.pdf', size: 10 }]
    expect(() => buildCustomCtrlsPayload(['lines'], meta,
      { lines: JSON.stringify([{ text: '甲' }]) }))
      .toThrow('「费用明细」第 1 行的「票据」未填写')
    expect(() => buildCustomCtrlsPayload(['lines'], meta,
      { lines: JSON.stringify([{ text: '甲', attach: [] }]) }))
      .toThrow('「费用明细」第 1 行的「票据」未填写')
    expect(buildCustomCtrlsPayload(['lines'], meta,
      { lines: JSON.stringify([{ text: '甲', attach: file }]) }))
      .toContain('票据.pdf')
  })

  it('lines 合计与解析: parseLinesRows/ctrlLinesSum/parseLinesSnapshot/parseLinesBlocks', () => {
    const rows = [{ text: '甲', amount: '12.5' }, { text: '乙', amount: '7.5' }]
    const json = JSON.stringify(rows)
    expect(ctrlLinesSum(json)).toBe('20')
    expect(ctrlLinesSum(JSON.stringify([{ text: '甲' }]))).toBe('')
    expect(ctrlLinesSum('not-json')).toBe('')
    const ext = JSON.stringify({ ctrls: [{ k: 'text', v: 'x' }],
      lines: [{ k: 'lines', n: '费用明细', cols: [{ t: 'text', n: '品名' }], rows }] })
    expect(parseLinesSnapshot(ext)).toEqual({ lines: json })
    expect(parseCtrlSnapshot(ext)).toEqual([{ k: 'text', n: '', t: '', v: 'x' }])
    expect(parseLinesBlocks(ext)).toEqual([
      { k: 'lines', n: '费用明细', cols: [{ t: 'text', n: '品名' }], rows },
    ])
    expect(parseLinesBlocks('')).toEqual([])
    expect(parseLinesBlocks('not-json')).toEqual([])
  })

  it('业务实体控件值: entityValueJson/parseEntityValue 往返, 脏值折 null', () => {
    const v = entityValueJson('PMU446KKY', '声谷·智能标注一期')
    expect(parseEntityValue(v)).toEqual({ id: 'PMU446KKY', name: '声谷·智能标注一期' })
    expect(parseEntityValue(entityValueJson('42', '云谷作业基地')))
      .toEqual({ id: '42', name: '云谷作业基地' })
    expect(parseEntityValue('')).toBeNull()
    expect(parseEntityValue('not-json')).toBeNull()
    expect(parseEntityValue('{"id":1}')).toBeNull()
  })
})

// 明细子控件多列刀 (2026-11-17): 明细 = 壳子, 子控件同型可重复 (text/text#2 各一列),
// 行对象子键 = 子控件实例 id; amount/number/asset 仍单例裸键。
describe('明细子控件多列 (同型可重复)', () => {
  const TWO_TEXT: ApprovalCtrlChild[] = [
    { t: CUSTOM_CONTROL_TEXT, name: '品名', required: true },
    { t: 'text#2', name: '备注', required: true },
  ]

  it('可重复五件 / 单例三件 常量集合单源', () => {
    expect([...REPEATABLE_LINES_CHILD]).toEqual([CUSTOM_CONTROL_TEXT, CUSTOM_CONTROL_TEXTAREA,
      CUSTOM_CONTROL_DATE, CUSTOM_CONTROL_DICT_PICK, CUSTOM_CONTROL_ATTACH])
    expect([...SINGLE_LINES_CHILD]).toEqual([CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_NUMBER,
      CUSTOM_CONTROL_ASSET])
  })

  it('nextChildInstanceId: 首例裸键, 续例最小未用 <type>#<n>, 单例三件已有 = null', () => {
    expect(nextChildInstanceId([], CUSTOM_CONTROL_TEXT)).toBe(CUSTOM_CONTROL_TEXT)
    expect(nextChildInstanceId(TWO_TEXT, CUSTOM_CONTROL_TEXT)).toBe('text#3')
    expect(nextChildInstanceId([{ t: 'text#2', name: '', required: false }], CUSTOM_CONTROL_TEXT))
      .toBe(CUSTOM_CONTROL_TEXT)
    expect(nextChildInstanceId([], CUSTOM_CONTROL_ATTACH)).toBe(CUSTOM_CONTROL_ATTACH)
    expect(nextChildInstanceId([{ t: CUSTOM_CONTROL_ATTACH, name: '', required: false }],
      CUSTOM_CONTROL_ATTACH)).toBe('attach#2')
    for (const t of SINGLE_LINES_CHILD) {
      expect(nextChildInstanceId([{ t, name: '', required: false }], t), `单例 ${t}`).toBeNull()
    }
  })

  it('字典列可多列回归: dictPick 两次 → dictPick#2 (现状即如此, 防顶层放开单例后回退)', () => {
    const first: ApprovalCtrlChild[] = [
      { t: CUSTOM_CONTROL_DICT_PICK, name: '费用类型', required: false },
    ]
    expect(nextChildInstanceId([], CUSTOM_CONTROL_DICT_PICK)).toBe(CUSTOM_CONTROL_DICT_PICK)
    expect(nextChildInstanceId(first, CUSTOM_CONTROL_DICT_PICK)).toBe('dictPick#2')
    expect(nextChildInstanceId([...first, { t: 'dictPick#2', name: '', required: false }],
      CUSTOM_CONTROL_DICT_PICK)).toBe('dictPick#3')
  })

  it('同型两列保存往返: children t = text / text#2, 行内两格各自落键', () => {
    const meta: Record<string, ApprovalCtrlMeta> = {
      lines: { name: '费用明细', required: false, hint: '', content: '', children: TWO_TEXT },
    }
    const rows = [{ text: '甲', 'text#2': '乙' }]
    expect(buildCustomCtrlsPayload(['lines'], meta, { lines: JSON.stringify(rows) }))
      .toBe(JSON.stringify({ lines: [{ k: 'lines', rows }] }))
  })

  it('行内必填按实例 key 逐列判; 缺格拒因默认名取类型名 (不露 text#2)', () => {
    const meta: Record<string, ApprovalCtrlMeta> = {
      lines: { name: '费用明细', required: false, hint: '', content: '',
        children: [
          { t: CUSTOM_CONTROL_TEXT, name: '品名', required: true },
          { t: 'text#2', name: '', required: true },
        ] },
    }
    expect(() => buildCustomCtrlsPayload(['lines'], meta,
      { lines: JSON.stringify([{ text: '甲' }]) }))
      .toThrow('「费用明细」第 1 行的「单行输入」未填写')
    // 未填格不落键 (两列各自独立)
    expect(buildCustomCtrlsPayload(['lines'], meta,
      { lines: JSON.stringify([{ text: '甲', 'text#2': '乙' }]) }))
      .toBe(JSON.stringify({ lines: [{ k: 'lines', rows: [{ text: '甲', 'text#2': '乙' }] }] }))
  })

  it('重复附件列各收各的 + 行内附件汇总收两列', () => {
    const meta: Record<string, ApprovalCtrlMeta> = {
      lines: { name: '费用明细', required: false, hint: '', content: '',
        children: [
          { t: CUSTOM_CONTROL_TEXT, name: '品名', required: true },
          { t: CUSTOM_CONTROL_ATTACH, name: '发票', required: true },
          { t: 'attach#2', name: '补充材料', required: false },
        ] },
    }
    const a1 = { name: '发票.pdf', path: 'approval/1.pdf', size: 10 }
    const a2 = { name: '补充.png', path: 'approval/2.png', size: 20 }
    const rows = [{ text: '甲', attach: [a1], 'attach#2': [a2] }]
    expect(buildCustomCtrlsPayload(['lines'], meta, { lines: JSON.stringify(rows) }))
      .toBe(JSON.stringify({ lines: [{ k: 'lines', rows }] }))
    const ext = JSON.stringify({ lines: [{ k: 'lines', n: '费用明细', rows,
      cols: [{ t: CUSTOM_CONTROL_TEXT, n: '品名' }, { t: CUSTOM_CONTROL_ATTACH, n: '发票' },
        { t: 'attach#2', n: '补充材料' }] }] })
    expect(lineAttachFiles(ext)).toEqual([
      { name: a1.name, path: a1.path }, { name: a2.name, path: a2.path },
    ])
  })

  it('金额合计遍历行内 amount 列 (存量单列行为不变; 无金额列 = 空串)', () => {
    expect(linesAmountOf(JSON.stringify([{ text: '甲', amount: '12.5' },
      { text: '乙', amount: '7.5' }]))).toBe('20')
    expect(linesAmountOf(JSON.stringify([{ text: '甲', 'text#2': '乙' }]))).toBe('')
  })
})
