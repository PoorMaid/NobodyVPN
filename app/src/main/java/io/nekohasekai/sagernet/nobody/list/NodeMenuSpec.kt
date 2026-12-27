package io.nekohasekai.sagernet.nobody.list

import android.content.Context
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.nobody.core.NbPrefs

object NodeMenuSpec {

    enum class Cmd { DETAIL, PROBE, CONNECT, VERIFY, TAG, FAVORITE, LOCK, COPY, DELETE }

    data class Item(
        val cmd: Cmd,
        val label: String,
        val icon: Int,
        val danger: Boolean = false,
    )

    fun build(context: Context, entity: ProxyEntity, favorite: Boolean): List<Item> {
        val locked = NbPrefs.lockedId != 0L && NbPrefs.lockedId == entity.id
        val items = ArrayList<Item>(9)
        items.add(Item(Cmd.DETAIL, context.getString(R.string.nobody_node_detail), R.drawable.ic_baseline_info_24))
        items.add(Item(Cmd.PROBE, context.getString(R.string.nobody_node_probe), R.drawable.ic_baseline_speed_24))
        items.add(Item(Cmd.CONNECT, context.getString(R.string.nobody_node_connect), R.drawable.nobody_ic_power))
        items.add(Item(Cmd.VERIFY, context.getString(R.string.nobody_node_verify), R.drawable.ic_nobody_verified))
        items.add(Item(Cmd.TAG, context.getString(R.string.nobody_tag_pick), R.drawable.ic_nobody_label))
        items.add(
            Item(
                Cmd.FAVORITE,
                context.getString(if (favorite) R.string.nobody_node_unfav else R.string.nobody_node_fav_do),
                R.drawable.ic_nobody_star,
            )
        )
        items.add(
            Item(
                Cmd.LOCK,
                context.getString(if (locked) R.string.nobody_node_unlock else R.string.nobody_node_lock),
                R.drawable.ic_nobody_lock,
            )
        )
        items.add(Item(Cmd.COPY, context.getString(R.string.nobody_node_copy), R.drawable.ic_nobody_copy))
        items.add(
            Item(
                Cmd.DELETE,
                context.getString(R.string.nobody_node_delete),
                R.drawable.ic_nobody_delete,
                true,
            )
        )
        return items
    }

    fun pingOptions(): IntArray = intArrayOf(0, 200, 400, 600, 1000, 1500)

    fun pingLabel(context: Context, value: Int): String =
        if (value <= 0) context.getString(R.string.nobody_ping_unlimited)
        else context.getString(R.string.nobody_ping_at_most, value)
}
