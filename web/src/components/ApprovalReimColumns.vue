<script setup lang="ts">
// 报销明细固化五列只读展示 (V252): 列配置不可编辑, 只读亮出内置五列名 + 事实说明。
// 五列单源 = REIM_LINES_CHILDREN (镜像后端 PRESET_REIM_LINES); 名 = 配置名 || 子控件默认名
// (附件那条 name 空串走 ctrlDefaultName 兜底)。抽件理由: 画布已贴 800 行巨文件线。
import { computed } from 'vue'
import { ctrlDefaultName, REIM_LINES_CHILDREN } from '@/data/approval'

const names = computed(() => REIM_LINES_CHILDREN.map((c) => c.name || ctrlDefaultName(c.t)))
</script>

<template>
  <label class="mb-1.5 mt-2.5 block text-[11.5px] font-semibold text-ink-2">子控件（列）</label>
  <p
    v-for="n in names"
    :key="n"
    class="text-[11.5px] text-ink-3"
  >
    {{ n }}
  </p>
  <p
    class="mt-1.5 text-[11.5px] text-ink-3"
  >
    已固化为报销五列，不可编辑
  </p>
</template>
