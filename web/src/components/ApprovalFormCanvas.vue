<script setup lang="ts">
// 表单画布 (控件化刀2): 企微同款 —— 控件卡片纵列 (组件字段组 + 通用控件) + 底部
// 「添加控件」弹控件库两页签 (ApprovalCtrlLibrary) + 点卡片右侧上下文设置 + 拖拽排序。草稿就地改,
// 「保存表单设计」整体落库 (renameCustomType 带 controls/meta/component 三态); 预设行同闸可编辑
// (刀2 server 开闸): 字段按能力表 (锁名不交名/锁必填折算), 通用件自由增删。组件字段发起渲染随
// 「发起字段控件化」后置刀 —— 本画布 v1 只落模板元数据。解绑待存时不交字段条目 (服务端按解绑后组件闸 meta 键)。
// 拖拽排序刀 (2026-11-16, 取代上移/下移按钮): 画布是「业务字段组块 + 控件卡」单列、全部可拖 (专用 ⠿ 手柄,
// 不抢卡内点击)。控件卡自由换序 (只动 draftControls); 字段组块只落区头/区尾两个合法位 (中间落点吸附最近一端),
// 落点即翻 draftControlsFirst (= ext controlsFirst), 发起页/APP 同键消费。
import { computed, onMounted, reactive, ref, shallowRef, watch } from 'vue'
import { GripVertical, Plus, Trash2, Unplug } from 'lucide-vue-next'
import { useDragSort } from '@/composables/useDragSort'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ApprovalCtrlLibrary from '@/components/ApprovalCtrlLibrary.vue'
import ApprovalReimColumns from '@/components/ApprovalReimColumns.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import {
  APPROVAL_CTRL_POOL, CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_ATTACH, CUSTOM_CONTROL_LINES,
  CUSTOM_CONTROL_DICT_PICK, CUSTOM_CONTROL_NOTE, REIM_FORM_TYPE, REIM_LINES_CHILDREN,
  componentOfKey, ctrlDefaultName, ctrlInstanceName, ctrlTypeId,
  linesChildCandidates, nextChildInstanceId, nextCtrlInstanceId, renameCustomType,
  type ApprovalComponentField, type ApprovalCtrlMeta,
  type ApprovalCustomTypeRow,
} from '@/data/approval'
import { DICT_ROWS, syncSystemFromApi } from '@/data/system'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 当前编辑的模板行 (父级从 APPROVAL_TEMPLATES 取; 保存成功后缓存换行, 本层重装草稿) */
  template: ApprovalCustomTypeRow
}>()
const emit = defineEmits<{ saved: [] }>()

const busy = ref(false)
const libraryOpen = ref(false)
const detachOpen = ref(false)

/** 通用控件草稿清单 (照行序; 元素 = 控件实例 id: 首例裸键 / 续例 <type>#<n>) 与设置草稿
 *  (键 = 实例 id; 含池裸键未启用项 —— 加回不丢编辑; 段 B 带 dictType/maxFiles/children) */
const draftControls = ref<string[]>([])
const draftMeta = reactive<Record<string, ApprovalCtrlMeta>>({})
/** 组件字段设置草稿 (键 = 字段 key) */
const draftFieldMeta = reactive<Record<string, { name: string; required: boolean; hint: string }>>({})
/** 组件绑定草稿三态 (null = 与行一致 / '' = 解绑待存 / 键 = 新绑待存) */
const draftComponent = ref<string | null>(null)
/** 控件区位置草稿 (控件排序刀): true = 通用控件区在业务字段组之前; 无字段组时恒 false 无开关 */
const draftControlsFirst = shallowRef(false)
/** 选中卡片 (字段 key 或控件 key; 右侧上下文设置单源) */
const selected = ref<string | null>(null)

const fields = computed<ApprovalComponentField[]>(() => props.template.fields ?? [])
const activeComponent = computed(() => {
  if (draftComponent.value === '') return null
  return draftComponent.value ?? props.template.component ?? null
})
const activeComponentOption = computed(() => componentOfKey(activeComponent.value))
/** 控件区位置的生效值 (拖拽排序刀): 草稿开关 ∧ 有字段组 ∧ 有控件区 —— 没有可越的东西时恒 false
 *  (与后端保存闸同口径: 无组件/空控件区不许 true); 渲染与保存同吃这一处 */
