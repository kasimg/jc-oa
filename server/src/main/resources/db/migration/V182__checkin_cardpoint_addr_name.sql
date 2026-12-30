-- 打卡点 seed 备注翻真名: 真机采点核实坐标无误 (V173 占位时的「待真机采点校正」退役)
UPDATE hros_att_card_point
SET address_name = '公司总部'
WHERE name = '公司总部' AND address_name = '待真机采点校正' AND deleted = FALSE;
