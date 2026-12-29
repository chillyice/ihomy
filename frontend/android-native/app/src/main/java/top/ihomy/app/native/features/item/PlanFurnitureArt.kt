package top.ihomy.app.nativeclient.features.item

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

/** 按朝向在局部坐标系绘制俯视符号，选框与触摸命中仍使用实际包围框。 */
internal fun DrawScope.planFurnitureArt(f: Furniture, at: Offset, size: Size, color: Color) {
    if (size.minDimension < 12.dp.toPx()) return
    val center = at + Offset(size.width/2,size.height/2)
    val d = f.rotation ?: 0
    val w = if (d%180 == 0) size.width else size.height
    val h = if (d%180 == 0) size.height else size.width
    val ink = color.copy(alpha = .7f)
    val stroke = .95.dp.toPx()
    fun point(x: Float,y: Float) = center + Offset((x-.5f)*w,(y-.5f)*h)
    fun line(x: Float,y: Float,u: Float,v: Float) = drawLine(ink,point(x,y),point(u,v),stroke)
    fun box(x: Float,y: Float,a: Float,b: Float) {
        val corner = min(3.dp.toPx(),min(w*a,h*b)*.2f)
        drawRoundRect(ink,point(x,y),Size(w*a,h*b),CornerRadius(corner),style=Stroke(stroke))
    }
    rotate(d.toFloat(),center) {
        when(f.type) {
            "床","双人床" -> {
                box(.06f,.06f,.41f,.19f); box(.53f,.06f,.41f,.19f)
                line(.04f,.32f,.96f,.32f); line(.04f,.39f,.96f,.39f)
            }
            "沙发","单椅","椅子" -> {
                box(.03f,.06f,.94f,.22f); box(.04f,.28f,.11f,.65f); box(.85f,.28f,.11f,.65f)
                if (f.type == "沙发") { line(.39f,.28f,.39f,.92f); line(.61f,.28f,.61f,.92f) }
            }
            "书桌" -> {
                box(.22f,.07f,.54f,.18f);box(.33f,.36f,.34f,.13f);box(.76f,.72f,.16f,.19f)
            }
            "餐桌" -> {
                box(.07f,.22f,.86f,.56f)
                for (x in listOf(.16f,.61f)) for (y in listOf(.02f,.8f)) box(x,y,.23f,.18f)
            }
            "茶几" -> { box(.07f,.1f,.86f,.8f);box(.13f,.24f,.24f,.52f) }
            "电视柜" -> { box(.1f,.22f,.8f,.14f);line(.4f,.42f,.6f,.42f) }
            "衣柜" -> {
                line(.03f,.12f,.97f,.12f);line(.5f,.12f,.5f,.94f)
                for (x in listOf(.04f,.53f)) { line(x,.9f,x+.21f,.18f);line(x+.21f,.18f,x+.42f,.9f) }
            }
            "书柜","书架" -> for (i in 1..6) line(i/7f,.08f,i/7f,.92f)
            "冰箱" -> { line(.04f,.31f,.96f,.31f);line(.1f,.4f,.1f,.73f) }
            "地毯" -> { box(.06f,.06f,.88f,.88f);box(.12f,.12f,.76f,.76f) }
            "绿植" -> {
                val r = size.minDimension
                drawCircle(ink,r*.24f,center,style=Stroke(stroke))
                for (a in 0 until 360 step 60) rotate(a.toFloat(),center) {
                    drawOval(ink,center+Offset(-r*.103f,-r*.44f),Size(r*.206f,r*.42f),style=Stroke(stroke))
                }
            }
            "厨房台面","橱柜" -> { box(.09f,.12f,.34f,.74f);box(.53f,.12f,.36f,.74f) }
            else -> { line(.5f,.04f,.5f,.96f);line(.37f,.8f,.44f,.8f);line(.56f,.8f,.63f,.8f) }
        }
    }
}

