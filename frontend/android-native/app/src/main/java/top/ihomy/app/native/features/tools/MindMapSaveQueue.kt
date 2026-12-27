package top.ihomy.app.nativeclient.features.tools

import kotlinx.coroutines.CompletableDeferred

/** 同一编辑器在主线程调用。新操作只替换未启动的延时任务，不能取消已经发给服务端的请求。 */
internal class MindMapSaveQueue {
    var revision: Long = 0
        private set
    private var saved = 0L
    private var writing: CompletableDeferred<Boolean>? = null

    val dirty: Boolean get() = revision != saved

    fun edit() {
        revision++
    }

    fun acceptRemote() {
        check(writing == null)
        revision++
        saved = revision
    }

    /** 返回、快照和保存共享在途结果。版本冲突时的强制覆盖只适用于已确认的那次写入。 */
    suspend fun flush(overwrite: Boolean = false, write: suspend (Boolean) -> Unit): Boolean {
        writing?.let { return it.await() }
        val done = CompletableDeferred<Boolean>()
        writing = done
        var success = false
        try {
            var force = overwrite
            while (dirty || force) {
                val current = revision
                write(force)
                saved = current
                force = false
            }
            success = true
            return true
        } finally {
            writing = null
            done.complete(success)
        }
    }
}
