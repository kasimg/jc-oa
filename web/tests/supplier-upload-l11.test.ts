// L11 供应商两处假上传接真 — 契约 docs/api-contracts/suppliers.md §1/§2 (sup_file.path, V34 批2·1)
// 钉三件事: ① mock 轨变更快照原样携带 path (数据层透传, 确认落主档不丢)
// ② 抽屉 pickSupFile 选文件即 uploadAttach(SUP_API_ON,'supplier') (data/attach 出口) 且 size 维持 KB 口径
// ③ 资质附件页签只对有 path 的行挂 fileUrl 下载直链 (历史元数据行不再挂死按钮)
// (原「合同弹窗 addContractFile 走 contract 域真上传」与合同页签文件 chip 两钉, 随「合同」假台账页签 2026-11-07 下线删除)
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  SUPPLIERS,
  SUP_FILE_GROUPS,
  draftFromSupplier,
  reviewChangeReq,
  submitChangeReq,
  type SupFileKey,
  type Supplier,
  type SupplierFile,
} from '@/data/suppliers'

const read = (rel: string): string => readFileSync(join(process.cwd(), rel), 'utf8')

// 宿主档沿用 f104 的 S-0030 (联系人手机号合规, change-submit 校验过得去)
const row = (): Supplier => SUPPLIERS.find((s) => s.id === 'S-0030')!

function filesOf(s: Supplier): Record<SupFileKey, SupplierFile[]> {
  const out = {} as Record<SupFileKey, SupplierFile[]>
  for (const g of SUP_FILE_GROUPS) out[g.k] = s[g.k].map((f) => ({ ...f }))
  return out
}

describe('mock 轨变更快照携带 path (L11 数据层透传)', () => {
  it('提交带 path 的附件组 → 申请单快照与确认后主档都不丢 path', async () => {
    const s = row()
    const before = s.licenseFiles.map((f) => ({ ...f }))
    const d = draftFromSupplier(s)
    d.files = filesOf(s)
    d.files.licenseFiles = [
      { name: '执照L11.pdf', size: 12, path: 'supplier/202610/aabbccddeeff_执照L11.pdf' },
      { name: '历史件.jpg', size: 1 },
    ]
    const req = await submitChangeReq(s.id, d)
    const q = req.changeReqs.at(-1)!
    expect(q.files?.licenseFiles).toEqual([
      { name: '执照L11.pdf', size: 12, path: 'supplier/202610/aabbccddeeff_执照L11.pdf' },
      { name: '历史件.jpg', size: 1 },
    ])
    await reviewChangeReq(s.id, q.id, 'confirm')
    // 确认后整组回写主档 (与后端 rewriteFiles 同语义): 顺序照快照, path 不丢、无 path 的行也不被伪造
    expect(s.licenseFiles).toEqual([
      { name: '执照L11.pdf', size: 12, path: 'supplier/202610/aabbccddeeff_执照L11.pdf' },
      { name: '历史件.jpg', size: 1 },
    ])
    // 复原宿主档, 不脏其它用例
    s.licenseFiles = before
  })
})

describe('假上传与下载链的接线 (源码扫描, 缺一处即红)', () => {
  const drawer = read('src/components/SupplierChangeDrawer.vue')
  const view = read('src/views/supplier/index.vue') + '\n' + read('src/views/supplier/SupplierFilesTab.vue')

  it('抽屉 pickSupFile 选文件即上传 supplier 域, size 维持 KB 归一', () => {
    expect(drawer).toContain("uploadAttach(SUP_API_ON, 'supplier', f)")
    expect(drawer).toContain('Math.round(meta.size / 1024)')
    expect(drawer).toContain('path: meta.path')
    // 失败当堂可重选: 走全局 toast err (走查反馈收编)
    expect(drawer).toContain("上传失败，请重试`, 'err')")
  })

  it('资质附件页签: 有实体才挂双钮直链 (预览+下载), 死按钮不复活', () => {
    expect(view).toContain('v-if="downloadLink(file)"')
    expect(view).toContain(':href="previewLink(file)"')
    expect(view).toContain(':href="downloadLink(file)"')
    expect(view).not.toContain(':href="fileUrl(file.path)"')
    // 死按钮形态 (无 handler 的 <button class="btn sm shrink-0"> + 下载图标) 只允许出现在带 href 的 <a> 上
    expect(view).not.toMatch(/<button class="btn sm shrink-0">\s*<Download/)
  })
})
