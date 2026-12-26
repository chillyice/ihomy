package top.ihomy.app.nativeclient.features.tree

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// 家谱关系图布局:把扁平成员(父/母/配偶)归一化为夫妻单元,再按「世代分层」排布。
// 与 frontend/src/utils/familyGraph.js 保持同一套算法,输出纯坐标数据由 Compose 渲染。

private const val CARD_WIDTH = 108.0
private const val CARD_HEIGHT = 104.0
private const val SPOUSE_GAP = 16.0
private const val SIBLING_GAP = 28.0
private const val LEVEL_GAP = 96.0
private const val ROOT_GAP = 64.0
private const val PADDING = 32.0
private const val BUS_OFFSET = 20.0
private const val BUS_LANE_GAP = 9.0
private const val BUS_LANES = 4

data class ParentRef(val id: Long, val role: String)

class NormalizedFamily(
    val byId: LinkedHashMap<Long, TreeMember>,
    val spouseOf: Map<Long, MutableSet<Long>>,
    val parentsOf: Map<Long, List<ParentRef>>,
    val childrenOf: Map<Long, List<Long>>,
    val orphanLinks: Int,
)

data class GraphPoint(val x: Double, val y: Double)

class FamilyUnit(
    val id: Long,
    val memberIds: List<Long>,
    var x: Double = 0.0,
    var y: Double = 0.0,
    var width: Double = 0.0,
    var depth: Int = 0,
    var level: Int = 0,
)

data class GraphNode(
    val id: Long,
    val x: Double,
    val y: Double,
    val cx: Double,
    val cy: Double,
    val width: Double,
    val height: Double,
    val unitId: Long,
)

data class GraphEdge(
    val key: String,
    val type: String,
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val unitId: Long? = null,
    val memberIds: List<Long> = emptyList(),
    val heartX: Double = 0.0,
    val heartY: Double = 0.0,
    val curveTop: Double? = null,
    val primary: Boolean = false,
    val fromUnitId: Long? = null,
    val toUnitId: Long? = null,
    val memberId: Long? = null,
    val parentIds: List<Long> = emptyList(),
    val points: List<GraphPoint> = emptyList(),
)

data class GraphStats(
    val people: Int = 0,
    val units: Int = 0,
    val spousePairs: Int = 0,
    val parentLinks: Int = 0,
    val orphanLinks: Int = 0,
)

class FamilyGraph(
    val width: Double,
    val height: Double,
    val nodes: Map<Long, GraphNode>,
    val units: List<FamilyUnit>,
    val edges: List<GraphEdge>,
    val normalized: NormalizedFamily,
    val stats: GraphStats,
)

data class RelationPayload(val fromId: Long, val toId: Long, val kind: String)

data class RelationPayloadResult(
    val payload: RelationPayload? = null,
    val needGenderOf: Long? = null,
)

data class ShortestPath(
    val distance: Int,
    val edgeKeys: Set<String>,
    val nodeIds: Set<Long>,
)

/** 关系归一化:只保留真实存在的人;配偶按双向处理;统计指向缺失成员的关联。 */
fun normalizeFamily(members: List<TreeMember>): NormalizedFamily {
    val byId = LinkedHashMap<Long, TreeMember>()
    for (m in members) {
        byId[m.id] = m
    }

    val spouseOf = LinkedHashMap<Long, MutableSet<Long>>()
    val parentsOf = LinkedHashMap<Long, MutableList<ParentRef>>()
    val childrenOf = LinkedHashMap<Long, MutableList<Long>>()
    for (id in byId.keys) {
        spouseOf[id] = LinkedHashSet()
        parentsOf[id] = mutableListOf()
        childrenOf[id] = mutableListOf()
    }

    var orphanLinks = 0
    for (m in byId.values) {
        val spouseId = m.spouseId
        if (spouseId != null && spouseId != 0L && spouseId != m.id) {
            if (byId.containsKey(spouseId)) {
                spouseOf[m.id]?.add(spouseId)
                spouseOf[spouseId]?.add(m.id)
            } else {
                orphanLinks += 1
            }
        }
        val seen = HashSet<Long>()
        val refs = listOf("father" to m.fatherId, "mother" to m.motherId)
        for ((role, pid) in refs) {
            if (pid == null || pid == 0L) continue
            if (pid == m.id || seen.contains(pid)) continue
            if (!byId.containsKey(pid)) {
                orphanLinks += 1
                continue
            }
            seen.add(pid)
            parentsOf[m.id]?.add(ParentRef(pid, role))
            childrenOf[pid]?.add(m.id)
        }
    }

    return NormalizedFamily(byId, spouseOf, parentsOf, childrenOf, orphanLinks)
}

