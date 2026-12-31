// 固定资产建档表单对齐 SRC 单测 (F126, diff-R16-fallback-sweep §9 · SRC Assets.vue:148-165,535-589)
// 覆盖: 建档校验拆条逐字与顺序 / 下拉标签「码 · 名」「id · 名称」/ 备注 textarea / 编号人工化 (2026-10-20:
// 编号必填手输 ≤32, 编辑只读; AS3 发号预览与「服务端分配」尾注已退役)
//       —— 视图层文案用扫描钉 (node 环境不 mount 组件); AS2 折旧下线, depReady/折旧预览两组已删
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock')) // L21 双轨接线后模块自挂不发网络, 显式钉 mock 轨
import { readFileSync } from 'node:fs'

// 2026-10-14 巨页拆分: 建档表单抽到 AssetFormModal, 扫描面=view+组件并集 (文案单源钉照旧)
const VIEW = readFileSync('src/views/assets/index.vue', 'utf8')
  + readFileSync('src/components/AssetFormModal.vue', 'utf8')

describe('建档表单文案扫描钉 (src/views/assets/index.vue)', () => {
  it('校验拆条逐字 (SRC Assets.vue:155,164-165 + 编号人工化两条), 名称在前两形态共用 —— 走查反馈后错误落字段旁红字 (formErr 存错字段键)', () => {
    expect(VIEW).toContain("formErr.value = badCode ? 'code' : badCodeLong ? 'codeLong' : badName ? 'name' : badOrg ? 'org' : badCat ? 'cat' : badDue ? 'due' : ''")
    expect(VIEW).toContain('编号必填')
    expect(VIEW).toContain('编号不能超过 32 个字符')
    expect(VIEW).toContain('名称必填')
    expect(VIEW).toContain('请选择使用部门')
    expect(VIEW).toContain('请选择资产类别')
    expect(VIEW).toContain(":error=\"formErr === 'code' ? '编号必填' : formErr === 'codeLong' ? '编号不能超过 32 个字符' : ''\"")
    expect(VIEW).toContain(":error=\"formErr === 'name' ? '名称必填' : ''\"")
    expect(VIEW).toContain(":error=\"formErr === 'org' ? '请选择使用部门' : ''\"")
    expect(VIEW).toContain(":error=\"formErr === 'cat' ? '请选择资产类别' : ''\"")
    expect(VIEW).not.toContain('名称不能为空')
    expect(VIEW).not.toContain('公司、资产类别、名称为必填')
    const iCode = VIEW.indexOf("formErr === 'code'")
    const iName = VIEW.indexOf("formErr === 'name'")
    const iOrg = VIEW.indexOf("formErr === 'org'")
    const iCat = VIEW.indexOf("formErr === 'cat'")
    expect(iCode).toBeGreaterThan(-1)
    expect(iName).toBeGreaterThan(-1)
    expect(iOrg).toBeGreaterThan(-1)
    expect(iCat).toBeGreaterThan(-1)
  })
  it('编号人工化: 新建手输 (必填星 + data-test 输入框), 编辑只读显 editId; 发号预览/「服务端分配」尾注已退役 (2026-11-02 提示文案精简: 编号 hint 退役)', () => {
    expect(VIEW).toContain('ref="codeInp"')
    expect(VIEW).toContain('v-model="form.code"')
    expect(VIEW).toContain('data-test="asset-code-input"')
    expect(VIEW).toContain(':value="editId"')
    expect(VIEW).toContain('disabled')
    expect(VIEW).not.toContain('formIdPreview')
    expect(VIEW).not.toContain('nextAssetId')
    expect(VIEW).not.toContain('最终号在保存时由服务端分配')
  })
  it('备注 textarea 走唯一档 (样式统一刀5: 换 OaTextarea, 高度/内滚由组件单源)', () => {
    // 唯一档收进 OaTextarea (min-h 72 / max-h 160 内滚 / 禁手拖); 消费方不再自带 class 串
    expect(VIEW).toMatch(/<OaTextarea\s+v-model="form\.note"/)
    expect(VIEW).not.toMatch(/<textarea\b/)
  })
  it('下拉标签: 资产类别 dictChipText「名字（英文标识）」(W2 换 id 面, SRC「码 · 名」退役; 选项 v=行 id), 使用项目走 projOptionText 词面单源 (2026-11-07 数据源单源刀: 「id · 名称」收编「名（id)」)', () => {
    // 换装 OaSelect (2026-11-05 统一刀): 类别选项拼装住 catSelectOpts, v=行 id、词面照旧 dictChipText
    expect(VIEW).toContain('{ v: c.id, t: dictChipText({ label: c.name, code: c.code }) }')
    // 使用项目挂 OaSelect (2026-11-05 统一刀): 词面吃 biz/proj 词面帮手, 值仍是行 id
    expect(VIEW).toContain('t: projOptionText(p)')
  })
})
