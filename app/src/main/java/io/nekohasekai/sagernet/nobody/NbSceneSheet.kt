package io.nekohasekai.sagernet.nobody

import android.content.ClipboardManager
import android.content.Context
import android.widget.EditText
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.nobody.core.NbEventLog
import io.nekohasekai.sagernet.nobody.core.NbPrefs
import io.nekohasekai.sagernet.nobody.core.NbRouteMode
import io.nekohasekai.sagernet.nobody.core.NbScene

object NbSceneSheet {

    fun show(activity: FragmentActivity, onChanged: () -> Unit) {
        if (!NbUi.alive(activity)) return
        fun toast(text: String) {
            NbUi.toastLong(activity, text)
        }

        fun nameDialog(title: String, initial: String, onDone: (String?) -> Unit) {
            val input = EditText(activity).apply {
                setText(initial)
                setSingleLine(true)
            }
            MaterialAlertDialogBuilder(activity)
                .setTitle(title)
                .setView(input)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val text = input.text.toString().trim()
                    onDone(if (text.isEmpty()) null else text)
                }
                .setNegativeButton(android.R.string.cancel) { _, _ -> onDone(null) }
                .show()
        }

        fun saveCurrent() {
            nameDialog(activity.getString(R.string.nobody_scene_new), "") { name ->
                if (name == null) return@nameDialog
                val scene = NbScene.capture(name)
                if (!NbScene.save(scene)) {
                    toast(activity.getString(R.string.nobody_scene_full, NbScene.MAX_SCENES))
                    return@nameDialog
                }
                NbScene.setCurrent(scene.id)
                NbEventLog.record("保存场景「" + name + "」：" + scene.describe())
                toast(activity.getString(R.string.nobody_scene_saved, name))
                onChanged()
                show(activity, onChanged)
            }
        }

        val scenes = NbScene.all()
        if (scenes.isEmpty()) {
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.nobody_scene)
                .setMessage(R.string.nobody_scene_empty)
                .setPositiveButton(R.string.nobody_scene_new) { _, _ -> saveCurrent() }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            return
        }
        val current = NbScene.currentId()
        val labels = scenes.map { scene ->
            (if (scene.id == current) "● " else "") + scene.name + "\n" + scene.describe()
        }.toTypedArray()
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.nobody_scene)
            .setItems(labels) { _, which ->
                val scene = scenes[which]
                MaterialAlertDialogBuilder(activity)
                    .setTitle(scene.name)
                    .setItems(
                        arrayOf(
                            activity.getString(R.string.nobody_scene_apply),
                            activity.getString(R.string.nobody_scene_overwrite),
                            activity.getString(R.string.nobody_scene_rename),
                            activity.getString(R.string.nobody_scene_copy),
                            activity.getString(R.string.nobody_scene_delete),
                        )
                    ) { _, action ->
                        when (action) {
                            0 -> {
                                val before = NbRouteMode.sanitize(NbPrefs.routeMode)
                                NbScene.apply(scene)
                                NbEventLog.record("应用场景「" + scene.name + "」")
                                toast(activity.getString(R.string.nobody_scene_applied, scene.name))
                                val after = NbRouteMode.sanitize(NbPrefs.routeMode)
                                if (before != after && DataStore.serviceState.canStop) {
                                    runCatching { SagerNet.reloadService() }
                                    toast(activity.getString(R.string.nobody_scene_reloaded))
                                }
                                onChanged()
                            }
                            1 -> {
                                val updated = NbScene.capture(scene.name, scene.id)
                                NbScene.save(updated)
                                toast(activity.getString(R.string.nobody_scene_overwritten, scene.name))
                                onChanged()
                                show(activity, onChanged)
                            }
                            2 -> {
                                nameDialog(activity.getString(R.string.nobody_scene_rename), scene.name) { name ->
                                    if (name == null) return@nameDialog
                                    val renamed = NbScene.capture(name, scene.id)
                                    NbScene.save(renamed)
                                    onChanged()
                                    show(activity, onChanged)
                                }
                            }
                            3 -> {
                                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(
                                    android.content.ClipData.newPlainText("nobody-scene", NbScene.exportOne(scene))
                                )
                                toast(activity.getString(R.string.nobody_scene_copied, scene.name))
                            }
                            else -> {
                                NbScene.delete(scene.id)
                                toast(activity.getString(R.string.nobody_scene_deleted, scene.name))
                                onChanged()
                                show(activity, onChanged)
                            }
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
            .setPositiveButton(R.string.nobody_scene_new) { _, _ -> saveCurrent() }
            .setNeutralButton(R.string.nobody_scene_import) { _, _ ->
                val input = EditText(activity).apply {
                    hint = activity.getString(R.string.nobody_scene_import_hint)
                    setSingleLine(false)
                    minLines = 3
                }
                MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.nobody_scene_import)
                    .setView(input)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        val scene = NbScene.importOne(input.text.toString().trim())
                        if (scene == null) {
                            toast(activity.getString(R.string.nobody_scene_import_fail))
                        } else if (!NbScene.save(scene)) {
                            toast(activity.getString(R.string.nobody_scene_full, NbScene.MAX_SCENES))
                        } else {
                            toast(activity.getString(R.string.nobody_scene_imported, scene.name))
                            onChanged()
                            show(activity, onChanged)
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
            .show()
    }

    fun statusLine(): String {
        val name = NbScene.currentName() ?: return ""
        return " · 场景 " + name
    }

    fun markServiceRunning(): Boolean = DataStore.serviceState == BaseService.State.Connected
}