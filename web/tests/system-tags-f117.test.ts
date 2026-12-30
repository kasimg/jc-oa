// 系统配置「标签维护」真抽屉 (F117, diff-R16 §7) — SRC pages/System.vue:593-620 + biz/dict.js 标签段
// 钉四层: ① biz/tags 规则单源 (tagItems/tagEditRows/tagUsage/tagsNext 六条校验序/tagRenames/renameTagsOn/tagRemoveWhy)
//         ② data/system.saveTagVals mock 轨内存覆写 (引用不换、新分类 push; API 轨的 /system/tagSave 见 system-wiring.test.ts)
//         ③ 种子形状与项目弹窗候选映射 (values={标识符,名称}[], 弹窗吃名称)
//         ④ 源码扫描钉: 旧「只切页签 0」死链不得复活、PROJ_TAGS 旧引用清除、抽屉文案在组件内
// 「N 处在用」/删除拦截/改名回显的视图分支 mock 种子 tags 全空不可达 → 逻辑由本文件 biz 层用例钉, UI 由探针 f117-vj.mjs 钉
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API，本文件钉的是 mock 轨写路径，须显式换轨才不发网络
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import {
  TAG_CODE_RE,
  renameTagsOn,
  tagEditRows,
  tagItems,
  tagNames,
  tagRemoveWhy,
  tagRenames,
  tagUsage,
  tagsNext,
  type TagEditRow,
} from '@/biz/tags'
import { PROJ_DATA_TYPES } from '@/data/projects'
import { SUPPLIERS } from '@/data/suppliers'
import { DICT_ROWS, SYS_TAG_GROUPS, saveTagVals } from '@/data/system'
import { injectSystemDemo } from './fixtures/system-demo'

// 2026-10-21 清零: 标签值出厂恒空，本测自带演示标签 (抽屉「N 处在用」/改名回显分支要有值才可达)
injectSystemDemo()

const root = join(fileURLToPath(import.meta.url), '..', '..')
const srcOf = (p: string): string => readFileSync(join(root, p), 'utf8')

describe('biz/tags · tagItems/tagNames (T2 翻案: 序号占位废除, 缺标识回归空串)', () => {
  it('裸字符串 (历史数据) 与空 v 一律 v=\'\'; {v,t} 透传; 空名丢弃', () => {
    expect(tagItems(['图像标注', '点云标注'])).toEqual([
      { v: '', t: '图像标注' },
      { v: '', t: '点云标注' },
    ])
    expect(tagItems([{ v: 'IMG', t: '图像标注' }, { v: '', t: '点云标注' }])).toEqual([
      { v: 'IMG', t: '图像标注' },
      { v: '', t: '点云标注' },
    ])
    expect(tagItems(['图像标注', '', '  '])).toEqual([{ v: '', t: '图像标注' }])
    expect(tagItems(null)).toEqual([])
    expect(tagNames(['图像标注'])).toEqual(['图像标注'])
  })
})

describe('biz/tags · tagEditRows (T2 翻案: v 空=未保存可补填, v 非空=已存锁死)', () => {
  it('缺标识 → wasV 空 (可补填); 有标识 → wasV=v (锁死)', () => {
    const rows = tagEditRows(['图像标注', { v: 'IMG', t: '图像标注' }])
    expect(rows[0]).toEqual({ v: '', t: '图像标注', was: '图像标注', wasV: '' })
    expect(rows[1]).toEqual({ v: 'IMG', t: '图像标注', was: '图像标注', wasV: 'IMG' })
  })
  it('真存过数字标识 ("3", TAG_CODE_RE 允许) 也锁在 —— 旧判据「v===序号」误判为占位可改, 新逻辑修正', () => {
    const rows = tagEditRows([{ v: '3', t: '老标签' }])
    expect(rows[0]).toEqual({ v: '3', t: '老标签', was: '老标签', wasV: '3' })
    expect(tagsNext([{ ...rows[0]!, t: '老标签改', v: '9' }])).toBe(
      '「老标签改」的标识符不能改（原来是 3）—— 标识符一经保存就固定，名称可以改',
    )
  })
})

