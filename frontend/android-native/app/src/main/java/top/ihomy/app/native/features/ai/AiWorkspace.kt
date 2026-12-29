package top.ihomy.app.nativeclient.features.ai

import android.Manifest
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.asImageBitmap
import okhttp3.RequestBody.Companion.toRequestBody
import top.ihomy.app.nativeclient.features.album.rememberCameraCapture
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.features.chat.AssistantMarkdown
import top.ihomy.app.nativeclient.features.chat.ChatVoiceRecorder
import java.util.UUID

private const val BASE = "/ai/workspace"
@Serializable private data class CsvResult(val summary:String,val png:String)
@Serializable private data class Turn(val id:String,val threadId:String,val title:String,val prompt:String="",val reply:String="",val status:String,val sourceImage:String?=null,val outputImage:String?=null)
@Serializable private data class Inbox(val threads:List<Turn> = emptyList(),val remaining:Int,val provider:String="",val imageProvider:String="",val imageRemaining:Int=0)
@Serializable private data class Send(val id:String,val threadId:String?,val prompt:String,val retryOf:String?,val sourceImage:String?,val draw:Boolean)
@Serializable private data class Transcript(val text:String="")

@Composable
internal fun AiWorkspace(back:()->Unit, lab:()->Unit) {
    val session = LocalEnvironment.current.session
    val user = session.currentUserSnapshot()
    key(user?.id,user?.familyId) { WorkspaceContent(back,lab) }
}