// 木板/地砖在房间轮廓内绘制。间距取自米制比例，只循环可见部分，避免放大后遍历整块楼板。
internal fun DrawScope.planFloor(path: androidx.compose.ui.graphics.Path, material: String, ppm: Float, dark: Boolean) {
    val stone = material == "tile" || material == "stone"
    val tone = when (material) {
        "tile" -> if (dark) 0xFF52605B else 0xFFE6E2D6
        "stone" -> if (dark) 0xFF505A61 else 0xFFDCE2E2
        "walnut" -> if (dark) 0xFF674B3C else 0xFFD2AA88
        "linen" -> if (dark) 0xFF61614F else 0xFFE3DEC9
        else -> if (dark) 0xFF705A48 else 0xFFF0DFC5
    }
    drawPath(path,Color(tone))
    val bounds = path.getBounds()
    val top = max(0f,bounds.top)
    val left = max(0f,bounds.left)
    val bottom = min(size.height,bounds.bottom)
    val right = min(size.width,bounds.right)
    val pitch = ppm * (if (stone) .6f else .24f)
    if (bottom <= top || right <= left || !pitch.isFinite() || pitch < 4.dp.toPx() || material == "linen") return
    val joint = if (stone) pitch else pitch*5f
    val seam = (if (dark) Color.White else Color(0xFF643D27)).copy(alpha = if (stone) .15f else .1f)
    val step = .58.dp.toPx()
    clipPath(path) {
        val first = floor((top-bounds.top)/pitch)
        val rows = ceil((bottom-top)/pitch).toInt()+1
        val cols = ceil((right-left)/joint).toInt()+1
        for (i in 0..rows) {
            val row = first+i
            val y = bounds.top + row*pitch
            val x0 = bounds.left + if (stone) 0f else (row%3f) * joint/3
            val x1 = x0+floor((left-x0)/joint)*joint
            drawLine(seam,Offset(left,y),Offset(right,y),step)
            for (j in 0..cols) {
                val x = x1+j*joint
                drawLine(seam, Offset(x,y),Offset(x,y+pitch),step)
            }
        }
    }
}

