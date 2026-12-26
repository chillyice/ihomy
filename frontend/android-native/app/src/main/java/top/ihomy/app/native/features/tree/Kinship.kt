package top.ihomy.app.nativeclient.features.tree

import java.time.LocalDate
import kotlin.math.max

// 中华传统亲属称谓:基于 family_tree 的父/母/配偶关系推算任意两人之间的称谓。
// 与 frontend/src/utils/kinship.js 保持同一套算法,只返回称谓码,文案由 KinshipTerms 提供。

private const val MAX_UP = 10
private const val KINSHIP_INF = 1_000_000

data class Kinship(
    val code: String = "unknown",
    val distance: Int = KINSHIP_INF,
    val type: String = "none",
    val chain: List<String> = emptyList(),
)

data class MutualKinship(
    val aToB: Kinship,
    val bToA: Kinship,
)

/** 对外入口:传原始成员数组与两个 id,返回双向称谓。 */
fun computeMutualKinship(members: List<TreeMember>, aId: Long?, bId: Long?): MutualKinship {
    val engine = KinshipEngine(normalizeFamily(members))
    return MutualKinship(engine.kinshipOf(aId, bId), engine.kinshipOf(bId, aId))
}

fun computeKinship(members: List<TreeMember>, aId: Long?, bId: Long?): Kinship =
    KinshipEngine(normalizeFamily(members)).kinshipOf(aId, bId)

private class AncestorInfo(
    val id: Long,
    val ids: List<Long>,
    val path: List<Char>,
)

private data class BestAncestor(
    val ancestorId: Long,
    val a: AncestorInfo,
    val b: AncestorInfo,
    val L: Int,
    val R: Int,
    val score: Int,
)

private data class BestAffinity(
    val code: String,
    val distance: Int,
    val chain: List<String>,
    val score: Int,
)

private class KinshipEngine(private val g: NormalizedFamily) {
    // 性别:成员字段优先;缺失时用「作为谁的 father/mother 出现过」反推。
    private val sexMap: Map<Long, Int> = buildMap {
        for ((id, m) in g.byId) {
            if (m.gender == 1 || m.gender == 2) put(id, m.gender)
        }
        for (parents in g.parentsOf.values) {
            for (p in parents) {
                if (!containsKey(p.id)) put(p.id, if (p.role == "father") 1 else 2)
            }
        }
    }

    private fun sex(id: Long): Int = sexMap[id] ?: 0
    private fun isMale(id: Long): Boolean = sex(id) == 1
    private fun isFemale(id: Long): Boolean = sex(id) == 2

    /** 返回 "elder" | "younger" | ""(other 相对 subject 的长幼)。 */
    private fun seniority(subjectId: Long, otherId: Long): String {
        val a = g.byId[subjectId]?.birthDate?.takeIf { it.isNotBlank() } ?: return ""
        val b = g.byId[otherId]?.birthDate?.takeIf { it.isNotBlank() } ?: return ""
        val ta = parseDay(a) ?: return ""
        val tb = parseDay(b) ?: return ""
        if (ta == tb) return ""
        return if (tb < ta) "elder" else "younger"
    }

    private fun parseDay(raw: String): Long? = runCatching {
        LocalDate.parse(raw.take(10)).toEpochDay()
    }.getOrNull()

    /** A 向上找所有祖先:ids 为 A→…→祖先,path 为 f/m 序列。 */
    private fun ancestorInfo(startId: Long): Map<Long, AncestorInfo> {
        val map = LinkedHashMap<Long, AncestorInfo>()
        map[startId] = AncestorInfo(startId, listOf(startId), emptyList())

        fun visit(id: Long, ids: List<Long>, path: List<Char>) {
            if (path.size >= MAX_UP) return
            for (p in g.parentsOf[id].orEmpty()) {
                if (ids.contains(p.id)) continue
                val nextIds = ids + p.id
                val nextPath = path + (if (p.role == "father") 'f' else 'm')
                val current = map[p.id]
                if (current == null || current.path.size > nextPath.size) {
                    map[p.id] = AncestorInfo(p.id, nextIds, nextPath)
                }
                visit(p.id, nextIds, nextPath)
            }
        }

        visit(startId, listOf(startId), emptyList())
        return map
    }

