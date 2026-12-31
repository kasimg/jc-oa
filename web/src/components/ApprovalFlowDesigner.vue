<script setup lang="ts">
// 「流程设计」页签容器 (控件化刀2 重构; 审批解耦刀重塑): 列表态 (模板平铺, ApprovalTemplateList)
// ↔ 编辑态 (表单画布 ApprovalFormCanvas + 流程编辑 ApprovalFlowEditor 三签: 表单设计/流程
// 设计/流程设置)。新建走向导三步: ①名称落模板行 → ②表单画布存模板 → ③流程画布存流程定义,
// 逐步落库无草稿态。表单先行门槛: 向导里表单未保存前流程两签禁入 (saveApprovalFlowDef 保存
// 即收工回列表)。一型一流程 (变体清单退役), 模板管理收编辑态头部: 改名/备注 (预设行也放行),
// 停用/删除仅自定义行。
import { computed, ref } from 'vue'
import { ArrowLeft, ArrowRight, Check, Plus, Save, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ApprovalFormCanvas from '@/components/ApprovalFormCanvas.vue'
import ApprovalFlowEditor from '@/components/ApprovalFlowEditor.vue'
import ApprovalTemplateList from '@/components/ApprovalTemplateList.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  APPROVAL_TEMPLATES, componentOfKey, createCustomType, deleteCustomType,
  loadApprovalFlowDefs, loadCustomTypes, renameCustomType, toggleCustomType,
  type ApprovalCustomTypeRow,
} from '@/data/approval'
import { submitWithToast } from '@/stores/toast'

const loaded = ref(false)
const mode = ref<'list' | 'edit'>('list')
const editType = ref<number | null>(null)
/** 三签: 表单设计 / 流程设计 / 流程设置 (解耦刀: 四配置自画布头部迁出独立成签) */
const subTab = ref<'form' | 'flow' | 'settings'>('form')
/** 向导态 (新建三步): 步①已落库, 横幅只导 ②③ */
const wizard = ref(false)
/** 表单已保存 (向导第②步落库信号): 表单先行门槛 —— 未保存前流程两签禁编辑 */
const formSaved = ref(false)

const template = computed<ApprovalCustomTypeRow | null>(() =>
  editType.value == null ? null : APPROVAL_TEMPLATES[String(editType.value)] ?? null)
const componentLabel = computed(() => componentOfKey(template.value?.component)?.name ?? null)
/** 流程两签锁 (新建向导里表单未保存 = 流程编辑器整体禁入; 存量模板不锁) */
const flowLocked = computed(() => wizard.value && !formSaved.value)

void onLoad()

async function onLoad(): Promise<void> {
  // 模板行先行 (流程定义拉取的类型清单消费模板缓存)
  await loadCustomTypes()
  await loadApprovalFlowDefs()
  loaded.value = true
}

function openTemplate(formType: number): void {
  editType.value = formType
  subTab.value = 'form'
  wizard.value = false
  formSaved.value = false
  mode.value = 'edit'
}

function backToList(): void {
  mode.value = 'list'
  wizard.value = false
}

/** 流程保存回调 (向导第③步落库即收工; 编辑态无动作) */
function onFlowSaved(): void {
  if (wizard.value) backToList()
}

// ──── 向导第①步: 名称落模板行 ────

const createOpen = ref(false)
const createName = ref('')
const createRemark = ref('')
const { isDirty: createDirty } = useFormDirty(() => ({
  createName: createName.value,
  createRemark: createRemark.value,
}), createOpen)

function openCreate(): void {
  createName.value = ''
  createRemark.value = ''
  createOpen.value = true
}

async function submitCreate(): Promise<void> {
  // 闭包内赋值不被 TS 跟踪, 用数组落地规避 never 窄化
  const rows: ApprovalCustomTypeRow[] = []
  const ok = await submitWithToast(async () => {
    rows.push(await createCustomType(createName.value, createRemark.value))
  }, '模板已创建，继续设计表单')
  const created = rows[0]
  if (ok && created) {
    createOpen.value = false
    editType.value = created.formType
    subTab.value = 'form'
    wizard.value = true
    formSaved.value = false
    mode.value = 'edit'
  }
}

// ──── 模板管理 (写点 approval.flowdef.edit, 拒因后端原句上屏) ────

const renameOpen = ref(false)
const renameName = ref('')
const renameRemark = ref('')
const { isDirty: renameDirty } = useFormDirty(() => ({
  renameName: renameName.value,
  renameRemark: renameRemark.value,
}), renameOpen)

