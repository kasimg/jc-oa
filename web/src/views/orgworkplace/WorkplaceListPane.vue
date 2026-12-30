<script setup lang="ts">
// 工作地点列表签 (表头合并排序筛选, ADR 0018 / Ticket 09)
import { computed, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { ORG_WORK_PLACES, type OrgWorkPlaceRow } from '@/data/org'

const emit = defineEmits<{ act: [row: OrgWorkPlaceRow, key: string] }>()

function placeIdOf(r: OrgWorkPlaceRow): string {
  return r.id
}

function provinceCityText(r: OrgWorkPlaceRow): string {
  return `${r.provinceName}${r.cityName ? ` / ${r.cityName}` : ''}` || '—'
}

const keyword = shallowRef('')
const searchedPlaces = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return ORG_WORK_PLACES
  return ORG_WORK_PLACES.filter((r) =>
    [r.name, provinceCityText(r), r.address].some((v) => v.toLowerCase().includes(kw)))
})

const placeCols: OaCol<OrgWorkPlaceRow>[] = [
  { key: 'name', title: '名称', strong: true, filterType: 'text' },
  { key: 'provinceName', title: '省市', filterType: 'enum', text: provinceCityText },
  { key: 'address', title: '详细地址', filterType: 'text', tdClass: 'max-w-[300px] truncate' },
  { key: 'sort', title: '排序', num: true, filterType: 'num' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]
const placePage = shallowRef(1)
const placeSize = shallowRef(20)
</script>

<template>
  <ListPane
    v-model:page="placePage"
    v-model:page-size="placeSize"
    v-model:search="keyword"
    header-filter
    search-enabled
    search-placeholder="搜索名称 / 省市 / 地址…"
    :cols="placeCols"
    :rows="searchedPlaces"
    :row-key="placeIdOf"
    empty-text="还没有工作地点"
    @act="(r: OrgWorkPlaceRow, k: string) => emit('act', r, k)"
  />
</template>