/** 在模型的局部坐标里绘制材质和小件，地毯先画。描边模式、未知类型沿用平面符号。 */
internal fun DrawScope.planNaturalArt(f: Furniture, at: Offset, size: Size): Boolean {
    if (size.minDimension < 4.dp.toPx()) return false
    val c = at + Offset(size.width/2,size.height/2)
    val d = f.rotation ?: 0
    val w = if (d%180 == 0) size.width else size.height
    val h = if (d%180 == 0) size.height else size.width
    val cream = Color(0xFFFFF3DC)
    val wood = Color(0xFFD3A375)
    val oak = Color(0xFFB07C56)
    val leaf = Color(0xFF658469)
    val moss = Color(0xFFA8BA96)
    val chalk = Color(0xFFE0D2B9)
    val iron = Color(0xFF49514F)
    val orange = Color(0xFFCD8057)
    val outline = Color(0x4439281D)
    val radius = minOf(w,h)
    val stroke = minOf(.65.dp.toPx(),radius*.07f)
    fun xy(x: Float,y: Float) = c+Offset((x-.5f)*w,(y-.5f)*h)
    fun box(x: Float,y: Float,a: Float,b: Float,tone: Color,curve: Float=.08f) {
        val tl = xy(x,y)
        val s = Size(w*a,h*b)
        val r = CornerRadius(minOf(s.minDimension*curve,5.dp.toPx()))
        drawRoundRect(tone,tl,s,r)
        drawRoundRect(outline,tl,s,r,style = Stroke(stroke))
    }
    fun dot(x: Float,y: Float,r: Float,tone: Color) {
        drawCircle(tone,r*radius,xy(x,y))
    }
    fun shadow() {
        drawRoundRect(Color(0x330D150E),xy(0f,0f)+Offset(0f,1.3.dp.toPx()),Size(w,h),CornerRadius(3.dp.toPx()))
    }
    var known = true
    rotate(d.toFloat(),c) {
        when(f.type) {
            "床","双人床" -> {
                shadow()
                box(0f,0f,1f,1f,wood)
                box(.05f,.06f,.9f,.89f,cream)
                box(.09f,.09f,.38f,.17f,Color.White,.29f)
                box(.53f,.09f,.38f,.17f,Color.White,.29f)
                box(.05f,.32f,.9f,.63f,moss)
                box(.05f,.28f,.9f,.11f,chalk)
                box(.62f,.39f,.075f,.55f,cream.copy(alpha=.45f))
            }
            "沙发","单椅","椅子" -> {
                val sofa = f.type == "沙发"
                val tone = if (sofa) chalk else Color(0xFFDA9669)
                box(0f,0f,1f,1f,tone,.22f)
                box(.03f,.03f,.94f,.22f,tone,.24f)
                box(.025f,.24f,.13f,.72f,tone,.32f)
                box(.845f,.24f,.13f,.72f,tone,.32f)
                val n = if (sofa) 3 else 1
                for (i in 0 until n) box(.16f+.685f*i/n,.255f,.677f/n,.7f,if(sofa) cream else Color(0xFFEDB489),.17f)
                if (sofa) {
                    rotate(11f,xy(.25f,.46f)) { box(.195f,.3f,.11f,.32f,leaf) }
                    rotate(-14f,xy(.74f,.46f)) { box(.685f,.3f,.11f,.32f,orange) }
                }
            }
            "书桌" -> {
                box(0f,0f,1f,1f,wood)
                box(.15f,.08f,.52f,.18f,iron)
                box(.3f,.4f,.3f,.15f,cream)
                box(.73f,.52f,.18f,.31f,moss)
                dot(.86f,.2f,.09f,cream)
            }
            "餐桌" -> {
                for (x in listOf(.12f,.4f,.68f)) for (y in listOf(.01f,.75f)) box(x,y,.2f,.24f,oak,.33f)
                box(.035f,.165f,.93f,.67f,wood,.27f)
                for (x in listOf(.235f,.765f)) for (y in listOf(.36f,.64f)) dot(x,y,.107f,cream)
                dot(.5f,.5f,.096f,leaf)
            }
            "茶几" -> {
                box(0f,0f,1f,1f,wood,.42f)
                box(.21f,.31f,.29f,.42f,moss)
                dot(.73f,.45f,.13f,cream)
            }
            "电视柜" -> {
                box(0f,0f,1f,1f,wood)
                box(.1f,.24f,.8f,.14f,iron)
                box(.4f,.4f,.2f,.12f,iron)
            }
            "地毯" -> {
                box(.01f,.01f,.98f,.98f,Color(0xFFE7D8BF),.05f)
                box(.055f,.065f,.89f,.87f,Color(0xFFD7C8B2))
            }
            "衣柜","收纳柜","边柜","玄关柜","鞋柜","床头柜","柜子" -> {
                box(0f,0f,1f,1f,wood)
                val n = if (w>1.8f*h) 3 else 2
                for(i in 0 until n) {
                    box((i+.04f)/n,.05f,.92f/n,.9f,chalk,.03f)
                    dot((i+.5f)/n,.78f,.04f,iron)
                }
                if(f.type=="床头柜")dot(.5f,.44f,.24f,cream)
            }
            "书柜","书架" -> {
                box(0f,0f,1f,1f,oak)
                val colors = listOf(cream,moss,orange,wood,leaf)
                for (i in 0 until 8) box(.03f+i*.118f,.11f,.112f,.76f,colors[i%5])
            }
            "冰箱" -> {
                box(0f,0f,1f,1f,Color(0xFFADB8B9))
                box(.02f,.025f,.96f,.29f,Color(0xFFCED8D4))
                box(.08f,.41f,.05f,.26f,iron)
            }
            "绿植" -> {
                dot(.5f,.5f,.32f,oak)
                for (i in 0 until 7) rotate(i*360f/7f,c) {
                    drawOval(if (i%2==0) leaf else moss,c+Offset(-radius*.105f,-radius*.49f),Size(radius*.21f,radius*.48f))
                }
            }
            "厨房台面","橱柜" -> {
                box(0f,0f,1f,1f,Color(0xFFD9DBCF))
                box(.05f,.14f,.38f,.72f,iron)
                for (x in listOf(.15f,.325f))dot(x,.5f,.145f,Color(0xFF83898A))
                box(.55f,.13f,.38f,.74f,Color(0xFFACBDBB))
                dot(.74f,.5f,.07f,iron)
            }
            else -> known=false
        }
    }
    return known
}