const controlsFirstOn = computed(() => draftControlsFirst.value
  && !!activeComponentOption.value && draftControls.value.length > 0)

/** 实例设置草稿初值 (模板已存设置优先, 缺折默认; 续例默认名带序号; children 深拷防串改模板缓存) */
function draftOf(id: string): ApprovalCtrlMeta {
  const m = props.template.meta[id]
  return {
    name: m?.name || ctrlInstanceName(id),
    required: m?.required ?? false,
    hint: m?.hint ?? '',
    content: m?.content ?? '',
    dictType: m?.dictType ?? '',
    maxFiles: m?.maxFiles,
    children: (m?.children ?? []).map((c) => ({ ...c })),
  }
}

function reloadDraft(): void {
  draftControls.value = [...props.template.controls]
  // 控件区位置跟着行 (控件排序刀; 存量行无键 = false)
  draftControlsFirst.value = props.template.controlsFirst === true
  // 先清再装: 换模板不带走上一张的续例草稿 (text#2 同 id 跨模板会串名)
  for (const k of Object.keys(draftMeta)) delete draftMeta[k]
  for (const c of APPROVAL_CTRL_POOL) draftMeta[c.key] = draftOf(c.key)
  for (const id of props.template.controls) draftMeta[id] = draftOf(id)
  for (const f of fields.value) {
    const m = props.template.meta[f.key]
    draftFieldMeta[f.key] = {
      name: m?.name || f.name,
      required: m?.required ?? false,
      hint: m?.hint ?? '',
    }
  }
  draftComponent.value = null
  selected.value = null
}
watch(() => props.template, reloadDraft, { immediate: true })

// 字典缓存即拉 (静默, 单飞; 设计器「绑定字典类型」下拉吃 DICT_ROWS —— 审批页无系统域读轨)
onMounted(() => {
  void syncSystemFromApi().catch(() => {})
})

/** 选中卡片折型 (右侧设置显隐单源; null = 未选/已删) */
const editing = computed(() => {
  const key = selected.value
  if (!key) return null
  if (fields.value.some((f) => f.key === key)) return { kind: 'field' as const, key }
  if (draftControls.value.includes(key)) return { kind: 'control' as const, key }
  return null
})

/** 右侧设置目标 (窄化免拼: 字段条目带能力表 / 控件条目只交键; 模板内一律空安全取值) */
const editingFieldRow = computed(() => {
  const sel = editing.value
  if (!sel || sel.kind !== 'field') return null
  return fields.value.find((f) => f.key === sel.key) ?? null
})
const editingCtrlKey = computed(() => editing.value?.kind === 'control' ? editing.value.key : '')
const editingCtrlType = computed(() => ctrlTypeId(editingCtrlKey.value))

function fieldBadge(f: ApprovalComponentField): string {
  if (!f.input) return '折算展示 · 不可编辑'
  return f.renameable ? '可改名' : '业务字段'
}

function selectField(f: ApprovalComponentField): void {
  selected.value = f.input ? f.key : null
}

/** 画布卡片行 (实例 id 预挂类型派生: 类型名/默认名/必填显示; 模板零内联派生) */
const cards = computed(() => draftControls.value.map((key) => {
  const type = ctrlTypeId(key)
  return {
    key,
    type,
    typeName: ctrlDefaultName(type),
    name: draftMeta[key]?.name || ctrlInstanceName(key),
    required: !!draftMeta[key]?.required,
  }
}))

/** 金额互斥 (同后端保存口语义, 文案照抄): 顶层金额控件与明细金额列并存必被拒, 加的那一下就拦,
 *  免得用户填完一堆才在保存时挨错 */
const amountConflictMsg = '明细已含金额列时不能再放金额控件（金额以明细合计为准）'
const hasTopAmount = (): boolean =>
  draftControls.value.some((k) => ctrlTypeId(k) === CUSTOM_CONTROL_AMOUNT)
const hasLinesAmount = (): boolean =>
  draftControls.value.some((k) => ctrlTypeId(k) === CUSTOM_CONTROL_LINES
    && (draftMeta[k]?.children ?? []).some((c) => ctrlTypeId(c.t) === CUSTOM_CONTROL_AMOUNT))

/** 报销预设行明细列锁 (V252 固化): 列只读展示 (ApprovalReimColumns), 只放行明细块名; 明细块可整删,
 *  加回复原内置五列 (后端保存口同形状闸) */
