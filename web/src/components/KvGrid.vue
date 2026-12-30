<script lang="ts">
import type { KvItem } from '@/components/KvSection.vue'

/**
 * 键值摘要网格（必填与展示统一 · 定案 8）——全站「label:值」详情区的真公用底座。
 * 直接消费全局 .kv 类（assets/main.css：标签在上/灰底网格/auto-fill 响应式），组件内零 CSS；
 * <p>钦定样板 (仓根模板映射表引用): 详情「键值」区唯一底座照此，别再手写 .kv 网格。</p>
 * 长值占两格沿结算弹窗同判据（>24 字，SRC KvList 口径），也可按行显式 wide。
 * 特殊值（项目标签 chips 等非纯文本）走具名插槽兜底：行上 slot 名命中父组件同名插槽时，
 * 该格值区整格换插槽内容，未命中回落文本 v。
 *
 * 样式统一 刀1 · V2 分节定稿: 概览签/树签右栏的信息卡吃 sections ——
 * `sections: [{ title?, items }]` 逐节渲染 KvSection(节标题可选 + panel-2 网格);
 * 单节无 title 等价旧形态。旧 `rows` 契约原样保留（存量 4 处零改动）。
 */
export type KvRow = KvItem

/** V2 分节: 每节字段 ≤6, 超出再分节; title 缺省 = 单节无标题 (旧形态兼容) */
export interface KvSectionData {
  title?: string
  items: KvRow[]
}
</script>

<script setup lang="ts">
import KvSection from '@/components/KvSection.vue'
import { kvIsWide } from '@/components/KvSection.vue'

const props = defineProps<{
  /** 旧形态 (单节无标题) */
  rows?: KvRow[]
  /** V2 分节形态; 给了 sections 即忽略 rows */
  sections?: KvSectionData[]
}>()

const isWide = kvIsWide
</script>

<template>
  <div
    v-if="props.sections"
    class="grid gap-3.5"
  >
    <KvSection
      v-for="(s, i) in props.sections"
      :key="s.title ?? i"
      :title="s.title"
      :items="s.items"
    />
  </div>
  <div
    v-else
    class="kv"
  >
    <div
      v-for="row in props.rows ?? []"
      :key="row.k"
      class="kv-item"
      :class="{ wide: isWide(row) }"
    >
      <div class="kv-k">
        {{ row.k }}
      </div>
      <div class="kv-v">
        <slot
          v-if="row.slot"
          :name="row.slot"
        />
        <template v-else>
          {{ row.v }}
        </template>
      </div>
    </div>
  </div>
</template>