@Composable
private fun WorkspaceContent(back:()->Unit, lab:()->Unit) {
    val api = LocalEnvironment.current.api
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val drafts = remember { mutableMapOf<String?,String>() }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val mic = remember { ChatVoiceRecorder(context) }
    var recording by remember { mutableStateOf(false) }
    var inbox by remember { mutableStateOf(Inbox(remaining=0)) }
    var selected by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf(listOf<Turn>()) }
    var draft by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Send?>(null) }
    var title by remember { mutableStateOf<String?>(null) }
    val last = rows.lastOrNull()
    val running = last?.status == "RUNNING"
    fun launchTask(block:suspend ()->Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try { block() }
            catch (e:CancellationException) { throw e }
            catch (e:Exception) { error = e.message ?: "同步失败，请重试" }
            finally { busy = false }
        }
    }
    var picked by remember { mutableStateOf<ByteArray?>(null) }
    var reference by remember { mutableStateOf<String?>(null) }
    var draw by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var media by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var office by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmDrawing by remember { mutableStateOf(false) }
    var pendingFile by remember { mutableStateOf<ByteArray?>(null) }
    val provider=if(draw) inbox.imageProvider else inbox.provider
    fun attach(data:ByteArray?) { picked=data;reference=null;pending=null;pendingFile=null }
    fun usePicture(id:String,edit:Boolean) {
        if(busy || recording || running) return
        attach(null)
        reference=id
        draw=edit
        focus.requestFocus()
    }
    suspend fun loadPicture(source:android.graphics.ImageDecoder.Source) {
        try { attach(preparePicture(source)) }
        catch(e:CancellationException) { throw e }
        catch(_:Exception) { error="无法读取图片，请换一张" }
    }
    var csv by remember { mutableStateOf<android.net.Uri?>(null) }
    var refunds by remember { mutableStateOf(true) }
    var lineChart by remember { mutableStateOf(false) }
    val csvPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        csv=uri
    }
    csv?.let { uri ->
        AlertDialog(
            onDismissRequest={csv=null},
            title={Text("CSV 月度分析")},
            text={
                Column {
                    Text("上传单一币种的 UTF-8 文件，包含日期、金额列，最多 2 MB。空金额排除，负数视为退款。仅将汇总和图表加入草稿。")
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(checked=refunds,onCheckedChange={refunds=it})
                        Text("计入退款")
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Switch(checked=lineChart,onCheckedChange={lineChart=it})
                        Text(if(lineChart) " 折线图" else " 柱形图")
                    }
                }
            },
            confirmButton={TextButton(onClick={
                csv=null
                launchTask {
                    val bytes=withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val buffer=ByteArray(8192)
                            val result=java.io.ByteArrayOutputStream()
                            while(true) {
                                val n=stream.read(buffer)
                                if(n<0) break
                                require(result.size()+n<=2*1024*1024) { "CSV 不能超过 2 MB" }
                                result.write(buffer,0,n)
                            }
                            result.toByteArray()
                        } ?: kotlin.error("无法读取 CSV")
                    }
                    val report=api.postMultipart<CsvResult>("$BASE/csv",listOf(
                        MultipartBody.Part.createFormData("refunds",refunds.toString()),
                        MultipartBody.Part.createFormData("line",lineChart.toString()),
                        MultipartBody.Part.createFormData("file","data.csv",bytes.toRequestBody("text/csv".toMediaType()))
                    ))
                    val next=listOf(draft,report.summary).filter{it.isNotBlank()}.joinToString("\n\n")
                    require(next.length<=8000) { "请缩短草稿后重试" }
                    attach(android.util.Base64.decode(report.png,android.util.Base64.DEFAULT))
                    draw=false
                    draft=next
                }
            }) { Text("加入草稿") }},
            dismissButton={TextButton(onClick={csv=null}) { Text("取消") }}
        )
    }
    val camera=rememberCameraCapture { file ->
        busy=true
        try { loadPicture(android.graphics.ImageDecoder.createSource(file)) } finally { busy=false }
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null) launchTask { loadPicture(android.graphics.ImageDecoder.createSource(context.contentResolver,uri)) }
    }
    LaunchedEffect(last?.id,last?.status) {
        if(last?.status=="DONE" && picked==null && reference==null) reference=last.outputImage ?: last.sourceImage
    }
    suspend fun refresh() { inbox = api.get<Inbox>("$BASE/threads") }
    suspend fun open(id:String?) {
        val content = if(id==null) emptyList() else api.get<List<Turn>>("$BASE/threads/$id")
        if (id!=selected || id==null) { attach(null);draw=false }
        drafts[selected] = draft
        rows = content
        selected = id
        history = false
        draft = drafts[id].orEmpty()
        if (rows.isNotEmpty()) list.scrollToItem(rows.lastIndex)
    }
    fun sync(initial: Boolean = false) = launchTask {
        refresh()
        val target = if (initial) inbox.threads.firstOrNull()?.threadId else selected
        open(target)
    }
    fun send(retry:Turn?=null) = launchTask {
        val text = retry?.prompt ?: draft.trim()
        if(text.isBlank()) return@launchTask
        val upload=if(retry==null) picked else null
        val source=if(retry==null) reference else retry.sourceImage
        val drawing=retry?.outputImage!=null || (retry==null && draw)
        val body = pending?.takeIf { it.prompt==text && it.threadId==selected && it.retryOf==retry?.id &&
            it.sourceImage==source && it.draw==drawing && pendingFile===upload }
            ?: Send(UUID.randomUUID().toString(),selected,text,retry?.id,source,drawing)
        pending = body
        pendingFile = upload
        val result = if(upload==null) api.post<Turn,Send>("$BASE/runs",body)
        else api.postMultipart<Turn>("$BASE/runs/picture",buildList {
            add(MultipartBody.Part.createFormData("id",body.id))
            add(MultipartBody.Part.createFormData("prompt",text))
            add(MultipartBody.Part.createFormData("draw",drawing.toString()))
            body.threadId?.let { add(MultipartBody.Part.createFormData("threadId",it)) }
            add(MultipartBody.Part.createFormData("file",if(upload.firstOrNull()==0x89.toByte()) "chart.png" else "picture.jpg",
                upload.toRequestBody((if(upload.firstOrNull()==0x89.toByte()) "image/png" else "image/jpeg").toMediaType())))
        })
        attach(null)
        draw=false
        rows = rows.filterNot { it.id==result.id } + result
        selected = result.threadId
        if(retry==null) {
            drafts.remove(body.threadId)
            if (draft.trim()==text) draft = ""
        }
        list.scrollToItem(rows.lastIndex)
        refresh()
    }
    LaunchedEffect(Unit) { sync(initial = true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val refreshOnResume by rememberUpdatedState(newValue = {
        if(!busy && !recording && !office && !running && !history && !media) launchTask {
            refresh()
            val id=selected
            if(id!=null && inbox.threads.any { it.threadId==id }) {
                val latest=api.get<List<Turn>>("$BASE/threads/$id")
                val follow=!list.canScrollForward
                if(latest!=rows && selected==id) {
                    rows=latest
                    if(follow && rows.isNotEmpty()) list.scrollToItem(rows.lastIndex)
                }
            }
        }
        Unit
    })
    DisposableEffect(lifecycle) {
        var paused=false
        val observer=LifecycleEventObserver { _, event ->
            if(event==Lifecycle.Event.ON_PAUSE) paused=true
            if(event==Lifecycle.Event.ON_RESUME && paused) { paused=false;refreshOnResume() }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(last?.id,running) {
        if(last==null || !running) return@LaunchedEffect
        while(isActive) {
            delay(700)
            try {
                val turn = api.get<Turn>("$BASE/runs/${last.id}")
                if(rows.lastOrNull()?.id!=turn.id || rows.last().status!="RUNNING") break
                error = ""
                val follow = !list.canScrollForward
                rows = rows.dropLast(1)+turn
                if(follow) {
                    withFrameNanos { }
                    if (rows.isNotEmpty()) list.scrollToItem(rows.lastIndex,100000)
                }
                if(turn.status!="RUNNING") break
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { error="连接中断，正在重连"; delay(3000) }
        }
    }
    DisposableEffect(Unit) { onDispose { mic.cancel() } }
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if(allowed) launchTask { mic.start(); recording=true } else error="需要麦克风权限"
    }
    fun finishVoice() = launchTask {
        recording=false
        val file = mic.stop() ?: kotlin.error("没有录到声音")
        try {
            val part = MultipartBody.Part.createFormData("file","voice.wav",file.asRequestBody("audio/wav".toMediaType()))
            draft = (draft + api.postMultipart<Transcript>("/ai/transcribe",listOf(part)).text).take(8000)
        } finally { file.delete() }
    }
    LaunchedEffect(recording) { if(recording) { delay(55000); finishVoice() } }
    if (office) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest={office=false},
            properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)
        ) {
            Surface(Modifier.fillMaxSize()) {
                top.ihomy.app.nativeclient.features.web.WebContainerScreen(
                    path="/tools/ai-playground?office=1",
                    title="文件工作台",
                    onBack={office=false},
                    onOfficeDraft={ text ->
                        val next=listOf(draft,text).filter { it.isNotBlank() }.joinToString("\n\n")
                        if(next.length>8000 || busy || running) false
                        else {
                            attach(null)
                            draw=false
                            draft=next
                            office=false
                            true
                        }
                    }
                )
            }
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding().padding(horizontal=12.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            IconButton(onClick=back) { Icon(Icons.AutoMirrored.Filled.ArrowBack,"返回") }
            IconButton(enabled=!busy&&!recording,onClick={search="";history=true;launchTask { refresh() }}) { Icon(Icons.Default.Menu,"历史对话") }
            Text(last?.title ?: "AI 聊天",Modifier.weight(1f).align(Alignment.CenterVertically),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleMedium)
            IconButton(enabled=!busy&&!recording,onClick={launchTask {open(null);draft=""}}) { Icon(Icons.Default.Edit,"新对话") }
            Box {
                IconButton(enabled=!busy&&!recording,onClick={more=true}) { Icon(Icons.Default.MoreVert,"更多") }
                DropdownMenu(expanded=more,onDismissRequest={more=false}) {
                    DropdownMenuItem(text={Text("文件与成果")},enabled=!running && picked==null && !draw,onClick={more=false;office=true})
                    if(selected!=null) {
                        DropdownMenuItem(text={Text("对话图片")},onClick={more=false;media=true})
                        DropdownMenuItem(text={Text("重命名")},onClick={more=false;title=last?.title.orEmpty()})
                        DropdownMenuItem(text={Text("删除对话",color=MaterialTheme.colorScheme.error)},onClick={more=false;deleting=true})
                    }
                    DropdownMenuItem(text={Text("刷新对话")},onClick={more=false;refreshOnResume()})
                    DropdownMenuItem(text={Text("AI 测试台")},onClick={more=false;lab()})
                }
            }
        }
        if(rows.isEmpty() && !busy) {
            Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment=Alignment.CenterHorizontally,
                   verticalArrangement=Arrangement.Center) {
                Text("今天想聊点什么？",style=MaterialTheme.typography.headlineSmall)
                Text("对话仅自己可见，请勿输入敏感资料",style=MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(18.dp))
                if (draft.isBlank() && picked==null && !draw) {
                    OutlinedButton(onClick={office=true}) { Text("分析文件与查看成果") }
                    OutlinedButton(onClick={picker.launch("image/*")}) { Text("选择图片提问") }
                    OutlinedButton(onClick={draw=true;focus.requestFocus()}) { Text("生成图片") }
                }
            }
        }
        if(rows.isNotEmpty() || busy) LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list) {
            items(rows,key={it.id}) { row ->
                Column(Modifier.fillMaxWidth().padding(vertical=10.dp)) {
                    row.sourceImage?.let { key ->
                        Box(Modifier.align(Alignment.End).widthIn(max=232.dp).padding(bottom=6.dp)) {
                            ChatPhoto(row.threadId,key,refer={usePicture(key,it)})
                        }
                    }
                    Surface(modifier=Modifier.align(Alignment.End).widthIn(max=300.dp),shape=RoundedCornerShape(22.dp,22.dp,5.dp,22.dp),color=MaterialTheme.colorScheme.surfaceVariant) {
                        SelectionContainer { Text(row.prompt,Modifier.padding(12.dp)) }
                    }
                    Spacer(Modifier.height(12.dp))
                    if(row.status=="RUNNING") Text(row.reply.ifEmpty { "正在生成…" })
                    else {
                        if(row.status=="DONE") row.outputImage?.let { key ->
                            ChatPhoto(row.threadId,key,refer={usePicture(key,it)})
                            Row {
                                TextButton(onClick={usePicture(key,false)}) { Text("追问") }
                                TextButton(onClick={usePicture(key,true)}) { Text("修改图片") }
                            }
                        }
                        if(row.reply.isNotEmpty()) AssistantMarkdown(row.reply,palette)
                        if(row.status!="DONE") Text(if(row.status=="STOPPED") "已停止" else "回复中断")
                        Row {
                            if(row.reply.isNotEmpty()) TextButton(onClick={clipboard.setText(AnnotatedString(row.reply))}) { Text("复制") }
                            if(row.outputImage==null) TextButton(enabled=!busy&&!running&&draft.isBlank()&&picked==null,onClick={attach(null);draw=false;reference=row.sourceImage;draft=row.prompt;focus.requestFocus()}) {Text("编辑")}
                            if(row==last && row.outputImage==null && picked==null && !draw) TextButton(enabled=!busy&&!recording&&inbox.remaining>0,onClick={send(row)}) { Text("重新生成") }
                        }
                    }
                }
            }
        }
        if(rows.isNotEmpty() && list.canScrollForward && !list.isScrollInProgress) {
            TextButton(onClick={scope.launch {list.scrollToItem(rows.lastIndex,100000)}}) { Text("↓ 回到最新消息") }
        }
        if(error.isNotBlank()) TextButton(onClick={sync()}) { Text("$error · 重新同步") }
        if(picked!=null || reference!=null || draw) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            if(picked!=null || reference!=null) ChatPhoto(selected,reference,picked,true)
            TextButton(onClick={ draw=!draw },enabled=!busy&&!running) {
                Text(if(draw) { if(picked!=null || reference!=null) "参考图修改" else "生成图片" } else "看图追问")
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick={attach(null);draw=false},enabled=!busy) {Text("移除")}
        }
        if(confirmDrawing) AlertDialog(onDismissRequest={confirmDrawing=false},title={Text("确认生成一张图片？")},
            text={Text("将描述和所选图片发送至 ${inbox.imageProvider}，可能产生费用。今日还可生成 ${inbox.imageRemaining} 张。")},
            confirmButton={TextButton(onClick={confirmDrawing=false;send()}){Text("确认生成")}},
            dismissButton={TextButton(onClick={confirmDrawing=false}){Text("取消")}})
        Surface(shape=RoundedCornerShape(26.dp),color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(6.dp)) {
        androidx.compose.foundation.text.BasicTextField(value=draft,onValueChange={draft=it.take(8000)},maxLines=5,
            textStyle=MaterialTheme.typography.bodyLarge.copy(color=MaterialTheme.colorScheme.onSurface),
            cursorBrush=androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
            modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp).focusRequester(focus),
            decorationBox={field -> Box {
                if(draft.isEmpty())Text(if(recording)"正在录音…" else if(draw)"描述想要的图片…" else if(reference!=null||picked!=null)"想问这张图什么？" else "输入消息…",color=MaterialTheme.colorScheme.onSurfaceVariant)
                field()
            }})
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Box {
                IconButton(enabled=!busy&&!recording&&!running,onClick={menu=true}) {Icon(Icons.Default.Add,"添加附件")}
                DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                    DropdownMenuItem(text={Text("文件与报告 · Word / Excel / PDF")},enabled=picked==null && !draw,onClick={menu=false;office=true})
                    DropdownMenuItem(text={Text("CSV 月度分析")},enabled=picked==null && !draw,onClick={menu=false;csvPicker.launch("*/*")})
                    DropdownMenuItem(text={Text("拍照")},onClick={menu=false;camera()})
                    DropdownMenuItem(text={Text("从相册选择")},onClick={menu=false;picker.launch("image/*")})
                    DropdownMenuItem(text={Text(if(draw) "返回问答" else "生成或修改图片")},onClick={menu=false;draw=!draw})
                }
            }
            if(!draw && picked==null) TextButton(enabled=!busy&&!recording&&!running,onClick={office=true}) { Text("文件") }
            Spacer(Modifier.weight(1f))
            TextButton(enabled=!busy,onClick={if(recording) finishVoice() else requestMic.launch(Manifest.permission.RECORD_AUDIO)}) {
                Text(if(recording) "结束录音" else "语音输入")
            }
            if(running && last!=null) Button(enabled=!busy,onClick={launchTask {
                val stopped=api.post<Turn>("$BASE/runs/${last.id}/stop")
                rows=rows.dropLast(1)+stopped
            }}) { Text("停止") }
            else FilledIconButton(shape=CircleShape,enabled=!busy&&!recording&&draft.isNotBlank()&&inbox.remaining>0&&provider.isNotEmpty()&&(!draw||inbox.imageRemaining>0),onClick={if(draw) confirmDrawing=true else send()}) { Icon(Icons.Default.KeyboardArrowUp,"发送") }
        }
        }
        }
        Text(if(provider.isEmpty()) "请先配置对应模型" else "发送至 $provider · 今日剩余 ${inbox.remaining} 轮",style=MaterialTheme.typography.bodySmall)
    }
    if(media) AlertDialog(onDismissRequest={media=false},title={Text("对话图片")},text={
        val entries=rows.flatMap { listOfNotNull(it.sourceImage, it.outputImage?.takeIf { _ -> it.status=="DONE" }) }.distinct().reversed()
        if(entries.isEmpty()) Text("这个对话还没有图片")
        else LazyColumn {items(entries,key={it}) { key -> ChatPhoto(selected,key,refer={media=false;usePicture(key,it)}) }}
    },confirmButton={TextButton(onClick={media=false}) {Text("关闭")}})
    if(history) AlertDialog(onDismissRequest={history=false},title={Text("历史对话")},text={
        Column {
            OutlinedTextField(value=search,onValueChange={search=it},singleLine=true,placeholder={Text("搜索对话标题")})
            val matches=inbox.threads.filter { it.title.contains(search.trim(),ignoreCase=true) }
            if(matches.isEmpty()) Text("没有匹配的对话",Modifier.padding(12.dp))
            LazyColumn { items(matches,key={it.threadId}) { row ->
                TextButton(onClick={launchTask {open(row.threadId)}}) { Text(row.title,modifier=Modifier.fillMaxWidth(),maxLines=2,overflow=TextOverflow.Ellipsis) }
            }}
        }
    },confirmButton={TextButton(onClick={history=false}) {Text("关闭")}})
    if(deleting) AlertDialog(onDismissRequest={deleting=false},title={Text("永久删除这段对话？")},confirmButton={
        TextButton(onClick={deleting=false;launchTask { api.delete<Boolean>("$BASE/threads/$selected");open(null);refresh() }}) {Text("删除")}
    },dismissButton={TextButton(onClick={deleting=false}) {Text("取消")}})
    if(title!=null) AlertDialog(onDismissRequest={title=null},text={OutlinedTextField(title.orEmpty(),{title=it.take(80)})},confirmButton={
        TextButton(enabled=!title.isNullOrBlank(),onClick={val name=title.orEmpty();title=null;launchTask {
            api.post<Boolean,Map<String,String>>("$BASE/threads/$selected/title",mapOf("title" to name))
            rows=rows.map{it.copy(title=name)};refresh()
        }}) {Text("保存")}
    })
}