const reimLinesLocked = computed(() => props.template.formType === REIM_FORM_TYPE)

function addControl(key: string): void {
  if (key === CUSTOM_CONTROL_AMOUNT && hasLinesAmount()) {
    toast(amountConflictMsg, 'err')
    return
  }
  // 多实例刀: 实例 id 分配单源在 data 层 (首例裸键 / 续例 <type>#<n>; 单例型已有 = null)
  const id = nextCtrlInstanceId(draftControls.value, key)
  if (!id) return
  draftControls.value = [...draftControls.value, id]
  draftMeta[id] ??= draftOf(id)
  if (reimLinesLocked.value && ctrlTypeId(id) === CUSTOM_CONTROL_LINES) {
    draftMeta[id].children = REIM_LINES_CHILDREN.map((c) => ({ ...c }))
  }
  selected.value = id
}

function removeControl(key: string): void {
  draftControls.value = draftControls.value.filter((k) => k !== key)
  if (selected.value === key) selected.value = null
}

/** 拖拽落位 (拖拽排序刀): 行序 = 渲染顺序 (字段组块 + 控件卡), 槽位语义照 useDragSort (取出后插入的下标)。
 *  字段组块只有区头/区尾两个合法位 → 任何位移都等于换到另一侧 (不判半程, 控件多到超一屏也够得着);
 *  控件卡自由换序, 落点越过字段组时只 clamp 到控件区边界 (组内外不穿插, 布尔不变)。 */
function dropRow(from: number, to: number): void {
  const n = draftControls.value.length
  const hasGroup = !!activeComponentOption.value
  const groupIdx = hasGroup ? (controlsFirstOn.value ? n : 0) : -1
  if (from === groupIdx) {
    draftControlsFirst.value = !controlsFirstOn.value
    return
  }
  // 卡序 = 行序去掉字段组那一行; 落位槽按「被拖行以外的行」计, 数前 to 行里有几张卡 = 目标卡序
  const rows = n + (hasGroup ? 1 : 0)
  const fromCard = hasGroup && from > groupIdx ? from - 1 : from
  let toCard = 0
  let seen = 0
  for (let j = 0; j < rows && seen < to; j++) {
    if (j === from) continue
    if (j !== groupIdx) toCard++
    seen++
  }
  if (toCard === fromCard) return
  const arr = [...draftControls.value]
  const moved = arr.splice(fromCard, 1)[0]
  if (moved === undefined) return
  arr.splice(toCard, 0, moved)
  draftControls.value = arr
}

const drag = useDragSort(dropRow)

/** 绑定组件 (仅自定义行; 预设行控件库已闸不可点) */
function attach(key: string): void {
  if (props.template.preset) return
  draftComponent.value = key
  libraryOpen.value = false
  selected.value = null
}

/** 解绑 (组整体可移除, 仅自定义行; 确认框收口) */
function detach(): void {
  detachOpen.value = false
  draftComponent.value = ''
  selected.value = null
}

// ──── 右侧上下文设置 (显式 setter 收口, 模板不写非空断言) ────

function setCtrlName(key: string, e: Event): void {
  const m = draftMeta[key]
  if (m) m.name = (e.target as HTMLInputElement).value
}
function setCtrlRequired(key: string, e: Event): void {
  const m = draftMeta[key]
  if (m) m.required = (e.target as HTMLInputElement).checked
}
function setCtrlHint(key: string, e: Event): void {
  const m = draftMeta[key]
  if (m) m.hint = (e.target as HTMLInputElement).value
}
function setCtrlContent(key: string, v: string): void {
  const m = draftMeta[key]
  if (m) m.content = v
}

// ──── 段 B props 设置 (dictPick 绑字典 / attach 上限 / lines 子控件) ────

function setCtrlDictType(key: string, v: string): void {
  const m = draftMeta[key]
  if (m) m.dictType = v
}

function setCtrlMaxFiles(key: string, e: Event): void {
  const m = draftMeta[key]
  if (!m) return
  const n = Number((e.target as HTMLInputElement).value)
  m.maxFiles = Number.isInteger(n) && n >= 1 ? n : undefined
}

