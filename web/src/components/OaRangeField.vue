<script setup lang="ts">
// 统一起止段控件: 两件 OaDateField + 「至」, kind 四形态透传 (date 合同起止 / datetime 跨日时段 /
// time 排班作息 / month 月度区间); 起止各自 v-model (值形随档)。根节点 div, 外层 class 透传; 内部两格等分。
// 起止倒挂 (2026-11-16 四轮定案 23): start > end 时「至」转红 + 行下红字提示; 不吞值不拦输入 (仅提示)。
import { computed } from 'vue'
import OaDateField from './OaDateField.vue'

const props = withDefaults(defineProps<{
  kind?: 'date' | 'datetime' | 'time' | 'month'
  /** md = 36px 筛选条档 (内层 OaDateField 挂 h-9); 缺省 sm = 34px 表单档, 存量消费方零漂移 */
  size?: 'sm' | 'md'
}>(), { kind: 'date', size: 'sm' })

const start = defineModel<string>('start', { default: '' })
const end = defineModel<string>('end', { default: '' })

// 四种 kind 的值均为定长 ISO 前序 (YYYY-MM-DD[ HH:mm:ss] / YYYY-MM / HH:mm), 字典序即时间序
const invalid = computed(() => !!start.value && !!end.value && start.value > end.value)
</script>

<template>
  <div class="flex flex-col gap-1">
    <div class="flex items-center gap-2">
      <OaDateField
        v-model="start"
        :kind="props.kind"
        :class="props.size === 'md' ? 'h-9' : ''"
        class="min-w-0 flex-1"
      />
      <span
        class="shrink-0 text-[12.5px]"
        :class="invalid ? 'text-down' : 'text-ink-3'"
      >至</span>
      <OaDateField
        v-model="end"
        :kind="props.kind"
        :class="props.size === 'md' ? 'h-9' : ''"
        class="min-w-0 flex-1"
      />
    </div>
    <div
      v-if="invalid"
      class="text-[11.5px] text-down"
    >
      起始不能晚于结束
    </div>
  </div>
</template>
