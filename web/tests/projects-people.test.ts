// F68 项目域三组多人 (0924-01 负责人/商务负责人 + 0925-01 项目助理) + 顺带两桩 (撞名警告 / 区间「接续」)
// 依据 docs/sync/diff-R12-project-domain.md §1.1/§2.1; 口径信源 SRC web/src/biz/project.js:207-268, 485-505
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  PROJECTS,
  createProject,
  isProjPm,
  pmText,
  projAssistants,
  projBizOwners,
  projNameWarn,
  projNameIssue,
  projPms,
  projShownMembers,
  projectChanges,
  removeMember,
  updateProject,
  type Project,
  type ProjSnap,
} from '@/data/projects'
import { dayAfter, rangesAdjacent } from '@/biz/pricing'

/** 留痕快照只用到比对的那几个键, 其余凑齐形状即可 */
function snap(over: Partial<Project> & { custName?: string } = {}): ProjSnap {
  return {
    id: 'P1', name: '语音标注一期', pm: '', state: '试标中', customer: '', started: '', deadline: '',
    accuracy: '', createdAt: '', parties: [], pricing: [], stages: [], tags: [], insiders: 0, logs: [],
    ...over,
  }
}

/** 会话存根: sessionName() 读 localStorage, node 环境没有 */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

describe('三组多人判定入口', () => {
  it('projPms: 数组优先, 空数组/缺省回落单值 pm, 去空去重', () => {
    expect(projPms(snap({ pm: '赵一凡' }))).toEqual(['赵一凡'])
    expect(projPms(snap({ pm: '赵一凡', pms: [] }))).toEqual(['赵一凡'])
    expect(projPms(snap({ pm: '赵一凡', pms: [' 孙晓 ', '赵一凡', ''] }))).toEqual(['孙晓', '赵一凡'])
    expect(projPms(snap({ pms: ['孙晓'] }))).toEqual(['孙晓'])
    expect(projPms(null)).toEqual([])
  })

  it('projBizOwners 回落 bizOwner 单值; projAssistants 没有单值可回落', () => {
    expect(projBizOwners(snap({ bizOwner: '李强' }))).toEqual(['李强'])
    expect(projBizOwners(snap({ bizOwner: '李强', bizOwners: ['李强', '高明'] }))).toEqual(['李强', '高明'])
    expect(projBizOwners(snap({ bizOwner: '李强', bizOwners: [] }))).toEqual(['李强'])
    expect(projAssistants(snap({ assistants: ['周敏', '周敏', '林川'] }))).toEqual(['周敏', '林川'])
    expect(projAssistants(snap({ pm: '赵一凡' }))).toEqual([])
  })

  it('pmText 顿号连接; isProjPm 认名单里的任意一位', () => {
    const p = snap({ pm: '赵一凡', pms: ['赵一凡', '孙晓'] })
    expect(pmText(p)).toBe('赵一凡、孙晓')
    expect(isProjPm(p, '孙晓')).toBe(true)
    expect(isProjPm(p, '周敏')).toBe(false)
    expect(isProjPm(p, '')).toBe(false)
  })

  it('projShownMembers: 负责人 ∪ 成员 去重, 负责人在前 (SRC ProjectDetail.vue:282)', () => {
    expect(projShownMembers(snap({ pm: '赵一凡', members: ['孙晓'] }))).toEqual(['赵一凡', '孙晓'])
    // PM 同时挂在 members 里只显示一次
    expect(projShownMembers(snap({ pms: ['赵一凡', '孙晓'], members: ['孙晓', '周敏'] }))).toEqual(['赵一凡', '孙晓', '周敏'])
    expect(projShownMembers(snap({ pm: '赵一凡' }))).toEqual(['赵一凡'])
    expect(projShownMembers(snap({}))).toEqual([])
    expect(projShownMembers(null)).toEqual([])
  })
})