/** 子控件添加 (可重复型同型可多列: 实例 id 分配单源在 data 层; 单例三件已有 = null 不动作) */
function addChild(key: string, t: string): void {
  if (t === CUSTOM_CONTROL_AMOUNT && hasTopAmount()) {
    toast(amountConflictMsg, 'err')
    return
  }
  const m = draftMeta[key]
  if (!m) return
  m.children ??= []
  const id = nextChildInstanceId(m.children, t)
  if (!id) return
  m.children.push({ t: id, name: '', required: false })
}

function removeChild(key: string, index: number): void {
  draftMeta[key]?.children?.splice(index, 1)
}

function setChildName(key: string, index: number, e: Event): void {
  const c = draftMeta[key]?.children?.[index]
  if (c) c.name = (e.target as HTMLInputElement).value
}

function setChildRequired(key: string, index: number, e: Event): void {
  const c = draftMeta[key]?.children?.[index]
  if (c) c.required = (e.target as HTMLInputElement).checked
}

function setChildDictType(key: string, index: number, v: string): void {
  const c = draftMeta[key]?.children?.[index]
  if (c) c.dictType = v
}

function setChildMaxFiles(key: string, index: number, e: Event): void {
  const c = draftMeta[key]?.children?.[index]
  if (!c) return
  const n = Number((e.target as HTMLInputElement).value)
  c.maxFiles = Number.isInteger(n) && n >= 1 ? n : undefined
}

/** 字典类型候选 (设计器绑定下拉; 吃字典管理台账, 启用位闸在服务端保存口) */
const dictTypeOptions = computed(() => DICT_ROWS.map((d) => ({ v: d.code, t: d.name })))

/** 当前选中 lines 实例的子控件加钮候选 (可重复型恒出, 单例型已加即不出; 规则在 data 层) */
const childCandidates = computed(() =>
  linesChildCandidates(draftMeta[editingCtrlKey.value]?.children ?? []))
function setFieldName(key: string, e: Event): void {
  const m = draftFieldMeta[key]
  if (m) m.name = (e.target as HTMLInputElement).value
}
function setFieldRequired(key: string, e: Event): void {
  const m = draftFieldMeta[key]
  if (m) m.required = (e.target as HTMLInputElement).checked
}
function setFieldHint(key: string, e: Event): void {
  const m = draftFieldMeta[key]
  if (m) m.hint = (e.target as HTMLInputElement).value
}

// ──── 保存 (整体替换; note 空文案前置拦截与服务端同闸) ────

const noteNeedsContent = computed(() =>
  draftControls.value.some((k) => ctrlTypeId(k) === CUSTOM_CONTROL_NOTE
    && !(draftMeta[k]?.content ?? '').trim()))

/** 落库载荷 (手动保存单点) */
function payloadOf(): { controls: string[], meta: Record<string, ApprovalCtrlMeta>, component?: string, controlsFirst: boolean } {
  const meta: Record<string, ApprovalCtrlMeta> = {}
  for (const key of draftControls.value) {
    const m = draftMeta[key] ?? {
      name: '', required: false, hint: '', content: '', dictType: '', children: [],
    }
    const type = ctrlTypeId(key)
    meta[key] = {
      name: m.name.trim() || ctrlInstanceName(key),
      // 金额可勾必填 (meta.required 复用既有位; 值仍走 amount 列, 发起口按勾选闸)
      required: m.required,
      hint: m.hint.trim(),
      content: type === CUSTOM_CONTROL_NOTE ? m.content.trim() : '',
      // 段 B props: 只随各自类型交 (其余键不落, 服务端 NON_NULL 序列化同形)
      dictType: type === CUSTOM_CONTROL_DICT_PICK ? m.dictType?.trim() : undefined,
      maxFiles: type === CUSTOM_CONTROL_ATTACH ? m.maxFiles : undefined,
      children: type === CUSTOM_CONTROL_LINES
        ? (m.children ?? []).map((c) => ({
            t: c.t,
            name: c.name.trim(),
            required: c.required,
            dictType: ctrlTypeId(c.t) === CUSTOM_CONTROL_DICT_PICK ? c.dictType?.trim() : undefined,
            maxFiles: ctrlTypeId(c.t) === CUSTOM_CONTROL_ATTACH ? c.maxFiles : undefined,
          }))
        : undefined,
    }
  }
  if (activeComponent.value) {
    for (const f of fields.value) {
      const m = draftFieldMeta[f.key] ?? { name: f.name, required: false, hint: '' }
      meta[f.key] = {
        // 锁名字段不交名 (服务端拒非空名); 锁必填交 true 由服务端能力表复核
        name: f.renameable ? m.name.trim() : '',
        required: f.requiredLocked ? true : m.required,
        hint: m.hint.trim(),
        content: '',
      }
    }
  }
  return {
    controls: [...draftControls.value],
    meta,
    component: draftComponent.value === null ? undefined : draftComponent.value,
    // 控件区位置: 只有绑着字段组且有控件区才交 true (无字段组 = 无从越起, 交 false 不出键)
    controlsFirst: controlsFirstOn.value,
  }
}

