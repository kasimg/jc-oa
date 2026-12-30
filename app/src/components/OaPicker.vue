<script setup lang="ts">
import type { Option } from "@/biz/options";

/** 选择器单源（红线 B1 收口）：包装 wd-select-picker 统一开 filterable（面板内搜索），
 *  columns 类型钉死 Option[]（{label,value}，喂法形状经 typecheck 机拦）；src 内裸用 wd-select-picker 只许本件（arch-guard 选择器单源断言机拦）。 */
const props = withDefaults(
  defineProps<{
    modelValue: string | string[];
    columns: Option[];
    label: string;
    placeholder?: string;
    type?: "radio" | "checkbox";
    required?: boolean;
    disabled?: boolean;
    /** 弹层内使用时传（须高于宿主 OaSheet 的 850；库默认 15 会沉到弹层之下） */
    zIndex?: number;
  }>(),
  { placeholder: "请选择", type: "radio", required: false, disabled: false },
);

const emit = defineEmits<{ "update:modelValue": [value: string | string[]] }>();
</script>

<template>
  <wd-select-picker
    :model-value="props.modelValue"
    :label="props.label"
    :placeholder="props.placeholder"
    :type="props.type"
    filterable
    :columns="props.columns"
    :required="props.required"
    :disabled="props.disabled"
    :z-index="props.zIndex"
    @update:model-value="(v: string | string[]) => emit('update:modelValue', v)"
  />
</template>
