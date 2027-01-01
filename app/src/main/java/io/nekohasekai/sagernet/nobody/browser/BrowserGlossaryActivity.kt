package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

import android.text.InputType
import io.nekohasekai.sagernet.nobody.NbUi
import io.nekohasekai.sagernet.nobody.ui.NbKit

class BrowserGlossaryActivity : BrowserPageActivity() {

    override val pageTitle: String = "术语表"

    override fun onPageCreate() {
        section("规则", "每行一条，写成 原文=译文。译文留空表示保持原文不翻译")
        hint("示例：Kubernetes=Kubernetes 会让 Kubernetes 原样保留；OpenAI=开放人工智能 会强制译成指定写法。英文术语按整词匹配，不会误伤更长单词。")
        val input = NbKit.input(this, "例如：\nTransformer=变换器\nRust=Rust")
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.minLines = 6
        input.setText(BrowserStore.translateGlossary)
        input.setSelection(input.text.length)
        val card = card()
        card.addView(input)
        row("保存术语表", "当前已配置 " + BrowserGlossary.count() + " 条") {
            BrowserStore.translateGlossary = input.text.toString().trim()
            NbUi.toast(this, "已保存 " + BrowserGlossary.count() + " 条术语")
            render()
        }
        row("清空术语表", "删除全部规则") {
            BrowserStore.translateGlossary = ""
            NbUi.toast(this, "术语表已清空")
            render()
        }
        section("生效范围", "整页翻译与持续翻译都会先保护术语，译完再还原；未勾选术语时不做任何替换。")
    }

    private fun render() {
        pageBody.removeAllViews()
        onPageCreate()
    }
}