-- 2026-12-22 规章制度权限改造: 菜单与权限树描述改名
--   kbfiles:   公司资料 → 规章制度 (菜单/页面/上传编辑/删除任意人四行描述)
--   kbfiletree: 公司资料树 → 云盘 (菜单/页面两行描述)
-- 只改 name 文案; id/parent_id/perms/path/component 与角色授权关系一概不动; 按 perms 定位幂等。
-- 字典名「公司资料类目」不做改名 (用户拍板)。

UPDATE sys_menu
   SET name = '规章制度'
 WHERE perms = 'menu:kbfiles';

UPDATE sys_menu
   SET name = '规章制度页（证照 / 制度 / 合同模板等公司级文件）'
 WHERE perms = 'page:kbfile';

UPDATE sys_menu
   SET name = '上传与编辑规章制度文件（含附件补传）'
 WHERE perms = 'act:kbfile.upload';

UPDATE sys_menu
   SET name = '删除任意人的规章制度文件'
 WHERE perms = 'act:kbfile.deleteAny';

UPDATE sys_menu
   SET name = '云盘'
 WHERE perms = 'menu:kbfiletree';

UPDATE sys_menu
   SET name = '云盘页（目录树上传下载）'
 WHERE perms = 'page:kbfiletree';