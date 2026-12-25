package io.nekohasekai.sagernet.nobody

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.databinding.ItemNobodyServerBinding
import io.nekohasekai.sagernet.fmt.TypeMap
import io.nekohasekai.sagernet.nobody.core.NbFavs
import io.nekohasekai.sagernet.nobody.core.NbHealthStore
import io.nekohasekai.sagernet.nobody.core.NbTags
import moe.matsuri.nb4a.utils.toBytesString

class ServerListAdapter(
    private val onClick: (ProxyEntity) -> Unit,
    private val onLongClick: (ProxyEntity) -> Unit,
    private val onToggleSelect: (ProxyEntity) -> Unit,
) : RecyclerView.Adapter<ServerListAdapter.Holder>() {

    private val items = ArrayList<ProxyEntity>()
    private var selectedId: Long = -1L
    private var favorites: Set<String> = emptySet()
    private var selectionMode = false
    private var checkedIds: Set<Long> = emptySet()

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

    fun submit(list: List<ProxyEntity>, selected: Long) {
        val oldItems = ArrayList(items)
        val oldSelected = selectedId
        val oldFavorites = favorites
        items.clear()
        items.addAll(list)
        selectedId = selected
        favorites = list.mapNotNull { NbFavs.keyOf(it) }.toSet()
        if (oldSelected == selected && oldFavorites == favorites) {
            val result = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize() = oldItems.size
                override fun getNewListSize() = items.size
                override fun areItemsTheSame(oldPos: Int, newPos: Int) =
                    oldItems[oldPos].id == items[newPos].id
                override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean {
                    val old = oldItems[oldPos]
                    val new = items[newPos]
                    return old.displayName() == new.displayName() &&
                        old.status == new.status &&
                        old.ping == new.ping &&
                        old.tx == new.tx &&
                        old.rx == new.rx
                }
            }, true)
            result.dispatchUpdatesTo(this)
        } else {
            notifyDataSetChanged()
        }
    }

    fun notifyTagsChanged() {
        notifyDataSetChanged()
    }

    fun setSelected(id: Long) {
        if (selectedId == id) return
        selectedId = id
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemNobodyServerBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    inner class Holder(val binding: ItemNobodyServerBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private val protoColor = binding.proto.currentTextColor

        fun bind(entity: ProxyEntity) {
            val key = NbFavs.keyOf(entity)
            val fav = key != null && favorites.contains(key)
            val locked = io.nekohasekai.sagernet.nobody.core.NbPrefs.lockedId == entity.id
            val mark = (if (fav) "★ " else "") + (if (locked) "🔒 " else "")
            binding.name.text = mark + entity.displayName()
            val proto = TypeMap.reversed[entity.type] ?: "-"
            val tags = if (key != null) NbTags.tagsOf(key) else emptyList()
            val bad = if (key != null) NbHealthStore.health(key).egressBad else false
            val parts = ArrayList<String>(3)
            parts.add(proto)
            if (bad) parts.add(binding.root.context.getString(R.string.nobody_egress_bad_tag))
            if (tags.isNotEmpty()) parts.add(NbTags.label(tags))
            binding.proto.text = parts.joinToString(" · ")
            binding.proto.setTextColor(if (bad) NbPalette.danger(binding.root.context) else protoColor)
            when (entity.status) {
                NobodySubscriptions.STATUS_AVAILABLE -> {
                    binding.statusDot.setBackgroundResource(R.drawable.nobody_dot_available)
                    binding.ping.text = if (entity.ping > 0) {
                        "${entity.ping} ms"
                    } else {
                        binding.root.context.getString(R.string.nobody_ping_idle)
                    }
                }
                NobodySubscriptions.STATUS_DEAD -> {
                    binding.statusDot.setBackgroundResource(R.drawable.nobody_dot_dead)
                    binding.ping.text = binding.root.context.getString(R.string.nobody_dead)
                }
                else -> {
                    binding.statusDot.setBackgroundResource(R.drawable.nobody_dot_unknown)
                    binding.ping.text = "--"
                }
            }
            val used = entity.tx + entity.rx
            if (used <= 0L) {
                binding.traffic.text = binding.root.context.getString(R.string.nobody_traffic_idle)
            } else {
                binding.traffic.text = "↑${entity.tx.toBytesString()} ↓${entity.rx.toBytesString()}"
            }
            val isSelected = entity.id == selectedId
            binding.name.setTypeface(null, if (isSelected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            binding.check.visibility = if (selectionMode) android.view.View.VISIBLE else android.view.View.GONE
            binding.check.isChecked = checkedIds.contains(entity.id)
            binding.root.setOnClickListener {
                if (selectionMode) onToggleSelect(entity) else onClick(entity)
            }
            binding.root.setOnLongClickListener {
                onLongClick(entity)
                true
            }
        }
    }
}
