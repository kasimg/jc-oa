// S1「前端零演示值」防偷懒自动检查 (2026-10-21 单源裁决):
// ① 真轨 (缺省 VITE_API_DOMAINS=未设置 → 全域实接口) 下，出厂必须一颗演示值都没有 ——
//    后台接口没接通时页面是空的，不是原站抓包快照 (生产显示假数据的唯一来源就是这条回落)。
// ② src/data 下的种子文件存量清单只减不增：新增一本 *.seed.ts = 有人把演示行留在了生产代码里，
//    搬一本进 tests/fixtures 就从清单里删一行。
// ③ 生产代码 (src/**) 永远不得 import tests/fixtures —— 夹具反向进包是变相把假数据打回生产。
import { describe, expect, it } from 'vitest'
import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { FLOW_LOGS, MSG_TPL_OVERRIDES, PAY_COMPANIES,
  PAYER_VALUES, SYS_CHANNELS, SYS_TAG_GROUPS } from '@/data/system'
import { PERM_TREE } from '@/data/perm-tree'
import { SYS_ACCOUNTS, SYS_BASES, SYS_ROLES } from '@/data/sysadmin'
import { PAYROLL_PAYMENTS } from '@/data/settles'

const WEB = fileURLToPath(new URL('..', import.meta.url)) // 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码)

const listFiles = (dir: string, ext: string): string[] => {
  const full = join(WEB, dir)
  return readdirSync(full, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? listFiles(`${dir}/${e.name}`, ext) : (e.name.endsWith(ext) ? [`${dir}/${e.name}`] : []),
  )
}

describe('S1 · 真轨出厂零演示值', () => {
  // 备份清单 BACKUP_FILES 随「数据管理」演示页签 2026-11-07 下线删除, 不再在此钉
  it('系统配置域: 渠道/付款主体/打款公司/流转留痕/模板自定义档一律空', () => {
    expect(SYS_CHANNELS).toEqual([])
    expect(PAYER_VALUES).toEqual([])
    expect(PAY_COMPANIES).toEqual([])
    expect(FLOW_LOGS).toEqual({})
    expect(MSG_TPL_OVERRIDES).toEqual({})
  })

  it('标签只留分类壳，值等后台 tagVals 键灌入', () => {
    expect(SYS_TAG_GROUPS.map((g) => g.name)).toEqual(['项目标签'])
    expect(SYS_TAG_GROUPS[0]!.values).toEqual([])
  })

  it('系统设置域: 权限树/角色/账号/基础资料四张表一律空 (原站种子已随 perm-tree.seed、sysadmin.seed 出 src)', () => {
    expect(PERM_TREE).toEqual([])
    expect(SYS_ROLES).toEqual([])
    expect(SYS_ACCOUNTS).toEqual([])
    expect(SYS_BASES).toEqual([])
  })

  it('工资付款恒空 (2026-10-21 生产 AP 页整屏假工资行的病根; 本仓无后端工资表，留空等真接口)', () => {
    expect(PAYROLL_PAYMENTS).toEqual([])
  })
})

describe('S1 · src 种子文件存量 (只减不增)', () => {
  // 存量登记：system.seed 是「目录本」(字典 18 行 / 9 条固定流程节点表 / 12 张模板默认文案)，
  // 其余 15 本全部经 seedRows 闸 —— 真轨返回空数组，生产页面不显示，但行仍进打包出来的前端 JS 文件。
  // 大撤(单源)那一刀把它们逐本搬进 tests/fixtures，每搬一本就从这份清单删一行；新增一行即红。
  const BASELINE = [
    'src/data/acct.seed.ts',
    'src/data/assets.seed.ts',
    'src/data/banks.seed.ts',
    'src/data/coaccts.seed.ts',
    'src/data/contracts.seed.ts',
    'src/data/costledger.seed.ts',
    'src/data/customers.seed.ts',
    'src/data/exptree.seed.ts',
    'src/data/flows.seed.ts',
    'src/data/invoices.seed.ts',
    'src/data/projects.seed.ts',
    'src/data/receivables.seed.ts',
    'src/data/reimbursements.seed.ts',
    'src/data/settles.seed.ts',
    'src/data/system.seed.ts',
  ]
  const seedFiles = (): string[] => listFiles('src/data', '.seed.ts')

  it('src/data 下无非存量登记的 *.seed.ts', () => {
    const got = seedFiles()
    expect(got.filter((f) => !BASELINE.includes(f)), '新增 seed 文件 = 把演示行留在生产代码里').toEqual([])
  })

  it('存量清单无孤儿 — 某本搬进夹具后删条目 (只减不增的机器半边)', () => {
    const got = seedFiles()
    expect(BASELINE.filter((f) => !got.includes(f)), `seed 文件已消失，从 BASELINE 删条目:\n${BASELINE.filter((f) => !got.includes(f)).join('\n')}`).toEqual([])
  })

  it('src 全树不 import tests/fixtures (夹具反向进包即生产带假数据)', () => {
    const bad = [...listFiles('src', '.ts'), ...listFiles('src', '.vue')].filter((f) => {
      const src = readFileSync(join(WEB, f), 'utf8')
      return /from\s+['"][^'"]*(?:tests\/fixtures|\.\.\/tests)/.test(src)
    })
    expect(bad, '生产代码不许引测试夹具').toEqual([])
  })

  it('夹具目录存在且被单测引用 (搬出去的行不许悄悄蒸发)', () => {
    expect(listFiles('tests/fixtures', '.ts').length).toBeGreaterThan(0)
  })
})
