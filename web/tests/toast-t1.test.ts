// T1 toast 样板化钉 (平台治理 2026-10-16 定案第 7 条): 必填/前置校验红字保留 + 聚合成一句 toast。
// 三类钉: ① validateBase 聚合语义 (数据层 reject 文案「请填写:a、b」, 判定单源 projBaseMissing)
//         ② 五文件 wiring —— 行内红字保留 + err/ok toast 落位 (读源码文本断言, 照 arch-guard 手法)
//         ③ settle 打款备注失败出口补 'err' kind (漏 kind = 失败弹绿色成功条, 已修)
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  PROJECTS,
  createProject,
  projBaseMissing,
} from '@/data/projects'

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码, readFileSync ENOENT)
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

describe('T1 · validateBase 聚合报错 (「请填写:a、b」一次报齐)', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    stubSession()
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('全空 → 五缺项按判定序一次报齐, 顿号连接', async () => {
    const before = PROJECTS.length
    await expect(createProject({
      name: '', customer: '', pm: '', started: '', deadline: '', accuracy: '',
      insiders: 0, members: [], tags: [], stages: [], pricing: [],
      pms: [], bizOwners: [],
    })).rejects.toThrow('请填写：项目名称、客户、项目负责人、商务负责人、开始时间')
    expect(PROJECTS.length).toBe(before) // 拒绝时不落行
    expect(fetchSpy).not.toHaveBeenCalled() // mock 轨零网络
  })

  it('projBaseMissing: bizOwners 键缺省 = 这次不写该组不误报; 负责人组 pms/pm 必给 (同一判定单源)', () => {
    expect(projBaseMissing({ name: 'x', customer: 'C101', started: '2026-10-17', pms: ['赵一凡'] })).toEqual([])
    expect(projBaseMissing({ name: ' ', customer: '', started: '', pms: [] })).toEqual([
      '项目名称', '客户', '项目负责人', '开始时间',
    ])
  })
})

describe('T1 · 五文件 wiring (行内红字保留 + err/ok toast 落位)', () => {
  it('ProjNewModal/ProjEditDrawer: projBaseMissing 前置聚合 + 聚焦首错 + 成功回执', () => {
    for (const f of ['src/components/ProjNewModal.vue', 'src/components/ProjEditDrawer.vue']) {
      const src = read(f)
      expect(src).toContain('projBaseMissing(')
      expect(src).toContain('nextTick(focusFirstEmpty)')
    }
    expect(read('src/components/ProjEditDrawer.vue')).toContain("toast(err.value, 'err')")
    expect(read('src/components/ProjNewModal.vue')).toContain("'项目已创建'")
    expect(read('src/components/ProjEditDrawer.vue')).toContain("toast('已保存')")
  })

  it('ProjAddSupplierModal/ProjMembersTab/ProjSupplierPricingModal: 前置/写失败 toast err + 成功 toast ok', () => {
    const addSup = read('src/components/ProjAddSupplierModal.vue')
    expect(addSup).toContain("toast(err.value, 'err')")
    // 多选挂入后成功句带条数 (2026-11-12): 一次可加多家, 「已添加供应商」不带数说不清加了几家
    expect(addSup).toContain('toast(`已添加 ${done} 家供应商`)')
    const members = read('src/components/ProjMembersTab.vue')
    expect(members).toContain("toast(err.value, 'err')")
    expect(members).toContain('toast(`已添加成员')
    expect(members).toContain('toast(`已移除成员')
    const pricing = read('src/components/ProjSupplierPricingModal.vue')
    expect(pricing).toContain("toast(err.msg, 'err')")
    expect(pricing).toContain("toast('计价明细已保存')")
  })

  it('MultiSelect 暴露 focus (聚焦首错的载体), 行内红字段全部在场 (toast 是补充不是替代)', () => {
    expect(read('src/components/MultiSelect.vue')).toContain('defineExpose({ focus: focusBox })')
    for (const f of [
      'src/components/ProjNewModal.vue',
      'src/components/ProjEditDrawer.vue',
      'src/components/ProjAddSupplierModal.vue',
      'src/components/ProjMembersTab.vue',
      'src/components/ProjSupplierPricingModal.vue',
    ]) {
      expect(read(f)).toMatch(/v-if="[^"]*\berr\b[^"]*"[\s\S]*?text-down/)
    }
  })
})

describe('T1 · settle 打款备注失败出口 kind 修', () => {
  it('saveBillPayNote 的失败 toast 带 \'err\' (缺 kind 会弹成绿色成功条)', () => {
    const src = read('src/views/settle/index.vue')
    expect(src).toContain("toast(e instanceof Error ? e.message : String(e), 'err')")
  })
})
