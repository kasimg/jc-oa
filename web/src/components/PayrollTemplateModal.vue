<script setup lang="ts">
// 计薪模板新增/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 模板 = 工资项目的有序列集合 (第二刀建月度表时快照进表头)。编辑先拉详情回填现列顺序 (列表行也带 itemIds,
// 详情再拉一次防列表态过期; SAL-1011 查无原句 toast)。
// 候选区 (2026-11-14 批量能力刀): 「+ 项目名」按钮阵 → 带搜索框 + 类别筛选的勾选列表。候选 = 启用中的
// 全部项目 (不再是「未选入的」—— 否则取消勾选后项目从候选区消失、勾不回来), 勾选态由 form.itemIds 决定。
// 搜索口径复用 biz/selectSearch 的认字规则 (与全站下拉同一份); 类别筛选经 numOrNull 折 number。
// 勾选口径: 停用项目不进候选 (后端允许快照引用停用项, 已选列里照旧显示); 未知/已删项目由后端 SAL-1013 拦。
// 列顺序 = 保存的 itemIds 顺序, 拖 ⠿ 手柄换序 (拖拽排序刀 2026-11-16, 取代上移/下移按钮)。模板名唯一 (SAL-1012) 以后端原句为准。
import { computed, reactive, ref, watch } from 'vue'
import { GripVertical, Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSearch from '@/components/OaSearch.vue'
import OaSelect from '@/components/OaSelect.vue'
import { matchOption } from '@/biz/selectSearch'
import {
  ITEM_CATEGORY_OPTIONS, SAL_ITEMS, fetchPayrollTemplate, itemCategoryBadge, itemNameById,
  savePayrollTemplate, type PayrollItemRow, type PayrollTemplateRow,
} from '@/data/payroll'
import { payrollItemCategoryOpts } from '@/data/filters/payroll'
import { useDragSort } from '@/composables/useDragSort'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { numOrNull } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 (列表行回传); null = 新增 */
  editRow?: PayrollTemplateRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const form = reactive<{ id: string; name: string; itemIds: string[] }>({ id: '', name: '', itemIds: [] })
const { isDirty, refill } = useFormDirty(form, open)
/** 候选区搜索词 (对项目名认字; 认字规则复用 biz/selectSearch 的 matchOption) */
const q = ref('')
/** 类别筛选 (OaSelect 的 string 值; 空 = 全部; 折 number 一律走 numOrNull, 裸 Number('') 会落 0) */
const category = ref('')

/** 详情二次拉取竞态守卫: 抽屉关掉/换了行之后晚到的响应不覆盖表单 */
const detailSeq = reqSeq()

// 打开即重置 (2026-11-13 薪酬修毛病刀): 先抹回初值再按 editRow 回填; 搜索词与类别筛选一并归位。
// 编辑态详情是异步的 (列表行 itemIds 可能过期, 再拉一次以详情为准), 同步 factory 放不下 ——
// 同步先回填行值, 详情返回后在 reqSeq 守卫下二次覆盖, 失败照旧 toast 后端原句。
useResetOnOpen(open, () => {
  Object.assign(form, { id: '', name: '', itemIds: [] })
  q.value = ''
  category.value = ''
  const row = props.editRow
  if (!row) return
  Object.assign(form, { id: row.id, name: row.name, itemIds: [...row.itemIds] })
  const my = detailSeq.next()
  void fetchPayrollTemplate(row.id).then((detail) => {
    if (!detailSeq.isLatest(my)) return
    refill(() => { Object.assign(form, { itemIds: [...detail.itemIds] }) })
  }, (e: unknown) => {
    if (!detailSeq.isLatest(my)) return
    toast(e instanceof Error && e.message ? e.message : '读取模板详情失败', 'err')
  })
})
// 关窗即作废在途详情响应: 关闭后再打开的 factory 会发新号; 只关不开时晚到响应也不得写回表单
watch(open, (on) => {
  if (!on) detailSeq.next()
})

/** 候选池 = 启用中的全部项目 (停用不进候选、已删不在列表, 与后端引用闸口径一致) ——
 *  不再滤掉已选入的: 勾选态由 form.itemIds 决定, 取消勾选后项目仍留在候选区可再勾回 */
const candidates = computed(() => SAL_ITEMS.filter((i) => i.enabled))

/** 类别徽标词面 (后端 categoryText 为准, 缺省回落枚举单源) */
const categoryLabel = (i: PayrollItemRow): string =>
  i.categoryText || ITEM_CATEGORY_OPTIONS.find((o) => o.code === i.category)?.label || '—'

/** 类别筛选码 (空串 = 全部 → null) */
const categoryCode = computed(() => numOrNull(category.value))

/** 搜索 + 类别叠加后的候选 —— 认字规则复用 biz/selectSearch (与全站下拉同一份: 大小写不敏感、
 *  全角折半角、多词与关系)。这里用它的单项判定 matchOption 而非 filterOptions 外壳: 后者的被搜文本是
 *  `${label} ${value}`, 本选择器只按项目名认字, 不把 id 拼进可搜文本 (输入数字不该命中 id) */
const shownCandidates = computed(() => {
  const cat = categoryCode.value
  return candidates.value
    .filter((i) => cat === null || i.category === cat)
    .filter((i) => matchOption({ label: i.name, value: '' }, q.value))
})

/** 候选区空态说真话: 搜索/筛选无命中 ≠ 真的没有可加入的项目 (红线 E5 事实陈述) */
const emptyCandidatesText = computed(() => (candidates.value.length === 0
  ? '还没有启用中的工资项目'
  : '没有匹配的项目（当前搜索词或类别筛选下无候选）'))

function addItem(id: string): void {
  if (!form.itemIds.includes(id)) form.itemIds.push(id)
}
function removeItem(id: string): void {
  const i = form.itemIds.indexOf(id)
  if (i >= 0) form.itemIds.splice(i, 1)
}
/** 候选行勾选 = 加入已选列; 取消勾选 = 从已选列移出 (其余项目相对顺序不变) */
function toggleItem(id: string, on: boolean): void {
  if (on) addItem(id)
  else removeItem(id)
}
/** 拖拽换序 (拖拽排序刀): 已选列就是一维有序列表, 取出插回原位 */
const drag = useDragSort((from, to) => {
  const moved = form.itemIds.splice(from, 1)[0]
  if (moved !== undefined) form.itemIds.splice(to, 0, moved)
})

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '计薪模板已保存' : '计薪模板已新建'
  if (await submitWithToast(() => savePayrollTemplate({ ...form, itemIds: [...form.itemIds] }), okMsg)) {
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
    module="finance"
    :title="form.id ? '编辑计薪模板' : '新建计薪模板'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="space-y-3">
      <OaModalCard>
        <OaFormField
          label="模板名称"
          required
        >
          <input
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="如 销售提成工资表"
          >
        </OaFormField>
      </OaModalCard>

      <OaModalCard
        :title="`已选列（${form.itemIds.length}）`"
        :palette-index="0"
      >
        <p
          v-if="!form.itemIds.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          还没有勾选工资项目
        </p>
        <ul
          v-else
          data-test="tpl-selected"
          class="divide-y divide-line rounded-[10px] border border-line"
        >
          <li
            v-for="(id, idx) in form.itemIds"
            :key="id"
            data-drag-row
            class="flex items-center gap-2 px-3 py-2 text-[13px]"
          >
            <span class="w-5 text-center text-ink-3">{{ idx + 1 }}</span>
            <span class="flex-1 text-ink">{{ itemNameById(id) }}</span>
            <span
              v-oa-tip="'拖动换位'"
              data-test="drag-handle"
              class="shrink-0 cursor-grab touch-none text-ink-3 hover:text-ink"
              @pointerdown.prevent="drag.start"
            >
              <GripVertical class="h-3.5 w-3.5" />
            </span>
            <button
              v-oa-tip="'移出本列'"
              class="btn xs danger"
              @click="removeItem(id)"
            >
              <X class="h-3.5 w-3.5" />
            </button>
          </li>
        </ul>
      </OaModalCard>

      <OaModalCard
        title="可加入的项目"
        :palette-index="1"
      >
        <template #header-extra>
          <span class="text-[11.5px] text-ink-3">启用中 {{ candidates.length }} 项</span>
        </template>
        <div class="mb-2 flex gap-2">
          <OaSearch
            v-model="q"
            :size="36"
            placeholder="搜索项目名称"
          />
          <OaSelect
            v-model="category"
            class="iw-s"
            size="md"
            placeholder="全部类别"
            :options="payrollItemCategoryOpts"
          />
        </div>
        <p
          v-if="!shownCandidates.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          {{ emptyCandidatesText }}
        </p>
        <ul
          v-else
          data-test="tpl-candidates"
          class="max-h-[260px] divide-y divide-line overflow-y-auto rounded-[10px] border border-line"
        >
          <li
            v-for="i in shownCandidates"
            :key="i.id"
            :data-item-id="i.id"
          >
            <label class="flex cursor-pointer items-center gap-2 px-3 py-2 text-[13px]">
              <input
                type="checkbox"
                class="h-4 w-4 accent-accent"
                :checked="form.itemIds.includes(i.id)"
                @change="toggleItem(i.id, ($event.target as HTMLInputElement).checked)"
              >
              <span class="flex-1 text-ink">{{ i.name }}</span>
              <span
                class="badge"
                :class="itemCategoryBadge(i.category)"
              >{{ categoryLabel(i) }}</span>
            </label>
          </li>
        </ul>
      </OaModalCard>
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
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
