<script setup lang="ts">
// 结算记录「待你处理」横幅 (2026-12-14 按发起人隔离刀, 自 SettleRecordPanel 抽出以守 800 行线):
// 只列有动作的单 (pending 全部 + 我发起的草稿/已回退, 单号去重由面板算), 单号可点开明细 (跨桶也查得到)。
// 默认收起仅展示前 3 个单号 +「等共 N <unit>」，超过 3 项才显示右挂「展开全部 / 收起」按钮。
import { computed, ref, watch } from 'vue'
import Banner from '@/components/Banner.vue'
import type { SettleApply } from '@/data/settles'

const COLLAPSE_LIMIT = 3

const props = withDefaults(defineProps<{
  rows: SettleApply[]
  unit?: '张' | '条'
}>(), { unit: '张' })
const emit = defineEmits<{ open: [id: string] }>()

const expanded = ref(false)
const overflow = computed(() => props.rows.length > COLLAPSE_LIMIT)
const shownRows = computed(() => (overflow.value && !expanded.value ? props.rows.slice(0, COLLAPSE_LIMIT) : props.rows))

watch(overflow, (isOver) => {
  if (!isOver) expanded.value = false
})
</script>

<template>
  <Banner
    v-if="rows.length"
    tone="warn"
  >
    有 <b>{{ rows.length }}</b> {{ unit }}结算申请等待你处理：
    <template
      v-for="(a, i) in shownRows"
      :key="a.id"
    >
      <button
        type="button"
        class="whitespace-nowrap font-semibold text-accent hover:underline"
        @click="emit('open', a.id)"
      >
        {{ a.id }}
      </button>
      <span v-if="i < shownRows.length - 1">、</span>
    </template>
    <span v-if="overflow && !expanded"> 等共 {{ rows.length }} {{ unit }}</span>
    <template
      v-if="overflow"
      #actions
    >
      <button
        type="button"
        class="btn xs whitespace-nowrap"
        @click="expanded = !expanded"
      >
        {{ expanded ? '收起' : '展开全部' }}
      </button>
    </template>
  </Banner>
</template>
