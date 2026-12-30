// 系统配置双轨接线单测 (契约 docs/api-contracts/system.md §3)
// ① mock 轨 ('mock' 显式): 三个写函数只改内存、引用不换、不发网络
// ② API 轨: vi.stubEnv 换轨 + 假 fetch，验四读端点换水 (B9a) 与写端点回灌/错误码上抛
import { afterEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PROJ_DATA_TYPES } from '@/data/projects'
import {
  DICT_ROWS,
  MSG_TPLS,
  MSG_TPL_LOGS,
  PAY_COMPANIES,
  PAY_TIMING,
  SYSTEM_API_ON,
  SYS_CHANNELS,
  SYS_FLOWS,
  createChannel,
  createPayCompany,
  msgTplOf,
  renderTpl,
  resetMsgTpl,
  saveDictValues,
  saveDictType,
  saveMsgTpl,
  savePayTiming,
  settleParams,
  toggleChannel,
  tplSample,
  updatePayCompany,
} from '@/data/system'
import { APPLY_NODES, BILL_NODES } from '@/biz/settle'
import { injectSystemDemo } from './fixtures/system-demo'

// 2026-10-21 清零: 渠道/打款公司/模板自定义档出厂恒空，本测自带演示行 (原地灌、引用不换)
injectSystemDemo()

function valuesOf(code: string): string[] {
  return DICT_ROWS.find((d) => d.code === code)?.values ?? []
}

