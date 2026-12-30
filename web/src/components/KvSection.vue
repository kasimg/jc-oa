<script lang="ts">
/**
 * 信息卡分节子件 (KvGrid V2 的子件, 也可单独用于内容签/抽屉的信息段)。
 * KvItem 与 KvGrid 的 KvRow 字段完全同形, 两处复用时零转换。
 */
export interface KvItem {
  k: string
  v: string
  /** 值的次行灰字补充（地址/电话等纯文本, 结算单详情抽屉先例） */
  hint?: string
  /** 显式占两格; 缺省按值长 >24 字自动判 (KvGrid 同一函数) */
  wide?: boolean
  /** 具名插槽名: 父组件提供该插槽时, 值区渲染插槽内容 */
  slot?: string
}

/** 占两格判据单源 (>24 字, SRC KvList 口径): KvGrid 旧形态与本节共用, 别各写一份 */
export function kvIsWide(r: KvItem): boolean {
  return r.wide === true || r.v.length > 24
}
</script>

<script setup lang="ts">
// 节标题可选: 无 title = 裸 kv 网格 (单节兼容旧形态)
defineProps<{
  title?: string
  items: KvItem[]
}>()

// 模板作用域只认 script setup 绑定: 模块脚本的导出转一手
const isWide = kvIsWide
</script>

<template>
  <div>
    <div
      v-if="title"
      class="mb-2 text-[12px] font-bold text-ink-3"
    >
      {{ title }}
    </div>
    <div class="kv">
      <div
        v-for="item in items"
        :key="item.k"
        class="kv-item"
        :class="{ wide: isWide(item) }"
      >
        <div class="kv-k">
          {{ item.k }}
        </div>
        <div class="kv-v">
          <slot
            v-if="item.slot"
            :name="item.slot"
          />
          <template v-else>
            {{ item.v }}
          </template>
          <div
            v-if="item.hint"
            class="mt-[3px] text-[11.5px] font-normal leading-[1.6] text-ink-3"
          >
            {{ item.hint }}
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