private fun genderRank(m: TreeMember?): Int = when (m?.gender) {
    1 -> 0
    2 -> 1
    else -> 2
}

private class UnitBuildResult(
    val units: LinkedHashMap<Long, FamilyUnit>,
    val unitOfPerson: Map<Long, Long>,
)

/** 夫妻并为一个单元(一人最多一位配偶,仍用并集兼容脏数据里的多配偶)。 */
private fun buildUnits(normalized: NormalizedFamily): UnitBuildResult {
    val parent = HashMap<Long, Long>()
    fun find(id: Long): Long {
        var root = id
        while (true) {
            val p = parent[root] ?: break
            if (p == root) break
            root = p
        }
        var cur = id
        while (true) {
            val p = parent[cur] ?: break
            if (p == cur) break
            parent[cur] = root
            cur = p
        }
        return root
    }

    fun union(a: Long, b: Long) {
        val ra = find(a)
        val rb = find(b)
        if (ra != rb) parent[rb] = ra
    }

    for (id in normalized.byId.keys) parent[id] = id
    for ((id, spouses) in normalized.spouseOf) {
        for (sid in spouses) union(id, sid)
    }

    val groups = LinkedHashMap<Long, MutableList<Long>>()
    for (id in normalized.byId.keys) {
        val root = find(id)
        groups.getOrPut(root) { mutableListOf() }.add(id)
    }

    val units = LinkedHashMap<Long, FamilyUnit>()
    val unitOfPerson = HashMap<Long, Long>()
    for ((root, ids) in groups) {
        val memberIds = ids.sortedWith(
            compareBy<Long> { genderRank(normalized.byId[it]) }.thenBy { it },
        )
        val unit = FamilyUnit(id = root, memberIds = memberIds)
        units[root] = unit
        for (id in memberIds) unitOfPerson[id] = root
    }
    return UnitBuildResult(units, unitOfPerson)
}

/**
 * 每个单元的父单元分组:一个单元最多两组(男方父母 / 女方父母)。
 * byMember 记录「本单元里哪位成员」通过这条关系挂上去,用于把线连到具体那张卡片。
 */
private fun collectParentGroups(
    normalized: NormalizedFamily,
    units: Map<Long, FamilyUnit>,
    unitOfPerson: Map<Long, Long>,
): LinkedHashMap<Long, LinkedHashMap<Long, LinkedHashMap<Long, LinkedHashSet<Long>>>> {
    val groupsOf = LinkedHashMap<Long, LinkedHashMap<Long, LinkedHashMap<Long, LinkedHashSet<Long>>>>()
    for (unit in units.values) {
        val perUnit = LinkedHashMap<Long, LinkedHashMap<Long, LinkedHashSet<Long>>>()
        for (memberId in unit.memberIds) {
            for (p in normalized.parentsOf[memberId].orEmpty()) {
                val parentUnitId = unitOfPerson[p.id] ?: continue
                if (parentUnitId == unit.id) continue
                val byMember = perUnit.getOrPut(parentUnitId) { LinkedHashMap() }
                byMember.getOrPut(memberId) { LinkedHashSet() }.add(p.id)
            }
        }
        if (perUnit.isNotEmpty()) groupsOf[unit.id] = perUnit
    }
    return groupsOf
}

private class DfsFrame(val id: Long, var index: Int)