function openRename(): void {
  const cur = template.value
  if (!cur) return
  renameName.value = cur.name
  renameRemark.value = cur.remark
  renameOpen.value = true
}

async function submitRename(): Promise<void> {
  const cur = template.value
  if (!cur) return
  if (await submitWithToast(() => renameCustomType(cur.id, renameName.value, renameRemark.value),
    '模板已更新')) {
    renameOpen.value = false
  }
}

/** 启停 (仅自定义行; 停用 = 发起入口隐藏 + apply 被拒, 存量单与定义不受影响) */
async function doToggle(): Promise<void> {
  const cur = template.value
  if (!cur) return
  const next = !cur.enabled
  if (await submitWithToast(() => toggleCustomType(cur.id, next),
    next ? '已启用，可发起' : '已停用，不可再发起')) {
    // 缓存已换行, template 计算属性自动跟新
  }
}

const delOpen = ref(false)

async function doDelete(): Promise<void> {
  const cur = template.value
  if (!cur) return
  const done = await submitWithToast(() => deleteCustomType(cur.id), '已删除该模板')
  delOpen.value = false
  if (done) backToList()
}

// 模板列表「新建流程」归页头签级 (2026-11-17 页面模板统一刀1): 钮在审批中心 PageHeader
// #tab-actions、仅 design 签列表态可见 (编辑态点了会丢掉当前未保存编辑 —— 原钮只在列表态存在,
// 行为 1:1 保留); 页壳经 defineExpose 把手 openCreateFlow 触达本容器的向导第①步
function openCreateFlow(): void {
  openCreate()
}
defineExpose({ openCreateFlow, listMode: computed(() => mode.value === 'list') })
</script>