    private fun ancestorCode(upPath: List<Char>): String {
        val depth = upPath.size
        val male = upPath[depth - 1] == 'f'
        val maternalLine = upPath[0] == 'm'
        if (depth == 1) return if (male) "father" else "mother"
        if (depth == 2) {
            if (maternalLine) return if (male) "maternalGrandfather" else "maternalGrandmother"
            return if (male) "paternalGrandfather" else "paternalGrandmother"
        }
        // 曾祖辈里经过祖母/外祖母的那一支(奶奶的父母、姥姥的父母)是「太姥爷/太姥姥」
        if (depth == 3 && upPath[1] == 'm') {
            return if (male) "grandMaternalGreatGrandfather" else "grandMaternalGreatGrandmother"
        }
        val level = depth - 2
        if (level == 1) {
            if (maternalLine) return if (male) "maternalGreatGrandfather" else "maternalGreatGrandmother"
            return if (male) "greatGrandfather" else "greatGrandmother"
        }
        if (level == 2) {
            if (maternalLine) return if (male) "maternalGreatGreatGrandfather" else "maternalGreatGreatGrandmother"
            return if (male) "greatGreatGrandfather" else "greatGreatGrandmother"
        }
        if (level == 3) {
            if (maternalLine) return if (male) "maternalHeavenGrandfather" else "maternalHeavenGrandmother"
            return if (male) "heavenGrandfather" else "heavenGrandmother"
        }
        return if (male) "ancestorMale" else "ancestorFemale"
    }

    /** downIds 为「共同祖先 → … → B」;「外」看 B 自己的父/母是女儿(孙女的孩子也是外孙)。 */
    private fun descendantCode(downIds: List<Long>): String {
        val depth = downIds.size - 1
        val male = isMale(downIds[depth])
        val throughDaughter = isFemale(downIds[depth - 1])
        if (depth == 1) return if (male) "son" else "daughter"
        if (depth == 2) {
            if (throughDaughter) return if (male) "maternalGrandson" else "maternalGranddaughter"
            return if (male) "grandson" else "granddaughter"
        }
        if (depth == 3) {
            if (throughDaughter) return if (male) "maternalGreatGrandson" else "maternalGreatGranddaughter"
            return if (male) "greatGrandson" else "greatGranddaughter"
        }
        if (depth == 4) {
            if (throughDaughter) return if (male) "maternalGreatGreatGrandson" else "maternalGreatGreatGranddaughter"
            return if (male) "greatGreatGrandson" else "greatGreatGranddaughter"
        }
        return if (male) "descendantMale" else "descendantFemale"
    }

    /** 关系链:向上按 father/mother,向下按 son/daughter,拼起来就是「妈妈的爸爸」。 */
    private fun upChain(upPath: List<Char>): List<String> =
        upPath.map { if (it == 'f') "father" else "mother" }

    private fun downChain(downIds: List<Long>): List<String> {
        val chain = mutableListOf<String>()
        for (i in 1 until downIds.size) {
            chain.add(if (isFemale(downIds[i])) "daughter" else "son")
        }
        return chain
    }

    private fun spouseVerb(id: Long): String = if (isMale(id)) "husband" else "wife"

    private fun siblingCode(subjectId: Long, otherId: Long): String {
        val s = sex(otherId)
        val age = seniority(subjectId, otherId)
        if (s == 1) {
            return if (age == "elder") "elderBrother" else if (age == "younger") "youngerBrother" else "brother"
        }
        if (s == 2) {
            return if (age == "elder") "elderSister" else if (age == "younger") "youngerSister" else "sister"
        }
        return "sibling"
    }

    private fun siblingChildCode(siblingId: Long, childId: Long): String {
        val siblingSex = sex(siblingId)
        val childSex = sex(childId)
        if (siblingSex == 2) return if (childSex == 2) "sororalNiece" else "sororalNephew"
        if (siblingSex == 1) return if (childSex == 2) "niece" else "nephew"
        return if (childSex == 2) "juniorFemale" else "juniorMale"
    }

    private fun siblingGrandchildCode(siblingId: Long, childId: Long): String {
        val siblingSex = sex(siblingId)
        val childSex = sex(childId)
        if (siblingSex == 2) {
            return if (childSex == 2) "sororalGreatNiece" else "sororalGreatNephew"
        }
        if (siblingSex == 1) return if (childSex == 2) "greatNiece" else "greatNephew"
        return if (childSex == 2) "juniorFemale" else "juniorMale"
    }

