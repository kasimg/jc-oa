<script setup lang="ts">
// 部门合并弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 目标部门用 GET /department/select-search 的平铺行 (带 fullName 全路径), 排除源部门及其整支后代;
// 语义照后端: 只迁源部门在职员工到目标部门, 源部门保留启用, 不删不停用、无合并留痕。
import { computed, ref, watch } from 'vue'
import { Merge, X } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  deptSubtreeIds, findDept, mergeDepartments, searchDepartments, type DeptSelectRow, type OrgDeptNode,
} from '@/data/org'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 合并源部门; null = 弹窗未就绪 */
  source?: OrgDeptNode | null
}>()
const emit = defineEmits<{ merged: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const loading = ref(false)
const loadError = ref('')
const rows = ref<DeptSelectRow[]>([])
const keyword = ref('')
const targetId = ref('')
const reloadSeq = reqSeq()
const { isDirty } = useFormDirty(() => ({ targetId: targetId.value }), open)

/** 源部门及其整支后代不可作目标 (迁到下级没有业务意义) */
const excluded = computed<Set<string>>(() => {
  const src = props.source
  if (!src) return new Set()
  const node = findDept(src.id)
  return node ? deptSubtreeIds(node) : new Set([src.id])
})

const options = computed<DeptSelectRow[]>(() => {
  const kw = keyword.value.trim()
  return rows.value.filter((r) => !excluded.value.has(r.id) && (!kw || r.fullName.includes(kw)))
})

const target = computed<DeptSelectRow | null>(() => rows.value.find((r) => r.id === targetId.value) ?? null)

async function reload(): Promise<void> {
  const my = reloadSeq.next()
  loading.value = true
  loadError.value = ''
  try {
    const list = await searchDepartments('')
    if (!reloadSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中源部门
    rows.value = list
  } catch (e) {
    if (!reloadSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    loadError.value = e instanceof Error ? e.message : '读取部门列表失败'
  }
  if (reloadSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
}

watch(open, (isOpen) => {
  if (!isOpen) return
  targetId.value = ''
  keyword.value = ''
  void reload()
})

async function save(): Promise<void> {
  const src = props.source
  if (!src || !targetId.value || busy.value) return
  busy.value = true
  if (await submitWithToast(
    () => mergeDepartments(src.id, targetId.value),
    '部门已合并',
  )) {
    emit('merged')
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
    title="合并部门"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard
      tone="accent"
      body-class="px-3.5 py-2.5 text-[12.5px] leading-[1.7] text-ink-2"
    >
      <div>源部门：<span class="font-semibold text-ink">{{ source?.name || '—' }}</span></div>
    </OaModalCard>
    <OaModalCard title="选择目标部门">
      <div class="space-y-2.5">
        <OaFormField
          label="目标部门"
          required
        >
          <input
            v-model="keyword"
            class="inp h-9 w-full text-[13px]"
            placeholder="按全路径筛选，如 总经办/技术部"
          >
        </OaFormField>
        <div
          v-if="loadError"
          class="rounded-[10px] border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
          role="alert"
        >
          部门列表加载失败：{{ loadError }}
        </div>
        <div class="rounded-[10px] border border-line-2">
          <p
            v-if="loading"
            class="px-4 py-6 text-center text-[12.5px] text-ink-3"
          >
            加载中…
          </p>
          <p
            v-else-if="!options.length"
            class="px-4 py-6 text-center text-[12.5px] text-ink-3"
          >
            没有可选的目标部门（源部门及其下级已排除）
          </p>
          <label
            v-for="opt in options"
            :key="opt.id"
            class="flex cursor-pointer items-start gap-2.5 border-b border-line/60 px-3.5 py-2.5 text-[12.5px] last:border-0 hover:bg-accent-soft"
          >
            <input
              v-model="targetId"
              class="mt-0.5 h-4 w-4 accent-accent"
              type="radio"
              :value="opt.id"
            >
            <span class="min-w-0">
              <span class="block truncate font-semibold text-ink">{{ opt.name }}</span>
              <span class="block truncate text-[11.5px] text-ink-3">{{ opt.fullName }} · {{ opt.categoryName || '未设类型' }}</span>
            </span>
          </label>
        </div>
      </div>
    </OaModalCard>
    <Banner tone="warn">
      <template v-if="target">
        确认后，源部门的在职员工会迁入「{{ target.fullName }}」，源部门保留。
      </template>
      <template v-else>
        请选择一个目标部门后再确认；合并后员工归属立即生效。
      </template>
    </Banner>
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
          :disabled="busy || !source || !targetId"
          @click="save"
        >
          <Merge class="h-3.5 w-3.5" /> {{ busy ? '合并中…' : '确认合并' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
