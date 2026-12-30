// 数据源单源守卫 (2026-11-07 数据源单源刀) — E9 选人单端点两视图的通则化 (红线 E10):
//   P1 九类候选端点只许归属 data 模块直摸 (每类实体一个候选端点 + 一个来源模块);
//   P2 「借分页读口 size 顶 200/500 拉候选」惯形串禁回潮 (岗位/薪资组/考勤组/班次/招聘职位/
//      可排面候选人/计薪模板/打卡地点/WiFi 已清退; 豁免名单只减不增, 陈旧即红);
//   P3 分页台账 (管理页状态) 不许再被弹窗/面板当候选吃 —— 旧病「班次下拉空」「员工下拉缺新入职」
//      同根因 (D4); 正面钉新候选台账导出面; 已删借道函数名禁复活。
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it, vi } from 'vitest'

vi.stubEnv('VITE_API_DOMAINS', 'mock')

const WEB_ROOT = fileURLToPath(new URL('..', import.meta.url))

function listFiles(dir: string, exts: string[]): string[] {
  const out: string[] = []
  const walk = (d: string): void => {
    for (const name of readdirSync(join(WEB_ROOT, d))) {
      const rel = join(d, name).split(/[\\/]/).join('/')
      if (statSync(join(WEB_ROOT, rel)).isDirectory()) walk(rel)
      else if (exts.some((e) => name.endsWith(e))) out.push(rel)
    }
  }
  walk(dir)
  return out
}

const srcFiles = (exts: string[]): { f: string, line: string, i: number }[] =>
  listFiles('src', exts).flatMap((f) =>
    readFileSync(join(WEB_ROOT, f), 'utf8').split('\n')
      .map((line, i) => ({ f, line, i })))

const src = (f: string): string => readFileSync(join(WEB_ROOT, f), 'utf8')

describe('数据源单源 (P1 候选端点只许归属模块直摸)', () => {
  const OWNERS: [string, string][] = [
    ['/org/positions/options', 'src/data/orgPosition.ts'],
    ['/payroll/templates/options', 'src/data/payroll.ts'],
    ['/payroll/groups/options', 'src/data/payroll.ts'],
    ['/attendance/shifts/options', 'src/data/attendanceconfig.ts'],
    ['/attendance/groups/options', 'src/data/attendance.ts'],
    ['/attendance/card-points/options', 'src/data/attendanceconfig.ts'],
    ['/attendance/card-wifis/options', 'src/data/attendanceconfig.ts'],
    ['/recruitment/jobs/options', 'src/data/recruitment.ts'],
    ['/recruitment/candidates/options', 'src/data/recruitment.ts'],
  ]
  it('九类候选端点全仓只许归属 data 模块直摸', () => {
    const bad = srcFiles(['.vue', '.ts'])
      .filter(({ f, line }) =>
        OWNERS.some(([ep]) => line.includes(ep)) && !OWNERS.some(([, owner]) => f === owner))
      .map(({ f, i }) => `${f}:${i + 1} 候选端点越过归属模块直摸`)
    expect(bad).toEqual([])
  })

  it('反例咬合: 越权直摸会报, 本体文件不报', () => {
    const offender = { f: 'src/views/x.vue', line: "get('/org/positions/options')" }
    const owner = { f: 'src/data/orgPosition.ts', line: "get('/org/positions/options')" }
    const hit = (x: { f: string, line: string }): boolean =>
      OWNERS.some(([ep]) => x.line.includes(ep)) && !OWNERS.some(([, o]) => o === x.f)
    expect(hit(offender)).toBe(true)
    expect(hit(owner)).toBe(false)
  })
})