/** DFS 标记回边:脏数据成环时丢掉成环的那条关系,后续世代分层才有拓扑序。 */
private fun dropBackEdges(
    unitList: List<FamilyUnit>,
    childUnitsOf: Map<Long, List<Long>>,
): Set<String> {
    val color = HashMap<Long, Int>()
    for (u in unitList) color[u.id] = 0
    val dropped = HashSet<String>()
    for (root in unitList) {
        if ((color[root.id] ?: 0) != 0) continue
        val stack = mutableListOf(DfsFrame(root.id, 0))
        color[root.id] = 1
        while (stack.isNotEmpty()) {
            val top = stack.last()
            val kids = childUnitsOf[top.id].orEmpty()
            if (top.index >= kids.size) {
                color[top.id] = 2
                stack.removeAt(stack.lastIndex)
                continue
            }
            val kid = kids[top.index]
            top.index += 1
            when (color[kid] ?: 0) {
                1 -> dropped.add("$kid>${top.id}")
                0 -> {
                    color[kid] = 1
                    stack.add(DfsFrame(kid, 0))
                }
            }
        }
    }
    return dropped
}

private data class Measure(val width: Double, val height: Double)
private data class PlaceSpot(val x: Double, val y: Double, val level: Int)
private data class LayoutResult(
    val pos: Map<Long, PlaceSpot>,
    val width: Double,
    val height: Double,
)

/**
 * 递归铺排:以「主血亲树」为准 —— 父母居中于子女块,子女按录入序从左到右。
 * 姻亲单元不再单独成树,而是占用宿主单元那一行的右侧槽位。
 */
private fun layoutForest(
    unitList: List<FamilyUnit>,
    parentUnitsOf: Map<Long, List<Long>>,
    primaryChildrenOf: Map<Long, List<Long>>,
    satellitesOf: (Long) -> List<Long>,
    units: Map<Long, FamilyUnit>,
    unitWidth: (FamilyUnit) -> Double,
): LayoutResult {
    fun slotWidthOf(id: Long): Double {
        val own = unitWidth(units[id] ?: return 0.0)
        var satellitesWidth = 0.0
        for (c in primaryChildrenOf[id].orEmpty()) {
            for (sat in satellitesOf(c)) {
                val satUnit = units[sat] ?: continue
                satellitesWidth += unitWidth(satUnit) + SIBLING_GAP
            }
        }
        return own + satellitesWidth
    }

    val measureOf = HashMap<Long, Measure>()
    fun measure(id: Long, stack: MutableSet<Long>): Measure {
        measureOf[id]?.let { return it }
        val unit = units[id] ?: return Measure(0.0, CARD_HEIGHT)
        if (stack.contains(id)) return Measure(unitWidth(unit), CARD_HEIGHT)
        stack.add(id)
        val kids = primaryChildrenOf[id].orEmpty()
        val infos = kids.map { measure(it, stack) }
        val kidsWidth = infos.sumOf { it.width } + max(0, kids.size - 1) * SIBLING_GAP
        val info = Measure(
            width = max(slotWidthOf(id), kidsWidth),
            height = CARD_HEIGHT + if (kids.isNotEmpty()) LEVEL_GAP + infos.maxOf { it.height } else 0.0,
        )
        stack.remove(id)
        measureOf[id] = info
        return info
    }

    val pos = HashMap<Long, PlaceSpot>()
    fun place(id: Long, left: Double, top: Double, level: Int) {
        if (pos.containsKey(id)) return
        val unit = units[id] ?: return
        val info = measure(id, HashSet())
        val own = unitWidth(unit)
        val kids = primaryChildrenOf[id].orEmpty()
        val infos = kids.map { measure(it, HashSet()) }
        val kidsWidth = infos.sumOf { it.width } + max(0, kids.size - 1) * SIBLING_GAP
        val slotLeft = left + (info.width - slotWidthOf(id)) / 2
        pos[id] = PlaceSpot(slotLeft, top, level)

        // 姻亲块:紧跟宿主,占同一行右侧
        var satCursor = slotLeft + own + SIBLING_GAP
        for (c in kids) {
            for (sat in satellitesOf(c)) {
                if (pos.containsKey(sat)) continue
                pos[sat] = PlaceSpot(satCursor, top, level)
                satCursor += unitWidth(units[sat] ?: continue) + SIBLING_GAP
            }
        }

        var cursor = left + (info.width - kidsWidth) / 2
        kids.forEachIndexed { index, c ->
            place(c, cursor, top + CARD_HEIGHT + LEVEL_GAP, level + 1)
            cursor += infos[index].width + SIBLING_GAP
        }
    }

    val satelliteIds = HashSet<Long>()
    for (unit in unitList) {
        for (sat in satellitesOf(unit.id)) satelliteIds.add(sat)
    }
    val roots = unitList.filter { u ->
        parentUnitsOf[u.id].orEmpty().isEmpty() && !satelliteIds.contains(u.id)
    }

    var cursor = PADDING
    var maxHeight = CARD_HEIGHT
    for (root in roots) {
        val info = measure(root.id, HashSet())
        place(root.id, cursor, PADDING, 0)
        cursor += info.width + ROOT_GAP
        maxHeight = max(maxHeight, info.height)
    }
    // 脏数据里可能留下没挂上任何树的单元(如姻亲的宿主本身缺失),兜底各自成根
    for (unit in unitList) {
        if (pos.containsKey(unit.id)) continue
        val info = measure(unit.id, HashSet())
        place(unit.id, cursor, PADDING, 0)
        cursor += info.width + ROOT_GAP
        maxHeight = max(maxHeight, info.height)
    }

    val width = max(PADDING * 2, cursor - ROOT_GAP + PADDING)
    val height = maxHeight + PADDING * 2
    return LayoutResult(pos, width, height)
}

