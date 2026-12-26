package top.ihomy.app.nativeclient.features.tree

import kotlinx.serialization.Serializable

/** 家谱成员,对应后端 /tree/list 返回的 Map 字段。 */
@Serializable
data class TreeMember(
    val id: Long = 0,
    val name: String = "",
    val gender: Int = 0,
    val birthDate: String? = null,
    val photo: String? = null,
    val userId: Long? = null,
    val userName: String? = null,
    val fatherId: Long? = null,
    val fatherName: String? = null,
    val motherId: Long? = null,
    val motherName: String? = null,
    val spouseId: Long? = null,
    val spouseName: String? = null,
    val generation: Int? = null,
    val note: String? = null,
)

/** 新增/编辑家谱成员的请求体,字段与 TreeMemberDTO 对齐。 */
@Serializable
data class TreeMemberPayload(
    val name: String,
    val gender: Int = 0,
    val birthDate: String? = null,
    val photo: String? = null,
    val userId: Long? = null,
    val spouseId: Long? = null,
    val fatherId: Long? = null,
    val motherId: Long? = null,
    val note: String? = null,
)

/** 建立关系:fromId 是 toId 的 kind(FATHER / MOTHER / SPOUSE)。 */
@Serializable
data class TreeRelationRequest(
    val fromId: Long,
    val toId: Long,
    val kind: String,
)

/** 从家庭成员导入:userIds 为待导入账号。 */
@Serializable
data class TreeImportRequest(
    val userIds: List<Long>,
)

@Serializable
data class TreeImportResult(
    val count: Int = 0,
)

/** /member/list 返回的家庭成员账号(只用到家谱相关字段)。 */
@Serializable
data class TreeAccount(
    val id: Long = 0,
    val username: String = "",
    val nickname: String? = null,
    val avatar: String? = null,
    val gender: Int? = null,
    val birthday: String? = null,
) {
    val displayName: String
        get() = nickname?.takeIf { it.isNotBlank() } ?: username
}
