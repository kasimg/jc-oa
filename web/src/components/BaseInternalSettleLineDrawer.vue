<script setup lang="ts">
// 基地内部结算明细新增 / 更正抽屉 (V459 ticket 05):
// - 严格复用 @/biz/money settleLine 实时试算入账金额（单价高精度、单次 HALF_UP 取分）
// - 编辑明细原因必填；新增默认沿用基地执行参考价与当月日报参考量
import { computed, reactive, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { parseDec } from '@/biz/decimal'
import { effectiveText, moneyFormat, priceInputText, settleLine } from '@/biz/money'
import { isNonNegInt } from '@/biz/validators'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import {
  saveInternalSettleLine,
  type InternalSettleDetail,
  type InternalSettleLine,
  type InternalSettleMountedDetail,
} from '@/data/baseOperatingInternalSettle'
import { trimText } from '@/data/helpers'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  projectCode: string
  baseId: string
  attributionMonth: string
  mountedDetails: InternalSettleMountedDetail[]
  editLine?: InternalSettleLine | null
  prefillDetail?: InternalSettleMountedDetail | null
}>()

const emit = defineEmits<{ saved: [detail: InternalSettleDetail] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
const formErr = shallowRef('')

const form = reactive({
  pricingDetailId: '',
  approvedQty: '',
  unitPrice: '',
  coef: '100',
  bonus: '0',
  remark: '',
  reason: '',
})

const { isDirty } = useFormDirty(form, open)

useResetOnOpen(open, () => {
  formErr.value = ''
  if (props.editLine) {
    Object.assign(form, {
      pricingDetailId: trimText(props.editLine.pricingDetailId),
      approvedQty: trimText(props.editLine.approvedQty),
      unitPrice: priceInputText(props.editLine.unitPrice),
      coef: trimText(props.editLine.coef) || '100',
      bonus: trimText(props.editLine.bonus) || '0',
      remark: trimText(props.editLine.remark),
      reason: '',
    })
    return
  }
  const seed = props.prefillDetail ?? props.mountedDetails[0] ?? null
  Object.assign(form, {
    pricingDetailId: seed?.detailId ?? '',
    approvedQty: seed ? trimText(seed.refDailyQty) : '',
    unitPrice: seed ? priceInputText(seed.baseApPrice) : '',
    coef: '100',
    bonus: '0',
    remark: '',
    reason: '',
  })
})

const detailOptions = computed(() =>
  props.mountedDetails.map((d) => ({
    v: d.detailId,
    t: `${d.comboText}（参考量 ${d.refDailyQty}）`,
  })),
)

const selectedMounted = computed(() =>
  props.mountedDetails.find((d) => d.detailId === form.pricingDetailId) ?? null,
)

function onSelectDetail(detailId: string): void {
  form.pricingDetailId = detailId
  if (props.editLine) return
  const target = props.mountedDetails.find((d) => d.detailId === detailId)
  if (!target) return
  form.approvedQty = trimText(target.refDailyQty)
  form.unitPrice = priceInputText(target.baseApPrice)
}

const calcPreview = computed(() => {
  const coefText = trimText(form.coef)
  const bonusText = trimText(form.bonus)
  return settleLine({
    qty: trimText(form.approvedQty),
    price: trimText(form.unitPrice),
    coef: coefText === '' ? 100 : coefText,
    bonus: bonusText === '' ? '0' : bonusText,
  })
})

function validate(): string {
  if (!trimText(form.pricingDetailId)) return '请选择执行计价明细'
  const qtyText = trimText(form.approvedQty)
  const qtyDec = parseDec(qtyText)
  if (!qtyText || !qtyDec || qtyDec.int < 0n) return '核准完成量须大于等于 0'
  const priceText = trimText(form.unitPrice)
  const priceDec = parseDec(priceText)
  if (!priceText || !priceDec || priceDec.int < 0n) return '执行结算单价须大于等于 0'
  const coefText = trimText(form.coef)
  if (!coefText || !isNonNegInt(coefText) || Number(coefText) > 100) return '系数须为 0 至 100 的整数'
  const bonusText = trimText(form.bonus)
  if (bonusText !== '' && !parseDec(bonusText)) return '奖惩金额格式不合法'
  if (props.editLine && !trimText(form.reason)) return '更正内部结算明细须填写原因'
  return ''
}

async function save(): Promise<void> {
  if (busy.value) return
  const bad = validate()
  if (bad) {
    formErr.value = bad
    toast(bad, 'err')
    return
  }
  formErr.value = ''
  busy.value = true
  const box: { updated?: InternalSettleDetail } = {}
  const msg = props.editLine ? '已更正内部结算明细' : '已保存内部结算明细'
  const bonusText = trimText(form.bonus)
  if (await submitWithToast(async () => {
    try {
      box.updated = await saveInternalSettleLine({
        lineId: props.editLine?.id,
        projectCode: props.projectCode,
        baseId: props.baseId,
        attributionMonth: props.attributionMonth,
        pricingDetailId: trimText(form.pricingDetailId),
        approvedQty: trimText(form.approvedQty),
        unitPrice: trimText(form.unitPrice),
        coef: Number(trimText(form.coef)),
        bonus: bonusText === '' ? '0' : bonusText,
        remark: trimText(form.remark),
        reason: trimText(form.reason),
      })
    } catch (e) {
      formErr.value = e instanceof Error && e.message ? e.message : '保存内部结算明细失败'
      throw e
    }
  }, msg)) {
    if (box.updated) emit('saved', box.updated)
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    :title="editLine ? '更正内部结算明细' : '录入内部结算明细'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      归属月 {{ attributionMonth }} · 严格按全仓金额规则（单价高精度 × 数量 × 系数后 HALF_UP 取分 + 奖惩）
    </template>

    <div class="mt-4 space-y-3.5">
      <Banner
        v-if="formErr"
        tone="down"
      >
        {{ formErr }}
      </Banner>

      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
          执行计价明细<span class="text-down">*</span>
        </label>
        <OaSelect
          :model-value="form.pricingDetailId"
          class="w-full"
          size="md"
          placeholder="选择已挂载本基地的执行计价明细"
          :options="detailOptions"
          @update:model-value="onSelectDetail"
        />
        <div
          v-if="selectedMounted"
          class="mt-1.5 flex flex-wrap gap-3 text-[12px] text-ink-3"
        >
          <span>当月日报参考量：<b class="num text-ink">{{ selectedMounted.refDailyQty }}</b></span>
          <span>关联经营任务：<b class="num text-ink">{{ selectedMounted.taskCount }}</b> 个</span>
          <span>参考单价：<b class="num text-ink">{{ effectiveText(selectedMounted.baseApPrice, '未定') }}</b></span>
        </div>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
            核准完成量<span class="text-down">*</span>
          </label>
          <input
            v-model="form.approvedQty"
            data-field="approvedQty"
            inputmode="decimal"
            class="inp h-9 w-full text-[13px] tabular-nums"
            placeholder="0"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
            执行结算单价（元）<span class="text-down">*</span>
          </label>
          <input
            v-model="form.unitPrice"
            data-field="unitPrice"
            inputmode="decimal"
            class="inp h-9 w-full text-[13px] tabular-nums"
            placeholder="支持高精度，如 0.0055"
          >
        </div>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
            系数（0~100%）<span class="text-down">*</span>
          </label>
          <input
            v-model="form.coef"
            data-field="coef"
            inputmode="numeric"
            class="inp h-9 w-full text-[13px] tabular-nums"
            placeholder="100"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
            奖惩金额（元，奖+/罚-）
          </label>
          <input
            v-model="form.bonus"
            data-field="bonus"
            inputmode="decimal"
            class="inp h-9 w-full text-[13px] tabular-nums"
            placeholder="0.00"
          >
        </div>
      </div>

      <div class="rounded-[9px] border border-line bg-surface-2 px-3.5 py-2.5 text-[12.5px]">
        <div class="flex items-center justify-between">
          <span class="text-ink-2">预计入账金额（{{ calcPreview.ruleVersion }}）</span>
          <span class="num text-[15px] font-semibold text-ink">
            {{ moneyFormat(calcPreview.finalAmount) }} 元
          </span>
        </div>
        <div class="mt-1 text-[11.5px] text-ink-3 tabular-nums">
          原始乘积 {{ calcPreview.rawProduct || '0' }} · 乘系数后 {{ calcPreview.roundedAmount }} · 奖惩 {{ calcPreview.manualAdjustment }}
        </div>
      </div>

      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
        <input
          v-model="form.remark"
          class="inp h-9 w-full text-[13px]"
          placeholder="可选说明"
        >
      </div>

      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
          {{ editLine ? '更正原因' : '录入说明' }}
          <span
            v-if="editLine"
            class="text-down"
          >*</span>
        </label>
        <OaTextarea
          v-model="form.reason"
          :placeholder="editLine ? '请填写更正原因（必填，永久留痕）' : '可选，留空默认记为「录入内部结算明细」'"
        />
      </div>
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          :disabled="busy"
          @click="open = false"
        >
          <X class="h-4 w-4" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="h-4 w-4" /> {{ editLine ? '保存更正' : '保存明细' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
