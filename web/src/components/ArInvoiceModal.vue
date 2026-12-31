<script setup lang="ts">
// 销项发票登记 (ticket 04): OCR 辅助提取票面全字段 → 人工逐项校正/补填 → 按真实票号/票面日期/
// 开票主体与价税合计登记并生成同额应收单; 保留原件/OCR 原值/确认值/差异。OCR 失败仍可完整手填。
import { computed, ref, watch } from 'vue'
import { Receipt, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import SupplierOcrFillButton from '@/components/SupplierOcrFillButton.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { CUSTOMERS } from '@/data/customers'
import { PROJECTS } from '@/data/projects'
import { custOptionText } from '@/biz/customers'
import { projOptionText } from '@/biz/proj'
import type { OcrExtractResult, UploadMeta } from '@/biz/attach'
import { OCR_FIELD_NAMES, resolveArInvoiceOcr } from '@/biz/arOcr'
import { moneyFixed } from '@/biz/decimal'
import {
  AR_API_ON, CUST_MAP, INV_DEDUCT_LIST, INV_TAX_RATES, INV_TYPES, launchInvoice,
  type Invoice, type InvoiceAttachmentInput,
} from '@/data/invoices'
import { useDialogForm } from '@/composables/useDialogForm'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ done: [inv: Invoice] }>()

const auth = useAuthStore()
/** 识别发票钮闸: 与开票钮同权 ar.invoice; 假数据轨无后端识别口整条摘掉 */
const canOcr = computed(() => AR_API_ON && auth.hasPoint(PT['ar.invoice']))

const lInvoiceNo = ref('')
const lIssuedOn = ref('')
const lCustomer = ref('')
const lTitle = ref('')
const lType = ref('专票')
const lTax = ref('6%')
const lDeduct = ref('全额抵扣')
const lProj = ref('')
const lDueOn = ref('')
const lAmount = ref('')
const lAmountExcl = ref('')
const lTaxAmount = ref('')
const lBuyerName = ref('')
const lBuyerTaxId = ref('')
const lSellerName = ref('')
const lSellerTaxId = ref('')
const lAttachment = ref<InvoiceAttachmentInput | null>(null)
const lOcrRaw = ref<Record<string, string>>({})
const fErr = ref<Record<string, string>>({})
const secBaseOpen = ref(true)
const secPartyOpen = ref(true)
const secBizOpen = ref(true)

const baseErrCount = computed(() => ['invoiceNo', 'issuedOn', 'amount', 'amountExcl'].filter((k) => Boolean(fErr.value[k])).length)
const bizErrCount = computed(() => ['customer', 'title', 'proj'].filter((k) => Boolean(fErr.value[k])).length)