<template>
  <div class="space-y-4">
    <!-- 列表态 -->
    <ApprovalTemplateList
      v-if="mode === 'list'"
      @open="openTemplate"
    />

    <!-- 编辑态 -->
    <template v-else-if="loaded && template">
      <section class="card p-4">
        <div class="flex flex-wrap items-center gap-2">
          <button
            class="btn xs"
            @click="backToList"
          >
            <ArrowLeft class="mr-1 h-3 w-3" />返回列表
          </button>
          <span
            class="text-[13.5px] font-semibold"
            :class="template.enabled ? 'text-ink' : 'text-ink-3'"
          >{{ template.name }}</span>
          <span
            class="rounded-full px-2 py-0.5 text-[11px]"
            :class="componentLabel ? 'bg-accent-soft text-accent' : 'bg-panel-2 text-ink-3'"
          >{{ componentLabel ?? '通用表单' }}</span>
          <span
            v-if="!template.preset"
            :class="template.enabled ? 'text-up' : 'text-down'"
            class="text-[11.5px]"
          >
            {{ template.enabled ? '启用中 · 可发起' : '已停用 · 不可发起（定义仍可改）' }}
          </span>
          <span
            v-if="template.preset"
            class="text-[11.5px] text-ink-3"
          >系统预设模板</span>
          <span class="min-w-0 truncate text-[11.5px] text-ink-3">{{ template.remark }}</span>
          <span class="ml-auto flex shrink-0 items-center gap-2">
            <button
              class="btn xs"
              @click="openRename"
            >
              改名 / 备注
            </button>
            <button
              v-if="!template.preset"
              class="btn xs"
              @click="doToggle"
            >
              {{ template.enabled ? '停用' : '启用' }}
            </button>
            <button
              v-if="!template.preset"
              class="btn xs danger"
              @click="delOpen = true"
            >
              删除
            </button>
          </span>
        </div>

        <!-- 向导横幅 (新建三步; 步①已落库) —— 表单先行: 未保存表单前流程两签锁死 -->
        <div
          v-if="wizard"
          class="mt-3 flex flex-wrap items-center gap-2 rounded-[10px] border border-line bg-panel-2/60 px-3.5 py-2.5 text-[12.5px]"
        >
          <span class="flex items-center gap-1 font-semibold text-up"><Check class="h-3.5 w-3.5" />① 名称</span>
          <ArrowRight class="h-3.5 w-3.5 text-ink-3" />
          <button
            class="rounded-full px-2.5 py-1 transition"
            :class="subTab === 'form' ? 'bg-accent-soft font-semibold text-accent' : 'text-ink-2 hover:text-ink'"
            @click="subTab = 'form'"
          >
            ② 表单设计
          </button>
          <ArrowRight class="h-3.5 w-3.5 text-ink-3" />
          <button
            class="rounded-full px-2.5 py-1 transition disabled:cursor-not-allowed disabled:opacity-40"
            :class="subTab !== 'form' && !flowLocked ? 'bg-accent-soft font-semibold text-accent' : 'text-ink-2 hover:text-ink'"
            :disabled="flowLocked"
            :title="flowLocked ? '先确定表单（保存）后开放流程设计' : undefined"
            @click="subTab = 'flow'"
          >
            ③ 流程设计
          </button>
        </div>

        <!-- 三签切换 (编辑态; 流程两签受表单先行门槛约束) -->
        <div
          v-else
          class="mt-3 flex items-center gap-2 border-t border-line pt-3"
        >
          <button
            class="rounded-[8px] px-2.5 py-1 text-[12px] transition"
            :class="subTab === 'form' ? 'bg-accent-soft font-semibold text-accent' : 'text-ink-2 hover:text-ink'"
            @click="subTab = 'form'"
          >
            表单设计
          </button>
          <button
            class="rounded-[8px] px-2.5 py-1 text-[12px] transition disabled:cursor-not-allowed disabled:opacity-40"
            :class="subTab === 'flow' ? 'bg-accent-soft font-semibold text-accent' : 'text-ink-2 hover:text-ink'"
            :disabled="flowLocked"
            :title="flowLocked ? '先确定表单（保存）后开放流程设计' : undefined"
            @click="subTab = 'flow'"
          >
            流程设计
          </button>
          <button
            class="rounded-[8px] px-2.5 py-1 text-[12px] transition disabled:cursor-not-allowed disabled:opacity-40"
            :class="subTab === 'settings' ? 'bg-accent-soft font-semibold text-accent' : 'text-ink-2 hover:text-ink'"
            :disabled="flowLocked"
            :title="flowLocked ? '先确定表单（保存）后开放流程设置' : undefined"
            @click="subTab = 'settings'"
          >
            流程设置
          </button>
        </div>
      </section>

      <!-- 签面板 (v-show 保草稿: 签间切换不丢未保存编辑; 流程两签共用一个编辑器实例) -->
      <section
        v-show="subTab === 'form'"
        class="card p-4"
      >
        <ApprovalFormCanvas
          :template="template"
          @saved="formSaved = true"
        />
      </section>
      <div
        v-show="subTab !== 'form'"
        class="space-y-4"
      >
        <ApprovalFlowEditor
          :form-type="template.formType"
          :tab="subTab === 'flow' ? 'flow' : 'settings'"
          @saved="onFlowSaved"
        />
      </div>
    </template>

    <!-- 向导第①步: 名称落模板行 (建好即进第②步) -->
    <Drawer
      v-model:open="createOpen"
      size="sm"
      title="新建流程"
      :dirty="createDirty"
      @close="createOpen = false"
    >
      <OaModalCard>
        <div class="space-y-3.5">
          <OaFormField
            label="模板名称"
            required
          >
            <input
              v-model="createName"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
              placeholder="例如：合同用印审批"
            >
          </OaFormField>
          <OaFormField label="备注">
            <OaTextarea
              v-model="createRemark"
              maxlength="500"
              placeholder="用途说明（可留空）"
            />
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="createOpen = false"
          >
            <X class="h-3.5 w-3.5" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="!createName.trim()"
            @click="submitCreate"
          >
            <Plus class="h-3.5 w-3.5" /> 创建
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 改名 / 备注 (预设行也放行; 流程定义不受影响) -->
    <Drawer
      v-model:open="renameOpen"
      size="sm"
      title="改名 / 备注"
      :dirty="renameDirty"
      @close="renameOpen = false"
    >
      <OaModalCard>
        <div class="space-y-3.5">
          <OaFormField
            label="模板名称"
            required
          >
            <input
              v-model="renameName"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
            >
          </OaFormField>
          <OaFormField label="备注">
            <OaTextarea
              v-model="renameRemark"
              maxlength="500"
              placeholder="用途说明（可留空）"
            />
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="renameOpen = false"
          >
            <X class="h-3.5 w-3.5" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="!renameName.trim()"
            @click="submitRename"
          >
            <Save class="h-3.5 w-3.5" /> 保存
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 删除确认 (该模板已有审批单时后端拒删, 引导走停用) -->
    <ConfirmBox
      v-if="delOpen"
      title="删除该模板"
      consequence="删除后该模板从发起入口消失；已有审批单时会被拒绝（可改用停用）。"
      ok-text="确认删除"
      @close="delOpen = false"
      @ok="doDelete"
    />
  </div>
</template>