describe('system 数据层 mock 轨', () => {
  it("'mock' 显式开关为关，且 PAY_COMPANIES 仍是 mock 三行", () => {
    expect(SYSTEM_API_ON).toBe(false)
    expect(PAY_COMPANIES).toHaveLength(3)
  })

  it('saveDictValues 覆写值并 trim，数组引用不换 (跨模块捕获的 PROJ_DATA_TYPES 跟着变)', () => {
    const dataTypeRow = DICT_ROWS.find((d) => d.code === 'dataType')
    expect(dataTypeRow).toBeDefined()
    const refBefore = dataTypeRow?.values
    expect(PROJ_DATA_TYPES.length).toBeGreaterThan(0)

    return saveDictValues('dataType', [' 短视频分类 ', '点云 3D 框']).then(() => {
      expect(valuesOf('dataType')).toEqual(['短视频分类', '点云 3D 框'])
      expect(dataTypeRow?.values).toBe(refBefore)
      expect(PROJ_DATA_TYPES).toEqual(['短视频分类', '点云 3D 框'])
    })
  })

  it('空名称本地先拦，后端不参与', async () => {
    await expect(saveDictValues('unit', ['条', '  '])).rejects.toThrow('名称不能为空')
    expect(valuesOf('unit')).toEqual(['条', '张', '帧', '分钟', '小时', '手'])
  })

  it('标识 (keys) 与名称下标对齐落内存，非法标识字符集本地先拦', async () => {
    await saveDictValues('unit', ['条', '张'], ['pcs', 'sheet'])
    const unitRow = DICT_ROWS.find((d) => d.code === 'unit')
    expect(unitRow?.keys).toEqual(['pcs', 'sheet'])
    await expect(saveDictValues('unit', ['条'], ['bad key!'])).rejects.toThrow('标识只能用英文字母、数字、- 和 _')
    // 历史项可留空标识 (补填可空)
    await saveDictValues('unit', ['条'], [''])
    expect(DICT_ROWS.find((d) => d.code === 'unit')?.keys).toEqual([''])
  })

  it('saveDictType 新建类型走内存 (CT1②): push DICT_ROWS、编码查重/格式本地先拦', async () => {
    const before = DICT_ROWS.length
    const row = await saveDictType('教育程度', 'eduLevel')
    expect(row).toEqual({ name: '教育程度', code: 'eduLevel', values: [] })
    expect(DICT_ROWS).toHaveLength(before + 1)
    await expect(saveDictType('重复', 'eduLevel')).rejects.toThrow('字典编码已存在')
    await expect(saveDictType('', 'x1')).rejects.toThrow('字典名称不能为空')
    await expect(saveDictType('坏编码', '9bad')).rejects.toThrow('字母开头')
  })

  it('渠道启停 + 新增查重走内存 (F118: 站内消息按名称拦, 查重文案照 SRC System.vue:202-203)', async () => {
    await expect(toggleChannel('站内消息')).rejects.toThrow('站内消息不可停用 —— 它是通知留痕的唯一凭据')
    const inland = SYS_CHANNELS.find((c) => c.name === '站内消息')
    expect(inland?.enabled).toBe(true)

    const wecom = SYS_CHANNELS.find((c) => c.name === '企业微信')
    expect(wecom?.enabled).toBe(true)
    await toggleChannel('企业微信')
    expect(wecom?.enabled).toBe(false)
    await toggleChannel('企业微信')
    expect(wecom?.enabled).toBe(true)

    await expect(createChannel({ name: ' 邮件 ', type: 'SMTP', note: 'x', enabled: false }))
      .rejects.toThrow('渠道名称已存在')
    await createChannel({ name: '钉钉', type: 'Webhook', note: '验收通知', enabled: false })
    expect(SYS_CHANNELS.at(-1)).toEqual({ name: '钉钉', type: 'Webhook', note: '验收通知', enabled: false })
    await expect(createChannel({ name: '  ', type: 'Webhook', note: '', enabled: false }))
      .rejects.toThrow('渠道名称必填')
    SYS_CHANNELS.pop()
  })

  it('打款公司新增/编辑校验走 biz payerNext 单源 (F118 · SRC dict.js 同文)', async () => {
    await expect(createPayCompany({ short: '  ', full: 'x', addr: '', tel: '' }))
      .rejects.toThrow('简称必填 —— 结算申请上选的就是它')
    await expect(createPayCompany({ short: 'F118临', full: '  ', addr: '', tel: '' }))
      .rejects.toThrow('全称必填 —— 结算单抬头印的是全称')
    await expect(createPayCompany({ short: '镇江嘉创', full: 'x', addr: '', tel: '' }))
      .rejects.toThrow('简称「镇江嘉创」已经存在')
    expect(await createPayCompany({ short: ' F118临 ', full: '临测公司', addr: ' a ', tel: ' b ' }))
      .toMatchObject({ short: 'F118临', full: '临测公司', addr: 'a', tel: 'b' })
    await expect(updatePayCompany('F118临', { full: '  ', addr: '', tel: '' }))
      .rejects.toThrow('全称必填 —— 结算单抬头印的是全称')
    expect(await updatePayCompany('F118临', { full: '临测公司改', addr: 'a2', tel: 'b2' }))
      .toMatchObject({ short: 'F118临', full: '临测公司改', addr: 'a2', tel: 'b2' })
    PAY_COMPANIES.pop()
  })
})

