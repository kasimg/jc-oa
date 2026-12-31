<script setup lang="ts">
// 新增/编辑价格区间弹窗 — 对照 docs/shots/ref-pricing-btn-新增区间.png / ref-pricing-edit-modal.png
// 区间是价格唯一来源; 起始默认接最后一条(含 legacy 伪区间) to+1 天、价按上一区间带出; 非月初只提示不拦截, 起始晚于结束/必填缺失/与现有真区间重叠则不给确定
import { computed, reactive, watch } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import PriceChangeReasonField from '@/components/PriceChangeReasonField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { Check, TriangleAlert, X } from 'lucide-vue-next'
import type { PriceRange, ProjItem } from '@/data/projects'
import { dayAfter, displayRanges, PRICE_CHANGE_REASON_MSG, rangeEntryNeedsReason } from '@/biz/pricing'
import { effectiveText, priceInputText } from '@/biz/money'
import { decFieldError } from '@/biz/validators'

const props = defineProps<{
  open: boolean
  mode: 'add' | 'edit'
  /** edit 时为 displayRanges 下标; add 传 -1 */
  idx: number
  supName: string
  /** 定位到的组合行显示名 (V297: 父页按组合行 comboId 解析出来, 不再是 legacy type·unit·stage 拼串) */
  comboLabel: string
  item: ProjItem | null
}>()
const emit = defineEmits<{ close: []; saved: [rg: PriceRange, reason: string] }>()

const state = reactive({ from: '', to: '', ap: '', ar: '', note: '', reason: '' })
const carried = reactive({ ap: false })
const { isDirty } = useFormDirty(state, () => props.open && !!props.item)

const shown = computed<PriceRange[]>(() => (props.item ? displayRanges(props.item) : []))
const isLegacy = computed(() => !props.item?.ranges?.length)

watch(() => props.open, (o) => {
  if (!o || !props.item) return
  carried.ap = false
  if (props.mode === 'edit') {
    const rg = shown.value[props.idx]
    state.from = rg?.from ?? ''
    state.to = rg?.to ?? ''
    state.ap = priceInputText(rg?.ap)
    state.ar = priceInputText(rg?.ar)
    state.note = rg?.note ?? ''
    state.reason = ''
  } else {
    // 新增: 起点接在最后一条(含伪区间)之后 —— 原站长尾 2099-12-31 时默认 2100-01-01, 校验样例即出自这里
    const last = shown.value[shown.value.length - 1]
    state.from = last ? dayAfter(last.to) : new Date().toISOString().slice(0, 10)
    state.to = '2099-12-31'
    state.ap = priceInputText(last?.ap)
    state.ar = priceInputText(last?.ar)
    state.note = ''
    state.reason = ''
    carried.ap = last?.ap != null
  }
})

const pos = computed(() => shown.value.length + (props.mode === 'add' ? 1 : 0))

const blockErr = computed(() => {
  if (!state.from || !state.to) return '起始日期与结束日期为必填'
  if (state.from > state.to) return `第 ${pos.value} 条区间的起始日晚于结束日（${state.from} ~ ${state.to}）`
  const real = props.item?.ranges ?? []
  const skip = props.mode === 'edit' && !isLegacy.value ? props.idx : -1
  const hitN = real.findIndex((rg, n) => n !== skip && rg.from <= state.to && state.from <= rg.to)
  if (hitN >= 0) {
    const hit = real[hitN]
    return `第 ${pos.value} 条区间与第 ${hitN + 1} 条重叠（${hit?.from} ~ ${hit?.to}）—— 同条目内区间不重叠，首尾相接合法`
  }
  return ''
})
function priceError(raw: string, label: string): string {
  return decFieldError(raw, `${label}需为非负数字`, `${label}不能为负数`)
}
const apErr = computed(() => priceError(state.ap, '执行价 AP'))
const arErr = computed(() => priceError(state.ar, '承接价 AR'))
const reasonErr = computed(() => rangeEntryNeedsReason(props.item) && !state.reason.trim() ? PRICE_CHANGE_REASON_MSG : '')
const alignNote = computed(() => {
  if (!state.from || state.from.slice(8, 10) === '01') return ''
  return `第 ${pos.value} 条区间从 ${state.from} 起，不是自然月 1 日 —— 建议对齐自然月 1 日，但不拦截保存`
})

