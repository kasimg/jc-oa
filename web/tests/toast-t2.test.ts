// T2 toast 样板化钉 (照 T1 口径复制, 平台治理 2026-10-16 定案第 7 条): components 系统域 11 文件。
// 钉法照 toast-t1 (读源码文本断言, arch-guard 手法):
//   ① toast 单源 import 在场 (成败双落的前置)
//   ② 写成功 toast 在场 (成功不静默)
//   ③ 写失败/校验 toast 带 'err' kind (缺 kind = 失败弹成绿色成功条)
//   ④ 行内红字保留在场 (toast 是补充不是替代)
//   ⑤ 多必填字段聚合「请填写:a、b」式
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码, readFileSync ENOENT)
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

/** [文件, 成功 toast 文案] (SettleRecordPanel 多文案另钉) */
const FILES: [string, string][] = [
  ['src/components/SysChannelModal.vue', "toast('推送渠道已创建')"],
  ['src/components/SysDictTypeModal.vue', "toast('字典类型已创建')"],
  ['src/components/SysPayerModal.vue', "toast(isEdit() ? '打款公司已保存' : '打款公司已创建')"],
  ['src/components/SysPayTimingModal.vue', "toast('付款时机已保存')"],
  ['src/components/SysTagDrawer.vue', 'toast(msg)'],
  ['src/components/DictQuickAdd.vue', '已添加'],
  ['src/components/ArSettleFileModal.vue', "toast('结算单已上传')"],
  ['src/components/SettleRecordPanel.vue', '已通过'],
]

describe('T2 · 系统域 11 文件 toast 样板化 wiring', () => {
  it('toast 单源 import + 写成功 toast 在场 (成功不静默)', () => {
    for (const [f, ok] of FILES) {
      const src = read(f)
      expect(src, f).toContain("from '@/stores/toast'")
      expect(src, f).toContain(ok)
    }
  })

  it("写失败/校验 toast 带 'err' kind (失败不弹绿色成功条)", () => {
    for (const [f] of FILES) {
      expect(read(f), f).toMatch(/toast\([^\n]*'err'\)/)
    }
  })

  it('行内红字保留在场 (toast 是补充不是替代)', () => {
    // 弹窗/抽屉表单: err 红字 (text-down) 与 v-if 条件并存
    for (const f of [
      'src/components/SysChannelModal.vue',
      'src/components/SysDictTypeModal.vue',
      'src/components/SysPayerModal.vue',
      'src/components/SysPayTimingModal.vue',
      'src/components/SysTagDrawer.vue',
      'src/components/DictQuickAdd.vue',
      'src/components/ArSettleFileModal.vue',
    ]) {
      expect(read(f), f).toMatch(/v-if="err[^"]*"[\s\S]*?text-down/)
    }
    // SettleRecordPanel 三处行内错误条
    const panel = read('src/components/SettleRecordPanel.vue')
    expect(panel).toMatch(/v-if="listErr"[\s\S]*?text-down/)
    expect(panel).toMatch(/v-if="passErr"[\s\S]*?text-down/)
    expect(panel).toMatch(/v-if="rejectMsg"[\s\S]*?text-down/)
  })

  it('多必填字段聚合「请填写:a、b」式 (组件前置判空聚合, 格式/查重仍数据层单源)', () => {
    for (const f of [
      'src/components/SysDictTypeModal.vue',
      'src/components/SysPayerModal.vue',
    ]) {
      expect(read(f), f).toContain('请填写：${')
    }
    expect(read('src/components/SysChannelModal.vue')).toContain('请填写：渠道名称')
    expect(read('src/components/SysPayTimingModal.vue')).toContain('请填写：期望完成日')
  })

  it('SettleRecordPanel 写动作成败双落 (提交/撤回/通过/驳回/删除; 2026-12-21 一批一行起走抽屉页脚)', () => {
    const src = read('src/components/SettleRecordPanel.vue')
    expect(src).toContain("toast('已提交')")
    expect(src).toContain("toast('已撤回')")
    expect(src).toContain("toast('已通过')")
    expect(src).toContain("toast('已驳回，退回发起人')")
    expect(src).toContain("'已删除草稿'")
  })


  it('useDialogForm 骨架未被 T2 改动 (ar 域其余弹窗零行为变化; toast 落在 ArSettleFileModal 入参里)', () => {
    expect(read('src/composables/useDialogForm.ts')).not.toContain("@/stores/toast'")
    const ar = read('src/components/ArSettleFileModal.vue')
    expect(ar).toContain("toast('请至少添加一份附件', 'err')")
    expect(ar).toContain("toast('结算单已上传')")
  })
})
