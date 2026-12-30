// 项目详情基础信息 KV 列表与已付明细列定义 (自 views/project/index.vue 拆出控文件体积)
import type { OaCol } from '@/components/OaTable.vue'
import type { ProjPaidRow } from '@/data/settles'
import { pmText, projAssistants, projBizOwners, type Project } from '@/data/projects'
import { moneyMax as money } from '@/utils/format'

interface ProjectKvItem {
  k: string
  v: string
  slot?: string
}

export const PROJECT_PAID_COLS: OaCol<ProjPaidRow>[] = [
  { key: 'billId', title: '结算单号', strong: true },
  { key: 'sup', title: '供应商' },
  { key: 'payMonth', title: '付款月份' },
  { key: 'amount', title: '金额（元）', num: true, strong: true, text: (r) => money(r.amount) },
  { key: 'paidAt', title: '支付时间', text: (r) => r.paidAt || '—' },
]

export function buildProjectBaseKv(v: Project, custFull: string): ProjectKvItem[] {
  return [
    { k: '项目编号', v: v.id },
    { k: '客户', v: custFull || '—' },
    { k: '客户对接人', v: (v.customerContacts ?? []).map((c) => c.name).join('、') || '—' },
    { k: '项目负责人', v: pmText(v) || '—' },
    { k: '商务负责人', v: projBizOwners(v).join('、') || '未指定（结算申请的商务审批要由他处理）' },
    { k: '创建人', v: v.createdBy || '—' },
    { k: '项目助理', v: projAssistants(v).join('、') || '未指定' },
    { k: '开始时间', v: v.started || '—' },
    { k: '结束时间', v: v.deadline || '未定，完结后补录' },
    { k: '要求的准确率', v: v.accuracy === '' ? '—' : `${v.accuracy} %` },
    { k: '验收环节', v: v.stages.length ? v.stages.join(' → ') : '未配置' },
    { k: '项目标签', v: v.tags.join('、') || '未打标签（非必填）', slot: 'tags' },
  ]
}
