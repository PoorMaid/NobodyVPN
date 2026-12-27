package io.nekohasekai.sagernet.nobody

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.databinding.ItemNobodyGroupBinding
import io.nekohasekai.sagernet.databinding.ItemNobodyServerBinding
import io.nekohasekai.sagernet.databinding.ItemNobodyServerCompactBinding
import io.nekohasekai.sagernet.fmt.TypeMap
import io.nekohasekai.sagernet.nobody.core.NbFavs
import io.nekohasekai.sagernet.nobody.core.NbHealthStore
import io.nekohasekai.sagernet.nobody.core.NbPrefs
import io.nekohasekai.sagernet.nobody.core.NbTags
import moe.matsuri.nb4a.utils.toBytesString

class ServerListAdapter(
    private val onClick: (ProxyEntity) -> Unit,
    private val onLongClick: (ProxyEntity) -> Unit,
    private val onToggleSelect: (ProxyEntity) -> Unit,
    private val onGroupClick: (Int) -> Unit = {},
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        const val MODE_CARD = 0
        const val MODE_COMPACT = 1
        const val MODE_RESULT = 2

        private const val TYPE_CARD = 0
        private const val TYPE_COMPACT = 1
        private const val TYPE_GROUP = 2

        const val TIER_INSTANT = 0
        const val TIER_FAST = 1
        const val TIER_OK = 2
        const val TIER_SLOW = 3
        const val TIER_DEAD = 4
        const val TIER_UNTESTED = 5
    }

    private sealed class Row {
        data class Node(val entity: ProxyEntity) : Row()
        data class Group(val tier: Int) : Row()
    }

    private val rows = ArrayList<Row>()
    private var mode = MODE_CARD
    private var selectedId: Long = -1L
    private var favorites: Set<String> = emptySet()
    private var selectionMode = false
    private var checkedIds: Set<Long> = emptySet()

    fun currentMode(): Int = mode

    fun setSelectionMode(on: Boolean, checked: Set<Long>) {
        selectionMode = on
        checkedIds = checked
        notifyDataSetChanged()
    }

    fun updateChecked(checked: Set<Long>) {
        if (checkedIds == checked) return
        checkedIds = checked
        notifyItemRangeChanged(0, itemCount)
    }

    fun submit(list: List<ProxyEntity>, selected: Long, nextMode: Int = mode) {
        val oldRows = ArrayList(rows)
        val oldMode = mode
        val oldSelected = selectedId
        val oldFavorites = favorites
        rows.clear()
        rows.addAll(buildRows(list, nextMode))
        mode = nextMode
        selectedId = selected
        favorites = list.mapNotNull { NbFavs.keyOf(it) }.toSet()
        val sameShape = oldMode == mode && oldSelected == selected && oldFavorites == favorites &&
            oldRows.size == rows.size && oldRows.indices.all { index ->
                val old = oldRows[index]
                val now = rows[index]
                when {
                    old is Row.Group && now is Row.Group -> old.tier == now.tier
                    old is Row.Node && now is Row.Node -> old.entity.id == now.entity.id
                    else -> false
                }
            }
        if (!sameShape) {
            notifyDataSetChanged()
            return
        }
        val result = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldRows.size
            override fun getNewListSize() = rows.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean {
                val old = oldRows[oldPos]
                val now = rows[newPos]
                return when {
                    old is Row.Group && now is Row.Group -> old.tier == now.tier
                    old is Row.Node && now is Row.Node -> old.entity.id == now.entity.id
                    else -> false
                }
            }

            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean {
                val old = oldRows[oldPos]
                val now = rows[newPos]
                if (old is Row.Group && now is Row.Group) return old.tier == now.tier
                if (old is Row.Node && now is Row.Node) {
                    val a = old.entity
                    val b = now.entity
                    return a.displayName() == b.displayName() && a.status == b.status &&
                        a.ping == b.ping && a.tx == b.tx && a.rx == b.rx
                }
                return false
            }
        }, true)
        result.dispatchUpdatesTo(this)
    }

    fun tierOf(entity: ProxyEntity): Int {
        if (entity.status == NobodySubscriptions.STATUS_DEAD) return TIER_DEAD
        val ping = entity.ping
        if (entity.status != NobodySubscriptions.STATUS_AVAILABLE || ping <= 0) return TIER_UNTESTED
        return when {
            ping <= 100 -> TIER_INSTANT
            ping <= 300 -> TIER_FAST
            ping <= 800 -> TIER_OK
            else -> TIER_SLOW
        }
    }

    private fun buildRows(list: List<ProxyEntity>, target: Int): List<Row> {
        if (target != MODE_RESULT) return list.map { Row.Node(it) }
        val buckets = LinkedHashMap<Int, MutableList<ProxyEntity>>()
        for (entity in list) {
            buckets.getOrPut(tierOf(entity)) { ArrayList() }.add(entity)
        }
        val out = ArrayList<Row>(list.size + 6)
        for (tier in intArrayOf(TIER_INSTANT, TIER_FAST, TIER_OK, TIER_SLOW, TIER_DEAD, TIER_UNTESTED)) {
            val members = buckets[tier] ?: continue
            if (members.isEmpty()) continue
            if (tier != TIER_UNTESTED && tier != TIER_DEAD) members.sortBy { it.ping }
            out.add(Row.Group(tier))
            out.addAll(members.map { Row.Node(it) })
        }
        return out
    }

    fun notifyTagsChanged() {
        notifyDataSetChanged()
    }

    fun setSelected(id: Long) {
        if (selectedId == id) return
        selectedId = id
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Group -> TYPE_GROUP
        is Row.Node -> if (mode == MODE_COMPACT) TYPE_COMPACT else TYPE_CARD
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_COMPACT -> CompactHolder(ItemNobodyServerCompactBinding.inflate(inflater, parent, false))
            TYPE_GROUP -> GroupHolder(ItemNobodyGroupBinding.inflate(inflater, parent, false))
            else -> CardHolder(ItemNobodyServerBinding.inflate(inflater, parent, false))
        }
    }

    override fun getItemCount(): Int = rows.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is CardHolder -> (rows[position] as? Row.Node)?.let { holder.bind(it.entity) }
            is CompactHolder -> (rows[position] as? Row.Node)?.let { holder.bind(it.entity) }
            is GroupHolder -> (rows[position] as? Row.Group)?.let { holder.bind(it) }
        }
    }

    private fun markOf(entity: ProxyEntity): String {
        val key = NbFavs.keyOf(entity)
        val fav = key != null && favorites.contains(key)
        val locked = NbPrefs.lockedId == entity.id
        return (if (fav) "★ " else "") + (if (locked) "🔒 " else "")
    }

    private fun pingText(context: Context, entity: ProxyEntity): String = when (entity.status) {
        NobodySubscriptions.STATUS_AVAILABLE ->
            if (entity.ping > 0) "${entity.ping} ms" else context.getString(R.string.nobody_ping_idle)
        NobodySubscriptions.STATUS_DEAD -> context.getString(R.string.nobody_dead)
        else -> "--"
    }

    private fun dotOf(entity: ProxyEntity): Int = when (entity.status) {
        NobodySubscriptions.STATUS_AVAILABLE -> R.drawable.nobody_dot_available
        NobodySubscriptions.STATUS_DEAD -> R.drawable.nobody_dot_dead
        else -> R.drawable.nobody_dot_unknown
    }

    private fun bindCommon(root: View, dot: View, check: CheckBox?, entity: ProxyEntity) {
        dot.setBackgroundResource(dotOf(entity))
        check?.visibility = if (selectionMode) View.VISIBLE else View.GONE
        check?.isChecked = checkedIds.contains(entity.id)
        root.setOnClickListener {
            if (selectionMode) onToggleSelect(entity) else onClick(entity)
        }
        root.setOnLongClickListener {
            onLongClick(entity)
            true
        }
    }

    inner class CardHolder(val binding: ItemNobodyServerBinding) : RecyclerView.ViewHolder(binding.root) {

        private val protoColor = binding.proto.currentTextColor

        fun bind(entity: ProxyEntity) {
            val key = NbFavs.keyOf(entity)
            binding.name.text = markOf(entity) + entity.displayName()
            val proto = TypeMap.reversed[entity.type] ?: "-"
            val tags = if (key != null) NbTags.tagsOf(key) else emptyList()
            val bad = if (key != null) NbHealthStore.health(key).egressBad else false
            val parts = ArrayList<String>(3)
            parts.add(proto)
            if (bad) parts.add(binding.root.context.getString(R.string.nobody_egress_bad_tag))
            if (tags.isNotEmpty()) parts.add(NbTags.label(tags))
            binding.proto.text = parts.joinToString(" · ")
            binding.proto.setTextColor(if (bad) NbPalette.danger(binding.root.context) else protoColor)
            binding.ping.text = pingText(binding.root.context, entity)
            val used = entity.tx + entity.rx
            binding.traffic.text = if (used <= 0L) {
                binding.root.context.getString(R.string.nobody_traffic_idle)
            } else {
                "↑${entity.tx.toBytesString()} ↓${entity.rx.toBytesString()}"
            }
            val isSelected = entity.id == selectedId
            binding.name.setTypeface(null, if (isSelected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            bindCommon(binding.root, binding.statusDot, binding.check, entity)
        }
    }

    inner class CompactHolder(val binding: ItemNobodyServerCompactBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(entity: ProxyEntity) {
            binding.name.text = markOf(entity) + entity.displayName()
            binding.ping.text = pingText(binding.root.context, entity)
            val isSelected = entity.id == selectedId
            binding.name.setTypeface(null, if (isSelected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            bindCommon(binding.root, binding.statusDot, binding.check, entity)
        }
    }

    inner class GroupHolder(val binding: ItemNobodyGroupBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(group: Row.Group) {
            val context = binding.root.context
            binding.groupTitle.text = titleOf(context, group.tier)
            binding.groupNote.text = context.getString(R.string.nobody_group_note, countOf(group.tier))
            binding.groupDot.setBackgroundColor(toneOf(context, group.tier))
            binding.groupTitle.setTextColor(
                if (group.tier == TIER_UNTESTED) NbPalette.textSecondary(context) else NbPalette.textPrimary(context)
            )
            binding.root.setOnClickListener { onGroupClick(group.tier) }
        }
    }

    private fun countOf(tier: Int): Int = rows.count { it is Row.Node && tierOf(it.entity) == tier }

    fun titleOf(context: Context, tier: Int): String {
        val label = context.getString(
            when (tier) {
                TIER_INSTANT -> R.string.nobody_result_instant
                TIER_FAST -> R.string.nobody_result_fast
                TIER_OK -> R.string.nobody_result_ok
                TIER_SLOW -> R.string.nobody_result_slow
                TIER_DEAD -> R.string.nobody_result_dead
                else -> R.string.nobody_result_untested
            }
        )
        val range = when (tier) {
            TIER_INSTANT -> " · ≤100ms"
            TIER_FAST -> " · 100-300ms"
            TIER_OK -> " · 300-800ms"
            TIER_SLOW -> " · >800ms"
            else -> ""
        }
        return label + range
    }

    private fun toneOf(context: Context, tier: Int): Int = when (tier) {
        TIER_INSTANT, TIER_FAST -> NbPalette.ok(context)
        TIER_OK -> NbPalette.info(context)
        TIER_SLOW -> NbPalette.warn(context)
        TIER_DEAD -> NbPalette.danger(context)
        else -> NbPalette.textSecondary(context)
    }
}