@Serializable private data class PictureData(val dataUrl:String)

private suspend fun preparePicture(source:android.graphics.ImageDecoder.Source) = withContext(Dispatchers.IO) {
    val bitmap=android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val side=maxOf(info.size.width,info.size.height)
        if(side>1600) decoder.setTargetSize((info.size.width*1600L/side).toInt().coerceAtLeast(1),(info.size.height*1600L/side).toInt().coerceAtLeast(1))
        decoder.allocator=android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
    }
    try {
        java.io.ByteArrayOutputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,it))
            it.toByteArray()
        }
    } finally { bitmap.recycle() }
}

@Composable
private fun ChatPhoto(thread:String?,picture:String?,local:ByteArray?=null,compact:Boolean=false,
                      refer:((Boolean)->Unit)?=null) {
    val api=LocalEnvironment.current.api
    var full by remember(thread,picture,local) { mutableStateOf(false) }
    var failed by remember(thread,picture,full,local) { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var original by remember(thread,picture,local,full) { mutableStateOf<ByteArray?>(null) }
    val context=LocalContext.current
    val writer=rememberCoroutineScope()
    val download=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/*")) { uri ->
        val bytes=original
        if(uri!=null && bytes!=null) writer.launch {
            val ok=withContext(Dispatchers.IO) { runCatching { requireNotNull(context.contentResolver.openOutputStream(uri)).use {it.write(bytes)} }.isSuccess }
            android.widget.Toast.makeText(context,if(ok)"图片已保存" else "保存失败",android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    var image by remember(thread,picture,local,full) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(thread,picture,local,full,reload) {
        try {
            failed=false
            val raw=local ?: android.util.Base64.decode(api.get<PictureData>(
                "$BASE/threads/$thread/pictures/$picture?preview=${!full}"
            ).dataUrl.substringAfter(','),android.util.Base64.DEFAULT)
            if(full) original=raw
            image=withContext(Dispatchers.Default) { android.graphics.BitmapFactory.decodeByteArray(raw,0,raw.size).asImageBitmap() }
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { failed=true }
    }
    @Composable fun display(modifier:Modifier) {
        Box(modifier,contentAlignment=Alignment.Center) {
            val value=image
            if(value!=null) Image(value,"对话图片",Modifier.fillMaxSize())
            else if(failed) TextButton(onClick={reload++}) { Text("重试") }
            else CircularProgressIndicator(Modifier.size(20.dp))
        }
    }
    display((if(compact) Modifier.size(44.dp) else Modifier.fillMaxWidth().height(170.dp)).clickable { full=true })
    if(full) androidx.compose.ui.window.Dialog(onDismissRequest={full=false}) {
        Surface(shape=MaterialTheme.shapes.large) {
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                display(Modifier.fillMaxWidth().heightIn(max=360.dp).height(340.dp))
                TextButton(enabled=original!=null,onClick={download.launch(if(original?.firstOrNull()==0x89.toByte())"ihomy.png" else "ihomy.jpg")}) {Text("保存图片")}
                Row {
                    if(refer!=null) {
                        TextButton(onClick={full=false;refer(false)}) {Text("追问")}
                        TextButton(onClick={full=false;refer(true)}) {Text("改图")}
                    }
                    TextButton(onClick={full=false}) {Text("关闭")}
                }
            }
        }
    }
}
