<script setup lang="ts">
// 部门员工抽屉 (4b) — 直属在职员工列表 + 多选批量调动
// 数据面: GET /org/department/employees (只出试用/正式/待离职) 与 POST /org/department/employee-batch-change
// 写动作走 submitWithToast; 目标部门用平铺搜索 (排除当前部门), 生效日期可空
import { computed, ref, shallowRef, watch } from 'vue'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  changeDepartmentEmployees, loadDepartmentEmployees, searchDepartments,
  type DeptSelectRow, type OrgDeptEmployeeRow, type OrgDeptNode,
} from '@/data/org'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ department?: OrgDeptNode | null }>()
const emit = defineEmits<{ moved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const rows = ref<OrgDeptEmployeeRow[]>([])
const loading = ref(false)
const loadError = ref('')
const selected = ref<string[]>([])
const destId = ref('')
const taskDate = ref('')
const options = ref<DeptSelectRow[]>([])
const optionsError = ref('')
const busy = ref(false)
const reloadSeq = reqSeq()
const optionsSeq = reqSeq()
const { isDirty } = useFormDirty(() => ({ destId: destId.value, taskDate: taskDate.value }), open)

/** 目标部门下拉换装 OaSelect (2026-11-05 全仓统一刀): 头部留空值槽 (词面照原「请选择启用部门」,
 *  move() 判 !destId 即空串语义, 值域不动) */
const destSelectOpts = computed(() => [
  { v: '', t: '请选择启用部门' },
  ...options.value.map((opt) => ({ v: opt.id, t: opt.fullName })),
])

async function reload(): Promise<void> {
  const deptId = props.department?.id
  selected.value = []
  if (!deptId) {
    rows.value = []
    return
  }
  const my = reloadSeq.next()
  loading.value = true
  loadError.value = ''
  try {
    const list = await loadDepartmentEmployees(deptId)
    if (!reloadSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中部门
    rows.value = list
  } catch (e) {
    if (!reloadSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    rows.value = []
    loadError.value = e instanceof Error ? e.message : '读取部门员工失败'
  }
  if (reloadSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
}

async function reloadOptions(): Promise<void> {
  const my = optionsSeq.next()
  optionsError.value = ''
  try {
    const list = (await searchDepartments('')).filter((opt) => opt.id !== props.department?.id)
    if (!optionsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中部门
    options.value = list
  } catch (e) {
    if (!optionsSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    options.value = []
    optionsError.value = e instanceof Error ? e.message : '读取目标部门失败'
  }
}

watch(open, (isOpen) => {
  if (!isOpen) return
  destId.value = ''
  taskDate.value = ''
  void reloadOptions()
  void reload()
})

async function move(): Promise<void> {
  if (!selected.value.length || !destId.value || busy.value) return
  busy.value = true
  const ok = await submitWithToast(
    () => changeDepartmentEmployees(destId.value, selected.value, taskDate.value),
    '调动已完成',
  )
  if (ok) {
    emit('moved')
    destId.value = ''
    await reload()
  }
  busy.value = false
}

// ──── 员工表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 勾选列接 selectable + v-model:selected
// (全选按 rows 全量算 = 原当前部门全量全选语义; 勾选键走 rowKey); 原无分页迁后带统一分页
// (批2 详情子表先例, 勾选跨页保留), 每次打开回第一页; 原自绘轻量表随壳统一 .tbl 形态, 行 hover 底色
// (hover:bg-accent-soft/40) 无对应壳能力随壳退役属微差点名; loading/空态折进动态 empty-text ────
const empPage = shallowRef(1)
const empPageSize = shallowRef(20)
watch(open, (o) => { if (o) empPage.value = 1 })
const empEmpty = computed(() => (loading.value ? '加载中…' : '该部门暂无在职员工'))
const empCols: OaCol<OrgDeptEmployeeRow>[] = [
  { key: 'empName', title: '姓名', strong: true, text: (r) => r.empName },
  { key: 'empNo', title: '工号', tdClass: 'text-ink-2', text: (r) => r.empNo || '—' },
  { key: 'positionName', title: '岗位', tdClass: 'text-ink-2', text: (r) => r.positionName || '—' },
  { key: 'statusText', title: '状态', tdClass: 'text-ink-2', text: (r) => r.statusText || '—' },
]
</script>

<template>
  <Drawer
    :open="open"
    size="lg"
    :title="`部门员工${department ? ` · ${department.name}` : ''}`"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-4">
      <p
        v-if="loadError"
        class="rounded-[10px] border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
        role="alert"
      >
        员工列表加载失败：{{ loadError }}
      </p>
      <template v-else>
        <!-- 批量调动卡 sticky 置顶 (抽屉内滚刀): 勾选跨页翻动时动作条恒定可见, 勾完人不必滚动找钮;
             bg-panel 不透明防表格行从卡后穿透 -->
        <div class="sticky top-0 z-10 rounded-[10px] border border-line bg-panel px-3.5 py-3">
          <div class="mb-2 text-[12.5px] font-semibold text-ink">
            批量调动（已选 {{ selected.length }} 人）
          </div>
          <div class="flex flex-wrap items-end gap-3">
            <label class="min-w-[240px] flex-1 text-[12px] text-ink-2">
              <span class="mb-1 block">目标部门<span class="text-down">*</span></span>
              <OaSelect
                v-model="destId"
                class="w-full"
                size="md"
                :options="destSelectOpts"
              />
            </label>
            <label class="iw-m text-[12px] text-ink-2">
              <span class="mb-1 block">生效日期</span>
              <OaDateField
                v-model="taskDate"
                class="h-9 w-full text-[13px]"
              />
            </label>
            <button
              class="btn primary sm"
              type="button"
              :disabled="busy || !selected.length || !destId"
              @click="move"
            >
              {{ busy ? '调动中…' : '调动所选' }}
            </button>
          </div>
          <p
            v-if="optionsError"
            class="mt-1 text-[11.5px] text-down"
            role="alert"
          >
            目标部门加载失败：{{ optionsError }}
          </p>
        </div>

        <div class="overflow-hidden rounded-[10px] border border-line">
          <OaTable
            v-model:page="empPage"
            v-model:page-size="empPageSize"
            v-model:selected="selected"
            :cap="false"
            selectable
            :cols="empCols"
            :rows="rows"
            :row-key="(r: OrgDeptEmployeeRow) => r.id"
            :empty-text="empEmpty"
          />
        </div>
      </template>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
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
