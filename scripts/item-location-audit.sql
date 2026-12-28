-- 在完成物品位置迁移的 ihomy 库中用只读账号执行。每行代表一个家庭，结果仅含标识与计数。
-- 各列可重叠。无图、仅文字和回库均为正常状态，不能直接据此批量清空坐标。
-- 凹多边形等实际边界仍由应用验证。核对异常关联时需要房屋管理者确认归属。
WITH anchors AS (
    SELECT i.family_id, i.mark_source, i.rel_x, i.rel_y,
           i.furniture_id IS NOT NULL AND i.room_id IS NOT NULL AS dual_anchor,
           i.furniture_id IS NULL AND i.room_id IS NULL AS text_only,
           (i.furniture_id IS NOT NULL AND f.id IS NULL)
               OR (i.room_id IS NOT NULL AND direct_room.id IS NULL)
               OR (f.room_id IS NOT NULL AND cabinet_room.id IS NULL)
               OR (IF(i.furniture_id IS NULL, direct_room.id, cabinet_room.id) IS NOT NULL
                   AND h.id IS NULL) AS broken_link,
           f.id IS NOT NULL AND (f.room_id IS NULL OR f.x IS NULL OR f.y IS NULL
               OR COALESCE(f.w, 0) <= 0 OR COALESCE(f.h, 0) <= 0) AS unplaced,
           i.rel_x BETWEEN 0 AND 1 AND i.rel_y BETWEEN 0 AND 1 AS valid_pair
    FROM family_item i
    LEFT JOIN family_furniture f ON f.id = i.furniture_id AND f.family_id = i.family_id
    LEFT JOIN family_room direct_room ON direct_room.id = i.room_id AND direct_room.family_id = i.family_id
    LEFT JOIN family_room cabinet_room ON cabinet_room.id = f.room_id AND cabinet_room.family_id = i.family_id
    LEFT JOIN family_house h ON h.family_id = i.family_id
        AND h.id = IF(i.furniture_id IS NULL, direct_room.house_id, cabinet_room.house_id)
)
SELECT family_id, COUNT(*) AS items,
       SUM(text_only) AS text_only, SUM(unplaced) AS in_unplaced_furniture,
       SUM(dual_anchor) AS dual_anchors, SUM(broken_link) AS broken_or_foreign_links,
       SUM(IF(mark_source IS NULL AND rel_x = 0.5 AND rel_y = 0.5, 1, 0)) AS legacy_centres,
       SUM(IF(mark_source IS NULL AND valid_pair AND (rel_x <> 0.5 OR rel_y <> 0.5), 1, 0)) AS legacy_other_points,
       SUM(IF((rel_x IS NOT NULL OR rel_y IS NOT NULL OR mark_source = 'MANUAL')
              AND NOT COALESCE(valid_pair, 0), 1, 0)) AS invalid_pairs,
       SUM(IF(mark_source = 'NONE' AND (rel_x IS NOT NULL OR rel_y IS NOT NULL), 1, 0)) AS points_with_none,
       SUM(IF(mark_source NOT IN ('NONE', 'MANUAL'), 1, 0)) AS unknown_sources,
       SUM(IF(mark_source = 'MANUAL' AND valid_pair, 1, 0)) AS manual_pairs
FROM anchors
GROUP BY family_id
ORDER BY family_id;
