<script setup lang="ts">
// 基地支出分类字典抽屉（预设 8 项不含自营工资；已引用只停用不物理删除）
import { reactive, ref, shallowRef, watch } from 'vue'
import { Plus, Trash2, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import {
  EXPENSE_CATEGORIES,
  deleteExpenseCategory,
  loadExpenseCategories,
  saveExpenseCategory,
  toggleExpenseCategory,
  type BaseExpenseCategoryRow,
} from '@/data/baseOperatingExpense'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ changed: [] }>()

const busy = ref(false)
const form = reactive({ id: '', name: '', sortNum: '90' })
const page = shallowRef(1)
const pageSize = shallowRef(20)
const { isDirty } = useFormDirty(form, open)

const cols: OaCol<BaseExpenseCategoryRow>[] = [
  { key: 'sortNum', title: '排序', width: 'w-[64px]', num: true, text: (r) => String(r.sortNum) },
  { key: 'name', title: '分类名称', strong: true },
  {
    key: 'preset',
    title: '来源',
    width: 'w-[84px]',
    type: 'badge',
    text: (r) => (r.preset ? '预设' : '自建'),
    tone: (r) => (r.preset ? 'mute' : 'up'),
  },
  {
    key: 'enabled',
    title: '状态',
    width: 'w-[84px]',
    type: 'badge',
    text: (r) => (r.enabled ? '启用' : '停用'),
    tone: (r) => (r.enabled ? 'up' : 'warn'),
  },
  { key: 'ops', title: '操作', width: 'w-[180px]' },
]

useResetOnOpen(open, () => {
  Object.assign(form, { id: '', name: '', sortNum: '90' })
  page.value = 1
})

watch(open, (v) => {
  if (!v) return
  void loadExpenseCategories(true).catch(() => {})
})

function startEdit(row: BaseExpenseCategoryRow): void {
  Object.assign(form, {
    id: row.id,
    name: row.name,
    sortNum: String(row.sortNum),
  })
}

function cancelEdit(): void {
  Object.assign(form, { id: '', name: '', sortNum: '90' })
}

async function submit(): Promise<void> {
  if (busy.value) return
  const name = form.name.trim()
  if (!name) return
  busy.value = true
  const ok = await submitWithToast(() => saveExpenseCategory({
    id: form.id || undefined,
    name,
    sortNum: Number(form.sortNum) || 90,
  }), form.id ? '支出分类已更新' : '支出分类已新增')
  busy.value = false
  if (ok) {
    cancelEdit()
    emit('changed')
  }
}

async function onToggle(row: BaseExpenseCategoryRow): Promise<void> {
  if (busy.value) return
  busy.value = true
  const next = !row.enabled
  const ok = await submitWithToast(
    () => toggleExpenseCategory(row.id, next),
    next ? '支出分类已启用' : '支出分类已停用',
  )
  busy.value = false
  if (ok) emit('changed')
}

async function onDelete(row: BaseExpenseCategoryRow): Promise<void> {
  if (busy.value || row.referenced) return
  busy.value = true
  const ok = await submitWithToast(() => deleteExpenseCategory(row.id), '支出分类已删除')
  busy.value = false
  if (ok) {
    if (form.id === row.id) cancelEdit()
    emit('changed')
  }
}
</script>

<template>
  <Drawer
    v-model:open="open"
    size="md"
    title="基地支出分类字典"
    :dirty="isDirty"
    :busy="busy"
  >
    <template #subtitle>
      预设 8 项不含自营工资；已被单据引用的分类仅可停用不可物理删除，历史单据保留原分类快照。
    </template>

    <OaModalCard :title="form.id ? '修改分类' : '新增分类'">
      <div class="flex flex-wrap items-end gap-2.5">
        <OaFormField
          label="分类名称"
          required
          class="min-w-[200px] flex-1"
        >
          <input
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="60"
            placeholder="分类名称（禁止填写“自营工资”）"
          >
        </OaFormField>
        <OaFormField
          label="排序"
          class="w-[96px]"
        >
          <input
            v-model="form.sortNum"
            class="inp h-9 w-full text-[13px]"
            type="number"
            min="1"
            placeholder="排序"
          >
        </OaFormField>
        <div class="flex items-center gap-2 pb-0.5">
          <button
            class="btn primary sm"
            :disabled="busy || !form.name.trim()"
            @click="submit"
          >
            <Plus class="mr-1 h-3.5 w-3.5" />{{ form.id ? '保存修改' : '新增' }}
          </button>
          <button
            v-if="form.id"
            class="btn sm"
            :disabled="busy"
            @click="cancelEdit"
          >
            取消编辑
          </button>
        </div>
      </div>
    </OaModalCard>

    <OaModalCard tone="table">
      <OaTable
        v-model:page="page"
        v-model:page-size="pageSize"
        :cap="false"
        :cols="cols"
        :rows="EXPENSE_CATEGORIES"
        :row-key="(r: BaseExpenseCategoryRow) => r.id"
      >
        <template #cell-ops="{ row }">
          <div class="flex items-center gap-1.5">
            <button
              class="btn xs"
              :disabled="busy"
              @click="startEdit(row)"
            >
              编辑
            </button>
            <button
              class="btn xs"
              :disabled="busy"
              @click="onToggle(row)"
            >
              {{ row.enabled ? '停用' : '启用' }}
            </button>
            <button
              class="btn xs danger"
              :disabled="busy || row.referenced"
              :title="row.referenced ? '已被历史单据引用，仅可停用不可删除' : '删除未引用分类'"
              @click="onDelete(row)"
            >
              <Trash2 class="h-3 w-3" />
            </button>
          </div>
        </template>
      </OaTable>
    </OaModalCard>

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