describe('biz/tags · tagUsage / tagRemoveWhy (已挂上的标签不能删)', () => {
  it('项目与供应商的 tags 合并计数; 删除拦截文案逐字', () => {
    const projects = [{ tags: ['图像标注'] }, { tags: ['图像标注', '夜班'] }, { tags: [] }, {}]
    const suppliers = [{ tags: ['图像标注'] }, { tags: ['夜班'] }]
    const usage = tagUsage(projects, suppliers)
    expect(usage.get('图像标注')).toBe(3)
    expect(usage.get('夜班')).toBe(2)
    expect(tagRemoveWhy('图像标注', usage)).toBe('「图像标注」已经挂在 3 个项目 / 供应商上，不能删除')
    expect(tagRemoveWhy('中文', usage)).toBe('')
    expect(tagRemoveWhy('', usage)).toBe('')
  })
})

describe('biz/tags · tagsNext (SRC dict.js:256-273 校验序, 短路首命中)', () => {
  const row = (p: Partial<TagEditRow>): TagEditRow => ({ v: '', t: '', was: '', wasV: '', ...p })
  it('① 没填名称 (标识符空则显「（空）」)', () => {
    expect(tagsNext([row({ v: '2' })])).toBe('标识符 2 那一行还没填名称')
    expect(tagsNext([row({})])).toBe('标识符 （空） 那一行还没填名称')
  })
  it('② 没填标识符', () => {
    expect(tagsNext([row({ t: '图像标注' })])).toBe('「图像标注」还没填标识符 —— 标识符必填')
  })
  it('③ 标识符不合规 (TAG_CODE_RE: 字母数字-_ 最长 32)', () => {
    expect(TAG_CODE_RE.test(' IMG')).toBe(false)
    expect(TAG_CODE_RE.test('a'.repeat(33))).toBe(false)
    expect(TAG_CODE_RE.test('IMG_2')).toBe(true)
    expect(tagsNext([row({ t: '图像标注', v: 'img img' })])).toBe(
      '「图像标注」的标识符「img img」不合规 —— 只能用英文字母、数字、- 和 _，最长 32 位',
    )
  })
  it('④ 标识符重复 (大小写不敏感) — 甲方点名的校验句', () => {
    expect(tagsNext([row({ t: '图像标注', v: 'IMG' }), row({ t: '点云标注', v: 'img' })])).toBe(
      '标识符「img」重复了 —— 标识符要能唯一认出一个标签',
    )
  })
  it('⑤ 名称重复', () => {
    expect(tagsNext([row({ t: '图像标注', v: '1' }), row({ t: '图像标注', v: '2' })])).toBe('名称「图像标注」重复了')
  })
  it('⑥ 已固定的标识符不得改 (wasV 分支)', () => {
    expect(tagsNext([row({ t: '图像标注', v: 'IMG2', was: '图像标注', wasV: 'IMG' })])).toBe(
      '「图像标注」的标识符不能改（原来是 IMG）—— 标识符一经保存就固定，名称可以改',
    )
  })
  it('合法行回写 {v,t} (was/wasV 不落库)', () => {
    expect(tagsNext([row({ t: '图像标注', v: 'IMG', was: '图像标注', wasV: '' })])).toEqual([{ v: 'IMG', t: '图像标注' }])
  })
})

describe('biz/tags · tagRenames / renameTagsOn (改名清单与行级回写)', () => {
  it('改名清单只收「有旧名且真的改了」的行; 行级换名去重, 没变返回 null', () => {
    const renames = tagRenames([
      { v: '1', t: '图像标注（新）', was: '图像标注', wasV: '' },
      { v: '2', t: '夜班', was: '夜班', wasV: '' },
      { v: '', t: '新增', was: '', wasV: '' },
    ])
    expect(renames).toEqual([{ from: '图像标注', to: '图像标注（新）' }])
    expect(renameTagsOn({ tags: ['图像标注', '夜班', '图像标注'] }, renames)).toEqual(['图像标注（新）', '夜班'])
    expect(renameTagsOn({ tags: ['夜班'] }, renames)).toBeNull()
    expect(renameTagsOn({}, renames)).toBeNull()
  })
})

describe('data/system · SYS_TAG_GROUPS 形状 (夹具 tagVals 裸串 → 缺标识空串, T2 序号占位废)', () => {
  // 2026-10-21 清零: 分类壳常驻、值一律由后台 tagVals 键灌入 (原 22 项抓包标签进夹具)
  it('项目标签 22 项、缺标识 v 全空串、名称列表供项目弹窗消费', () => {
    expect(SYS_TAG_GROUPS.map((g) => g.name)).toEqual(['项目标签'])
    const values = SYS_TAG_GROUPS[0]!.values
    expect(values).toHaveLength(22)
    expect(values[0]).toEqual({ v: '', t: '图像标注' })
    expect(values.map((x) => x.t)).toContain('ISO 认证')
    expect(SYS_TAG_GROUPS[0]!.values.every((x) => x.v === '')).toBe(true)
  })
})

