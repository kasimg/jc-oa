-- V74: 结算单发起权单源收供应商 (2026-10-20 拍板) —— writeAcl /api/settle/bill-generate
--   bases 收 ["supplier"] 的同批数据值: 摘 admin(1)/pdirector(6)/bdirector(7)/gm(8)/odirector(12)
--   五个内部基线授予的 act:bill.gen (点与权限树 1052 节点保留, supplier(4) 角色持点过闸)。
--   seed auth.sql 五行同批摘 (防 seed 重放抹回); 修数/演示造数 = 门户账号或运行期临时授点。
--   V73 反向形状: jsonb 数组剔除带存在守卫, 未授过的不动。

UPDATE sys_field_data SET data = jsonb_set(data, '{points}',
    (SELECT jsonb_agg(p) FROM jsonb_array_elements(data->'points') p WHERE p <> '"act:bill.gen"'::jsonb))
WHERE biz_object = 'sysadmin.role' AND biz_id IN (1, 6, 7, 8, 12)
  AND jsonb_typeof(data->'points') = 'array'
  AND data->'points' @> '["act:bill.gen"]'::jsonb;