describe('消息模板 (F46 · 纯 mock 单源)', () => {
  function defOf(k: string): (typeof MSG_TPLS)[number] {
    const d = MSG_TPLS.find((t) => t.k === k)
    if (!d) throw new Error(`模板 ${k} 不存在`)
    return d
  }

  it('12 张卡逐条有变量白名单；演示档「审批待办」= 已自定义，其余 = 系统默认 (结算催促 2026-11-07 退役, 正文单源归后端)', () => {
    expect(MSG_TPLS).toHaveLength(12)
    expect(MSG_TPLS.some((t) => t.k === 'settle.urge')).toBe(false)
    expect(MSG_TPLS.every((t) => t.vars.length > 0 && t.title && t.body)).toBe(true)
    expect(msgTplOf('approval.todo')?.custom).toBe(true)
    expect(msgTplOf('notice')?.custom).toBe(false)
    expect(msgTplOf('no-such-tpl')).toBeNull()
  })

  it('预览代入 〈变量〉 示例值，白名单外的花括号原样保留', () => {
    const def = defOf('apply.reject')
    expect(renderTpl(def.title, tplSample(def))).toBe('结算申请被回退')
    expect(renderTpl('{单号} 被{回退人}回退：{意见} {自造变量}', tplSample(def)))
      .toBe('〈单号〉 被〈回退人〉回退：〈意见〉 {自造变量}')
  })

  it('保存: 必填与变量白名单先拦 → 文案没有变化不落库 → 成功后覆写 + 留痕时间倒序 → 恢复默认删覆写', () => {
    const k = 'ar.overdue'
    const def = defOf(k)
    expect(() => saveMsgTpl(k, { title: '  ', body: 'x' }, '管理员')).toThrow('标题与正文都必填')
    expect(() => saveMsgTpl(k, { title: '应收超期提醒', body: '{单号} {自造变量}' }, '管理员'))
      .toThrow('不支持的变量：{自造变量} —— 只能用变量列表里的')
    // 与当前生效文案一致 → 只提示，不覆写、不写留痕
    expect(saveMsgTpl(k, { title: def.title, body: def.body }, '管理员')).toBe('unchanged')
    expect(MSG_TPL_LOGS[k]).toBeUndefined()

    expect(saveMsgTpl(k, { title: '应收超期提醒', body: '{单号} 超期 {超期天数} 天，请尽快跟进。' }, '周敏')).toBe('saved')
    expect(msgTplOf(k)?.body).toBe('{单号} 超期 {超期天数} 天，请尽快跟进。')
    expect(msgTplOf(k)?.custom).toBe(true)
    expect(MSG_TPL_LOGS[k]?.[0]).toMatchObject({ who: '周敏', what: '修改模板' })
    expect(MSG_TPL_LOGS[k]?.[0]?.to).toContain('请尽快跟进')

    // 改后复原: 留痕按时间倒序累加
    expect(saveMsgTpl(k, { title: def.title, body: def.body }, '林川')).toBe('saved')
    expect(MSG_TPL_LOGS[k]?.[0]).toMatchObject({ who: '林川', what: '修改模板' })
    expect(MSG_TPL_LOGS[k]).toHaveLength(2)

    resetMsgTpl(k, '管理员')
    expect(msgTplOf(k)?.custom).toBe(false)
    expect(msgTplOf(k)?.body).toBe(def.body)
    expect(MSG_TPL_LOGS[k]?.[0]).toMatchObject({ who: '管理员', what: '恢复系统默认' })
    delete MSG_TPL_LOGS[k]
  })

  it('结算模板: 生成许可随那一步下线，换成财务审批通过的通知（title/body 逐字照 SRC msgTpl.js:38-41）', () => {
    expect(MSG_TPLS.some((t) => t.k === 'permit.granted')).toBe(false)
    const t = MSG_TPLS.find((x) => x.k === 'bill.approved')
    expect(t).toMatchObject({ name: '结算单审批通过', type: '结算', title: '结算单已审批，请上传材料' })
    expect(t?.body).toBe('{结算单号}（付款月份 {付款月份}，{金额} 元）财务已审批，请下载结算单盖章后连同发票（PDF）上传确认。')
    expect(t?.vars).toEqual(['结算单号', '供应商', '付款月份', '金额'])
  })
})

describe('固定流程节点表跟结算链同源 (F87)', () => {
  // 节点名逐字对：「系统固定流程」那张只读卡说的链和审批链规则层走的链必须是同一条。
  // 角色列不比对 —— 展示侧照 SRC 写「项目的商务负责人」，规则层 role 是审批人代号「商务」。
  it('结算申请 = 新链五节点，付款不再挂在申请上', () => {
    const f = SYS_FLOWS.find((x) => x.name === '结算申请')
    expect(f?.nodes.map((n) => n.n)).toEqual(APPLY_NODES.map((x) => x.n))
    expect(f?.nodes.some((n) => n.n === '付款')).toBe(false)
    // 这条比的是 0924-01 改名前的旧节点名（F89 之后这一格叫「总经办审批」），不是新链那一格
    expect(f?.nodes.some((n) => n.n === '总经理审批')).toBe(false)
  })

  it('结算单 = 供应商发起起手的五节点', () => {
    const f = SYS_FLOWS.find((x) => x.name === '结算单')
    expect(f?.nodes.map((n) => n.n)).toEqual(BILL_NODES.map((x) => x.n))
    expect(f?.nodes[0]).toMatchObject({ n: '供应商发起', role: '供应商', act: '勾选已审批通过的申请发起' })
  })
})