    private fun parentSiblingCode(parentId: Long, uncleId: Long): String {
        val parentIsFather = isMale(parentId)
        val uncleSex = sex(uncleId)
        val age = seniority(parentId, uncleId)
        if (parentIsFather) {
            if (uncleSex == 2) return "paternalAunt"
            return if (age == "elder") "paternalUncleElder" else if (age == "younger") "paternalUncleYounger" else "paternalUncle"
        }
        if (uncleSex == 2) return "maternalAunt"
        return "maternalUncle"
    }

    private fun cousinCode(subjectId: Long, cousinId: Long, tang: Boolean): String {
        val s = sex(cousinId)
        val age = seniority(subjectId, cousinId)
        val prefix = if (tang) "cousin" else "biao"
        val suffix = if (age == "elder") "Elder" else if (age == "younger") "Younger" else ""
        return "$prefix$suffix${if (s == 1) "Male" else "Female"}"
    }

    /** B 是 A 的表/堂兄弟姐妹的孩子:按「B 的父/母」是不是女儿分侄/甥。 */
    private fun cousinChildCode(cousinId: Long, childId: Long, tang: Boolean): String {
        val s = sex(childId)
        if (isFemale(cousinId)) {
            if (tang) return if (s == 2) "cousinSororalNiece" else "cousinSororalNephew"
            return if (s == 2) "biaoSororalNiece" else "biaoSororalNephew"
        }
        return "${if (tang) "cousin" else "biao"}${if (s == 2) "Niece" else "Nephew"}"
    }

    /** 祖辈的兄弟姐妹:先看是哪一边(父系爷爷/母系姥爷),再看祖辈本人是男是女。 */
    private fun grandUncleCode(grandParentId: Long, uncleId: Long, upPath: List<Char>): String {
        val uncleSex = sex(uncleId)
        val grandParentIsMale = upPath[1] == 'f'
        val paternalLine = upPath[0] == 'f'
        val age = seniority(grandParentId, uncleId)
        if (paternalLine) {
            if (uncleSex == 2) {
                return if (grandParentIsMale) "grandAuntPaternal" else "grandAuntPaternalGrandma"
            }
            if (!grandParentIsMale) return "grandUnclePaternalGrandma"
            return if (age == "elder") {
                "grandUnclePaternalElder"
            } else if (age == "younger") {
                "grandUnclePaternalYounger"
            } else {
                "grandUnclePaternal"
            }
        }
        if (uncleSex == 2) {
            return if (grandParentIsMale) "grandAuntMaternalLine" else "grandAuntMaternalGrandma"
        }
        if (!grandParentIsMale) return "grandUncleMaternalGrandma"
        return if (age == "elder") {
            "grandUncleMaternalElder"
        } else if (age == "younger") {
            "grandUncleMaternalYounger"
        } else {
            "grandUncleMaternal"
        }
    }

    /** 父/母的表堂兄弟姐妹:父亲那边叫伯叔/姑,母亲那边叫舅/姨。 */
    private fun parentCousinCode(parentId: Long, relativeId: Long, tang: Boolean): String {
        val parentIsFather = isMale(parentId)
        val s = sex(relativeId)
        val age = seniority(parentId, relativeId)
        if (s == 2) {
            if (!parentIsFather) return "biaoAuntMaternal"
            return if (tang) "tangAunt" else "biaoAunt"
        }
        if (!parentIsFather) return "biaoUncleMaternal"
        if (tang) {
            return if (age == "elder") "tangUncleElder" else if (age == "younger") "tangUncleYounger" else "tangUncle"
        }
        return if (age == "elder") "biaoUncleElder" else if (age == "younger") "biaoUncleYounger" else "biaoUncle"
    }

