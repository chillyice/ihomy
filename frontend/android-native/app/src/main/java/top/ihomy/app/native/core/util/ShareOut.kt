package top.ihomy.app.nativeclient.core.util

import android.content.Context
import android.content.Intent

/** 调起系统分享面板:对齐 Web native/shareOut.js 的 shareUrl 兜底路径。 */
fun shareText(context: Context, url: String, title: String = "") {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
        if (title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
    }
    val chooser = Intent.createChooser(send, title.ifBlank { null }).apply {
        if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}