describe('projectChanges 逐字段留痕', () => {
  const base = snap({
    customer: 'C106', custName: '[演示]星辰教育科技有限公司', pm: '赵一凡',
    started: '2026-09-10', deadline: '2026-10-31', accuracy: 95,
    stages: ['标注'], tags: ['语音转写'],
    pricing: [{ type: '文本情感', unit: '条', stage: '', est: 100, people: 3 }],
  })

  it('没变的不记', () => {
    expect(projectChanges(base, { ...base })).toEqual([])
  })

  it('三组各自成一行, 值 join(、)、空值渲染「—」', () => {
    expect(projectChanges(base, {
      ...base,
      pms: ['赵一凡', '孙晓'],
      bizOwners: ['李强', '高明'], bizOwner: '李强',
      assistants: ['周敏'],
    })).toEqual([
      '项目经理：赵一凡 → 赵一凡、孙晓',
      '商务负责人：— → 李强、高明',
      '项目助理：— → 周敏',
    ])
  })

  it('客户取显示名比对; 时间/环节/标签按原值 → 新值成句', () => {
    expect(projectChanges(base, { ...base, customer: 'C101', custName: '[演示]快手科技(北京)有限公司' })).toEqual([
      '客户：[演示]星辰教育科技有限公司 → [演示]快手科技(北京)有限公司',
    ])
    expect(projectChanges(base, { ...base, deadline: '', stages: ['质检'], tags: [] })).toEqual([
      '结束时间：2026-10-31 → —',
      '验收环节：标注 → 质检',
      '项目标签：语音转写 → —',
    ])
  })

  it('计价行按 pricingSig 判据: 只动 done/people 不造出假「计价调整」(SRC 整数组 JSON 比对的坑)', () => {
    expect(projectChanges(base, {
      ...base, pricing: [{ type: '文本情感', unit: '条', stage: '', est: 100, people: 9, done: 5000 }],
    })).toEqual([])
    expect(projectChanges(base, {
      ...base, pricing: [{ type: '文本情感', unit: '条', stage: '', est: 200, people: 3 }],
    })).toEqual(['计价配置：1 行 → 1 行（含单价 / 预估量调整）'])
  })
})

describe('projNameWarn/projNameIssue 撞名判定 (BR-PRO-9, PRJ-0036 同闸——阻断在表单提交落地)', () => {
  // B3 断奶: 名单由调用方传入 (写侧表单组件自持主档), 测试喂最小名单
  const CUSTS = [{ name: '星辰教育科技有限公司', short: '星辰教育', code: 'EDU-01' }]
  it('命中客户全称/简称的核词则提示改用客户代号', () => {
    const w = projNameWarn('星辰教育·题库清洗二期', CUSTS)
    expect(w).toContain('项目名里出现了客户信息「星辰教育」')
    expect(w).toContain('项目名应改用客户代号（如 EDU-01-语音标注一期）')
  })

  it('不含客户信息则不给提示; 空名不提示', () => {
    expect(projNameWarn('语音转写标注三期', CUSTS)).toBe('')
    expect(projNameWarn('', CUSTS)).toBe('')
  })

  it('issue 判据: 新建 (快照空串) 命中即拦', () => {
    expect(projNameIssue('星辰教育·题库清洗二期', '', CUSTS)).toContain('星辰教育')
  })

  it('issue 判据: 编辑时名字一字未改放行, 改了才拦', () => {
    expect(projNameIssue('星辰教育老项目', '星辰教育老项目', CUSTS)).toBe('')
    expect(projNameIssue('星辰教育新项目', '星辰教育老项目', CUSTS)).toContain('星辰教育')
  })
})