/** 直上直下的三折线点串(起点→总线→终点)。 */
private fun orthPoints(x1: Double, y1: Double, x2: Double, y2: Double, busY: Double): List<GraphPoint> {
    if (abs(x1 - x2) < 0.5) {
        return listOf(GraphPoint(x1, y1), GraphPoint(x2, y2))
    }
    return listOf(
        GraphPoint(x1, y1),
        GraphPoint(x1, busY),
        GraphPoint(x2, busY),
        GraphPoint(x2, y2),
    )
}

/** 生成家谱图布局。 */
fun buildFamilyGraph(members: List<TreeMember>): FamilyGraph {
    val normalized = normalizeFamily(members)
    val built = buildUnits(normalized)
    val units = built.units
    val unitOfPerson = built.unitOfPerson
    val unitList = units.values.toList()
    if (unitList.isEmpty()) {
        return FamilyGraph(
            width = 0.0,
            height = 0.0,
            nodes = emptyMap(),
            units = emptyList(),
            edges = emptyList(),
            normalized = normalized,
            stats = GraphStats(orphanLinks = normalized.orphanLinks),
        )
    }

    fun unitWidth(unit: FamilyUnit): Double =
        unit.memberIds.size * CARD_WIDTH + max(0, unit.memberIds.size - 1) * SPOUSE_GAP

    val groupsOf = collectParentGroups(normalized, units, unitOfPerson)

    // 父 → 子 的邻接表(去重),先断环再分层
    val childUnitsOf = LinkedHashMap<Long, MutableList<Long>>()
    for ((childUnitId, perUnit) in groupsOf) {
        for (parentUnitId in perUnit.keys) {
            childUnitsOf.getOrPut(parentUnitId) { mutableListOf() }.add(childUnitId)
        }
    }
    val dropped = dropBackEdges(unitList, childUnitsOf)
    for (parentUnitId in childUnitsOf.keys.toList()) {
        val kids = childUnitsOf[parentUnitId].orEmpty()
        childUnitsOf[parentUnitId] = kids.filter { kid -> !dropped.contains("$parentUnitId>$kid") }.toMutableList()
    }
    val parentUnitsOf = LinkedHashMap<Long, MutableList<Long>>()
    for ((parentUnitId, kids) in childUnitsOf) {
        for (kid in kids) {
            parentUnitsOf.getOrPut(kid) { mutableListOf() }.add(parentUnitId)
        }
    }

    // 主血亲挂点:每个单元的第一组父母(本人一侧,即男方父母)。铺排以这棵树为骨架。
    val primaryParentOf = LinkedHashMap<Long, Long>()
    for ((childUnitId, perUnit) in groupsOf) {
        val usable = perUnit.keys.filter { parentUnitId -> !dropped.contains("$parentUnitId>$childUnitId") }
        if (usable.isNotEmpty()) primaryParentOf[childUnitId] = usable[0]
    }
    val primaryChildrenOf = LinkedHashMap<Long, MutableList<Long>>()
    for ((kid, parentUnitId) in primaryParentOf) {
        primaryChildrenOf.getOrPut(parentUnitId) { mutableListOf() }.add(kid)
    }

    fun isSatellite(id: Long): Boolean {
        val kids = childUnitsOf[id].orEmpty()
        if (kids.size != 1 || parentUnitsOf[id].orEmpty().isNotEmpty()) return false
        val primaryParentOfKid = primaryParentOf[kids[0]]
        return primaryParentOfKid != null && primaryParentOfKid != id
    }

    fun satellitesOf(id: Long): List<Long> = parentUnitsOf[id].orEmpty().filter { isSatellite(it) }

    val layout = layoutForest(
        unitList = unitList,
        parentUnitsOf = parentUnitsOf,
        primaryChildrenOf = primaryChildrenOf,
        satellitesOf = ::satellitesOf,
        units = units,
        unitWidth = ::unitWidth,
    )
    val width = layout.width
    val height = layout.height

    // 落坐标:单元 → 卡片
    val nodes = LinkedHashMap<Long, GraphNode>()
    val placed = mutableListOf<FamilyUnit>()
    for (unit in unitList) {
        val spot = layout.pos[unit.id] ?: continue
        val unitW = unitWidth(unit)
        unit.x = spot.x
        unit.y = spot.y
        unit.width = unitW
        unit.depth = spot.level
        unit.level = spot.level
        placed.add(unit)
        unit.memberIds.forEachIndexed { index, memberId ->
            val x = spot.x + index * (CARD_WIDTH + SPOUSE_GAP)
            nodes[memberId] = GraphNode(
                id = memberId,
                x = x,
                y = spot.y,
                cx = x + CARD_WIDTH / 2,
                cy = spot.y + CARD_HEIGHT / 2,
                width = CARD_WIDTH,
                height = CARD_HEIGHT,
                unitId = unit.id,
            )
        }
    }

    val edges = mutableListOf<GraphEdge>()

    // 夫妻线:相邻卡片画一条横线;脏数据出现三人及以上同单元时,远距离夫妻画弧线
    for (unit in placed) {
        if (unit.memberIds.size < 2) continue
        unit.memberIds.forEachIndexed { i, id ->
            unit.memberIds.forEachIndexed { j, other ->
                if (j <= i) return@forEachIndexed
                if (normalized.spouseOf[id]?.contains(other) != true) return@forEachIndexed
                val leftNode = nodes[id] ?: return@forEachIndexed
                val rightNode = nodes[other] ?: return@forEachIndexed
                val adjacent = j == i + 1
                val x1 = leftNode.x + leftNode.width
                val x2 = rightNode.x
                val y1 = leftNode.y + leftNode.height / 2
                var edge = GraphEdge(
                    key = "s-${unit.id}-$id-$other",
                    type = "spouse",
                    x1 = x1,
                    y1 = y1,
                    x2 = x2,
                    y2 = rightNode.y + rightNode.height / 2,
                    unitId = unit.id,
                    memberIds = listOf(id, other),
                    heartX = (x1 + x2) / 2,
                    heartY = y1 - 7,
                )
                if (!adjacent) {
                    val top = leftNode.y - 4
                    edge = edge.copy(curveTop = top, heartY = top + 4)
                }
                edges.add(edge)
            }
        }
    }

    // 亲子线:从「夫妻横线中点」(单人取卡片下沿)垂到本行下方的总线,再横到子女卡片正上方落下。
    val rowBottomOf = { level: Int -> PADDING + level * (CARD_HEIGHT + LEVEL_GAP) + CARD_HEIGHT }
    val junctionOf = { unit: FamilyUnit ->
        if (unit.memberIds.size >= 2) {
            val first = nodes[unit.memberIds[0]]
            val second = nodes[unit.memberIds[1]]
            if (first != null && second != null) {
                Pair((first.x + first.width + second.x) / 2, first.y + first.height / 2)
            } else {
                val only = nodes[unit.memberIds[0]]
                Pair(only?.cx ?: 0.0, (only?.y ?: 0.0) + (only?.height ?: 0.0))
            }
        } else {
            val only = nodes[unit.memberIds[0]]
            Pair(only?.cx ?: 0.0, (only?.y ?: 0.0) + (only?.height ?: 0.0))
        }
    }

    val busYOf = HashMap<Long, Double>()
    val laneCount = HashMap<Int, Int>()
    for (unit in placed) {
        val kids = childUnitsOf[unit.id].orEmpty()
        if (kids.isEmpty()) continue
        val lane = (laneCount[unit.level] ?: 0) % BUS_LANES
        laneCount[unit.level] = (laneCount[unit.level] ?: 0) + 1
        busYOf[unit.id] = rowBottomOf(unit.level) + BUS_OFFSET + lane * BUS_LANE_GAP
    }

    val laneX = { x1: Double, x2: Double ->
        if ((x1 + x2) / 2 < width / 2) PADDING * 0.45 else width - PADDING * 0.45
    }
    val spanPoints = { jx: Double, jy: Double, cx: Double, childTop: Double, busY: Double ->
        val sideX = laneX(jx, cx)
        val enterY = childTop - min(20.0, LEVEL_GAP * 0.24)
        listOf(
            GraphPoint(jx, jy),
            GraphPoint(jx, busY),
            GraphPoint(sideX, busY),
            GraphPoint(sideX, enterY),
            GraphPoint(cx, enterY),
            GraphPoint(cx, childTop),
        )
    }

    for (unit in placed) {
        val perUnit = groupsOf[unit.id] ?: continue
        val isPrimaryGroup = LinkedHashMap<Long, Boolean>()
        var first = true
        for (parentUnitId in perUnit.keys) {
            isPrimaryGroup[parentUnitId] = first && !dropped.contains("$parentUnitId>${unit.id}")
            first = false
        }
        for ((parentUnitId, byMember) in perUnit) {
            if (dropped.contains("$parentUnitId>${unit.id}")) continue
            val parentUnit = units[parentUnitId] ?: continue
            val junction = junctionOf(parentUnit)
            val busY = busYOf[parentUnitId] ?: (rowBottomOf(parentUnit.level) + BUS_OFFSET)
            for ((memberId, parentIds) in byMember) {
                val child = nodes[memberId] ?: continue
                val adjacent = unit.level == parentUnit.level + 1
                val pts = if (adjacent) {
                    orthPoints(junction.first, junction.second, child.cx, child.y, busY)
                } else {
                    spanPoints(junction.first, junction.second, child.cx, child.y, busY)
                }
                edges.add(
                    GraphEdge(
                        key = "p-${unit.id}-$memberId-$parentUnitId",
                        type = "parent",
                        x1 = junction.first,
                        y1 = junction.second,
                        x2 = child.cx,
                        y2 = child.y,
                        primary = isPrimaryGroup[parentUnitId] ?: false,
                        fromUnitId = parentUnitId,
                        toUnitId = unit.id,
                        memberId = memberId,
                        parentIds = parentIds.toList(),
                        points = pts,
                    ),
                )
            }
        }
    }

    val spousePairs = placed.count { it.memberIds.size >= 2 }
    return FamilyGraph(
        width = width,
        height = height,
        nodes = nodes,
        units = placed,
        edges = edges,
        normalized = normalized,
        stats = GraphStats(
            people = normalized.byId.size,
            units = placed.size,
            spousePairs = spousePairs,
            orphanLinks = normalized.orphanLinks,
            parentLinks = edges.count { it.type == "parent" },
        ),
    )
}

