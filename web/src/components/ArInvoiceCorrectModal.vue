<script setup lang="ts">
// 保存后更正发票 (ticket 04 T08/T16): 关键字段变化必填原因 (前后值由后端写入业务时间线);
// 只提交本次改动字段, 未回款金额更正由后端同步应收, 已回款保留到账事实并记录差异。
import { computed, ref, watch } from 'vue'
import { Pencil, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useDialogForm } from '@/composables/useDialogForm'
import { PROJECTS } from '@/data/projects'
import { projOptionText } from '@/biz/proj'
import { moneyFixed } from '@/biz/decimal'
import { INV_DEDUCT_LIST, INV_TAX_RATES, INV_TYPES, updateInvoice, type Invoice, type UpdateInvoiceInput } from '@/data/invoices'
import { toast } from '@/stores/toast'

const props = defineProps<{ invoice: Invoice | null }>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ done: [inv: Invoice] }>()

const cInvoiceNo = ref('')
const cIssuedOn = ref('')
const cProj = ref('')
const cType = ref('专票')
const cTax = ref('6%')
const cDeduct = ref('全额抵扣')
const cAmount = ref('')
const cAmountExcl = ref('')
const cTaxAmount = ref('')
const cBuyerName = ref('')
const cBuyerTaxId = ref('')
const cSellerName = ref('')
const cSellerTaxId = ref('')
const cReason = ref('')
const orig = ref<Snapshot | null>(null)

interface Snapshot {
  invoiceNo: string
  issuedOn: string
  proj: string
  type: string
  tax: string
  deduct: string
  amount: number
  amountExcl: string
  taxAmount: string
  buyerName: string
  buyerTaxId: string
  sellerName: string
  sellerTaxId: string
}
const { isDirty } = useFormDirty(() => ({
  cInvoiceNo: cInvoiceNo.value, cIssuedOn: cIssuedOn.value, cProj: cProj.value,
  cType: cType.value, cTax: cTax.value, cDeduct: cDeduct.value, cAmount: cAmount.value,
  cAmountExcl: cAmountExcl.value, cTaxAmount: cTaxAmount.value,
  cBuyerName: cBuyerName.value, cBuyerTaxId: cBuyerTaxId.value,
  cSellerName: cSellerName.value, cSellerTaxId: cSellerTaxId.value, cReason: cReason.value,
}), open)

const projOptions = computed(() => [
  { v: '', t: '（请选择）' },
  ...PROJECTS.filter((p) => p.customer === props.invoice?.customer).map((p) => ({ v: p.id, t: projOptionText(p) })),
])
const typeOpts = INV_TYPES.map((t) => ({ v: t, t }))
const taxOpts = INV_TAX_RATES.map((t) => ({ v: t, t }))
const deductOpts = INV_DEDUCT_LIST.map((t) => ({ v: t, t }))