describe('data/system · saveTagVals (mock 轨内存覆写, 引用不换)', () => {
  it('同名组原地覆写 (捕获引用同步可见), 新分类 push; 不发网络', async () => {
    const group = SYS_TAG_GROUPS.find((g) => g.name === '项目标签')!
    const captured = group.values
    const before = PROJ_DATA_TYPES.length
    await saveTagVals('项目标签', [{ v: 'IMG', t: '图像标注（新）' }])
    expect(group.values).toBe(captured)
    expect(captured).toEqual([{ v: 'IMG', t: '图像标注（新）' }])
    await saveTagVals('客户标签', [{ v: '1', t: '重点客户' }])
    expect(SYS_TAG_GROUPS.map((g) => g.name)).toEqual(['项目标签', '客户标签'])
    // 供应商种子 4 档全带非空 tags (抓包形态) → 抽屉的「N 处在用」/删除拦截/改名回显在 mock 轨可达; 项目种子 tags 恒空
    expect(SUPPLIERS.filter((s) => s.tags.length).map((s) => s.id)).toEqual(['S001', 'S002', 'S003', 'S004'])
    expect(tagUsage([], SUPPLIERS).get('语音转写')).toBe(1)
    expect(PROJ_DATA_TYPES.length).toBe(before)
    // 还原种子 (缺标识空串, T2 后种子形状), 避免污染同文件其他用例
    saveTagVals('项目标签', [
      { v: '', t: '图像标注' }, { v: '', t: '点云标注' }, { v: '', t: '语音转写' }, { v: '', t: '数据采集' },
      { v: '', t: '算法外包' }, { v: '', t: '文本标注' }, { v: '', t: '自动驾驶' }, { v: '', t: '短视频' },
      { v: '', t: '电商' }, { v: '', t: '医疗影像' }, { v: '', t: '中文' }, { v: '', t: '英文' },
      { v: '', t: '方言' }, { v: '', t: '东南亚语种' }, { v: '', t: '24h 排班' }, { v: '', t: '夜班' },
      { v: '', t: '千人级' }, { v: '', t: '百人级' }, { v: '', t: '自有团队' }, { v: '', t: '众包平台' },
      { v: '', t: '保密协议' }, { v: '', t: 'ISO 认证' },
    ])
    SYS_TAG_GROUPS.splice(SYS_TAG_GROUPS.findIndex((g) => g.name === '客户标签'), 1)
    expect(SYS_TAG_GROUPS).toHaveLength(1)
    expect(DICT_ROWS.find((r) => r.code === 'tagCat')!.values).toEqual(['项目标签'])
  })
})

describe('F117 · 源码扫描钉 (防旧死链复活 / 防第二真相)', () => {
  it('标签维护入口住字典 tagVals 行, 行内直弹真抽屉 (SysTagTab 页签 2026-11-04 裁撤)', () => {
    const view = srcOf('src/components/SysDictTab.vue')
    expect(view).toContain("tagEdit.value = row.code.slice('tagVals.'.length)")
    expect(view).toContain('<SysTagDrawer')
    expect(view).not.toContain("emit('goTag')") // 旧「跳标签页签」死链不复活
  })
  it('抽屉文案在 SysTagDrawer 组件内 (badge/placeholder/保存 toast; 副题与提示块文案 2026-11-02 精简退役)', () => {
    const drawer = srcOf('src/components/SysTagDrawer.vue')
    expect(drawer).toContain('处在用')
    expect(drawer).toContain('placeholder="如 IMG"')
    expect(drawer).toContain('「${props.cat}」已保存')
  })
  it('项目两弹窗不再直接消费 values 元素当字符串 (旧 PROJ_TAGS 清除)', () => {
    expect(srcOf('src/components/ProjNewModal.vue')).not.toContain('PROJ_TAGS')
    expect(srcOf('src/components/ProjEditDrawer.vue')).not.toContain('PROJ_TAGS')
    expect(srcOf('src/components/ProjNewModal.vue')).toContain('projTagNames')
    expect(srcOf('src/components/ProjEditDrawer.vue')).toContain('projTagNames')
  })
})
