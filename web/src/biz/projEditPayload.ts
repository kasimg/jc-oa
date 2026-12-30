import type { Customer } from '@/data/customers'
import type { ProjBaseInput, Project } from '@/data/projects'
import { parseDraftNum } from '@/biz/projPricingDraft'

export interface ProjEditPayloadForm {
  pms: string[]
  bizOwners: string[]
  assistants: string[]
  started: string
  deadline: string
  accuracy: string
  customerContacts: string[]
  customerStages: string[]
  tags: string[]
  reason: string
}

type CommonPayload = Omit<ProjBaseInput, 'name' | 'customer' | 'customerStages' | 'pricingRows'>

/** 项目维护提交体公共段 (不含表单中单独保留的 name/customer/customerStages/pricingRows 键) */
export function projEditCommonPayload(project: Project, form: ProjEditPayloadForm,
  curCust: Customer | null, stages: string[]): CommonPayload {
  return {
    ...(curCust ? { customerName: curCust.name, customerShort: curCust.short } : {}),
    // 客户主档未加载（curCust 缺档）时缺键 = 保持后端现值，不许拿空名单清库
    customerContacts: curCust
      ? curCust.contacts.filter((c) => form.customerContacts.includes(c.id))
      : undefined,
    pms: [...form.pms],
    pm: form.pms[0] ?? '',
    bizOwners: [...form.bizOwners],
    assistants: [...form.assistants],
    started: form.started,
    deadline: form.deadline,
    accuracy: parseDraftNum(form.accuracy) ?? '',
    insiders: project.insiders,
    members: project.members ?? [],
    tags: [...form.tags],
    stages,
    reason: form.reason,
  }
}
