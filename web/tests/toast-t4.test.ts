// T4 toast 收官钉 (照 T1-T3 口径, 平台治理 2026-10-16 定案第 7 条): 静默点补齐 + T3 挂账。
// 钉法照 toast-t2/t3 (读源码文本断言, arch-guard 手法):
//   ① CSV 导出「已导出」回执在场 (浏览器下载行为零改动, 只补回执); 2026-11-07 假入口清账把原
//      「导出（mock）」六文件改成真导出 (列口径 data/settleExport + data/flows), 同钉并入
//   ② T3 挂账 ReimDetailDrawer 写反馈格: 随刀3切片②写端点退役删除 (抽屉只读, 只剩复制/下载 toast)
//   ③ ar 域 6 弹窗覆盖面: T2 已做 2 (ArSettleFileModal/ArInvoiceModal) + T4 补 4
//   ④ 成功零反馈补齐抽核 (channel 启停/变更确认/核销/付款备注/价格区间/客户映射)
//   ⑤ mock 导出词面清零: 原六文件「导出（mock）」提示不许回潮
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码, readFileSync ENOENT)
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

/** 2026-11-07 假入口清账: 原只弹「导出（mock）」提示的六个文件 (共七枚导出钮, /ap 页两枚) */
const EX_MOCK_FILES = [
  'src/views/ap/index.vue',
  'src/components/ApSchedule.vue',
  'src/views/settle/index.vue',
  'src/components/FlowRecPanel.vue',
]

describe('T4 · CSV 导出「已导出」回执 (assets 已有「已导出 N 件」不在补丁面)', () => {
  const FILES = [
    'src/views/contracts/index.vue',
    'src/views/bank/index.vue',
    'src/views/acctsubject/index.vue',
    'src/components/FinCostPanel.vue',
    'src/components/FinBoardPanel.vue',
    'src/components/InvoiceSummaryPanel.vue',
    'src/components/BankWriteoffPanel.vue',
    ...EX_MOCK_FILES,
  ]

  it('各导出文件 toast import + 「已导出」回执在场, 浏览器下载走 downloadCsv 单源', () => {
    for (const f of FILES) {
      const src = read(f)
      expect(src, f).toContain("from '@/stores/toast'")
      expect(src, f).toMatch(/toast\((`|')已导出/)
      expect(src, f).toContain('downloadCsv(')
    }
  })

  it('原 mock 导出六文件「（mock）」提示词面清零; assets 回执维持', () => {
    for (const f of EX_MOCK_FILES) expect(read(f), f).not.toContain('（mock）')
    expect(read('src/views/assets/index.vue')).toContain('toast(`已导出 ${ASSET_ITEMS.length} 件`)')
  })
})

describe('票面「预览 / 下载」如实指路 (2026-11-07 假入口清账: /invoices 明细与 /ap 进项发票同句)', () => {
  it('两页都走 data/invoices invoiceFileWhere 单源, 指去结算管理的结算单取件; /ap 进项发票不再回「（mock）」', () => {
    expect(read('src/data/invoices.ts')).toContain('到「结算管理」的结算单里取件')
    for (const f of ['src/views/invoices/index.vue', 'src/components/ApInvoiceTab.vue']) {
      expect(read(f), f).toContain('toast(invoiceFileWhere(action))')
    }
    expect(read('src/components/ApInvoiceTab.vue')).not.toContain('（mock）')
  })
})

describe('T4 · ar 域 6 弹窗 toast 覆盖面 (T2 已做 2 + T4 补 4)', () => {
  const NEW_FOUR = [
    'src/components/ArConfirmModal.vue',
    'src/components/ArDoneModal.vue',
    'src/components/ArDunModal.vue',
    'src/components/ArManualModal.vue',
  ]

  it('补齐 4 弹窗: toast import + err kind + 成功回执在场', () => {
    for (const f of NEW_FOUR) {
      const src = read(f)
      expect(src, f).toContain("from '@/stores/toast'")
      expect(src, f).toMatch(/toast\([^\n]*'err'\)/)
    }
    expect(read('src/components/ArConfirmModal.vue')).toContain("toast('已确认收款，记为「已回款」')")
    expect(read('src/components/ArDoneModal.vue')).toContain("toast('已录入完成，进入回款跟踪')")
    expect(read('src/components/ArDunModal.vue')).toContain("toast('催收记录已留痕')")
    expect(read('src/components/ArManualModal.vue')).toContain("toast('已录入')")
  })

  it('T2 已做两弹窗维持在场 (覆盖面 6/6 防回退)', () => {
    expect(read('src/components/ArSettleFileModal.vue')).toContain("toast('结算单已上传')")
    expect(read('src/components/ArInvoiceModal.vue')).toMatch(/toast\(`已开票 \$\{inv\.no\}/)
  })
})

describe('T4 · 成功零反馈补齐抽核', () => {
  it('渠道启停成败双落, wasEnabled await 前抓 (T3 翻转坑防回潮)', () => {
    const src = read('src/components/SysChannelTab.vue')
    expect(src).toContain('const wasEnabled = c.enabled')
    expect(src).toContain("toast(wasEnabled ? `已停用「${c.name}」` : `已启用「${c.name}」`)")
    expect(src).toMatch(/toast\(chanErr\.value, 'err'\)/)
    expect(src).toContain('v-if="chanErr"')
  })

  it('供应商变更确认/驳回: 必填 err + 两支成功 + 失败 err, reqErr 红字保留', () => {
    const src = read('src/components/SupplierChangeTab.vue')
    expect(src).toContain("toast(REJECT_REASON_MSG, 'err')")
    expect(src).toContain("toast(act.ok ? '变更已确认并更新主档' : '变更已驳回')")
    expect(src).toMatch(/toast\(reqErr\.value, 'err'\)/)
    expect(src).toContain('v-if="reqErr"')
  })

  it('银行流水两核销成功回执 (刀2 门面收编: 回执经 submitWithToast), 结算付款备注成功回执', () => {
    const bank = read('src/views/bank/index.vue')
    expect(bank.match(/submitWithToast\([^\n]+, '流水已核销'\)/g)?.length).toBe(2)
    expect(read('src/views/settle/index.vue')).toContain("toast('付款备注已保存')")
  })

  it('价格区间新增/编辑/删除成功回执 (失败 err 原有), 客户映射校验+查重 err+成功', () => {
    const pricing = read('src/components/ProjPricingTab.vue')
    expect(pricing).toContain("toast(modal.mode === 'add' ? '价格区间已新增' : '价格区间已保存')")
    expect(pricing).toContain("'价格区间已删除')")
    expect(pricing).toMatch(/toast\(pricingWriteError\(e\), 'err'\)/g)
    const custMap = read('src/components/CustMapPanel.vue')
    expect(custMap).toContain("fErr.value.pdf = 'PDF 全称必填'")
    expect(custMap).toContain("toast('该 PDF 全称已有映射', 'err')")
    expect(custMap).toContain("toast(mapIdx.value < 0 ? '映射已添加' : '映射已更新')")
  })
})
