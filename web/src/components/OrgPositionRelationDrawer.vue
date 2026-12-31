<script setup lang="ts">
// 岗位汇报关系抽屉 — GET/POST /api/org/position/relation
// 关系存边表: 从子岗设父或从父岗设子都会在另一侧回填 (后端双向维护), 成环 ORG-1085 原句上屏。
// 本层只编辑「直属上级 (单选)」与「直属下级 (多选)」, 保存时按全量数组提交。
import { computed, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  loadOrgPositionOptions, ORG_POSITION_OPTIONS, ORG_POSITION_RELATION, loadPositionRelation,
  savePositionRelation, type OrgPositionOptionRow, type OrgPositionRow,
} from '@/data/org'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 当前岗位行; null = 未选 */
  row?: OrgPositionRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const loading = ref(false)
const loadError = ref('')
const choices = ref<OrgPositionOptionRow[]>([])
const parentId = ref('')
const childIds = ref<string[]>([])
const reloadSeq = reqSeq()
const { isDirty, refill } = useFormDirty(() => ({
  parentId: parentId.value,
  childIds: [...childIds.value],
}), open)

const selfId = computed(() => props.row?.id ?? '')
const others = computed(() => choices.value.filter((r) => r.id !== selfId.value))
/** 上级候选排除已选下级 (直接成环的显性拦截; 间接环仍由后端拓扑检测兜底) */
const parentOptions = computed(() => others.value.filter((r) => !childIds.value.includes(r.id)))
/** 下级候选排除当前上级 (同上) */
const childOptions = computed(() => others.value.filter((r) => r.id !== parentId.value))

// 直属上级换装 OaSelect (2026-11-05 全仓统一刀): 空 option 非 disabled = 空值槽, 词面
// 「（无上级）」照原 (保存时 parentId 空 = 不挂上级, 判据不动)
const parentSelectOpts = computed(() => [
  { v: '', t: '（无上级）' },
  ...parentOptions.value.map((o) => ({ v: o.id, t: `${o.name}${o.jobTitleNumber ? `（${o.jobTitleNumber}）` : ''}` })),
])

async function reload(): Promise<void> {
  const id = selfId.value
  if (!id) return
  const my = reloadSeq.next()
  loading.value = true
  loadError.value = ''
  try {
    await loadOrgPositionOptions()
    if (!reloadSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中岗位
    choices.value = ORG_POSITION_OPTIONS
    await loadPositionRelation(id)
    if (!reloadSeq.isLatest(my)) return // 竞态守卫: 关系晚到同判 (每段写前判)
    refill(() => {
      parentId.value = ORG_POSITION_RELATION.parentJobTitle[0]?.id ?? ''
      childIds.value = ORG_POSITION_RELATION.childrenJobTitle.map((r) => r.id)
    })
  } catch (e) {
    if (!reloadSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    loadError.value = e instanceof Error ? e.message : '读取汇报关系失败'
  }
  if (reloadSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
}

watch([open, selfId], ([isOpen]) => {
  if (isOpen) void reload()
})

function toggleChild(id: string, checked: boolean): void {
  childIds.value = checked
    ? [...new Set([...childIds.value, id])]
    : childIds.value.filter((x) => x !== id)
}

async function save(): Promise<void> {
  const id = selfId.value
  if (!id || busy.value) return
  busy.value = true
  const payload = {
    id,
    parentIds: parentId.value ? [parentId.value] : [],
    childrenIds: [...childIds.value],
  }
  if (await submitWithToast(() => savePositionRelation(payload), '汇报关系已保存')) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="hr"
    title="汇报关系"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="space-y-2.5">
      <div
        v-if="loadError"
        class="rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] text-down"
        role="alert"
      >
        汇报关系加载失败：{{ loadError }}
        <button
          class="btn xs ml-2"
          type="button"
          @click="reload"
        >
          重试
        </button>
      </div>
      <div
        v-else-if="loading"
        class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
      >
        加载中…
      </div>
      <template v-else>
        <OaModalCard tone="accent">
          <div class="text-[12.5px] leading-[1.8] text-ink-2">
            <div>
              当前上级：<span class="font-semibold text-ink">{{ ORG_POSITION_RELATION.parentJobTitle.map((r) => r.name).join('、') || '无' }}</span>
            </div>
            <div>
              当前下级：<span class="font-semibold text-ink">{{ ORG_POSITION_RELATION.childrenJobTitle.map((r) => r.name).join('、') || '无' }}</span>
            </div>
          </div>
        </OaModalCard>

        <OaModalCard
          title="维护汇报关系"
          :palette-index="0"
        >
          <div class="space-y-4">
            <OaFormField label="直属上级">
              <OaSelect
                v-model="parentId"
                class="w-full"
                size="md"
                :options="parentSelectOpts"
              />
            </OaFormField>
            <div>
              <div class="mb-1.5 flex items-center justify-between">
                <label class="block text-[12.5px] font-semibold text-ink">直属下级</label>
                <span class="text-[11.5px] text-ink-3">已选 {{ childIds.length }} 个</span>
              </div>
              <div class="rounded-[10px] border border-line">
                <label
                  v-for="opt in childOptions"
                  :key="opt.id"
                  class="flex cursor-pointer items-center gap-2.5 border-b border-line/60 px-3.5 py-2 text-[12.5px] text-ink-2 last:border-0 hover:bg-panel-2"
                >
                  <input
                    type="checkbox"
                    class="h-4 w-4 accent-accent"
                    :checked="childIds.includes(opt.id)"
                    @change="toggleChild(opt.id, ($event.target as HTMLInputElement).checked)"
                  >
                  <span class="min-w-0 flex-1 truncate">{{ opt.name }}</span>
                  <span class="text-[11.5px] text-ink-3">{{ opt.jobTitleNumber || '—' }}</span>
                </label>
                <p
                  v-if="!childOptions.length"
                  class="px-4 py-6 text-center text-[12.5px] text-ink-3"
                >
                  没有可选的下级岗位
                </p>
              </div>
            </div>
          </div>
        </OaModalCard>
      </template>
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
          class="btn primary"
          :disabled="busy || loading || !!loadError"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