    /** 找最近共同祖先并出称谓码;无血缘返回 null。 */
    private fun bloodKinship(aId: Long, bId: Long): Kinship? {
        val aAnc = ancestorInfo(aId)
        val bAnc = ancestorInfo(bId)
        var best: BestAncestor? = null
        for ((ancestorId, a) in aAnc) {
            val b = bAnc[ancestorId] ?: continue
            val L = a.path.size
            val R = b.path.size
            val score = L + R
            if (best == null || score < best.score) {
                best = BestAncestor(ancestorId, a, b, L, R, score)
            }
        }
        val found = best ?: return null

        val a = found.a
        val b = found.b
        val L = found.L
        val R = found.R
        val downIds = b.ids.reversed()
        // 关系链:先走到共同祖先下面「分叉的那一位」,再用兄弟/姐妹接上 B 那一支。
        val chain: MutableList<String>
        if (R == 0) {
            chain = upChain(a.path).toMutableList()
        } else if (L == 0) {
            chain = downChain(downIds).toMutableList()
        } else {
            val branchA = a.ids[L - 1]
            val branchB = b.ids[R - 1]
            chain = upChain(a.path.dropLast(1)).toMutableList()
            if (branchA != branchB) chain.add(siblingCode(branchA, branchB))
            chain.addAll(downChain(downIds.drop(1)))
        }
        // 堂:父亲这条线,且两侧中间链路全是男丁;中间有一代女儿就是表。
        val middleEnd = max(1, downIds.size - 1)
        val middle = if (downIds.isNotEmpty() && middleEnd <= downIds.size) {
            downIds.subList(1, middleEnd)
        } else {
            emptyList()
        }
        val tang = a.path.dropLast(1).all { it == 'f' } && middle.all { isMale(it) }
        fun out(code: String, distance: Int): Kinship = Kinship(code, distance, "blood", chain)

        if (L == 0 && R == 0) return Kinship("self", 0, "blood", emptyList())
        if (R == 0) return out(ancestorCode(a.path), L)
        if (L == 0) return out(descendantCode(downIds), R)

        if (L == 1 && R == 1) return out(siblingCode(aId, bId), 2)
        if (L == 1 && R == 2) return out(siblingChildCode(downIds[1], bId), 3)
        if (L == 1 && R == 3) return out(siblingGrandchildCode(downIds[1], bId), 4)
        if (L == 2 && R == 1) return out(parentSiblingCode(a.ids[1], bId), 3)
        if (L == 2 && R == 2) return out(cousinCode(aId, bId, tang), 4)
        if (L == 2 && R == 3) return out(cousinChildCode(downIds[2], bId, tang), 5)
        if (L == 3 && R == 1) return out(grandUncleCode(a.ids[2], bId, a.path), 4)
        if (L == 3 && R == 2) return out(parentCousinCode(a.ids[1], bId, tang), 5)
        if (L == 3 && R == 3) return out(cousinCode(aId, bId, tang), 6)

        // 更远的旁系:只给「族亲/远亲」,避免生造称谓
        return out(if (found.score <= 6) "relative" else "distant", found.score)
    }

    /** 配偶的血亲:A 的配偶 x 是 B 的什么,决定 A 怎么称呼 B。 */
    private fun bloodOfSpouse(aId: Long, relCode: String): String {
        val male = isMale(aId)
        return when (relCode) {
            "father" -> if (male) "wifeFather" else "husbandFather"
            "mother" -> if (male) "wifeMother" else "husbandMother"
            "elderBrother" -> if (male) "wifeElderBrother" else "husbandElderBrother"
            "youngerBrother" -> if (male) "wifeYoungerBrother" else "husbandYoungerBrother"
            "brother" -> if (male) "wifeBrother" else "husbandBrother"
            "elderSister" -> if (male) "wifeElderSister" else "husbandElderSister"
            "youngerSister" -> if (male) "wifeYoungerSister" else "husbandYoungerSister"
            "sister" -> if (male) "wifeSister" else "husbandSister"
            "son" -> "stepSon"
            "daughter" -> "stepDaughter"
            "nephew", "sororalNephew", "niece", "sororalNiece" ->
                if (male) "wifeNephew" else "husbandNephew"
            "brotherInLawElder", "brotherInLawYounger", "brotherInLaw" ->
                if (male) "coBrotherInLaw" else "inLaw"
            "relative", "distant", "none", "unknown" -> "inLaw"
            // 配偶的祖辈/晚辈/伯叔姑舅姨:跟着配偶叫(妻子叫姥爷,我也叫姥爷)
            else -> relCode
        }
    }

    private fun affinityScore(rel: Kinship, code: String): Int =
        rel.distance + if (code == "inLaw") 100 else 0