async function save(): Promise<void> {
  if (busy.value || noteNeedsContent.value) return
  busy.value = true
  const ok = await submitWithToast(() => renameCustomType(props.template.id, props.template.name,
    props.template.remark, payloadOf()), '表单设计已保存')
  busy.value = false
  if (ok) emit('saved')
}
</script>

<template>
  <div class="space-y-3">
    <div class="flex items-center gap-2">
      <span class="text-[12.5px] font-semibold text-ink">表单画布</span>
      <button
        class="btn xs ml-auto shrink-0"
        @click="libraryOpen = true"
      >
        <Plus
          class="mr-1 h-3 w-3"
        />添加控件
      </button>
    </div>

    <div class="flex items-start gap-3">
      <!-- 卡片列 -->
      <div class="min-w-0 flex-1 space-y-2">
        <!-- 组件组 (组内不可删; 预设行恒定, 自定义行可整体解绑); 拖拽排序刀: 位置随 draftControlsFirst,
             拖块头 ⠿ 到区头/区尾即换位 —— 两块同形, 只差渲染位 (抽件成本大于重复 30 行) -->
        <div
          v-if="activeComponentOption && !controlsFirstOn"
          data-drag-row
          class="overflow-hidden rounded-[10px] border border-line"
        >
          <div class="flex items-center gap-2 border-b border-line bg-panel-2/60 px-3 py-2">
            <span
              v-oa-tip="'拖动换位（换到控件区另一侧）'"
              data-test="drag-handle"
              class="shrink-0 cursor-grab touch-none text-ink-3 hover:text-ink"
              @pointerdown.prevent="drag.start"
            >
              <GripVertical class="h-3.5 w-3.5" />
            </span>
            <span class="text-[12.5px] font-semibold text-ink">业务组件 · {{ activeComponentOption.name }}</span>
            <span
              v-if="props.template.preset"
              class="text-[11px] text-ink-3"
            >系统预设 · 组件固定</span>
            <button
              v-if="!props.template.preset"
              v-oa-tip="'解绑组件：组内字段一并移除，重绑后需重新配置'"
              class="btn xs ml-auto"
              @click="detachOpen = true"
            >
              <Unplug class="mr-1 h-3 w-3" />解绑
            </button>
          </div>
          <button
            v-for="f in fields"
            :key="f.key"
            class="flex w-full items-center gap-2.5 border-b border-line/60 px-3 py-2 text-left transition last:border-0 hover:bg-accent-soft"
            :class="selected === f.key ? 'bg-accent-soft' : ''"
            :disabled="!f.input"
            @click="selectField(f)"
          >
            <span class="w-40 shrink-0 truncate text-[12.5px] text-ink">{{ draftFieldMeta[f.key]?.name || f.name }}</span>
            <span class="text-[11px] text-ink-3">{{ fieldBadge(f) }}</span>
            <span class="ml-auto text-[11px] text-ink-3">{{ f.requiredLocked || draftFieldMeta[f.key]?.required ? '必填' : '选填' }}</span>
          </button>
        </div>

        <!-- 通用控件卡片 (实例 id 预挂派生行 cards); 拖拽排序刀: 卡只动卡序, 不翻字段组位置 -->
        <div
          v-for="c in cards"
          :key="c.key"
          data-drag-row
          class="flex items-center gap-2.5 rounded-[10px] border px-3 py-2.5 transition"
          :class="selected === c.key ? 'border-accent bg-accent-soft' : 'border-line'"
        >
          <span
            v-oa-tip="'拖动换位'"
            data-test="drag-handle"
            class="shrink-0 cursor-grab touch-none text-ink-3 hover:text-ink"
            @pointerdown.prevent="drag.start"
          >
            <GripVertical class="h-3.5 w-3.5" />
          </span>
          <button
            class="min-w-0 flex-1 text-left"
            @click="selected = c.key"
          >
            <span class="text-[12.5px] font-semibold text-ink">{{ c.name }}</span>
            <span class="ml-2 text-[11px] text-ink-3">{{ c.typeName }}<template v-if="c.type === CUSTOM_CONTROL_NOTE"> · 灰底说明</template></span>
            <span class="ml-2 text-[11px] text-ink-3">{{ c.required ? '必填' : '选填' }}</span>
          </button>
          <button
            v-oa-tip="'移除控件'"
            class="btn xs danger shrink-0 px-1.5"
            @click="removeControl(c.key)"
          >
            <Trash2 class="h-3 w-3" />
          </button>
        </div>

        <!-- 组件组 (下位形态; 见上块注释) -->
        <div
          v-if="activeComponentOption && controlsFirstOn"
          data-drag-row
          class="overflow-hidden rounded-[10px] border border-line"
        >
          <div class="flex items-center gap-2 border-b border-line bg-panel-2/60 px-3 py-2">
            <span
              v-oa-tip="'拖动换位（换到控件区另一侧）'"
              data-test="drag-handle"
              class="shrink-0 cursor-grab touch-none text-ink-3 hover:text-ink"
              @pointerdown.prevent="drag.start"
            >
              <GripVertical class="h-3.5 w-3.5" />
            </span>
            <span class="text-[12.5px] font-semibold text-ink">业务组件 · {{ activeComponentOption.name }}</span>
            <span
              v-if="props.template.preset"
              class="text-[11px] text-ink-3"
            >系统预设 · 组件固定</span>
            <button
              v-if="!props.template.preset"
              v-oa-tip="'解绑组件：组内字段一并移除，重绑后需重新配置'"
              class="btn xs ml-auto"
              @click="detachOpen = true"
            >
              <Unplug class="mr-1 h-3 w-3" />解绑
            </button>
          </div>
          <button
            v-for="f in fields"
            :key="f.key"
            class="flex w-full items-center gap-2.5 border-b border-line/60 px-3 py-2 text-left transition last:border-0 hover:bg-accent-soft"
            :class="selected === f.key ? 'bg-accent-soft' : ''"
            :disabled="!f.input"
            @click="selectField(f)"
          >
            <span class="w-40 shrink-0 truncate text-[12.5px] text-ink">{{ draftFieldMeta[f.key]?.name || f.name }}</span>
            <span class="text-[11px] text-ink-3">{{ fieldBadge(f) }}</span>
            <span class="ml-auto text-[11px] text-ink-3">{{ f.requiredLocked || draftFieldMeta[f.key]?.required ? '必填' : '选填' }}</span>
          </button>
        </div>

        <!-- 添加控件 (画布底部入口) -->
        <button
          class="flex w-full items-center justify-center gap-1 rounded-[10px] border border-dashed border-accent/50 px-3 py-2.5 text-[12.5px] text-accent transition hover:bg-accent-soft"
          @click="libraryOpen = true"
        >
          <Plus class="h-3.5 w-3.5" />添加控件
        </button>
      </div>

      <!-- 右侧上下文设置 (editingFieldRow/editingCtrlKey 空安全, 不依赖模板窄化) -->
      <div class="w-64 shrink-0 rounded-[10px] border border-line p-3">
        <template v-if="editingFieldRow">
          <p class="mb-2 text-[12px] font-semibold text-ink">
            字段设置
          </p>
          <label class="mb-1.5 block text-[11.5px] font-semibold text-ink-2">控件名</label>
          <input
            class="inp h-8 w-full text-[12.5px]"
            maxlength="30"
            :disabled="!editingFieldRow.renameable"
            :value="draftFieldMeta[editingFieldRow.key]?.name ?? ''"
            :placeholder="editingFieldRow.name"
            @input="setFieldName(editingFieldRow.key, $event)"
          >
          <label class="mt-2.5 flex items-center gap-1.5 text-[12px] text-ink">
            <input
              class="h-4 w-4 accent-accent"
              type="checkbox"
              :disabled="editingFieldRow.requiredLocked"
              :checked="editingFieldRow.requiredLocked || draftFieldMeta[editingFieldRow.key]?.required"
              @input="setFieldRequired(editingFieldRow.key, $event)"
            >必填
          </label>
          <label class="mb-1.5 mt-2.5 block text-[11.5px] font-semibold text-ink-2">填写提示</label>
          <input
            class="inp h-8 w-full text-[12.5px]"
            maxlength="100"
            :disabled="!editingFieldRow.input"
            :value="draftFieldMeta[editingFieldRow.key]?.hint ?? ''"
            placeholder="发起页输入框 placeholder，可空"
            @input="setFieldHint(editingFieldRow.key, $event)"
          >
        </template>
        <template v-else-if="editingCtrlKey">
          <p class="mb-2 text-[12px] font-semibold text-ink">
            控件设置
          </p>
          <label class="mb-1.5 block text-[11.5px] font-semibold text-ink-2">控件名</label>
          <input
            class="inp h-8 w-full text-[12.5px]"
            maxlength="30"
            :value="draftMeta[editingCtrlKey]?.name ?? ''"
            :placeholder="ctrlInstanceName(editingCtrlKey)"
            @input="setCtrlName(editingCtrlKey, $event)"
          >
          <label
            v-if="editingCtrlType !== CUSTOM_CONTROL_NOTE
              && editingCtrlType !== CUSTOM_CONTROL_LINES"
            class="mt-2.5 flex items-center gap-1.5 text-[12px] text-ink"
          >
            <input
              class="h-4 w-4 accent-accent"
              type="checkbox"
              :checked="draftMeta[editingCtrlKey]?.required"
              @input="setCtrlRequired(editingCtrlKey, $event)"
            >必填
          </label>
          <template v-if="editingCtrlType === CUSTOM_CONTROL_NOTE">
            <label class="mb-1.5 mt-2.5 block text-[11.5px] font-semibold text-ink-2">说明内容</label>
            <OaTextarea
              maxlength="500"
              :model-value="draftMeta[editingCtrlKey]?.content ?? ''"
              placeholder="说明文字内容（发起页灰底展示）"
              @update:model-value="setCtrlContent(editingCtrlKey, $event)"
            />
          </template>
          <template v-else-if="editingCtrlType === CUSTOM_CONTROL_DICT_PICK">
            <label class="mb-1.5 mt-2.5 block text-[11.5px] font-semibold text-ink-2">绑定字典类型<span class="text-down">*</span></label>
            <OaSelect
              class="w-full"
              size="sm"
              :model-value="draftMeta[editingCtrlKey]?.dictType ?? ''"
              :options="dictTypeOptions"
              placeholder="选择字典"
              @update:model-value="setCtrlDictType(editingCtrlKey, $event)"
            />
            <label class="mb-1.5 mt-2.5 block text-[11.5px] font-semibold text-ink-2">填写提示</label>
            <input
              class="inp h-8 w-full text-[12.5px]"
              maxlength="100"
              :value="draftMeta[editingCtrlKey]?.hint ?? ''"
              placeholder="发起页输入框 placeholder，可空"
              @input="setCtrlHint(editingCtrlKey, $event)"
            >
          </template>
          <template v-else-if="editingCtrlType === CUSTOM_CONTROL_ATTACH">
            <label class="mb-1.5 mt-2.5 block text-[11.5px] font-semibold text-ink-2">附件数量上限</label>
            <input
              class="inp h-8 w-full text-[12.5px]"
              type="number"
              min="1"
              max="10"
              :value="draftMeta[editingCtrlKey]?.maxFiles ?? ''"
              placeholder="缺省 5，至多 10"
              @input="setCtrlMaxFiles(editingCtrlKey, $event)"
            >
            <label class="mb-1.5 mt-2.5 block text-[11.5px] font-semibold text-ink-2">填写提示</label>
            <input
              class="inp h-8 w-full text-[12.5px]"
              maxlength="100"
              :value="draftMeta[editingCtrlKey]?.hint ?? ''"
              placeholder="发起页提示，可空"
              @input="setCtrlHint(editingCtrlKey, $event)"
            >
          </template>
          <template v-else-if="editingCtrlType === CUSTOM_CONTROL_LINES">
            <!-- 报销预设行: 列由内置固定 (V252), 只读展示五列 (无编辑入口), 上方控件名照旧可改 -->
            <template v-if="!reimLinesLocked">
              <label class="mb-1.5 mt-2.5 block text-[11.5px] font-semibold text-ink-2">子控件（列）</label>
              <div
                v-for="(c, ci) in draftMeta[editingCtrlKey]?.children ?? []"
                :key="c.t"
                class="mb-2 rounded-[8px] border border-line p-2"
              >
                <div class="flex items-center gap-1.5">
                  <span class="text-[11px] text-ink-3">{{ ctrlDefaultName(ctrlTypeId(c.t)) }}</span>
                  <button
                    v-oa-tip="'删除子控件'"
                    class="btn xs danger ml-auto px-1"
                    @click="removeChild(editingCtrlKey, ci)"
                  >
                    <Trash2 class="h-3 w-3" />
                  </button>
                </div>
                <input
                  class="inp mt-1.5 h-7 w-full text-[12px]"
                  maxlength="30"
                  :value="c.name"
                  :placeholder="ctrlDefaultName(ctrlTypeId(c.t))"
                  @input="setChildName(editingCtrlKey, ci, $event)"
                >
                <label class="mt-1.5 flex items-center gap-1.5 text-[11.5px] text-ink">
                  <input
                    class="h-4 w-4 accent-accent"
                    type="checkbox"
                    :checked="c.required"
                    @input="setChildRequired(editingCtrlKey, ci, $event)"
                  >行内必填（每行该列必填）
                </label>
                <template v-if="ctrlTypeId(c.t) === CUSTOM_CONTROL_DICT_PICK">
                  <label class="mb-1 mt-1.5 block text-[11px] font-semibold text-ink-2">绑定字典类型<span class="text-down">*</span></label>
                  <OaSelect
                    class="w-full"
                    size="sm"
                    :model-value="c.dictType ?? ''"
                    :options="dictTypeOptions"
                    placeholder="选择字典"
                    @update:model-value="setChildDictType(editingCtrlKey, ci, $event)"
                  />
                </template>
                <template v-else-if="ctrlTypeId(c.t) === CUSTOM_CONTROL_ATTACH">
                  <label class="mb-1 mt-1.5 block text-[11px] font-semibold text-ink-2">每行附件上限</label>
                  <input
                    class="inp h-7 w-full text-[12px]"
                    type="number"
                    min="1"
                    max="10"
                    :value="c.maxFiles ?? ''"
                    placeholder="缺省 5，至多 10"
                    @input="setChildMaxFiles(editingCtrlKey, ci, $event)"
                  >
                </template>
              </div>
              <div class="flex flex-wrap gap-1.5">
                <button
                  v-for="o in childCandidates"
                  :key="o.v"
                  class="btn xs"
                  :title="`添加子控件：${o.t}`"
                  @click="addChild(editingCtrlKey, o.v)"
                >
                  <Plus class="mr-0.5 h-3 w-3" />{{ o.t }}
                </button>
              </div>
            </template>
            <template v-else>
              <ApprovalReimColumns />
            </template>
          </template>
          <template v-else>
            <label class="mb-1.5 mt-2.5 block text-[11.5px] font-semibold text-ink-2">填写提示</label>
            <input
              class="inp h-8 w-full text-[12.5px]"
              maxlength="100"
              :value="draftMeta[editingCtrlKey]?.hint ?? ''"
              placeholder="发起页输入框 placeholder，可空"
              @input="setCtrlHint(editingCtrlKey, $event)"
            >
          </template>
        </template>
        <p
          v-else
          class="text-[12px] text-ink-3"
        >
          选中左侧卡片后，在这里修改它的名称、必填与提示。
        </p>
      </div>
    </div>

    <div class="flex items-center gap-3">
      <p
        v-if="noteNeedsContent"
        class="text-[11.5px] text-down"
      >
        说明文字控件须填写说明内容后才能保存。
      </p>
      <button
        class="btn primary sm ml-auto"
        :disabled="busy || noteNeedsContent"
        @click="save"
      >
        保存表单设计
      </button>
    </div>
  </div>

  <ApprovalCtrlLibrary
    v-model:open="libraryOpen"
    :component="activeComponent"
    :preset="!!props.template.preset"
    :form-type="props.template.formType"
    :controls="draftControls"
    :fields="fields"
    @add-control="addControl"
    @attach="attach"
  />

  <ConfirmBox
    v-if="detachOpen"
    title="解绑业务组件"
    consequence="解绑后模板回到纯通用表单，组内字段设置一并移除（重绑后需重新配置）；已提交的审批单不受影响。"
    ok-text="确认解绑"
    @close="detachOpen = false"
    @ok="detach"
  />
</template>
