<script setup lang="ts">
// 组件工作台 · 信息与树节 — KvGrid V2 分节信息卡 / DeptTree 部门树 / FilterAside 快速筛选栏。
// 2026-11-16 三轮定案: 树点整行 = 折叠/展开 + 选中 (箭头仅视觉, lucide); 筛选栏收起态整条可点展开。
// 数据一律组件内 mock; FilterAside 可独立渲染 (defineModel 自足), 无需外部状态。
import { shallowRef } from 'vue'
import DeptTree from '@/components/DeptTree.vue'
import type { DeptTreeNode } from '@/components/DeptTree.vue'
import FilterAside from '@/components/FilterAside.vue'
import type { AsideGroup } from '@/components/FilterAside.vue'
import KvGrid from '@/components/KvGrid.vue'
import PaneRow from '@/components/PaneRow.vue'
import AttachBox from '@/components/AttachBox.vue'
import type { AttachFile } from '@/components/AttachBox.vue'
import type { KvSectionData } from '@/components/KvGrid.vue'

/** 附件 mock: AttachBox 是文件清单/下载行唯一展示样板 (模板映射表行); url 空串 = 演示档 · 无原件 */
const demoFiles: AttachFile[] = [
  { name: '园林养护合同-武汉城建-2026.pdf', size: 2_483_112, url: '' },
  { name: '营业执照副本.jpg', size: 356_400, url: '' },
  { name: '验收单-绿化一期.xlsx', size: 18_944, url: '' },
]

/** 分组形态 mock (页面模板统一 刀0): 每组一个分组头; 空组显「无附件」不消失 */
const demoGroups: { title: string, files: AttachFile[] }[] = [
  {
    title: '营业执照',
    files: [
      { name: '营业执照副本.jpg', size: 356_400, url: '' },
      { name: '开户许可证.pdf', size: 512_000, url: '' },
    ],
  },
  { title: '资质证书', files: [] },
]

/** 客户信息 mock: V2 分节 (每节字段 ≤6, 长值自动 wide 占两格); 两节各 5 字段避免孤行 */
const custSections: KvSectionData[] = [
  {
    title: '基本信息',
    items: [
      { k: '客户名称', v: '武汉城建集团有限公司' },
      { k: '简称', v: '武汉城建' },
      { k: '行业', v: '建筑施工' },
      { k: '规模', v: '1000-5000 人' },
      { k: '简介', v: '市属国有企业，主营市政工程与房地产开发，与我司合作园林景观与绿化养护两类业务。' },
    ],
  },
  {
    title: '联系与资质',
    items: [
      { k: '联系人', v: '周经理' },
      { k: '电话', v: '138****6688' },
      { k: '邮箱', v: 'zhou@whcj.example' },
      { k: '资质等级', v: '市政公用工程施工总承包壹级' },
      { k: '资质有效期', v: '2028-06-30' },
    ],
  },
]

/** 部门树 mock: 3 层, badgeOf 只给选中行出「N 人」附注 */
const deptNodes: DeptTreeNode[] = [
  {
    id: 'root',
    name: '嘉创科技',
    children: [
      { id: 'd1', name: '总经理办公室' },
      {
        id: 'd2',
        name: '研发中心',
        children: [
          { id: 'd21', name: '前端组' },
          { id: 'd22', name: '后端组' },
          { id: 'd23', name: '测试组' },
        ],
      },
      { id: 'd3', name: '财务部' },
      { id: 'd4', name: '行政部' },
    ],
  },
]

const HEADCOUNT: Record<string, string> = {
  root: '186 人',
  d1: '8 人',
  d2: '64 人',
  d21: '22 人',
  d22: '30 人',
  d23: '12 人',
  d3: '11 人',
  d4: '9 人',
}

const deptSelected = shallowRef('d2')

/** 筛选栏行尾计数 mock */
const ASIDE_COUNT: Record<string, string> = { '进行中': '12 个', '已完结': '18 个', '已搁置': '2 个' }

const asideGroups: AsideGroup[] = [
  { key: 'state', title: '项目状态', options: ['进行中', '已完结', '已搁置'], note: (o) => ASIDE_COUNT[o] ?? '' },
  { key: 'type', title: '项目类型', options: ['市政', '房建', '园林', '运维'] },
]
const asideSelected = shallowRef<Record<string, string[]>>({})
</script>

<template>
  <section id="infotree">
    <h3 class="text-[15px] font-bold text-ink">
      信息与树
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      KvGrid = 键值摘要网格（V2 分节）; DeptTree = 选择树（点整行 = 折叠/展开 + 选中）; FilterAside = 快速筛选栏（收起态整条可点展开）; AttachBox = 附件清单（文件名 + 尺寸 + 下载行唯一样板）。
    </p>

    <div class="mt-4">
      <KvGrid :sections="custSections" />
    </div>

    <div class="mt-4">
      <div class="mb-2 text-[12px] font-bold text-ink-3">
        附件盒（AttachBox · 演示档无原件，真附件行带下载钮）
      </div>
      <AttachBox :model-value="demoFiles" />
    </div>

    <!-- 分组形态 (页面模板统一 刀0): 传 groups 逐组出分组头 + 文件行, 空组显「无附件」;
         右侧 = 不传 groups 的旧形态, 走 modelValue 单列表, 渲染与分组能力上线前逐字一致 -->
    <div class="mt-4">
      <div class="mb-2 text-[12px] font-bold text-ink-3">
        附件盒分组（groups · 一组 2 个文件、一组空显「无附件」；右侧为不传 groups 的旧形态）
      </div>
      <PaneRow template="half">
        <AttachBox :groups="demoGroups" />
        <AttachBox :model-value="demoFiles.slice(0, 2)" />
      </PaneRow>
    </div>

    <div class="mt-4">
      <PaneRow template="half">
        <div>
          <div class="mb-2 text-[12px] font-bold text-ink-3">
            部门树（点整行折叠/展开）
          </div>
          <DeptTree
            v-model:selected="deptSelected"
            :nodes="deptNodes"
            :badge-of="(n: DeptTreeNode) => HEADCOUNT[n.id] ?? ''"
          />
        </div>
        <div>
          <div class="mb-2 text-[12px] font-bold text-ink-3">
            快速筛选栏（可收窄，窄条整条可点展开）
          </div>
          <FilterAside
            v-model:selected="asideSelected"
            :groups="asideGroups"
          />
        </div>
      </PaneRow>
    </div>
  </section>
</template>