function asText(v: string | number): string {
  return String(v).trim()
}
function snapshot(inv: Invoice): Snapshot {
  return {
    invoiceNo: inv.no, issuedOn: inv.date, proj: inv.proj, type: inv.type, tax: inv.tax, deduct: inv.deduct,
    amount: inv.amount, amountExcl: inv.amountExcl ?? '', taxAmount: inv.taxAmount ?? '',
    buyerName: inv.buyerName ?? '', buyerTaxId: inv.buyerTaxId ?? '',
    sellerName: inv.sellerName ?? '', sellerTaxId: inv.sellerTaxId ?? '',
  }
}
function current(): Snapshot {
  return {
    invoiceNo: cInvoiceNo.value.trim(), issuedOn: cIssuedOn.value, proj: cProj.value,
    type: cType.value, tax: cTax.value, deduct: cDeduct.value,
    amount: Number(cAmount.value) || 0, amountExcl: asText(cAmountExcl.value),
    taxAmount: asText(cTaxAmount.value), buyerName: cBuyerName.value.trim(),
    buyerTaxId: cBuyerTaxId.value.trim(), sellerName: cSellerName.value.trim(),
    sellerTaxId: cSellerTaxId.value.trim(),
  }
}
function sameAmount(a: string, b: string): boolean {
  return Math.round(Number(a) * 100) === Math.round(Number(b) * 100)
}
function payloadOf(): UpdateInvoiceInput | null {
  const inv = props.invoice
  const base = orig.value
  if (!inv || !base) return null
  const cur = current()
  const p: UpdateInvoiceInput = { id: inv.id ?? inv.no, reason: cReason.value.trim() }
  const changed: string[] = []
  if (cur.invoiceNo !== base.invoiceNo) { p.invoiceNo = cur.invoiceNo; changed.push('invoiceNo') }
  if (cur.issuedOn !== base.issuedOn) { p.issuedOn = cur.issuedOn; changed.push('issuedOn') }
  if (cur.proj !== base.proj) { p.proj = cur.proj; changed.push('proj') }
  if (cur.type !== base.type) { p.type = cur.type; changed.push('type') }
  if (cur.tax !== base.tax) { p.tax = cur.tax; changed.push('tax') }
  if (cur.deduct !== base.deduct) { p.deduct = cur.deduct; changed.push('deduct') }
  if (!sameAmount(String(cur.amount), String(base.amount))) { p.amount = cur.amount; changed.push('amount') }
  if (!sameAmount(cur.amountExcl, base.amountExcl)) {
    if (cur.amountExcl !== '') p.amountExcl = moneyFixed(cur.amountExcl)
    changed.push('amountExcl')
  }
  if (!sameAmount(cur.taxAmount, base.taxAmount)) {
    if (cur.taxAmount !== '') p.taxAmount = moneyFixed(cur.taxAmount)
    changed.push('taxAmount')
  }
  if (cur.buyerName !== base.buyerName) { p.buyerName = cur.buyerName; changed.push('buyerName') }
  if (cur.buyerTaxId !== base.buyerTaxId) { p.buyerTaxId = cur.buyerTaxId; changed.push('buyerTaxId') }
  if (cur.sellerName !== base.sellerName) { p.sellerName = cur.sellerName; changed.push('sellerName') }
  if (cur.sellerTaxId !== base.sellerTaxId) { p.sellerTaxId = cur.sellerTaxId; changed.push('sellerTaxId') }
  return changed.length ? p : null
}

const {
  err: cErr, saving: cSaving, run: doUpdate, reset: cReset,
} = useDialogForm({
  validate: () => {
    const inv = props.invoice
    if (!inv) return '发票不存在或已删除'
    const cur = current()
    if (!cur.invoiceNo) return '请填写发票号码'
    if (!cur.issuedOn) return '请填写开票日期'
    if (!(cur.amount > 0)) return '请填写价税合计'
    if (!cur.proj) return '请选择关联项目'
    const nums = [cur.amountExcl, cur.taxAmount].filter((v) => v !== '').map(Number)
    if (nums.some((n) => !Number.isFinite(n) || n < 0)) return '票面金额格式不正确'
    const payload = payloadOf()
    if (!payload) return '未修改任何字段'
    const base = orig.value
    const exclTouched = !base || !sameAmount(cur.amountExcl, base.amountExcl)
    const taxTouched = !base || !sameAmount(cur.taxAmount, base.taxAmount)
    if (exclTouched && taxTouched && cur.amountExcl !== '' && cur.taxAmount !== ''
      && Math.round((Number(cur.amountExcl) + Number(cur.taxAmount)) * 100) !== Math.round(cur.amount * 100)) {
      return '票面金额不一致：不含税金额 + 税额 必须等于价税合计'
    }
    if (!cReason.value.trim()) return '更正发票关键字段必须填写原因'
    return ''
  },
  act: () => {
    const payload = payloadOf()
    if (!payload) throw new Error('未修改任何字段')
    return updateInvoice(payload)
  },
  after: (inv) => {
    open.value = false
    toast(`已更正发票 ${inv.no}: 关键字段前后值与原因已写入业务时间线`)
    emit('done', inv)
  },
})
watch([open, () => props.invoice], ([o]) => {
  if (!o || !props.invoice) return
  const b = snapshot(props.invoice)
  orig.value = b
  cInvoiceNo.value = b.invoiceNo
  cIssuedOn.value = b.issuedOn
  cProj.value = b.proj
  cType.value = b.type
  cTax.value = b.tax
  cDeduct.value = b.deduct
  cAmount.value = String(b.amount)
  cAmountExcl.value = b.amountExcl
  cTaxAmount.value = b.taxAmount
  cBuyerName.value = b.buyerName
  cBuyerTaxId.value = b.buyerTaxId
  cSellerName.value = b.sellerName
  cSellerTaxId.value = b.sellerTaxId
  cReason.value = ''
  cReset()
}, { immediate: true })
</script>

