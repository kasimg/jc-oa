<script setup lang="ts">
// 发起页控件区薄壳 (控件排序刀): 同一控件区按模板 controlsFirst 渲染在业务字段组前/后两处,
// 抽壳防 ApprovalApplyModal 传参重复 + 巨文件闸撞线。
import ApprovalCustomCtrlFields from '@/components/ApprovalCustomCtrlFields.vue'
import type { ApprovalCtrlMeta } from '@/data/approval'

defineProps<{
  controls: string[]
  meta: Record<string, ApprovalCtrlMeta>
  values: Record<string, string>
  voucher?: boolean
  errors?: Record<string, string>
}>()
const emit = defineEmits<{ change: [key: string, value: string] }>()
</script>

<template>
  <ApprovalCustomCtrlFields
    :controls="controls"
    :meta="meta"
    :values="values"
    :voucher="voucher"
    :errors="errors"
    @change="(k: string, v: string) => emit('change', k, v)"
  />
</template>
