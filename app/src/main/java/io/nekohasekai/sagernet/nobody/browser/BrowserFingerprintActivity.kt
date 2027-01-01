package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

class BrowserFingerprintActivity : BrowserPageActivity() {

    override val pageTitle: String = "指纹防护"

    override fun onPageCreate() {
        section("防护项", "默认全部关闭。开启后对当前浏览的页面生效，刷新后应用")
        switchRow("Canvas 指纹", "在画布读取像素时加入稳定噪点，防止显卡与字体特征被识别", BrowserStore.fpCanvas) {
            BrowserStore.fpCanvas = it
        }
        switchRow("WebGL 指纹", "显卡型号与渲染器统一报告为通用值", BrowserStore.fpWebgl) {
            BrowserStore.fpWebgl = it
        }
        switchRow("音频指纹", "音频采样加入极小扰动，听感不受影响", BrowserStore.fpAudio) {
            BrowserStore.fpAudio = it
        }
        switchRow("时区统一", "页面读到的时区固定为 UTC，与真实所在地解耦", BrowserStore.fpTimezone) {
            BrowserStore.fpTimezone = it
        }
        switchRow("元素位置扰动", "元素尺寸读取加入不超过 1 像素的抖动，用于对抗布局探测", BrowserStore.fpRects) {
            BrowserStore.fpRects = it
        }
        hint("已启用 " + BrowserFingerprint.count() + " 项。元素位置扰动可能让个别站点的滚动定位轻微偏移，出现异常时可单独关闭该项。")
        section("混合内容", "HTTPS 页面里加载 HTTP 资源时的处理方式")
        row("混合内容策略", mixedLabel() + "（轻触切换）") {
            pickMixed()
        }
        hint("阻止模式最安全，但会让部分老站点的图片或脚本无法加载；兼容模式只阻止脚本类资源。")
    }

    private fun mixedLabel(): String = when (BrowserStore.mixedContent) {
        1 -> "全部阻止"
        2 -> "全部允许"
        else -> "兼容模式"
    }

    private fun pickMixed() {
        val values = arrayOf("兼容模式（推荐）", "全部阻止", "全部允许")
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("混合内容策略")
            .setSingleChoiceItems(values, BrowserStore.mixedContent) { dialog, which ->
                BrowserStore.mixedContent = which
                dialog.dismiss()
                render()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun render() {
        pageBody.removeAllViews()
        onPageCreate()
    }
}