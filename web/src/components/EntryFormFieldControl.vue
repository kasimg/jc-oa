<script setup lang="ts">
// 入职登记单字段控件 (2026-11-05 员工门户并入刀, 自仓根 portal 同名组件平移) —
// 按后端 fieldType 分发: 1/17 文本, 3/12 日期, 8 年月, 4/19 单选,
// 5/6 下拉 (无候选时退化为文本), 7 长文本, 11 声明正文, 16 手写签名。
// 日期/年月走 OaDateField (全站时间输入唯一锚点, kind 四形态含 month)。
// 只读态 = 已提交回看: 控件全部禁用, 签名直接出图。
import { computed } from 'vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import SignaturePad from '@/components/SignaturePad.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import type { EntryFieldItem, EntryOption } from '@/data/entryForm'

const props = defineProps<{
  item: EntryFieldItem
  options: EntryOption[]
  readonly?: boolean
}>()
const model = defineModel<string>()

const value = computed(() => model.value ?? '')
const hasOptions = computed(() => props.options.length > 0)
const wide = computed(() => [7, 11, 16, 17].includes(props.item.fieldType))
const isDate = computed(() => props.item.fieldType === 3 || props.item.fieldType === 12)
const isMonth = computed(() => props.item.fieldType === 8)
const isRadio = computed(() => (props.item.fieldType === 4 || props.item.fieldType === 19) && hasOptions.value)
const isSelect = computed(() => (props.item.fieldType === 5 || props.item.fieldType === 6) && hasOptions.value)

/** 单选选项 (OaChoiceField 契约 { v, t }) */
const radioOpts = computed(() => props.options.map((o) => ({ v: o.value, t: o.label })))

/** 单选回传 (OaChoiceField model 为 string | string[]; 本字段只有单选 string 态) */
function onRadio(v: string | string[]): void {
  if (typeof v === 'string') model.value = v
}

function onInput(e: Event): void {
  const el = e.target as HTMLInputElement | HTMLTextAreaElement
  model.value = el.value
}

/** 下拉换装 OaSelect (2026-11-05 统一刀): 头部空值槽词面 = 字段占位词 (照原 option value=""), 候选照 props.options */
const selectOpts = computed(() => [
  { v: '', t: props.item.placeholder },
  ...props.options.map((o) => ({ v: o.value, t: o.label })),
])

/** 下拉选中 (OaSelect 回传 string, 与原 @change 读 target.value 同值) */
function onSelect(v: string): void {
  model.value = v
}
</script>

<template>
  <div
    class="entry-item"
    :class="{ wide }"
  >
    <label>{{ item.title }}<span
      v-if="item.required"
      class="req"
    >*</span></label>

    <!-- 入职声明: 正文由服务端下发, 只展示 -->
    <p
      v-if="item.fieldType === 11"
      class="entry-declare"
    >
      {{ options.length ? options[0]?.label : '' }}
    </p>

    <!-- 手写签名 -->
    <SignaturePad
      v-else-if="item.fieldType === 16"
      v-model="model"
      :readonly="readonly"
    />

    <!-- 长文本 -->
    <OaTextarea
      v-else-if="item.fieldType === 7"
      v-model="model"
      :placeholder="item.placeholder"
      :disabled="readonly"
    />

    <!-- 单选 (性别/婚姻/是否类): OaChoiceField 统一件 -->
    <OaChoiceField
      v-else-if="isRadio"
      :model-value="value"
      type="radio"
      layout="row"
      :name="item.fieldKey"
      :disabled="readonly"
      :options="radioOpts"
      @update:model-value="onRadio"
    />

    <!-- 下拉 (学历/民族/银行等) -->
    <OaSelect
      v-else-if="isSelect"
      :model-value="value"
      class="w-full"
      size="md"
      :disabled="readonly"
      :options="selectOpts"
      @update:model-value="onSelect"
    />

    <!-- 日期 (3/12): Oa 控件族锚点 -->
    <OaDateField
      v-else-if="isDate"
      v-model="model"
      class="w-full"
      :disabled="readonly"
    />

    <!-- 年月 (8): Oa 控件族 month 档 -->
    <OaDateField
      v-else-if="isMonth"
      v-model="model"
      class="w-full"
      kind="month"
      :disabled="readonly"
    />

    <!-- 文本 / 城市 (城市暂以文本录入) -->
    <input
      v-else
      class="inp w-full"
      type="text"
      :value="value"
      :placeholder="item.placeholder"
      :disabled="readonly"
      @input="onInput"
    >
  </div>
</template>

<style scoped>
.entry-item {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}
.entry-item.wide {
  grid-column: 1 / -1;
}
.entry-item > label {
  font-size: 12.5px;
  color: var(--color-ink-2);
}
.entry-item .req {
  color: var(--color-down);
  font-weight: 700;
  margin-left: 2px;
}
.entry-declare {
  margin: 0;
  padding: 10px 12px;
  border-radius: 9px;
  border: 1px solid var(--color-line);
  background: var(--color-panel-2);
  color: var(--color-ink-2);
  font-size: 13px;
  line-height: 1.7;
}
/* 手机竖屏收口 (2026-12-23 待入职登记二维码刀): ≤640px 控件加高到 40px、输入字号 16px 防 iOS 聚焦放大;
   桌面档规则不动 */
@media (max-width: 640px) {
  .entry-item {
    gap: 6px;
  }
  .entry-item > label {
    font-size: 13px;
  }
  .entry-item :deep(label) {
    font-size: 13.5px;
  }
  .entry-item :deep(.inp) {
    height: 40px;
    font-size: 16px;
  }
  .entry-item :deep(textarea.inp) {
    height: auto;
    min-height: 88px;
  }
  .entry-item :deep(.oas) {
    min-height: 40px;
  }
  .entry-item :deep(.oas-inp) {
    font-size: 16px;
  }
  .entry-item :deep(.oas-cur),
  .entry-item :deep(.oas-none) {
    max-width: none;
    font-size: 14px;
  }
  .entry-item :deep(.oas-chev) {
    width: 16px;
    height: 16px;
  }
  .entry-item :deep(.oas-x) {
    width: 22px;
    height: 22px;
  }
  .entry-item :deep(input[type="radio"]) {
    width: 18px;
    height: 18px;
  }
  .entry-declare {
    padding: 10px;
    font-size: 13.5px;
    line-height: 1.65;
  }
}
</style>
