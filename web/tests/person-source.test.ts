// 选人单端点两视图守卫 (2026-11-15 刀1 选人统一) — E9: /api/approval/candidates = 全域唯一选人端点:
//   P1 请求串 '/approval/candidates' 只许 personSource 与 approvalLists (approval 域消费方) 直摸;
//      旧 '/personnel/person/candidates' 全仓零残留 (端点已退役, 注释提及也算);
//   P2 旧「借分页端点拉候选」惯形串禁回潮 (/personnel/employees?page=1&size=200 —— 花名册
//      本页走自己的分页参数组合不受影响, 这里钉的是候选惯用完整串);
//   P3 正面钉: 模块导出面 (两台账 + 换水/单飞) 与派生判据 (在册绑定行 → 档案域 PERSON_ARCHIVE;
//      再加账号启用 → 账号域 PERSON_ACCOUNTS; 离职档案/无档案绑定/停用账号行出局),
//      计划刀1 3.1 例子表 web 侧全行。
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it, vi } from 'vitest'

vi.stubEnv('VITE_API_DOMAINS', 'mock')

const WEB_ROOT = fileURLToPath(new URL('..', import.meta.url))
/** 直摸白名单: personSource (在册两视图) + approvalLists (全账号启用视图, approval 域消费方) */
const OWNERS = ['src/data/personSource.ts', 'src/data/approvalLists.ts']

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

const srcLines = (f: string): string[] =>
  readFileSync(join(WEB_ROOT, f), 'utf8').split('\n')

describe('选人单端点两视图 (P1/P2)', () => {
  it('P1 选人端点请求串只许 personSource 与 approvalLists 直摸', () => {
    const bad = listFiles('src', ['.vue', '.ts']).filter((f) => !OWNERS.includes(f)).flatMap((f) =>
      srcLines(f)
        .map((line, i) => ({ f, i, line }))
        .filter(({ line }) => line.includes(`'/approval/candidates'`))
        .map(({ f, i }) => `${f}:${i + 1} 选人端点越过白名单直摸`))
    expect(bad).toEqual([])
  })

  it('P1b 旧 person/candidates 端点串全仓零残留 (注释提及也算)', () => {
    const bad = listFiles('src', ['.vue', '.ts']).flatMap((f) =>
      srcLines(f)
        .map((line, i) => ({ f, i, line }))
        .filter(({ line }) => line.includes('/personnel/person/candidates'))
        .map(({ f, i }) => `${f}:${i + 1} 退役端点 person/candidates 残留`))
    expect(bad).toEqual([])
  })

  it('P2 旧借分页端点拉候选的惯形串零残留', () => {
    const bad = listFiles('src', ['.vue', '.ts']).flatMap((f) =>
      srcLines(f)
        .map((line, i) => ({ f, i, line }))
        .filter(({ line }) => line.includes('/personnel/employees?page=1&size=200'))
        .map(({ f, i }) => `${f}:${i + 1} 候选借道旧分页端点回潮`))
    expect(bad).toEqual([])
  })

  it('反例咬合: 越权直摸与旧借道都报, 白名单本体不报', () => {
    const offender = `// src/views/x.vue\nconst u = get('/approval/candidates')\nconst e = get('/personnel/employees?page=1&size=200')\nconst o = get('/personnel/person/candidates')`
    expect(offender.includes(`'/approval/candidates'`)).toBe(true)
    expect(offender.includes('/personnel/employees?page=1&size=200')).toBe(true)
    expect(offender.includes('/personnel/person/candidates')).toBe(true)
    expect(srcLines(OWNERS[0]).join('\n').includes(`'/approval/candidates'`)).toBe(true)
    expect(srcLines(OWNERS[1]).join('\n').includes(`'/approval/candidates'`)).toBe(true)
  })
})

describe('personSource 导出面 (P3)', () => {
  it('两台账响应式数组 + 单飞/换水导出齐备; mock 轨 boot 直落不炸', async () => {
    const mod = await import('@/data/personSource')
    expect(Array.isArray(mod.PERSON_ARCHIVE)).toBe(true)
    expect(Array.isArray(mod.PERSON_ACCOUNTS)).toBe(true)
    expect(typeof mod.loadPersonCandidates).toBe('function')
    expect(typeof mod.ensurePersonBoot).toBe('function')
    await expect(mod.ensurePersonBoot()).resolves.toBeUndefined()
  })

  it('派生判据钉死 (3.1 例子表 web 侧): 档案域 = 在册绑定行, 账号域 = 再加启用; 值域/显示名/部门键逐行可溯', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: true,
      json: async () => ({
        code: 'OK', message: 'ok',
        data: {
          rows: [
            // 绑定在册启用 (nickname 空白 → displayName=档案名): 两视图都含
            { id: 101, username: 'demo_hr3', displayName: '演示人事丙', enabled: true,
              employeeId: 1, empName: '演示人事丙', workStatus: 2, departmentId: 9, departmentName: '技术部' },
            // 绑定在册、账号停用: 档案域含 (档案域语义保留), 账号域出局
            { id: 102, username: 'lisi', displayName: '李四', enabled: false,
              employeeId: 2, empName: '李四', workStatus: 2, departmentId: 9, departmentName: '技术部' },
            // 无档案绑定 (供应商/admin 形): 两视图均不含
            { id: 103, username: 'gongyingshang', displayName: 'gongyingshang', enabled: true,
              employeeId: null, empName: null, workStatus: null },
            // 档案离职 work_status=4: 两视图均不含 (全账号视图照出, 归 approvalLists)
            { id: 104, username: 'wangwu', displayName: '王五', enabled: true,
              employeeId: 4, empName: '王五', workStatus: 4 },
          ],
        },
      }),
    })))
    const mod = await import('@/data/personSource')
    await mod.loadPersonCandidates()
    // 档案域 = 在册绑定行全集 (值 = employeeId; 停用账号行照出 —— 档案域语义保留)
    expect(mod.PERSON_ARCHIVE.map((r) => r.employeeId)).toEqual(['1', '2'])
    expect(mod.PERSON_ARCHIVE[0].userId).toBe('101') // Long 全局序列化成字符串, 前端统一 string 域
    expect(mod.PERSON_ARCHIVE[0].nickname).toBe('演示人事丙') // nickname = displayName 单源
    expect(mod.PERSON_ARCHIVE[0].departmentName).toBe('技术部') // 部门两键带出 (考勤圈选挂组吃)
    // 账号域 = 在册绑定且启用子集 (值 = userId): 停用李四/无档案/离职王五出局
    expect(mod.PERSON_ACCOUNTS.map((r) => r.userId)).toEqual(['101'])
  })
})