    fun kinshipOf(aId: Long?, bId: Long?): Kinship {
        if (aId == null || bId == null || aId == 0L || bId == 0L) {
            return Kinship("unknown", KINSHIP_INF, "none")
        }
        if (!g.byId.containsKey(aId) || !g.byId.containsKey(bId)) {
            return Kinship("unknown", KINSHIP_INF, "none")
        }
        if (aId == bId) return Kinship("self", 0, "blood")

        val directSpouse = g.spouseOf[aId]?.contains(bId) == true
        if (directSpouse) {
            val s = sex(bId)
            val code = if (s == 1) "husband" else if (s == 2) "wife" else "spouse"
            return Kinship(code, 1, "spouse")
        }

        val blood = bloodKinship(aId, bId)
        if (blood != null) return blood

        // B 是 A 某位血亲的配偶(嫂子/姐夫/儿媳/老姥爷/二姥姥…)
        var best: BestAffinity? = null
        for (x in g.spouseOf[bId].orEmpty()) {
            val rel = bloodKinship(aId, x) ?: continue
            val mapped = SPOUSE_OF_BLOOD[rel.code] ?: continue
            val score = affinityScore(rel, mapped)
            if (best == null || score < best.score) {
                best = BestAffinity(
                    code = mapped,
                    distance = rel.distance + 1,
                    chain = rel.chain + spouseVerb(bId),
                    score = score,
                )
            }
        }
        best?.let { return Kinship(it.code, it.distance, "affinity", it.chain) }

        // A 的配偶是 B 的血亲(岳父/公公/小姨子/妻子的姥爷…)
        best = null
        for (x in g.spouseOf[aId].orEmpty()) {
            val rel = bloodKinship(x, bId) ?: continue
            val mapped = bloodOfSpouse(aId, rel.code)
            val score = affinityScore(rel, mapped)
            if (best == null || score < best.score) {
                best = BestAffinity(
                    code = mapped,
                    distance = rel.distance + 1,
                    chain = listOf(spouseVerb(x)) + rel.chain,
                    score = score,
                )
            }
        }
        best?.let { return Kinship(it.code, it.distance, "affinity", it.chain) }

        // 双方配偶是兄弟姐妹:连襟 / 妯娌
        for (x in g.spouseOf[aId].orEmpty()) {
            for (y in g.spouseOf[bId].orEmpty()) {
                val sib = bloodKinship(x, y) ?: continue
                if (sib.code in SIBLING_CODES) {
                    val aSex = sex(aId)
                    val bSex = sex(bId)
                    val code = if (aSex == 1 && bSex == 1) {
                        "coBrotherInLaw"
                    } else if (aSex == 2 && bSex == 2) {
                        "coSisterInLaw"
                    } else {
                        "inLaw"
                    }
                    return Kinship(
                        code = code,
                        distance = 4,
                        type = "affinity",
                        chain = listOf(spouseVerb(x)) + sib.chain + spouseVerb(y),
                    )
                }
            }
        }

        return Kinship("none", KINSHIP_INF, "none")
    }

    companion object {
        private val SIBLING_CODES = setOf(
            "elderBrother",
            "youngerBrother",
            "brother",
            "elderSister",
            "youngerSister",
            "sister",
        )
    }
}

