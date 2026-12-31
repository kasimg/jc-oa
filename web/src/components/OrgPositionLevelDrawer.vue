<script setup lang="ts">
// 岗位职级范围抽屉 — POST /api/org/position/level-range (三键必须是数组)
// 默认 / 最高 / 最低三组多选; 后端岗位侧为单值列, 按数组顺序取首元素落库并在响应回显,
// 因此这里保留多选形态 (与接口形状对齐) 但提示「每档只保存第一个勾选」。
// 响应 relatedCount > 0 时弹「N 名员工将自动变更」提示 (原站 related_count 口径)。
import { computed, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  ORG_JOB_LEVELS, savePositionLevelRange, type OrgPositionRow,
} from '@/data/org'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 当前岗位行; null = 未选 */
  row?: OrgPositionRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const defaultIds = ref<string[]>([])
const topIds = ref<string[]>([])
const floorIds = ref<string[]>([])
const relatedCount = ref(0)
const noticeOpen = ref(false)
const { isDirty } = useFormDirty(() => ({
  defaultIds: [...defaultIds.value],
  topIds: [...topIds.value],
  floorIds: [...floorIds.value],
}), open)

const levelName = (id: string): string => ORG_JOB_LEVELS.find((r) => r.id === id)?.name ?? id
const selectedSummary = computed(() => {
  const fmt = (ids: string[]): string => ids.map(levelName).join('、') || '未设'
  return { default: fmt(defaultIds.value), top: fmt(topIds.value), floor: fmt(floorIds.value) }
})

watch([open, () => props.row?.id], ([isOpen]) => {
  if (!isOpen) return
  const row = props.row
  defaultIds.value = row?.defaultJobLevelId ? [row.defaultJobLevelId] : []
  topIds.value = row?.jobLevelTopId ? [row.jobLevelTopId] : []
  floorIds.value = row?.jobLevelFloorId ? [row.jobLevelFloorId] : []
  relatedCount.value = 0
  noticeOpen.value = false
})

function toggle(list: string[], id: string, checked: boolean): string[] {
  return checked ? [...new Set([...list, id])] : list.filter((x) => x !== id)
}

async function save(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  busy.value = true
  const payload = {
    id: row.id,
    defaultJobLevelId: [...defaultIds.value],
    jobLevelTopId: [...topIds.value],
    jobLevelFloorId: [...floorIds.value],
  }
  if (await submitWithToast(async () => {
    const result = await savePositionLevelRange(payload)
    relatedCount.value = result.relatedCount
  }, '职级范围已保存')) {
    emit('saved')
    if (relatedCount.value > 0) {
      // 二次提示留在抽屉上, 点「知道了」再关
      noticeOpen.value = true
    } else {
      open.value = false
    }
  }
  busy.value = false
}

function acknowledge(): void {
  noticeOpen.value = false
  open.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="hr"
    title="职级范围"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard
      tone="accent"
      body-class="px-3.5 py-2.5 text-[12.5px] leading-[1.8] text-ink-2"
    >
      <div>已挂职级 · 默认：<span class="font-semibold text-ink">{{ selectedSummary.default }}</span></div>
      <div>已挂职级 · 最高：<span class="font-semibold text-ink">{{ selectedSummary.top }}</span></div>
      <div>已挂职级 · 最低：<span class="font-semibold text-ink">{{ selectedSummary.floor }}</span></div>
    </OaModalCard>

    <OaModalCard title="选择职级">
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <div>
          <div class="mb-1.5 flex items-center justify-between">
            <span class="text-[12.5px] font-semibold text-ink">默认职级</span>
            <span class="text-[11.5px] text-ink-3">{{ defaultIds.length }} 选</span>
          </div>
          <div class="rounded-[10px] border border-line-2">
            <label
              v-for="lv in ORG_JOB_LEVELS"
              :key="`d-${lv.id}`"
              class="flex cursor-pointer items-center gap-2 border-b border-line/60 px-3 py-2 text-[12.5px] text-ink-2 last:border-0 hover:bg-panel-2"
            >
              <input
                type="checkbox"
                class="h-4 w-4 accent-accent"
                :checked="defaultIds.includes(lv.id)"
                @change="defaultIds = toggle(defaultIds, lv.id, ($event.target as HTMLInputElement).checked)"
              >
              <span class="min-w-0 flex-1 truncate">{{ lv.name }}</span>
            </label>
          </div>
        </div>
        <div>
          <div class="mb-1.5 flex items-center justify-between">
            <span class="text-[12.5px] font-semibold text-ink">最高职级</span>
            <span class="text-[11.5px] text-ink-3">{{ topIds.length }} 选</span>
          </div>
          <div class="rounded-[10px] border border-line-2">
            <label
              v-for="lv in ORG_JOB_LEVELS"
              :key="`t-${lv.id}`"
              class="flex cursor-pointer items-center gap-2 border-b border-line/60 px-3 py-2 text-[12.5px] text-ink-2 last:border-0 hover:bg-panel-2"
            >
              <input
                type="checkbox"
                class="h-4 w-4 accent-accent"
                :checked="topIds.includes(lv.id)"
                @change="topIds = toggle(topIds, lv.id, ($event.target as HTMLInputElement).checked)"
              >
              <span class="min-w-0 flex-1 truncate">{{ lv.name }}</span>
            </label>
          </div>
        </div>
        <div>
          <div class="mb-1.5 flex items-center justify-between">
            <span class="text-[12.5px] font-semibold text-ink">最低职级</span>
            <span class="text-[11.5px] text-ink-3">{{ floorIds.length }} 选</span>
          </div>
          <div class="rounded-[10px] border border-line-2">
            <label
              v-for="lv in ORG_JOB_LEVELS"
              :key="`f-${lv.id}`"
              class="flex cursor-pointer items-center gap-2 border-b border-line/60 px-3 py-2 text-[12.5px] text-ink-2 last:border-0 hover:bg-panel-2"
            >
              <input
                type="checkbox"
                class="h-4 w-4 accent-accent"
                :checked="floorIds.includes(lv.id)"
                @change="floorIds = toggle(floorIds, lv.id, ($event.target as HTMLInputElement).checked)"
              >
              <span class="min-w-0 flex-1 truncate">{{ lv.name }}</span>
            </label>
          </div>
        </div>
      </div>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>

    <ConfirmBox
      v-if="noticeOpen"
      title="职级范围已保存"
      :consequence="`该岗位有 ${relatedCount} 名员工，职级范围变更后这 ${relatedCount} 名员工的职级将自动变更。`"
      ok-text="知道了"
      cancel-text=""
      ok-variant="primary"
      @close="acknowledge"
      @ok="acknowledge"
    />
  </Drawer>
</template>
