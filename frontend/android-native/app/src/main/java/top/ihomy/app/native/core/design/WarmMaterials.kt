package top.ihomy.app.nativeclient.core.design

// 对齐 Web warmMaterials.js。进程内固定种子，翻页、明暗切换都保留同一批纸张和插图。
internal val warmMaterialSeed = kotlin.random.Random.nextInt()

internal fun keyedWarmDraw(seed: Int, key: String): Double {
    var hash = seed
    for (ch in key) hash = (hash xor ch.code) * 16777619
    return mulberry32(hash)()
}

internal fun mulberry32(seed: Int): () -> Double {
    var a = seed
    return {
        a += 0x6d2b79f5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        (((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0)
    }
}
