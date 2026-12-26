package top.ihomy.app.nativeclient.features.health

import android.app.Activity
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import top.ihomy.app.nativeclient.R

/**
 * Health Connect 的「数据用途说明」页。
 * 系统授权弹窗里的「隐私政策/为什么需要」会打开这个 Activity(androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE),
 * 文案只说用户能做什么,不写表名/接口/权限码。
 */
class HealthPermissionRationaleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            24f,
            resources.displayMetrics,
        ).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = getString(R.string.health_rationale_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        })
        root.addView(TextView(this).apply {
            text = getString(R.string.health_rationale_body)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, pad / 2, 0, pad / 2)
        })
        root.addView(Button(this).apply {
            text = getString(R.string.health_rationale_ok)
            gravity = Gravity.CENTER
            setOnClickListener { finish() }
        })
        setContentView(root)
    }
}