// 「字段管理 customFields (F48)」用例组随页签退役删除 (M1: 注水页签连同死代码一起下线, kasim 2026-10-16 拍板)

describe('催促看板的两个口径 (F85 · diff-R13 §6 45/46)', () => {
  it('settleParams 的事实源是「付款时机」卡维护的 PAY_TIMING，看板阈值不写死 15', async () => {
    expect(settleParams().dueDay).toBe(15)
    await savePayTiming(20)
    expect(settleParams().dueDay).toBe(20)
    await savePayTiming(15)
  })

  it('savePayTiming 只收 1~31 的整数（SRC settleParamsNext 同文），越界/非整数上抛不改内存', async () => {
    await expect(savePayTiming(32)).rejects.toThrow('期望完成日须为 1~31 的整数')
    await expect(savePayTiming(0)).rejects.toThrow('期望完成日须为 1~31 的整数')
    await expect(savePayTiming(1.5)).rejects.toThrow('期望完成日须为 1~31 的整数')
    await expect(savePayTiming(Number.NaN)).rejects.toThrow('期望完成日须为 1~31 的整数')
    await savePayTiming(31)
    expect(PAY_TIMING.expectedDay).toBe(31)
    await savePayTiming(15)
    expect(PAY_TIMING.expectedDay).toBe(15)
  })
})