const { isDirty } = useFormDirty(() => ({
  lInvoiceNo: lInvoiceNo.value,
  lIssuedOn: lIssuedOn.value,
  lCustomer: lCustomer.value,
  lTitle: lTitle.value,
  lType: lType.value,
  lAmount: lAmount.value,
  lAmountExcl: lAmountExcl.value,
  lTaxAmount: lTaxAmount.value,
  lTax: lTax.value,
  lDeduct: lDeduct.value,
  lProj: lProj.value,
  lDueOn: lDueOn.value,
  lBuyerName: lBuyerName.value,
  lBuyerTaxId: lBuyerTaxId.value,
  lSellerName: lSellerName.value,
  lSellerTaxId: lSellerTaxId.value,
  att: lAttachment.value?.path ?? '',
  raw: JSON.stringify(lOcrRaw.value),
}), open)
const lTitleOptions = computed(() => CUSTOMERS.find((c) => c.id === lCustomer.value)?.invoices.map((v) => v.title) ?? [])
/** 客户选项 (通用单选下拉 OaSelect): 空值槽 = （请选择）, 标签照原 select 词面 客户名（客户id） */
const customerOptions = computed(() => [
  { v: '', t: '（请选择）' },
  ...CUSTOMERS.map((c) => ({ v: c.id, t: custOptionText(c) })),
])
/** 关联项目选项: 按所选客户过滤 (H6 computed), 空值词面随是否已选客户切换 */
const projOptions = computed(() => [
  { v: '', t: lCustomer.value ? '（请选择）' : '（请先选客户）' },
  ...PROJECTS.filter((p) => p.customer === lCustomer.value).map((p) => ({ v: p.id, t: projOptionText(p) })),
])
const titleSelectOpts = computed(() => [
  { v: '', t: '（请选择）' },
  ...lTitleOptions.value.map((t) => ({ v: t, t })),
])
const typeOpts = INV_TYPES.map((t) => ({ v: t, t }))
const taxOpts = INV_TAX_RATES.map((t) => ({ v: t, t }))
const deductOpts = INV_DEDUCT_LIST.map((t) => ({ v: t, t }))
/** 切客户即清空抬头与项目 (原 select @change 联动口径, OaSelect 走 update 事件) */
function onLCustomer(v: string): void {
  lCustomer.value = v
  lTitle.value = ''
  lProj.value = ''
}
function asText(v: string | number): string {
  return String(v).trim()
}
const {
  err: lErr, saving: lSaving, run: doLaunch, reset: lReset,
} = useDialogForm({
  validate: () => {
    fErr.value = {}
    if (!lCustomer.value) { fErr.value.customer = '请选择客户'; secBizOpen.value = true; return '请选择客户' }
    if (!lTitle.value) { fErr.value.title = '请选择发票抬头'; secBizOpen.value = true; return '请选择发票抬头' }
    if (!lInvoiceNo.value.trim()) { fErr.value.invoiceNo = '请填写发票号码'; secBaseOpen.value = true; return '请填写发票号码' }
    if (!lIssuedOn.value) { fErr.value.issuedOn = '请填写开票日期'; secBaseOpen.value = true; return '请填写开票日期' }
    if (!(Number(lAmount.value) > 0)) { fErr.value.amount = '请填写价税合计'; secBaseOpen.value = true; return '请填写价税合计' }
    if (!lProj.value) { fErr.value.proj = '请选择关联项目'; secBizOpen.value = true; return '请选择关联项目' }
    const excl = asText(lAmountExcl.value)
    const taxAmt = asText(lTaxAmount.value)
    const nums = [excl, taxAmt].filter((v) => v !== '').map(Number)
    if (nums.some((n) => !Number.isFinite(n) || n < 0)) {
      fErr.value.amountExcl = '票面金额格式不正确'
      secBaseOpen.value = true
      return '票面金额格式不正确'
    }
    if (excl !== '' && taxAmt !== ''
      && Math.round((Number(excl) + Number(taxAmt)) * 100) !== Math.round(Number(lAmount.value) * 100)) {
      fErr.value.amount = '票面金额不一致：不含税金额 + 税额 必须等于价税合计'
      secBaseOpen.value = true
      return fErr.value.amount
    }
    return ''
  },
  act: () => {
    // API 轨单端点三写由后端完成, 本地不再推项目 —— 项目状态列由下次换水收敛(过渡态短暂不一致属预期)
    return launchInvoice({
      customer: lCustomer.value, proj: lProj.value, invoiceNo: lInvoiceNo.value.trim(),
      issuedOn: lIssuedOn.value, type: lType.value, amount: Number(lAmount.value),
      tax: lTax.value, deduct: lDeduct.value,
      amountExcl: asText(lAmountExcl.value) ? moneyFixed(asText(lAmountExcl.value)) : undefined,
      taxAmount: asText(lTaxAmount.value) ? moneyFixed(asText(lTaxAmount.value)) : undefined,
      buyerName: lBuyerName.value.trim() || undefined,
      buyerTaxId: lBuyerTaxId.value.trim() || undefined,
      sellerName: lSellerName.value.trim() || undefined,
      sellerTaxId: lSellerTaxId.value.trim() || undefined,
      dueOn: lDueOn.value || undefined,
      attachment: lAttachment.value ?? undefined,
      ocrRaw: Object.keys(lOcrRaw.value).length ? lOcrRaw.value : undefined,
    })
  },
  after: ({ inv, ar }) => {
    open.value = false
    toast(`已开票 ${inv.no}: 生成待收款 ${ar.id}, 停在「已对账」的项目已推进到「已开票」`)
    emit('done', inv)
  },
})
// —— 发票 OCR 回填: 识别原值留档, 所有票面字段逐项回填并可人工校正/补填 ——
const ocrKeys = ref<Set<string>>(new Set())
function hit(k: string): string {
  return ocrKeys.value.has(k) ? 'rounded-[9px] ring-1 ring-accent' : ''
}
function onOcrAttached(meta: UploadMeta): void {
  lAttachment.value = { name: meta.name, size: meta.size, type: meta.type, path: meta.path }
  lOcrRaw.value = {}
  ocrKeys.value = new Set()
}
/** 识别结果收尾: 全票面字段候选内直填, 购方名称经映射表→主档唯一命中才选客户与抬头;
 *  对不上/没认出的列缺口 toast (域文案在这里), 已填项高亮; 失败链由按钮 toast, 本函数不会被调 */
