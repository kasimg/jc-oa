<script setup lang="ts">
// 入职登记表字段配置抽屉 — 只读分块展示 (GET /api/personnel/entry-sign/fields)
// 数据层已归一化; 本抽屉只渲染, 不发写请求 (字段配置对齐原站 field_list, 一期不做在线编辑)。
import { computed } from 'vue'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import { ENTRY_SIGN_BLOCKS } from '@/data/personnelIntent'

const open = defineModel<boolean>('open', { default: false })

const fieldCount = computed(() => ENTRY_SIGN_BLOCKS.reduce((n, b) => n + b.items.length, 0))
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="hr"
    title="入职登记表字段"
    @close="open = false"
  >
    <template #subtitle>
      共 {{ ENTRY_SIGN_BLOCKS.length }} 段 {{ fieldCount }} 个字段。
    </template>
    <p
      v-if="!ENTRY_SIGN_BLOCKS.length"
      class="mt-4 rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
    >
      字段配置尚未取到。
    </p>
    <div
      v-else
      class="mt-4 space-y-4"
    >
      <section
        v-for="block in ENTRY_SIGN_BLOCKS"
        :key="block.sort"
        class="rounded-[10px] border border-line p-3"
      >
        <div class="mb-2 flex items-center gap-2">
          <span class="text-[13px] font-semibold text-ink">{{ block.title || `第 ${block.sort} 段` }}</span>
          <span
            v-if="block.multiple"
            class="badge warn"
          >可多行</span>
          <span class="text-[11.5px] text-ink-3">{{ block.items.length }} 个字段</span>
        </div>
        <div class="grid grid-cols-2 gap-x-3 gap-y-1.5 md:grid-cols-3">
          <div
            v-for="item in block.items"
            :key="item.fieldKey"
            class="flex items-center gap-1.5 text-[12.5px] text-ink-2"
          >
            <span>{{ item.title }}</span>
            <span
              v-if="item.required"
              class="text-down"
            >*</span>
            <span class="text-[11px] text-ink-3">{{ item.fieldKey }}</span>
          </div>
        </div>
      </section>
    </div>
    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