/**
 * 关系选择 → 接口载荷。option 是「from 是 to 的什么」:
 * FATHER/MOTHER/SPOUSE 直接给 kind;CHILD 表示「from 是 to 的子女」,
 * 需要按 to 的性别把方向反过来(性别未知时返回 needGenderOf 让用户先选)。
 */
fun relationPayload(
    fromId: Long?,
    toId: Long?,
    option: String,
    members: List<TreeMember>,
): RelationPayloadResult? {
    if (fromId == null || toId == null || fromId == toId) return null
    return when (option) {
        "FATHER", "MOTHER", "SPOUSE" -> RelationPayloadResult(
            payload = RelationPayload(fromId, toId, option),
        )
        "CHILD" -> {
            val target = members.firstOrNull { it.id == toId }
            when (target?.gender) {
                1 -> RelationPayloadResult(payload = RelationPayload(toId, fromId, "FATHER"))
                2 -> RelationPayloadResult(payload = RelationPayload(toId, fromId, "MOTHER"))
                else -> RelationPayloadResult(needGenderOf = toId)
            }
        }
        else -> null
    }
}

// ---------------------------------------------------------------------------
// 画板交互的纯函数:最短关系路径(BFS)。
// ---------------------------------------------------------------------------

private fun relationPairKey(a: Long, b: Long): String = if (a < b) "$a|$b" else "$b|$a"