<template>
  <Drawer
    :open="open"
    :title="invoice ? `更正发票 · ${invoice.no}` : '更正发票'"
    :dirty="isDirty"
    :busy="cSaving"
    @close="open = false"
  >
    <div class="mt-4 grid grid-cols-2 gap-x-5 gap-y-4">
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          客户（不可换客户）
        </div>
        <div class="mt-1.5 flex h-9 items-center rounded-[9px] border border-line bg-canvas px-3 text-[13px] text-ink-2">
          {{ invoice?.customerShort || invoice?.customer || '—' }}
        </div>
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          关联项目<span class="text-down">*</span>
        </div>
        <OaSelect
          v-model="cProj"
          class="mt-1.5 w-full"
          size="md"
          :options="projOptions"
        />
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          发票号码<span class="text-down">*</span>
        </div>
        <input
          v-model="cInvoiceNo"
          aria-label="更正发票号码"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          开票日期<span class="text-down">*</span>
        </div>
        <input
          v-model="cIssuedOn"
          type="date"
          aria-label="更正开票日期"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          发票类型
        </div>
        <OaSelect
          v-model="cType"
          class="mt-1.5 w-full"
          size="md"
          :options="typeOpts"
        />
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          税率
        </div>
        <OaSelect
          v-model="cTax"
          class="mt-1.5 w-full"
          size="md"
          :options="taxOpts"
        />
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          价税合计（含税）<span class="text-down">*</span>
        </div>
        <input
          v-model="cAmount"
          type="number"
          min="0.01"
          step="0.01"
          aria-label="更正价税合计"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          抵扣方式
        </div>
        <OaSelect
          v-model="cDeduct"
          class="mt-1.5 w-full"
          size="md"
          :options="deductOpts"
        />
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          不含税金额
        </div>
        <input
          v-model="cAmountExcl"
          type="number"
          min="0"
          step="0.01"
          aria-label="更正不含税金额"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          税额
        </div>
        <input
          v-model="cTaxAmount"
          type="number"
          min="0"
          step="0.01"
          aria-label="更正税额"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          购方名称
        </div>
        <input
          v-model="cBuyerName"
          aria-label="更正购方名称"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          购方税号
        </div>
        <input
          v-model="cBuyerTaxId"
          aria-label="更正购方税号"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          销方名称（开票主体）
        </div>
        <input
          v-model="cSellerName"
          aria-label="更正销方名称"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          销方税号
        </div>
        <input
          v-model="cSellerTaxId"
          aria-label="更正销方税号"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div class="col-span-2">
        <div class="text-[12.5px] font-semibold text-ink-2">
          更正原因<span class="text-down">*</span>
        </div>
        <input
          v-model="cReason"
          aria-label="更正原因"
          placeholder="请说明更正原因（必填，记入业务时间线）"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
    </div>
    <div
      v-if="cErr"
      class="mt-3 text-[12.5px] font-semibold text-down"
    >
      {{ cErr }}
    </div>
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
          :disabled="cSaving"
          @click="doUpdate"
        >
          <Pencil class="h-3.5 w-3.5" /> 保存更正
        </button>
      </div>
    </template>
  </Drawer>
</template>
