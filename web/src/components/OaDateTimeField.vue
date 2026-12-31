<script setup lang="ts">
// 统一日期时间控件 (分钟粒度, ADR 0028 工单 02):
// 委托 OaDateField(kind="datetime") 渲染全自绘触发框 + Teleport 视口定位弹层，
// 彻底移除原生 <input type="datetime-local"> 与 yyyy/mm/月 占位符。
// v-model 值 = 后端线上形「yyyy-MM-dd HH:mm:ss」(空 = 空串)，调用方永远不见「T」形。
import { useTemplateRef } from 'vue'
import OaDateField from '@/components/OaDateField.vue'

const model = defineModel<string>({ default: '' })
const fieldRef = useTemplateRef<InstanceType<typeof OaDateField>>('fieldRef')

function focus(): void {
  fieldRef.value?.focus()
}
defineExpose({ focus })
</script>

<template>
  <OaDateField
    ref="fieldRef"
    v-model="model"
    kind="datetime"
  />
</template>