/** 关系跳 → 图上连线 key 的索引:夫妻按成员对,亲子按「父母-子女」逐对。 */
private fun buildHopIndex(edges: List<GraphEdge>): Map<String, MutableSet<String>> {
    val index = HashMap<String, MutableSet<String>>()
    fun add(a: Long, b: Long, key: String) {
        val k = relationPairKey(a, b)
        index.getOrPut(k) { LinkedHashSet() }.add(key)
    }
    for (edge in edges) {
        if (edge.type == "spouse" && edge.memberIds.size >= 2) {
            add(edge.memberIds[0], edge.memberIds[1], edge.key)
        } else if (edge.type == "parent" && edge.memberId != null) {
            for (pid in edge.parentIds) add(pid, edge.memberId, edge.key)
        }
    }
    return index
}

/** 归一化关系 → 无向邻接表(夫妻 + 亲子),只含真实存在的人。 */
private fun relationAdjacency(normalized: NormalizedFamily): Map<Long, MutableSet<Long>> {
    val adjacency = HashMap<Long, MutableSet<Long>>()
    fun ensure(id: Long): MutableSet<Long> = adjacency.getOrPut(id) { LinkedHashSet() }
    for (id in normalized.byId.keys) ensure(id)
    fun link(a: Long, b: Long) {
        if (!normalized.byId.containsKey(a) || !normalized.byId.containsKey(b) || a == b) return
        ensure(a).add(b)
        ensure(b).add(a)
    }
    for ((id, spouses) in normalized.spouseOf) {
        for (sid in spouses) link(id, sid)
    }
    for ((child, parents) in normalized.parentsOf) {
        for (p in parents) link(p.id, child)
    }
    return adjacency
}