function onOcrDone(out: OcrExtractResult): void {
  const res = resolveArInvoiceOcr(out.fields, CUSTOMERS, CUST_MAP, INV_TYPES, INV_TAX_RATES)
  const p = res.patch
  lOcrRaw.value = { ...out.fields }
  const applied: string[] = []
  if (p.customer) {
    if (p.customer !== lCustomer.value) {
      lCustomer.value = p.customer
      lTitle.value = p.title ?? ''
      lProj.value = '' // 切客户照 onLCustomer 口径清项目, 防旧客户项目残留
    } else if (p.title) {
      lTitle.value = p.title
    }
    applied.push('customer')
    if (p.title) applied.push('title')
  }
  if (p.invoiceNo) { lInvoiceNo.value = p.invoiceNo; applied.push('invoiceNo') }
  if (p.issuedOn) { lIssuedOn.value = p.issuedOn; applied.push('issuedOn') }
  if (p.buyerName) { lBuyerName.value = p.buyerName; applied.push('buyerName') }
  if (p.buyerTaxId) { lBuyerTaxId.value = p.buyerTaxId; applied.push('buyerTaxId') }
  if (p.sellerName) { lSellerName.value = p.sellerName; applied.push('sellerName') }
  if (p.sellerTaxId) { lSellerTaxId.value = p.sellerTaxId; applied.push('sellerTaxId') }
  if (p.type) { lType.value = p.type; applied.push('type') }
  if (p.tax) { lTax.value = p.tax; applied.push('tax') }
  if (p.amountExcl !== undefined) { lAmountExcl.value = p.amountExcl; applied.push('amountExcl') }
  if (p.taxAmount !== undefined) { lTaxAmount.value = p.taxAmount; applied.push('taxAmount') }
  if (p.amount) { lAmount.value = p.amount; applied.push('amount') }
  ocrKeys.value = new Set(applied)
  const hand: string[] = []
  for (const k of out.missing) {
    const label = OCR_FIELD_NAMES[k]
    if (label) hand.push(label)
  }
  if (res.buyerUnmatched) hand.push(`客户（购方「${res.buyerName}」未匹配）`)
  if (res.titleUnmatched) hand.push('发票抬头')
  const need = [...new Set(hand)]
  if (!applied.length) {
    toast(need.length ? `没认出可回填的字段；需手选/手填：${need.join('、')}` : '没认出可回填的字段，可换更清晰的图或手填', 'warn')
  } else if (need.length) {
    toast(`已识别回填 ${applied.length} 项；需手选/手填：${need.join('、')}`, 'warn')
  } else {
    toast(`已识别回填 ${applied.length} 项，核对后提交`, 'ok')
  }
}
watch(open, (o) => {
  if (!o) return
  lInvoiceNo.value = ''
  lIssuedOn.value = ''
  lCustomer.value = ''
  lTitle.value = ''
  lType.value = '专票'
  lAmount.value = ''
  lAmountExcl.value = ''
  lTaxAmount.value = ''
  lTax.value = '6%'
  lDeduct.value = '全额抵扣'
  lProj.value = ''
  lDueOn.value = ''
  lBuyerName.value = ''
  lBuyerTaxId.value = ''
  lSellerName.value = ''
  lSellerTaxId.value = ''
  lAttachment.value = null
  lOcrRaw.value = {}
  ocrKeys.value = new Set()
  fErr.value = {}
  secBaseOpen.value = true
  secPartyOpen.value = true
  secBizOpen.value = true
  lReset()
})
</script>