describe('system 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 假后端: 四读端点 (B9a 端点壳 {rows, hiddenColumns}) + 写端点，全部 HTTP 200 + envelope */
  function fakeFetch(calls: Array<{ url: string; body?: unknown }>): ReturnType<typeof vi.fn> {
    const envelope = <T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    const shell = <T,>(rows: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: { rows: T, hiddenColumns: Record<string, never> } }> } =>
      envelope({ rows, hiddenColumns: {} })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/DICT')) {
        return shell({
          unit: ['个', '米'],
          dataType: [{ t: '短视频分类', v: 'SHORT_VIDEO' }],
          assetOrg: [{ t: '总公司', v: '01', id: '9001', c: 'ZGS' }],
          tagVals: { 项目标签: ['图像标注'], 客户标签: [] },
          payerInfo: [{ short: '镇江嘉创', full: '镇江嘉创网络科技有限公司', addr: 'A', tel: 'B' }],
        })
      }
      if (url.endsWith('/api/dictTypes')) {
        // taxRate 故意给个与前端 seed（「税率档位」）不同的名, 钉「以后端 dict_name 为准」
        return shell([{ code: 'eduLevel', name: '教育程度' }, { code: 'taxRate', name: '税率' }])
      }
      if (url.endsWith('/api/channels')) {
        return shell([
          { name: '站内消息', type: '内置', note: '必发', enabled: true },
          { name: '钉钉', type: 'Webhook', note: '预留', enabled: false },
        ])
      }
      if (url.endsWith('/api/config')) {
        return shell({ 'settle.expected_day': '20', 'demand.default_handler_id': '7', 'some.other': 'x' })
      }
      if (url.endsWith('/api/system/dictSave')) {
        const body = JSON.parse(String(init?.body)) as { code: string; values: string[]; codes?: string[]; ids?: string[] }
        if (body.code === 'noSuchDict') {
          return { ok: true, json: async () => ({ code: 'SYS-0030', message: '字典类型不存在', data: null }) }
        }
        // keyed 行回 rows (S2 回行形状 [{id,label,value,code}]), 供前端合并真行 id;
        // S2b diff 语义: 送入非空 id 原样回 (存量行保 id), 空/缺省走假发号 7000 段 (新增行)
        if (body.code === 'assetOrg') {
          return envelope({
            code: body.code,
            name: '使用部门',
            values: body.values,
            rows: body.values.map((label, i) => ({ id: body.ids?.[i] || String(7000 + i), label, value: label, code: body.codes?.[i] ?? '' })),
          })
        }
        return envelope({ code: body.code, name: '计价单位', values: body.values })
      }
      if (url.endsWith('/api/system/dictAppend')) {
        const body = JSON.parse(String(init?.body)) as { code: string; label: string }
        if (body.label === '重复标签') {
          return { ok: true, json: async () => ({ code: 'SYS-0056', message: '标识「DUP」已被同字典其他条目占用', data: null }) }
        }
        return envelope({ code: body.code, name: body.label, values: [body.label], rows: [] })
      }
      if (url.endsWith('/api/system/dictTypeSave')) {
        const body = JSON.parse(String(init?.body)) as { dictName: string; dictType: string }
        if (body.dictType === 'payWay') {
          return { ok: true, json: async () => ({ code: 'SYS-0054', message: '字典编码已存在', data: null }) }
        }
        return envelope({ code: body.dictType, name: body.dictName, values: [] })
      }
      if (url.endsWith('/api/system/dictTypeRename')) {
        const body = JSON.parse(String(init?.body)) as { dictName: string; dictType: string }
        return envelope({ code: body.dictType, name: body.dictName, values: [], rows: [] })
      }
      if (url.endsWith('/api/system/channelToggle')) {
        const body = JSON.parse(String(init?.body)) as { name: string }
        return envelope({ id: '5', name: body.name, type: 'Webhook', note: '预留', enabled: true })
      }
      if (url.endsWith('/api/system/channelCreate')) {
        const body = JSON.parse(String(init?.body)) as { name: string; type: string; note: string; enabled: boolean }
        return envelope({ id: '9', ...body })
      }
      if (url.endsWith('/api/system/tagSave')) {
        const body = JSON.parse(String(init?.body)) as { cat: string; values: Array<{ v: string; t: string }> }
        if (body.cat === '没有这个分类') {
          return { ok: true, json: async () => ({ code: 'SYS-0037', message: '标签分类不存在', data: null }) }
        }
        return envelope({ cat: body.cat, values: body.values })
      }
      if (url.endsWith('/api/system/payerSave')) {
        const body = JSON.parse(String(init?.body)) as { was: string; shortName: string; full: string; addr: string; tel: string }
        return envelope([{ short: body.shortName, full: body.full, addr: body.addr, tel: body.tel }])
      }
      if (url.endsWith('/api/system/payTimingSave')) {
        const body = JSON.parse(String(init?.body)) as { day: number }
        if (body.day > 31) {
          return { ok: true, json: async () => ({ code: 'SYS-0040', message: '期望完成日只能是 1~31 的整数', data: null }) }
        }
        return envelope(body.day)
      }
      if (url.endsWith('/api/system/demandDefaultHandlerSave')) {
        const body = JSON.parse(String(init?.body)) as { userId: string }
        if (body.userId === 'bad') {
          return { ok: true, json: async () => ({ code: 'SYS-0068', message: '默认受理人「bad」不是启用的管理员账号', data: null }) }
        }
        return envelope(body.userId)
      }
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  /** 换轨要靠「先设 env + 再动态 import」，模块作用域的预取才会带着假 fetch 跑起来 */
  async function importApiTrack(calls: Array<{ url: string; body?: unknown }>): Promise<typeof import('@/data/system')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'customer,system')
    vi.stubGlobal('fetch', fakeFetch(calls))
    const mod = await import('@/data/system')
    await mod.syncSystemFromApi()
    return mod
  }

  it('四读端点回灌 DICT/标签/打款公司/渠道/付款时机，且保持数组引用与 18 行顺序；system 域不发 bootstrap', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    expect(calls.map((c) => c.url)).toEqual([
      // dictTypes 先行 (补自定义类型行), DICT 后行灌 values —— applyDict 遍历全行, 行后补接不到键
      '/api/dictTypes', '/api/DICT', '/api/channels', '/api/config',
    ])
    expect(calls.some((c) => c.url.endsWith('/api/bootstrap'))).toBe(false)
    expect(mod.SYSTEM_API_ON).toBe(true)
    expect(mod.DICT_ROWS.find((d) => d.code === 'unit')?.values).toEqual(['个', '米'])
    // {t,v} 单元格只取显示名
    expect(mod.DICT_ROWS.find((d) => d.code === 'dataType')?.values).toEqual(['短视频分类'])
    // keys 随单元格 v 提取 (CT1): 普通字典=英文标识 (裸字符串行=空串可补填), 只改叫法型=代码认的编码
    expect(mod.DICT_ROWS.find((d) => d.code === 'unit')?.keys).toEqual(['', ''])
    expect(mod.DICT_ROWS.find((d) => d.code === 'dataType')?.keys).toEqual(['SHORT_VIDEO'])
    // keyed 行 (W1 hydrate 回灌): keys=两位码保留轨 (单元格 v), ids/idents=行 id 锚点与英文标识 (id/c); plain 行不接
    expect(mod.DICT_ROWS.find((d) => d.code === 'assetOrg')?.keys).toEqual(['01'])
    expect(mod.DICT_ROWS.find((d) => d.code === 'assetOrg')?.ids).toEqual(['9001'])
    expect(mod.DICT_ROWS.find((d) => d.code === 'assetOrg')?.idents).toEqual(['ZGS'])
    expect(mod.DICT_ROWS.find((d) => d.code === 'unit')?.ids).toBeUndefined()
    // dictTypes 键给前端常量外的新建类型补行 (含中文名, 硬刷新不丢)
    expect(mod.DICT_ROWS.find((d) => d.code === 'eduLevel')).toEqual({ code: 'eduLevel', name: '教育程度', values: [] })
    // 「付款主体」不入字典列表 (DICT_ELSEWHERE · F116): 后端给了也不接
    expect(mod.DICT_ROWS.some((d) => d.code === 'payer')).toBe(false)
    expect(mod.SYS_TAG_GROUPS.map((g) => g.name)).toEqual(['项目标签'])
    expect(mod.PAY_COMPANIES).toHaveLength(1)
    expect(mod.SYS_CHANNELS.map((c) => c.name)).toEqual(['站内消息', '钉钉'])
  })

  it('写端点: 请求体形状 + 返回行回灌 + envelope 错误码上抛', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    const saved = await mod.saveDictValues('unit', ['个', '米', '箱'])
    expect(saved.values).toEqual(['个', '米', '箱'])
    expect(mod.DICT_ROWS.find((d) => d.code === 'unit')?.values).toEqual(['个', '米', '箱'])
    expect(calls.at(-1)).toEqual({
      url: '/api/system/dictSave',
      body: { code: 'unit', values: ['个', '米', '箱'] },
    })

    // CT1: 带 keys 的保存作 codes 上送 (下标对齐), 成功后本地合并 keys (补填行即时锁死)
    const coded = await mod.saveDictValues('unit', ['个', '米'], ['pcs', 'sheet'])
    expect(coded.keys).toEqual(['pcs', 'sheet'])
    expect(calls.at(-1)).toEqual({
      url: '/api/system/dictSave',
      body: { code: 'unit', values: ['个', '米'], codes: ['pcs', 'sheet'] },
    })

    // W1: keyed 行保存同参数通道送 codes=英文标识; S2b 起 keyed 另送 ids 行账 (新增行 '' 占位),
    // 成功后吃响应 rows 回行合并 ids/idents —— 存量行回行 id 与送入一致 (diff 保 id), 新行走假发号
    await mod.saveDictValues('assetOrg', ['总公司', '毕节分公司'], ['ZGS', 'BJGS'], ['9001', ''])
    expect(calls.at(-1)).toEqual({
      url: '/api/system/dictSave',
      body: { code: 'assetOrg', values: ['总公司', '毕节分公司'], codes: ['ZGS', 'BJGS'], ids: ['9001', ''] },
    })
    const keyedRow = mod.DICT_ROWS.find((d) => d.code === 'assetOrg')
    expect(keyedRow?.values).toEqual(['总公司', '毕节分公司'])
    expect(keyedRow?.ids).toEqual(['9001', '7001'])
    expect(keyedRow?.idents).toEqual(['ZGS', 'BJGS'])

    // CT1②: 新建字典类型 (挂现成 dict 写点), 成功后 DICT_ROWS 补行
    const createdType = await mod.saveDictType('教育程度', 'eduLevel2')
    expect(createdType.code).toBe('eduLevel2')
    expect(mod.DICT_ROWS.find((d) => d.code === 'eduLevel2')).toBeDefined()
    expect(calls.at(-1)).toEqual({
      url: '/api/system/dictTypeSave',
      body: { dictName: '教育程度', dictType: 'eduLevel2' },
    })
    await expect(mod.saveDictType('重复', 'eduLevel2')).rejects.toThrow('字典编码已存在')
    await expect(mod.saveDictType('坏编码', '9bad')).rejects.toThrow('字母开头')

    const toggled = await mod.toggleChannel('钉钉')
    expect(toggled.enabled).toBe(true)
    expect(mod.SYS_CHANNELS.find((c) => c.name === '钉钉')?.enabled).toBe(true)

    const created = await mod.createChannel({ name: '飞书', type: 'Webhook', note: '预留', enabled: false })
    expect(created.name).toBe('飞书')
    expect(mod.SYS_CHANNELS.map((c) => c.name)).toContain('飞书')

    await expect(mod.saveDictValues('noSuchDict', ['x'])).rejects.toThrow('字典类型不存在')
    await expect(mod.saveDictValues('unit', [''])).rejects.toThrow('名称不能为空')
    expect(calls.map((c) => c.url)).toEqual([
      '/api/system/dictSave',
      '/api/system/dictSave',
      '/api/system/dictSave', // W1 keyed 行回行合并
      '/api/system/dictTypeSave',
      '/api/system/channelToggle',
      '/api/system/channelCreate',
      '/api/system/dictSave',
    ])
  })

  it('字典类型改名 (2026-11-12): 只传编码+新名走 /dictTypeRename, 本地行名回灌; 空名与未知编码拒', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    const row = await mod.renameDictType('unit', '计量单位')
    expect(calls.at(-1)).toEqual({
      url: '/api/system/dictTypeRename',
      body: { dictType: 'unit', dictName: '计量单位' },
    })
    expect(row.name).toBe('计量单位')
    expect(mod.DICT_ROWS.find((d) => d.code === 'unit')?.name).toBe('计量单位')
    // 名字没改 = 不发请求 (空改动不打网络)
    calls.length = 0
    await mod.renameDictType('unit', ' 计量单位 ')
    expect(calls).toEqual([])
    await expect(mod.renameDictType('unit', '  ')).rejects.toThrow('字典名称不能为空')
    await expect(mod.renameDictType('noSuchDict', '随便')).rejects.toThrow('字典类型不存在')
  })

  it('字典名称以后端 dict_name 为准 (2026-11-12): bootstrap dictTypes 覆写前端 seed 里的常量名', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    // 补缺行: seed 里没有 eduLevel, 后端名带进来
    expect(mod.DICT_ROWS.find((d) => d.code === 'eduLevel')?.name).toBe('教育程度')
    // 覆写已有行: seed 里 taxRate 叫「税率档位」, 后端改名后以库里为准, 编码不变
    const taxRate = mod.DICT_ROWS.find((d) => d.code === 'taxRate')
    expect(taxRate?.name).toBe('税率')
    expect(taxRate?.values.length).toBeGreaterThan(0)
  })

  it('tag 快捷新增 (2026-11-10 字典刀顺手修): API 轨 dictAppend 必须过 unwrap —— 服务端业务拒翻成 Error 抛出, 不能吞掉还让视图弹「已添加」(原先 apiPost 不 unwrap, SYS-0056 也走成功路径)', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    await mod.appendDictValue('tag_project', '新标签')
    expect(calls.at(-1)).toMatchObject({ url: '/api/system/dictAppend', body: { code: 'tag_project', label: '新标签' } })
    await expect(mod.appendDictValue('tag_project', '重复标签'))
      .rejects.toThrow('已被同字典其他条目占用')
  })

  it('L04 三处写链: 标签标识符往返 + 打款公司/付款时机落端点，config 端点回灌 PAY_TIMING', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    // sys_config 读键: 字符串 '20' 解析成数字，不再停在常量 15; 需求默认受理人键同步回灌
    expect(mod.PAY_TIMING.expectedDay).toBe(20)
    expect(mod.DEMAND_DEFAULT_HANDLER.userId).toBe('7')
    calls.length = 0
    const sent = (url: string): { url: string; body?: unknown } | undefined =>
      calls.filter((c) => c.url === url).at(-1)

    await mod.saveTagVals('项目标签', [{ v: 'IMG', t: '图像标注' }, { v: '2', t: '新标签' }])
    expect(sent('/api/system/tagSave')).toEqual({
      url: '/api/system/tagSave',
      body: { cat: '项目标签', values: [{ v: 'IMG', t: '图像标注' }, { v: '2', t: '新标签' }] },
    })
    // 标识符跟着回灌 (旧行为只剩名称、刷新即退回序号占位)
    expect(mod.SYS_TAG_GROUPS.find((g) => g.name === '项目标签')?.values)
      .toEqual([{ v: 'IMG', t: '图像标注' }, { v: '2', t: '新标签' }])

    await mod.createPayCompany({ short: '测试主体', full: '测试主体有限公司', addr: 'A', tel: 'B' })
    expect(sent('/api/system/payerSave')).toEqual({
      url: '/api/system/payerSave',
      body: { was: '', shortName: '测试主体', full: '测试主体有限公司', addr: 'A', tel: 'B' },
    })
    expect(mod.PAY_COMPANIES).toEqual([{ short: '测试主体', full: '测试主体有限公司', addr: 'A', tel: 'B' }])

    await mod.savePayTiming(28)
    expect(sent('/api/system/payTimingSave')).toEqual({ url: '/api/system/payTimingSave', body: { day: 28 } })
    expect(mod.PAY_TIMING.expectedDay).toBe(28)

    await mod.saveDemandDefaultHandler('9')
    expect(sent('/api/system/demandDefaultHandlerSave')).toEqual({
      url: '/api/system/demandDefaultHandlerSave',
      body: { userId: '9' },
    })
    expect(mod.DEMAND_DEFAULT_HANDLER.userId).toBe('9')
    await expect(mod.saveDemandDefaultHandler('bad')).rejects.toThrow('不是启用的管理员账号')
    await expect(mod.saveDemandDefaultHandler('  ')).rejects.toThrow('请选择默认受理人')

    // 后端业务码折成行内文案 (HTTP 仍 200)
    await expect(mod.saveTagVals('没有这个分类', [{ v: '1', t: '甲' }])).rejects.toThrow('标签分类不存在')
  })

  it('预取失败后允许重试 (单飞槽位清空，不让页面永久停在半截状态)', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'system')
    vi.stubGlobal('fetch', vi.fn(async () => {
      throw new Error('network down')
    }))
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    const mod = await import('@/data/system')
    await expect(mod.syncSystemFromApi()).rejects.toThrow('连不上服务器') // OPT-01: fetch reject 折成网络错契约文案
    expect(warn).toHaveBeenCalled()
    warn.mockRestore()
  })
})
