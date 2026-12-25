package top.ihomy.app.nativeclient.features.kitchen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError

/**
 * 厨房首页：今日推荐 + 按类别分组的菜谱瀑布流 + 厨房计时卡。
 * 对应 frontend/src/views/kitchen/Kitchen.vue 与 KitchenTimer.vue。
 */
@Composable
fun KitchenScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenRecipe: (Long) -> Unit = {},
    onOpenIngredients: () -> Unit = {},
    onOpenEdit: (Long?) -> Unit = {},
) {
    val env = LocalEnvironment.current
    val loggedIn = env.session.isLoggedIn

    var menu by remember { mutableStateOf(RecipeMenu()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        loading = true
        error = null
        try {
            menu = env.api.get<RecipeMenu>("/kitchen/menu")
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "加载失败"
        } finally {
            loading = false
        }
    }

    EpScaffold(
        title = "厨房",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/kitchen",
        onRefresh = { refreshKey++ },
    ) {
        if (loggedIn) {
            KitchenTimerCard()
        }

        WebToolbar {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                EpTabletToolbarActions(
                    title = "厨房",
                    webPath = "/kitchen",
                    onOpenWeb = onOpenWeb,
                    onRefresh = { refreshKey++ },
                )
                if (loggedIn) {
                    EpButton(
                        text = "素材",
                        onClick = onOpenIngredients,
                        kind = EpButtonKind.Default,
                    )
                }
                Spacer(Modifier.weight(1f))
                ToolbarRight {
                    if (loggedIn) {
                        EpButton(
                            text = "添加菜谱",
                            onClick = { onOpenEdit(null) },
                            kind = EpButtonKind.Primary,
                        )
                    }
                }
            }
        }

        when {
            loading && menu.groups.isEmpty() && menu.todayRecommend.isEmpty() -> LoadingState()
            error != null && menu.groups.isEmpty() && menu.todayRecommend.isEmpty() -> ErrorState(
                message = error.orEmpty(),
                onRetry = { refreshKey++ },
            )
            menu.groups.isEmpty() && menu.todayRecommend.isEmpty() -> EmptyState("还没有菜谱，点击右上角添加第一道菜")
            else -> {
                if (menu.todayRecommend.isNotEmpty()) {
                    RecommendSection(
                        recommend = menu.todayRecommend,
                        onOpenRecipe = onOpenRecipe,
                    )
                }
                menu.groups.forEach { group ->
                    MenuSection(
                        group = group,
                        onOpenRecipe = onOpenRecipe,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecommendSection(
    recommend: List<RecipeRecommend>,
    onOpenRecipe: (Long) -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SunnyGlyph(tint = palette.text, size = 20.dp)
            Text(
                text = "今日推荐",
                color = palette.text,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(16.dp))
        RecommendationGrid(recommend = recommend, onOpenRecipe = onOpenRecipe)
    }
}

@Composable
private fun RecommendationGrid(
    recommend: List<RecipeRecommend>,
    onOpenRecipe: (Long) -> Unit,
) {
    val gap = 16.dp
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val containerWidth = this.maxWidth
        val narrow = containerWidth <= 600.dp
        val minCard = if (narrow) 140.dp else 200.dp
        val maxCard = if (narrow) 200.dp else if (containerWidth <= 900.dp) 200.dp else 280.dp
        val columns = ((containerWidth + gap) / (minCard + gap)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            recommend.chunked(columns).forEach { rowItems ->
                val rowGapTotal = gap * (rowItems.size - 1).coerceAtLeast(0)
                val cardWidth = ((containerWidth - rowGapTotal) / rowItems.size).coerceAtMost(maxCard)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.Top,
                ) {
                    rowItems.forEach { item ->
                        RecommendCard(
                            item = item,
                            onClick = { onOpenRecipe(item.id) },
                            modifier = Modifier.width(cardWidth),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendCard(
    item: RecipeRecommend,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    EpCard(
        modifier = modifier.epClickable(onClick = onClick),
        padding = PaddingValues(0.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(palette.card2),
            contentAlignment = Alignment.Center,
        ) {
            val cover = AppConfig.fileUrl(item.coverImage)
            if (cover != null) {
                AsyncImage(
                    model = cover,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                BowlGlyph(tint = palette.primary.copy(alpha = 0.55f), size = 40.dp)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.card)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = item.name,
                color = palette.text,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MenuSection(
    group: RecipeGroup,
    onOpenRecipe: (Long) -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.primary.copy(alpha = 0.10f))
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = recipeDictText(RECIPE_CATEGORIES, group.category),
                    color = palette.primary,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = group.items.size.toString(),
                color = palette.text2,
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal,
            )
        }
        Spacer(Modifier.height(16.dp))
        MenuMasonry(items = group.items, onOpenRecipe = onOpenRecipe)
    }
}

private fun menuCardHeight(item: RecipeBrief): Dp {
    val hasCover = !item.coverImage.isNullOrBlank()
    val base = if (hasCover) 260 else 220
    val extra = ((item.id % 3L).toInt().coerceAtLeast(0)) * 20
    return (base + extra).dp
}

@Composable
private fun MenuMasonry(
    items: List<RecipeBrief>,
    onOpenRecipe: (Long) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth > 1200.dp -> 5
            maxWidth > 900.dp -> 4
            maxWidth > 600.dp -> 3
            else -> 2
        }
        // 与 CSS columns 的均衡分栏近似：按高度贪心放入最矮的一列
        val buckets = remember(items, columns) {
            val lists = List(columns) { mutableListOf<RecipeBrief>() }
            val heights = LongArray(columns)
            items.forEach { item ->
                var best = 0
                for (i in 1 until columns) {
                    if (heights[i] < heights[best]) best = i
                }
                lists[best].add(item)
                heights[best] += menuCardHeight(item).value.toLong() + 16L
            }
            lists
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            buckets.forEach { columnItems ->
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    columnItems.forEach { item ->
                        MenuCard(item = item, onClick = { onOpenRecipe(item.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuCard(
    item: RecipeBrief,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val cardHeight = menuCardHeight(item)
    EpCard(
        modifier = Modifier.height(cardHeight).epClickable(onClick = onClick),
        padding = PaddingValues(0.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(palette.card2),
                contentAlignment = Alignment.Center,
            ) {
                val cover = AppConfig.fileUrl(item.coverImage)
                if (cover != null) {
                    AsyncImage(
                        model = cover,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    BowlGlyph(tint = palette.primary.copy(alpha = 0.55f), size = 48.dp)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.card)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = item.name,
                    color = palette.text,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val cuisine = recipeDictText(RECIPE_CUISINES, item.cuisine)
                    if (cuisine.isNotEmpty()) {
                        MenuMetaTag(text = cuisine, flavor = false)
                    }
                    val flavor = recipeDictText(RECIPE_FLAVORS, item.flavor)
                    if (flavor.isNotEmpty()) {
                        MenuMetaTag(text = flavor, flavor = true)
                    }
                }
                if (!item.authorName.isNullOrBlank()) {
                    Text(
                        text = item.authorName.orEmpty(),
                        color = palette.text2,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuMetaTag(text: String, flavor: Boolean) {
    val palette = LocalPalette.current
    val bg = if (flavor) palette.warning.copy(alpha = 0.12f) else palette.card2
    val fg = if (flavor) palette.warning else palette.text2
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
        )
    }
}