function save(): void {
  if (blockErr.value || apErr.value || arErr.value || reasonErr.value || !props.item) return
  emit('saved', {
    ap: state.ap.trim() === '' ? null : Number(state.ap),
    ar: state.ar.trim() === '' ? null : Number(state.ar),
    from: state.from,
    to: state.to,
    note: state.note.trim() || undefined,
  }, state.reason.trim())
}
</script>

<template>
  <Drawer
    :open="open && !!item"
    size="md"
    :title="mode === 'add' ? '新增价格区间' : '编辑价格区间'"
    :dirty="isDirty"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ supName }} · {{ comboLabel }}
    </template>

    <div class="space-y-4">
      <OaModalCard>
        <div class="grid grid-cols-2 gap-x-5 gap-y-4">
          <OaFormField
            label="起始日期"
            required
          >
            <OaDateField
              v-model="state.from"
              class="h-10 w-full text-[13px]"
              :class="{ 'border-down': blockErr }"
            />
          </OaFormField>
          <OaFormField
            label="结束日期"
            required
          >
            <OaDateField
              v-model="state.to"
              class="h-10 w-full text-[13px]"
              :class="{ 'border-down': blockErr }"
            />
          </OaFormField>
          <OaFormField
            label="执行价 AP"
            :error="apErr"
          >
            <input
              v-model="state.ap"
              class="inp h-10 w-full text-right text-[13px]"
              :class="{ 'border-down': apErr }"
              placeholder="留空表示价未定"
            >
          </OaFormField>
          <OaFormField
            label="承接价 AR"
            :error="arErr"
          >
            <input
              v-model="state.ar"
              class="inp h-10 w-full text-right text-[13px]"
              :class="{ 'border-down': arErr }"
              placeholder="留空表示价未定"
            >
          </OaFormField>
        </div>

        <div
          v-if="carried.ap && mode === 'add'"
          class="mt-3 text-[13px] leading-[1.7] text-ink-2"
        >
          价已按上一区间带出，改的那个改掉就行；要表示价未定就清空（留空 = 未定，不是 0）。
        </div>

        <PriceChangeReasonField
          v-model="state.note"
          class="mt-4"
          label="区间备注"
          placeholder="选填，如：2026 年 Q4 起步价"
          tall
        />
        <PriceChangeReasonField
          v-model="state.reason"
          class="mt-4"
          label="调价原因"
          placeholder="修改已有报价时必填，如：2026 年 Q4 调价"
          :error="!!reasonErr"
          tall
        />
        <div
          v-if="reasonErr"
          class="mt-1 text-[12px] text-down"
        >
          {{ reasonErr }}
        </div>

        <div
          v-if="alignNote"
          class="mt-4 text-[12.5px] leading-[1.7] text-warn"
        >
          {{ alignNote }}
        </div>
        <div
          v-if="blockErr"
          class="mt-4 flex items-start gap-2.5 rounded-sm border border-warn/30 bg-warn-soft px-4 py-3 text-[13px] leading-[1.8] text-warn"
        >
          <TriangleAlert class="mt-[3px] h-4 w-4 shrink-0" />
          <span>{{ blockErr }}</span>
        </div>
      </OaModalCard>

      <OaModalCard
        tone="table"
        title="该条目现有区间"
      >
        <div class="space-y-1.5">
          <div
            v-for="(rg, n) in shown"
            :key="n"
            class="flex items-center gap-4 rounded-sm bg-panel-2 px-4 py-2 text-[12.5px] text-ink-2"
          >
            <span class="font-mono">{{ rg.from }} ~ {{ rg.to }}</span>
            <span>
              执行价 <b class="text-ink">{{ rg.ap == null ? '价未定' : effectiveText(rg.ap) }}</b>
            </span>
            <span
              v-if="mode === 'edit' && n === idx"
              class="badge warn plain"
            >正在编辑</span>
          </div>
        </div>
      </OaModalCard>
    </div>

    <template #footer-hint>
      <span
        v-if="blockErr || apErr || arErr || reasonErr"
        class="text-[12.5px] font-semibold text-down"
      >{{ blockErr || apErr || arErr || reasonErr }}</span>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
  </Drawer>
</template>