describe('数据源单源 (P2 借分页读口拉候选禁回潮)', () => {
  /** 在册豁免 (理由必填, 只减不增; 行消失即红):
   *  personnel.ts fetchOnJobEmployees = 关怀页生日/周年名单的计算底座, 需要花名册整行形状
   *  (候选端点窄投影不带生日/入职字段); 演示量级 200 内, 专用非分页读面另刀立, 先明账登记。
   *  personnelContract.ts fetchExpiringContracts = 关怀通知页合同到期名单, 同需合同整行形状
   *  (到期字段族); 2026-11-08 刀1 补登记 —— 原 `size: '200'` 带引号躲过旧正则是守卫盲区。 */
  const EXEMPT: [string, string][] = [
    ['src/data/personnel.ts', '关怀页计算底座需花名册整行形状, 非下拉候选; 专用读面另刀'],
    ['src/data/personnelContract.ts', '关怀通知页到期名单需合同整行形状, 非下拉候选; 专用读面另刀'],
  ]
  it('size=200/500 借道惯形串零残留 (豁免名单外)', () => {
    const bad = srcFiles(['.vue', '.ts'])
      .filter(({ line }) => /size[=:] ?['"]?(200|500)\b/.test(line))
      .filter(({ f }) => !EXEMPT.some(([file]) => file === f))
      .map(({ f, i, line }) => `${f}:${i + 1} 借分页读口 size 顶限拉全量 (改走该类候选端点): ${line.trim().slice(0, 60)}`)
    expect(bad).toEqual([])
  })

  it('豁免行陈旧即红 (登记的文件必须仍含借道形态, 否则条目该删)', () => {
    const stale = EXEMPT.filter(([file]) =>
      !src(file).match(/size[=:] ?['"]?(200|500)\b/)).map(([file]) => file)
    expect(stale).toEqual([])
  })
})

describe('数据源单源 (P3 分页台账不再当候选吃 + 导出面钉)', () => {
  /** 分页台账 = 管理页签自己的状态, 只有管理页签许吃 (豁免清单只减不增):
   *  ShiftTab=班次管理 / GroupTab=考勤组管理 / OrgPositionPanel=岗位管理 /
   *  components/PayrollConfigPanel=模板管理 (2026-11-14 菜单重组切片1: 从 views/payroll 搬进面板;
   *  薪资组台账随合组刀退役)。弹窗/下拉一律吃各自候选台账。 */
  const LEDGER_PAGES: [string, string][] = [
    ['src/views/attendanceconfig/ShiftTab.vue', 'ATT_SHIFTS'],
    ['src/views/attendanceconfig/GroupTab.vue', 'ATT_GROUPS'],
    ['src/components/OrgPositionPanel.vue', 'ORG_POSITIONS'],
    ['src/components/PayrollConfigPanel.vue', 'SAL_TEMPLATES'],
  ]
  it('四个分页台账只许管理页签摸, 弹窗/面板禁吃 (D4 旧病根)', () => {
    const names = ['ATT_SHIFTS', 'ATT_GROUPS', 'ORG_POSITIONS', 'SAL_TEMPLATES']
    const bad = srcFiles(['.vue'])
      .filter(({ line }) => names.some((n) => line.includes(n)))
      .filter(({ f }) => !LEDGER_PAGES.some(([file]) => file === f))
      .filter(({ line }) => !/^\s*(\/\/|\*)/.test(line))
      .map(({ f, i, line }) => `${f}:${i + 1} 分页台账被当候选吃 (改吃该类候选台账): ${line.trim().slice(0, 60)}`)
    expect(bad).toEqual([])
  })

  it('九个候选台账导出面齐备 (真值单源)', () => {
    const ledgers: [string, string][] = [
      ['ORG_POSITION_OPTIONS', 'src/data/orgPosition.ts'],
      ['SAL_TEMPLATE_OPTIONS', 'src/data/payroll.ts'],
      ['SAL_GROUP_OPTIONS', 'src/data/payroll.ts'],
      ['SHIFT_OPTIONS', 'src/data/attendanceconfig.ts'],
      ['CARD_POINT_OPTIONS', 'src/data/attendanceconfig.ts'],
      ['CARD_WIFI_OPTIONS', 'src/data/attendanceconfig.ts'],
      ['ATT_GROUP_OPTIONS', 'src/data/attendance.ts'],
      ['REC_JOB_OPTIONS', 'src/data/recruitment.ts'],
      ['REC_STAGE_CANDIDATE_OPTIONS', 'src/data/recruitment.ts'],
    ]
    const missing = ledgers.filter(([n, f]) => !src(f).includes(`export const ${n}`))
      .map(([n, f]) => `${f} 缺候选台账 ${n}`)
    expect(missing).toEqual([])
  })

  it('biz 层禁借账号表做候选 (SYS_ACCOUNTS 退役, 2026-11-08): 候选走 APPROVAL_USERS 单源', () => {
    // 账号表水合走 /sysadmin/users (system:user:list 权限点), 非 admin 403 结构性断水 ——
    // PM 助理断水同构病; biz 层选人一律 APPROVAL_USERS (V162 登录即可读端点)。
    // 射程只钉 biz/** (data/sysadmin 台账自用与视图回显借道不在本闸, 回显另刀理)。
    const bad = srcFiles(['.ts'])
      .filter(({ f }) => f.startsWith('src/biz/'))
      .filter(({ line }) => !/^\s*(\/\/|\*|\/\*)/.test(line) && /\bSYS_ACCOUNTS\b/.test(line))
      .map(({ f, i }) => `${f}:${i + 1} biz 层 SYS_ACCOUNTS 借道复活 (候选走 APPROVAL_USERS 单源)`)
    expect(bad).toEqual([])
  })

  it('已删借道函数/名单禁复活', () => {
    const gone = ['loadPersonnelPositions', 'loadRosterPositions', 'loadPositionChoices',
      'MEMBER_OPTIONS', 'fetchAllGroupIds', 'fetchAllTemplates', 'fetchMonthlyGroupOptions',
      'fetchCandidatesByStage', 'fetchCardPoints', 'fetchCardWifis']
    const bad = srcFiles(['.vue', '.ts'])
      .filter(({ line }) => gone.some((n) => new RegExp(`\\b${n}\\b`).test(line)))
      .map(({ f, i, line }) => `${f}:${i + 1} 已删借道名复活: ${line.trim().slice(0, 60)}`)
    expect(bad).toEqual([])
  })
})