// 血亲的配偶:嫂子/弟媳/姐夫/妹夫/伯母/婶婶/姑父/舅妈/姨父/侄媳…
private val SPOUSE_OF_BLOOD: Map<String, String> = buildMap {
    put("father", "mother")
    put("mother", "father")
    put("son", "daughterInLaw")
    put("daughter", "sonInLaw")
    put("elderBrother", "sisterInLawElder")
    put("youngerBrother", "sisterInLawYounger")
    put("brother", "sisterInLaw")
    put("elderSister", "brotherInLawElder")
    put("youngerSister", "brotherInLawYounger")
    put("sister", "brotherInLaw")
    put("grandson", "grandsonWife")
    put("granddaughter", "granddaughterHusband")
    put("maternalGrandson", "maternalGrandsonWife")
    put("maternalGranddaughter", "maternalGranddaughterHusband")
    put("greatGrandson", "greatGrandsonWife")
    put("greatGranddaughter", "greatGranddaughterHusband")
    put("maternalGreatGrandson", "maternalGreatGrandsonWife")
    put("maternalGreatGranddaughter", "maternalGreatGranddaughterHusband")
    put("greatGreatGrandson", "greatGreatGrandsonWife")
    put("greatGreatGranddaughter", "greatGreatGranddaughterHusband")
    put("maternalGreatGreatGrandson", "maternalGreatGreatGrandsonWife")
    put("maternalGreatGreatGranddaughter", "maternalGreatGreatGranddaughterHusband")
    put("nephew", "nephewWife")
    put("niece", "nieceHusband")
    put("sororalNephew", "sororalNephewWife")
    put("sororalNiece", "sororalNieceHusband")
    put("cousinNephew", "cousinNephewWife")
    put("cousinNiece", "cousinNieceHusband")
    put("biaoNephew", "biaoNephewWife")
    put("biaoNiece", "biaoNieceHusband")
    put("cousinSororalNephew", "cousinSororalNephewWife")
    put("cousinSororalNiece", "cousinSororalNieceHusband")
    put("biaoSororalNephew", "biaoSororalNephewWife")
    put("biaoSororalNiece", "biaoSororalNieceHusband")
    put("paternalUncleElder", "paternalUncleElderWife")
    put("paternalUncleYounger", "paternalUncleYoungerWife")
    put("paternalUncle", "paternalUncleWife")
    put("paternalAunt", "paternalAuntHusband")
    put("maternalUncle", "maternalUncleWife")
    put("maternalAunt", "maternalAuntHusband")
    put("cousinElderMale", "cousinElderMaleWife")
    put("cousinYoungerMale", "cousinYoungerMaleWife")
    put("cousinMale", "cousinMaleWife")
    put("cousinElderFemale", "cousinElderFemaleHusband")
    put("cousinYoungerFemale", "cousinYoungerFemaleHusband")
    put("cousinFemale", "cousinFemaleHusband")
    put("biaoElderMale", "biaoElderMaleWife")
    put("biaoYoungerMale", "biaoYoungerMaleWife")
    put("biaoMale", "biaoMaleWife")
    put("biaoElderFemale", "biaoElderFemaleHusband")
    put("biaoYoungerFemale", "biaoYoungerFemaleHusband")
    put("biaoFemale", "biaoFemaleHusband")
    put("tangUncleElder", "tangUncleElderWife")
    put("tangUncleYounger", "tangUncleYoungerWife")
    put("tangUncle", "tangUncleWife")
    put("tangAunt", "tangAuntHusband")
    put("biaoUncleElder", "biaoUncleElderWife")
    put("biaoUncleYounger", "biaoUncleYoungerWife")
    put("biaoUncle", "biaoUncleWife")
    put("biaoAunt", "biaoAuntHusband")
    put("biaoAuntMaternal", "biaoAuntMaternalHusband")
    put("biaoUncleMaternal", "biaoUncleMaternalWife")
    // 祖辈的兄弟姐妹:配偶就是对应的「祖母/姥爷一辈」
    put("grandUnclePaternalElder", "grandUnclePaternalElderWife")
    put("grandUnclePaternalYounger", "grandUnclePaternalYoungerWife")
    put("grandUnclePaternal", "grandUnclePaternalWife")
    put("grandAuntPaternal", "grandAuntPaternalHusband")
    put("grandUnclePaternalGrandma", "grandUnclePaternalGrandmaWife")
    put("grandAuntPaternalGrandma", "grandAuntPaternalGrandmaHusband")
    put("grandUncleMaternalElder", "grandUncleMaternalElderWife")
    put("grandUncleMaternalYounger", "grandUncleMaternalYoungerWife")
    put("grandUncleMaternal", "grandUncleMaternalWife")
    put("grandAuntMaternalLine", "grandAuntMaternalLineHusband")
    put("grandUncleMaternalGrandma", "grandUncleMaternalGrandmaWife")
    put("grandAuntMaternalGrandma", "grandAuntMaternalGrandmaHusband")

    // 直系祖辈的配偶就是对偶的那一位祖先(老姥姥 ↔ 老姥爷、奶奶 ↔ 爷爷)。
    val ancestorPairs = listOf(
        "paternalGrandfather" to "paternalGrandmother",
        "maternalGrandfather" to "maternalGrandmother",
        "greatGrandfather" to "greatGrandmother",
        "maternalGreatGrandfather" to "maternalGreatGrandmother",
        "grandMaternalGreatGrandfather" to "grandMaternalGreatGrandmother",
        "greatGreatGrandfather" to "greatGreatGrandmother",
        "maternalGreatGreatGrandfather" to "maternalGreatGreatGrandmother",
        "heavenGrandfather" to "heavenGrandmother",
        "maternalHeavenGrandfather" to "maternalHeavenGrandmother",
        "ancestorMale" to "ancestorFemale",
    )
    for ((a, b) in ancestorPairs) {
        put(a, b)
        put(b, a)
    }
}
