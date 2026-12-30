<script setup lang="ts">
// 定薪/调薪弹窗 (刀2; 抄 coding-write-modal 模板): 员工 + 生效日 + 逐项目固定月额 + 原因/备注。
// 列 = 员工所属薪资组模板项目 (原站「定薪模板」列口径, fetchArchiveColumns 现拉);
// 闸 (在册在职/明细合法/同日唯一 SAL-1059~1061) 以后端原句为准, 前端只做必填薄预检。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { SAL_EMPLOYEES } from '@/data/payroll'
import {
  ARCHIVE_SOURCES, fetchArchiveColumns, savePayrollArchive,
  type PayrollArchiveDetail, type PayrollArchiveForm,
} from '@/data/payrollArchive'
import { submitWithToast } from '@/stores/toast'
import { money } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{ source: number; employee?: PayrollArchiveDetail | null }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const form = reactive<PayrollArchiveForm>({
  employeeId: '', enableDate: '', source: ARCHIVE_SOURCES.fix,
  items: [], reason: '', remark: '',
})
const { isDirty, refill } = useFormDirty(form, open)
const columns = ref<{ itemId: string; itemName: string }[]>([])
const columnsLoading = ref(false)
const columnSeq = reqSeq()

const isAdjust = computed(() => form.source === ARCHIVE_SOURCES.adjust)

// 员工下拉换装 OaSelect: 空值槽词面照原「选择员工」(原空 option 可选回); 从行内带入的员工锁死选择
const employeeOpts = computed(() => [
  { v: '', t: '选择员工' },
  ...SAL_EMPLOYEES.map((e) => ({ v: e.id, t: e.name })),
])

/** 弹窗打开/参数变化: 预填员工与今日生效日, 现拉定薪列 (字典型台账消费点即拉, 定律②) */
watch([open, () => props.source, () => props.employee], async ([o]) => {
  if (!o) return
  form.source = props.source
  form.employeeId = props.employee?.employeeId ?? ''
  form.enableDate = ''
  form.reason = ''
  form.remark = ''
  await loadColumns(form.employeeId)
}, { immediate: true })

watch(() => form.employeeId, (id) => {
  if (!open.value || !id) return
  void loadColumns(id)
})

/** 定薪列加载 (弹窗开与选人各触发一次; 序号守卫: 晚到的旧请求丢弃, 不清已填金额) */
async function loadColumns(employeeId: string): Promise<void> {
  const my = columnSeq.next()
  columnsLoading.value = true
  try {
    const cols = await fetchArchiveColumns(employeeId)
    if (!columnSeq.isLatest(my)) return
    columns.value = cols
    // 明细预填 0 (原站定薪逐项录入口径); 编辑态不回填 —— 版本只增不改, 无编辑形态
    refill(() => {
      form.items = cols.map((c) => ({ itemId: c.itemId, amount: 0 }))
    })
  } finally {
    if (columnSeq.isLatest(my)) columnsLoading.value = false
  }
}

const total = computed(() => form.items.reduce((sum, i) => sum + (Number(i.amount) || 0), 0))

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const payload = { ...form, items: form.items.map((i) => ({ ...i })) }
  // 设置精简刀B: 调薪审批开关随企业设置退役, 定薪/调薪恒直落版本 (旧默认关态行为)
  const okMsg = isAdjust.value ? '调薪版本已保存' : '定薪版本已保存'
  if (await submitWithToast(() => savePayrollArchive(payload), okMsg)) {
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
    :title="isAdjust ? '办理调薪' : '办理定薪'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-3.5">
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">员工<span class="text-down">*</span></label>
          <OaSelect
            v-model="form.employeeId"
            class="w-full"
            size="md"
            :options="employeeOpts"
            :disabled="!!props.employee"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">生效日期<span class="text-down">*</span></label>
          <OaDateField
            v-model="form.enableDate"
            class="h-9 w-full text-[13px]"
          />
        </div>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">薪资明细（月额，元）</label>
        <p
          v-if="columnsLoading"
          class="text-[12px] text-ink-3"
        >
          正在按所属薪资组模板读取列…
        </p>
        <p
          v-else-if="!columns.length"
          class="text-[12px] text-ink-3"
        >
          没有可定薪的工资项目
        </p>
        <div
          v-else
          class="max-h-64 space-y-1.5 overflow-y-auto rounded-[10px] border border-line p-3"
        >
          <div
            v-for="item in form.items"
            :key="item.itemId"
            class="flex items-center gap-3"
          >
            <span class="w-40 truncate text-[12.5px] text-ink-2">
              {{ columns.find((c) => c.itemId === item.itemId)?.itemName ?? item.itemId }}
            </span>
            <input
              v-model.number="item.amount"
              type="number"
              min="0"
              step="100"
              class="inp h-8 iw-m text-[13px]"
            >
          </div>
        </div>
        <p class="mt-1.5 text-[12px] text-ink-2">
          月工资标准合计：<span class="font-semibold text-ink">{{ money(total) }}</span> 元
        </p>
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">原因</label>
          <input
            v-model="form.reason"
            maxlength="100"
            class="inp h-9 w-full text-[13px]"
            :placeholder="isAdjust ? '如：年度调薪' : '如：入职定薪'"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
          <input
            v-model="form.remark"
            maxlength="200"
            class="inp h-9 w-full text-[13px]"
          >
        </div>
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
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : (isAdjust ? '保存调薪' : '保存定薪') }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
