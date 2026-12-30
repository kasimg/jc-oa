<script setup lang="ts">
// 供应商能力标签页签 (2026-10-14 自 views/supplier/index.vue 抽出, A4 巨页拆分):
// 派生区/申请区/最终三区 (F21); 派生口径与列表页 tooltip 同源 projects.ts。
import { computed } from 'vue'
import { derivedCapTags, supplierTagProjects } from '@/data/projects'
import { capTags } from '@/biz/supplier'
import type { Supplier } from '@/data/suppliers'

const props = defineProps<{ id: string, rec: Supplier }>()
const id = props.id

const tagProjects = computed(() => supplierTagProjects(id))
const tagDerived = computed(() => derivedCapTags(id))
/** 申请区 = 主档 tags（供应商申请、商务审核通过后写进来的那一份） */
const tagApplied = computed(() => props.rec.tags)
/** 「派生」那一枚集合：申请区给重复项注「（已由项目派生）」、最终区给它换底色 —— 两处同一份判据 */
const tagDerivedSet = computed(() => new Set(tagDerived.value))
/** 最终区 = 派生 ∪ 申请，与列表页「能力标签」列同一份算法 (biz/supplier capTags) */
const tagFinal = computed(() => capTags(tagDerived.value, tagApplied.value))
</script>

<template>
  <div
    class="mt-4 space-y-4"
  >
    <div class="card px-[18px] py-4">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="text-[15px] font-bold">
          派生区 · 项目标签并集
        </div>
        <span class="badge plain shrink-0">只读 · 系统自动计算</span>
      </div>
      <div class="mt-3 flex flex-wrap gap-2">
        <span
          v-for="t in tagDerived"
          :key="t"
          class="tag-chip derived"
        >{{ t }}</span>
        <span
          v-if="!tagDerived.length"
          class="text-[12.5px] text-ink-3"
        >该供应商参与的项目都还没有打标签</span>
      </div>
      <div
        v-if="tagProjects.length"
        class="mt-3 text-[12.5px] leading-[1.8] text-ink-3"
      >
        来源项目：
        <template
          v-for="(p, i) in tagProjects"
          :key="p.id"
        >
          <RouterLink
            :to="`/project/${p.id}`"
            class="text-accent hover:underline"
          >
            {{ p.name }}
          </RouterLink>
          <span>{{ p.tags.length ? `（${p.tags.join('、')}）` : '（无标签）' }}</span>
          <span v-if="i < tagProjects.length - 1">、</span>
        </template>
      </div>
    </div>

    <div class="card px-[18px] py-4">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="text-[15px] font-bold">
          申请区 · 供应商申请标签
        </div>
        <span class="badge warn plain shrink-0">审核制</span>
      </div>
      <div class="mt-3 flex flex-wrap gap-2">
        <span
          v-for="t in tagApplied"
          :key="t"
          class="tag-chip"
        >{{ t }}<span
          v-if="tagDerivedSet.has(t)"
          class="text-[11px] text-ink-3"
        >（已由项目派生）</span></span>
        <span
          v-if="!tagApplied.length"
          class="text-[12.5px] text-ink-3"
        >还没有申请通过的标签</span>
      </div>
    </div>

    <div class="card px-[18px] py-4">
      <div class="text-[15px] font-bold">
        最终能力标签
      </div>
      <div class="mt-3 flex flex-wrap gap-2">
        <span
          v-for="t in tagFinal"
          :key="t"
          class="tag-chip"
          :class="{ derived: tagDerivedSet.has(t) }"
        >{{ t }}</span>
        <span
          v-if="!tagFinal.length"
          class="text-[12.5px] text-ink-3"
        >暂无</span>
      </div>
    </div>
  </div>
</template>