describe('区间「接续」判定 (dayAfter / rangesAdjacent)', () => {
  it('dayAfter 走本地日期分量, 月末/跨年/长尾都对', () => {
    expect(dayAfter('2026-08-31')).toBe('2026-09-01')
    expect(dayAfter('2026-12-31')).toBe('2027-01-01')
    expect(dayAfter('2099-12-31')).toBe('2100-01-01')
    expect(dayAfter('bad')).toBe('')
  })

  it('止+1 = 起 才算接续; 重叠或留缝都不算', () => {
    const a = { ap: 1, ar: null, from: '2026-07-01', to: '2026-08-31' }
    expect(rangesAdjacent(a, { ...a, from: '2026-09-01', to: '2099-12-31' })).toBe(true)
    expect(rangesAdjacent(a, { ...a, from: '2026-08-31', to: '2099-12-31' })).toBe(false)
    expect(rangesAdjacent(a, { ...a, from: '2026-09-02', to: '2099-12-31' })).toBe(false)
    expect(rangesAdjacent(null, a)).toBe(false)
  })

  it('D101 种子的两档价正是接续 (visual-judge 要现证这一格)', () => {
    const item = PROJECTS.find((p) => p.id === 'PRJ-D101')!.parties[0]!.items[0]!
    expect(item.ranges?.length).toBe(2)
    expect(rangesAdjacent(item.ranges?.[0], item.ranges?.[1])).toBe(true)
  })
})

