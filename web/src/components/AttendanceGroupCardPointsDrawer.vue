<script setup lang="ts">
// 考勤组适用打卡点抽屉 (V298) — 照 AttendanceSpecialDayDrawer 行抽屉先例 (props group + open model + watch 重置)。
// 勾选本组适用打卡点, 经窄接口 group/card-points 只改点集 (saveAttendanceGroupCardPoints, 复用 group.edit 权限);
// 全不选 = 跟随全局全部打卡点。所选点下的 WiFi 同步生效 (后端 cardWifisOf 过滤)。ref 态照特殊日期抽屉。
import { ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { CARD_POINT_OPTIONS, fetchCardPointOptions } from '@/data/attendanceconfig'
import { saveAttendanceGroupCardPoints, type AttendanceGroupRow } from '@/data/attendance'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 目标组 (列表「打卡点」传入); null = 未选中 */
  group?: AttendanceGroupRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const selected = ref<string[]>([])
const busy = ref(false)
const loading = ref(false)
const { isDirty } = useFormDirty(() => ({ selected: selected.value }), open)

watch(() => [open.value, props.group?.id] as const, ([isOpen]) => {
  if (!isOpen) return
  selected.value = [...(props.group?.cardPointIds ?? [])]
  loading.value = true
  void fetchCardPointOptions().finally(() => { loading.value = false })
}, { immediate: true })

function toggle(id: string): void {
  const i = selected.value.indexOf(id)
  if (i >= 0) selected.value.splice(i, 1)
  else selected.value.push(id)
}

async function save(): Promise<void> {
  const group = props.group
  if (!group || busy.value) return
  busy.value = true
  if (await submitWithToast(() => saveAttendanceGroupCardPoints(group, selected.value), '打卡点已保存')) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="`打卡点 · ${group?.name ?? ''}`"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <OaFormField
        label="适用打卡点"
        hint="勾选本组适用打卡点；全不选 = 跟随全局全部打卡点。所选点下的 WiFi 同步生效。"
      >
        <div class="space-y-2">
          <p
            v-if="loading"
            class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
          >
            加载中…
          </p>
          <p
            v-else-if="!CARD_POINT_OPTIONS.length"
            class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
          >
            暂无打卡点台账
          </p>
          <label
            v-for="p in CARD_POINT_OPTIONS"
            :key="p.id"
            class="flex cursor-pointer items-center gap-2.5 rounded-[10px] border border-line-2 px-3 py-2"
          >
            <input
              type="checkbox"
              class="h-4 w-4 accent-accent"
              :checked="selected.includes(p.id)"
              @change="toggle(p.id)"
            >
            <span class="min-w-0 flex-1">
              <span class="block text-[13px] font-semibold text-ink">{{ p.name }}</span>
              <span class="block text-[11.5px] text-ink-3">{{ p.addressName }} · {{ p.cardRangeM }} 米</span>
            </span>
          </label>
        </div>
      </OaFormField>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
        <button
          class="btn primary"
          :disabled="busy || loading"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>