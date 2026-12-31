// T3 toast 样板化钉 (照 T1/T2 口径, 平台治理 2026-10-16 定案第 7 条): views 批 (2026-10-20 刀2: customer/index 收编 submitWithToast 门面; reim/index 写反馈格随刀3切片②写端点退役删除, 只读后不再 import toast)。
// 钉法照 toast-t2 (读源码文本断言, arch-guard 手法):
//   ① toast 单源 import 在场
//   ② 写成功 toast 在场 (成功不静默)
//   ③ 写失败/校验 toast 带 'err' kind (缺 kind = 失败弹成绿色成功条)
//   ④ 行内红字保留在场 (toast 是补充不是替代)
//   ⑤ 两处有意设计 (2026-10-16 定案维持不改) 钉「不含 toast」防将来误加:
//      login 红字 (占位防跳动设计); flowdef 蓝条例已随 V169 flow 退役删除
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码, readFileSync ENOENT)
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

describe('T3 · views 批 toast 单源 import + err kind 在场', () => {
  const FILES = [
    'src/views/project/index.vue',
    'src/views/supplier/index.vue',
    'src/views/suppliers/index.vue',
    'src/views/sysadmin/index.vue',
    'src/views/messages/index.vue',
  ]

  it("8 文件 toast import 在场 + 失败/校验出口带 'err' kind; 客户详情整页收编门面", () => {
    for (const f of FILES) {
      const src = read(f)
      expect(src, f).toContain("from '@/stores/toast'")
      expect(src, f).toMatch(/toast\([^\n]*'err'\)/)
    }
    // customer/index.vue 刀2 起写反馈整体收编 submitWithToast 门面, 裸 toast 清零 (单钉见下)
    const cust = read('src/views/customer/index.vue')
    expect(cust).toContain("import { submitWithToast } from '@/stores/toast'")
    expect(cust).not.toMatch(/\btoast\(/)
  })

  it('写成功 toast 在场 (成功不静默)', () => {
    expect(read('src/views/project/index.vue')).toContain("toast('已推进到下一节点')")
    expect(read('src/views/project/index.vue')).toContain("toast('项目已终止')")
    expect(read('src/views/supplier/index.vue')).toContain("toast(wasActive ? '已停用，不再进候选' : '已启用，恢复进候选')")
    expect(read('src/views/sysadmin/index.vue')).toContain("toast(wasEnabled ? `已停用「${t.name}」` : `已启用「${t.name}」`)")
    expect(read('src/views/sysadmin/index.vue')).toContain('toast(`「${target.name}」的密码已重置`)')
    expect(read('src/views/sysadmin/index.vue')).toContain("toast(kind === 'toggle' ? `${wasEnabled ? '已停用' : '已启用'}角色「${role.name}」` : `已删除角色「${role.name}」`)")
    expect(read('src/views/messages/index.vue')).toContain("toast('公告已发布')")
    expect(read('src/views/customer/index.vue')).toContain('submitWithToast(() => setCustomerStatus(c.id, target), `已${target}`)')
  })

  it('行内红字保留在场 (toast 是补充不是替代)', () => {
    for (const [f, cond] of [
      ['src/views/project/index.vue', 'v-if="advErr"'],
      ['src/views/project/index.vue', 'v-if="termErr"'],
      ['src/views/supplier/index.vue', 'v-if="statusErr"'],
      ['src/views/suppliers/index.vue', 'v-if="inviteError && !inviteDone"'],
      ['src/views/sysadmin/index.vue', 'v-if="toggleErr"'],
      ['src/views/sysadmin/index.vue', 'v-if="resetErr"'],
      ['src/views/sysadmin/index.vue', 'v-if="roleConfirmErr"'],
      ['src/views/messages/index.vue', 'v-if="err"'],
    ] as [string, string][]) {
      const src = read(f)
      const i = src.indexOf(cond)
      expect(i > -1, `${f} ${cond}`).toBe(true)
      expect(src.slice(i, i + 200), `${f} ${cond}`).toContain('text-down')
    }
  })

  it('成功 toast 文案用翻转前状态 (mock 轨原地改, await 后读 enabled/status 已是新值)', () => {
    // sysadmin 两处 + supplier 的 wasActive/wasEnabled 都是 await 前抓, 防文案方向反
    expect(read('src/views/sysadmin/index.vue')).toContain('const wasEnabled = t.enabled')
    expect(read('src/views/sysadmin/index.vue')).toContain('const wasEnabled = role.enabled')
    expect(read('src/views/supplier/index.vue')).toContain('const wasActive = s.status === SUPPLIER_STATES.active')
    expect(read('src/views/customer/index.vue')).toContain("const target = c.status === CUSTOMER_STATES.active ? '停用' : '启用'")
  })
})

describe('T3 · 两处有意设计维持不改 (定案 2026-10-16, 防 toast 化回潮)', () => {

  it('login 红字维持占位防跳动设计: 无 toast import, invisible 占位形态在场', () => {
    const src = read('src/views/login/index.vue')
    expect(src).not.toContain("@/stores/toast")
    expect(src).toMatch(/:class="\{ invisible: !err \}"/)
    expect(src).toContain("{{ err || '占位' }}")
  })
})