<template>
  <Drawer
    :open="open"
    title="销项发票登记"
    module="finance"
    :dirty="isDirty"
    :busy="lSaving"
    @close="open = false"
  >
    <OaModalCard
      v-if="canOcr || lAttachment"
      tone="accent"
    >
      <div class="space-y-2 px-3.5 py-2.5">
        <div
          v-if="canOcr"
          class="flex items-center justify-between gap-3"
        >
          <div class="text-[12px] leading-[1.6] text-ink-2">
            拍或截图发票，自动识别票号 / 开票日期 / 购销双方 / 类型 / 税率 / 金额；识别结果逐项校正后提交
          </div>
          <SupplierOcrFillButton
            doc-type="sales-invoice"
            label="识别发票"
            biz="ar"
            @attached="onOcrAttached"
            @done="onOcrDone"
          />
        </div>
        <div
          v-if="lAttachment"
          class="rounded-[8px] border border-accent/20 bg-bg/80 px-3 py-1.5 text-[12px] text-ink-2"
        >
          已上传原件：{{ lAttachment.name }}（保存时一并留档）
        </div>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secBaseOpen"
      title="票面与金额"
      :error-count="baseErrCount"
    >
      <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
        <OaFormField
          label="发票号码"
          required
          :error="fErr.invoiceNo"
        >
          <input
            v-model="lInvoiceNo"
            aria-label="发票号码"
            class="inp h-9 w-full text-[13px]"
            :class="hit('invoiceNo')"
          >
        </OaFormField>
        <OaFormField
          label="开票日期"
          required
          :error="fErr.issuedOn"
        >
          <OaDateField
            v-model="lIssuedOn"
            aria-label="开票日期"
            class="h-9 w-full text-[13px]"
            :class="hit('issuedOn')"
          />
        </OaFormField>
        <OaFormField
          label="发票类型"
          required
        >
          <OaSelect
            v-model="lType"
            :class="['w-full', hit('type')]"
            size="md"
            :options="typeOpts"
          />
        </OaFormField>
        <OaFormField
          label="税率"
          required
        >
          <OaSelect
            v-model="lTax"
            :class="['w-full', hit('tax')]"
            size="md"
            :options="taxOpts"
          />
        </OaFormField>
        <OaFormField
          label="价税合计（含税）"
          required
          :error="fErr.amount"
        >
          <input
            v-model="lAmount"
            type="number"
            min="0.01"
            step="0.01"
            aria-label="价税合计"
            class="inp h-9 w-full text-[13px]"
            :class="hit('amount')"
          >
        </OaFormField>
        <OaFormField
          label="抵扣方式"
          required
        >
          <OaSelect
            v-model="lDeduct"
            class="w-full"
            size="md"
            :options="deductOpts"
          />
        </OaFormField>
        <OaFormField
          label="不含税金额"
          :error="fErr.amountExcl"
        >
          <input
            v-model="lAmountExcl"
            type="number"
            min="0"
            step="0.01"
            aria-label="不含税金额"
            class="inp h-9 w-full text-[13px]"
            :class="hit('amountExcl')"
          >
        </OaFormField>
        <OaFormField label="税额">
          <input
            v-model="lTaxAmount"
            type="number"
            min="0"
            step="0.01"
            aria-label="税额"
            class="inp h-9 w-full text-[13px]"
            :class="hit('taxAmount')"
          >
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secPartyOpen"
      title="购销双方"
    >
      <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
        <OaFormField label="购方名称">
          <input
            v-model="lBuyerName"
            aria-label="购方名称"
            class="inp h-9 w-full text-[13px]"
            :class="hit('buyerName')"
          >
        </OaFormField>
        <OaFormField label="购方税号">
          <input
            v-model="lBuyerTaxId"
            aria-label="购方税号"
            class="inp h-9 w-full text-[13px]"
            :class="hit('buyerTaxId')"
          >
        </OaFormField>
        <OaFormField label="销方名称（开票主体）">
          <input
            v-model="lSellerName"
            aria-label="销方名称"
            class="inp h-9 w-full text-[13px]"
            :class="hit('sellerName')"
          >
        </OaFormField>
        <OaFormField label="销方税号">
          <input
            v-model="lSellerTaxId"
            aria-label="销方税号"
            class="inp h-9 w-full text-[13px]"
            :class="hit('sellerTaxId')"
          >
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secBizOpen"
      title="业务归属"
      :error-count="bizErrCount"
    >
      <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
        <OaFormField
          label="客户"
          required
          :error="fErr.customer"
        >
          <OaSelect
            :model-value="lCustomer"
            :class="['w-full', hit('customer')]"
            size="md"
            :options="customerOptions"
            placeholder="（请选择）"
            @update:model-value="onLCustomer"
          />
        </OaFormField>
        <OaFormField
          label="发票抬头"
          required
          :error="fErr.title"
        >
          <OaSelect
            v-model="lTitle"
            :class="['w-full', hit('title')]"
            size="md"
            :options="titleSelectOpts"
          />
        </OaFormField>
        <OaFormField
          label="关联项目"
          required
          :error="fErr.proj"
        >
          <OaSelect
            v-model="lProj"
            class="w-full"
            size="md"
            :options="projOptions"
            :placeholder="lCustomer ? '（请选择）' : '（请选择客户）'"
          />
        </OaFormField>
        <OaFormField label="约定回款日（可选）">
          <OaDateField
            v-model="lDueOn"
            aria-label="约定回款日"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="lSaving"
          @click="doLaunch"
        >
          <Receipt class="h-3.5 w-3.5" /> 开票
        </button>
      </div>
    </template>
    <template
      v-if="lErr"
      #footer-hint
    >
      <span class="text-down">{{ lErr }}</span>
    </template>
  </Drawer>
</template>
