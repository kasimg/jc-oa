<script setup lang="ts">
// 岗位合并弹窗 — 源岗位 = 当前行, 目标岗位从全量岗位下拉选。
// 语义与部门合并相反: 源岗位对外物理消失 (逻辑删), 源岗位在职员工改挂目标岗位;
// 源/目标相同 (ORG-1083) 与后端其余拒因原句经 submitWithToast 上屏。
import { computed, ref, watch } from 'vue'
import { Merge, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  loadOrgPositionOptions, mergePositions, ORG_POSITION_OPTIONS, POSITION_STATUSES,
  positionStatusText, type OrgPositionOptionRow, type OrgPositionRow,
} from '@/data/org'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 源岗位行 (当前列表行); null = 未选 */
  srcRow?: OrgPositionRow | null
}>()
const emit = defineEmits<{ merged: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const loading = ref(false)
const loadError = ref('')
const choices = ref<OrgPositionOptionRow[]>([])
const destId = ref('')
const { isDirty } = useFormDirty(() => ({ destId: destId.value }), open)
const choicesSeq = reqSeq()

const destOptions = computed(() => choices.value.filter((r) => r.id !== props.srcRow?.id))

// 目标岗位换装 OaSelect (2026-11-05 全仓统一刀): 空 option 非 disabled = 空值槽, 词面随 loading
// 翻「候选加载中…」照原; 停用岗标注「 · 停用」词面照搬, :disabled="loading" 透传
const destSelectOpts = computed(() => [
  { v: '', t: loading.value ? '候选加载中…' : '请选择目标岗位' },
  ...destOptions.value.map((o) => ({
    v: o.id,
    t: `${o.name}${o.jobTitleNumber ? `（${o.jobTitleNumber}）` : ''}${o.status === POSITION_STATUSES.disabled ? ' · 停用' : ''}`,
  })),
])

async function reloadChoices(): Promise<void> {
  const my = choicesSeq.next()
  loading.value = true
  loadError.value = ''
  try {
    await loadOrgPositionOptions()
    if (!choicesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中源岗位
    choices.value = ORG_POSITION_OPTIONS
  } catch (e) {
    if (!choicesSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    loadError.value = e instanceof Error ? e.message : '读取岗位候选失败'
  }
  if (choicesSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
}

watch([open, () => props.srcRow?.id], ([isOpen]) => {
  if (isOpen) {
    destId.value = ''
    void reloadChoices()
  }
})

async function save(): Promise<void> {
  const src = props.srcRow
  if (!src || busy.value) return
  busy.value = true
  if (await submitWithToast(() => mergePositions(src.id, destId.value), `岗位「${src.name}」已并入目标岗位`)) {
    emit('merged')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    title="合并岗位"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-4">
      <div class="rounded-[10px] border border-warn/30 bg-warn-soft px-3.5 py-3 text-[12.5px] leading-[1.8] text-ink-2">
        源岗位「{{ srcRow?.name || '—' }}」合并后<strong class="text-down">将被删除</strong>，仅其在职员工改挂目标岗位；此操作不可撤销。
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">源岗位</label>
        <input
          class="inp h-9 w-full text-[13px]"
          :value="srcRow ? `${srcRow.name}（${srcRow.jobTitleNumber || '无编号'} · ${positionStatusText(srcRow.status)}）` : '—'"
          disabled
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">目标岗位<span class="text-down">*</span></label>
        <OaSelect
          v-model="destId"
          class="w-full"
          size="md"
          :disabled="loading"
          :options="destSelectOpts"
        />
        <p
          v-if="loadError"
          class="mt-1 text-[11.5px] text-down"
        >
          候选加载失败：{{ loadError }}
        </p>
      </div>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn danger"
          :disabled="busy || !destId"
          @click="save"
        >
          <Merge class="h-3.5 w-3.5" /> {{ busy ? '合并中…' : '确认合并' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