describe('写路径落库三组 + 留痕 (mock 轨)', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    stubSession()
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('createProject: 数组为准、首位回写单值; 负责人判据改「至少选一位」', async () => {
    const before = PROJECTS.length
    const d = {
      name: 'F68 测试项目', customer: 'C101', pm: '', started: '2026-09-22', deadline: '',
      accuracy: '' as const, insiders: 0, members: [], tags: [], stages: [], pricing: [],
    }
    const created = await createProject({
      ...d, pms: ['赵一凡', '孙晓'], bizOwners: ['李强'], assistants: ['周敏'],
    })
    expect(created.pm).toBe('赵一凡')
    expect(projPms(created)).toEqual(['赵一凡', '孙晓'])
    expect(created.bizOwner).toBe('李强')
    expect(projBizOwners(created)).toEqual(['李强'])
    expect(projAssistants(created)).toEqual(['周敏'])

    await expect(createProject({ ...d, pms: [] })).rejects.toThrow('请填写：项目负责人')
    PROJECTS.splice(before)
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it('updateProject: 三组写回 + 留痕 join(；); 旧表单只认单值时不抹多人名单', async () => {
    const raw = PROJECTS.find((p) => p.id === 'PRJ-D106')!
    const logsBefore = raw.logs.length
    const d = {
      name: raw.name, customer: raw.customer, pm: raw.pm, started: raw.started, deadline: raw.deadline,
      accuracy: raw.accuracy, insiders: raw.insiders, members: [], tags: [...raw.tags],
      stages: [...raw.stages], pricing: raw.pricing.map((r) => ({ ...r })),
    }
    await updateProject(raw.id, d)
    expect(raw.logs[0]?.detail).toBe('基础信息更新')

    await updateProject(raw.id, {
      ...d, pms: ['赵一凡', '孙晓'], bizOwners: ['李强', '高明'], assistants: ['周敏'],
    })
    expect(raw.logs[0]?.detail)
      .toBe('项目经理：赵一凡 → 赵一凡、孙晓；商务负责人：— → 李强、高明；项目助理：— → 周敏')
    expect(projPms(raw)).toEqual(['赵一凡', '孙晓'])
    expect(raw.pm).toBe('赵一凡')

    // F69 前的维护抽屉: 不带 pms, 单值 pm 没动 → 名单保持, 不塌缩
    await updateProject(raw.id, { ...d, pm: '赵一凡' })
    expect(projPms(raw)).toEqual(['赵一凡', '孙晓'])
    expect(raw.logs[0]?.detail).toBe('基础信息更新')

    // 单值真改了 → 塌缩为该一人并留痕
    await updateProject(raw.id, { ...d, pm: '孙晓' })
    expect(projPms(raw)).toEqual(['孙晓'])
    expect(raw.logs[0]?.detail).toBe('项目经理：赵一凡、孙晓 → 孙晓')

    raw.pm = '赵一凡'
    delete raw.pms
    delete raw.bizOwners
    delete raw.bizOwner
    delete raw.assistants
    raw.logs.splice(0, raw.logs.length - logsBefore)
  })
})

describe('U06 必填强校验的前端那一半 (甲方 0924-01#10/#11 + 0925-01 第 2 条)', () => {
  const fetchSpy = vi.fn()
  beforeEach(() => {
    stubSession()
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })
  afterEach(() => vi.unstubAllGlobals())

  const d = {
    name: 'U06 校验项目', customer: 'C101', pm: '', started: '2026-09-22', deadline: '',
    accuracy: '' as const, insiders: 0, members: [], tags: [], stages: [], pricing: [],
  }

  it('商务负责人发空数组 → 拒, 聚合文案含「商务负责人」(判定仍与后端 ProjectPersonnelGuard 同源)', async () => {
    const before = PROJECTS.length
    await expect(createProject({ ...d, pms: ['赵一凡'], bizOwners: [] }))
      .rejects.toThrow('请填写：商务负责人')
    expect(PROJECTS.length).toBe(before)
  })

  it('项目助理不是必填组: 空数组就是「这次不选助理」, 照样存得下', async () => {
    const before = PROJECTS.length
    const created = await createProject({ ...d, pms: ['赵一凡'], bizOwners: ['李强'], assistants: [] })
    expect(projAssistants(created)).toEqual([])
    PROJECTS.splice(before)
  })

  it('三组键都不发的老调用方不判必填 (与后端「键缺省 = 保持行上现值」同方向)', async () => {
    const raw = PROJECTS.find((p) => p.id === 'PRJ-D106')!
    const logsBefore = raw.logs.length
    const saved = { bizOwners: raw.bizOwners, bizOwner: raw.bizOwner }
    const old = {
      name: raw.name, customer: raw.customer, pm: raw.pm, started: raw.started, deadline: raw.deadline,
      accuracy: raw.accuracy, insiders: raw.insiders, members: [], tags: [...raw.tags],
      stages: [...raw.stages], pricing: raw.pricing.map((r) => ({ ...r })),
    }
    try {
      // 造一行「三组名单本就空」的老档: 只改名称的保存不许被必填锁死
      delete raw.bizOwners
      delete raw.bizOwner
      await updateProject(raw.id, { ...old, name: `${raw.name}·U06` })
      expect(projBizOwners(raw)).toEqual([])
    } finally {
      raw.name = old.name
      if (saved.bizOwners === undefined) delete raw.bizOwners
      else raw.bizOwners = saved.bizOwners
      if (saved.bizOwner === undefined) delete raw.bizOwner
      else raw.bizOwner = saved.bizOwner
      raw.logs.splice(0, raw.logs.length - logsBefore)
    }
  })
})

describe('removeMember 移出成员 (F71, mock 轨)', () => {
  beforeEach(() => stubSession())
  afterEach(() => vi.unstubAllGlobals())

  it('名单过滤掉该人 + 一条「移除成员」留痕; 恢复种子不动其他档', async () => {
    const raw = PROJECTS.find((p) => p.id === 'PRJ-D101')!
    const membersBefore = [...(raw.members ?? [])]
    const logsBefore = raw.logs.length

    const removed = await removeMember(raw.id, '周敏')
    expect(removed.members).toEqual(['孙晓'])
    expect(raw.logs[0]).toMatchObject({ act: '移除成员', who: '管理员', detail: '周敏' })

    // 负责人不在 members 里也能移 (页签那头的 chip 由 projPms 渲染, 与 members 无关)
    await removeMember(raw.id, '孙晓')
    expect(raw.members).toEqual([])

    raw.members = membersBefore
    raw.logs.splice(0, raw.logs.length - logsBefore)
  })
})