/**
 * 两人之间的「最近连线」= 关系跳数最少(BFS,不是屏幕距离),多解全取。
 * 返回路径上的边 key 与节点 id;无通路时 distance=-1 且集合为空。
 */
fun shortestRelationEdgeKeys(graph: FamilyGraph, fromId: Long?, toId: Long?): ShortestPath {
    val empty = ShortestPath(-1, emptySet(), emptySet())
    if (fromId == null || toId == null || fromId == toId) return empty
    val normalized = graph.normalized
    if (!normalized.byId.containsKey(fromId) || !normalized.byId.containsKey(toId)) return empty

    val adjacency = relationAdjacency(normalized)
    fun bfs(start: Long): Map<Long, Int> {
        val dist = LinkedHashMap<Long, Int>()
        dist[start] = 0
        val queue = ArrayDeque<Long>()
        queue.add(start)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            val d = dist[cur] ?: 0
            for (next in adjacency[cur].orEmpty()) {
                if (dist.containsKey(next)) continue
                dist[next] = d + 1
                queue.add(next)
            }
        }
        return dist
    }

    val dFrom = bfs(fromId)
    val distance = dFrom[toId] ?: return empty
    val dTo = bfs(toId)

    val hopIndex = buildHopIndex(graph.edges)
    val edgeKeys = HashSet<String>()
    val nodeIds = HashSet<Long>()
    for ((id, d) in dFrom) {
        if (d + (dTo[id] ?: Int.MAX_VALUE) == distance) nodeIds.add(id)
    }
    for ((a, d) in dFrom) {
        for (b in adjacency[a].orEmpty()) {
            if (d + 1 + (dTo[b] ?: Int.MAX_VALUE) != distance) continue
            for (key in hopIndex[relationPairKey(a, b)].orEmpty()) edgeKeys.add(key)
        }
    }
    return ShortestPath(distance, edgeKeys, nodeIds)
}

/** 折线圆角半径(画布坐标,单位 dp)与最小距离工具,供 Canvas 绘制使用。 */
internal fun graphSegmentLength(a: GraphPoint, b: GraphPoint): Double = hypot(b.x - a.x, b.y - a.y)
