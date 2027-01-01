package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.QuickItem

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.nobody.NbPalette

class QuickAdapter(
    private val onOpen: (QuickItem) -> Unit,
    private val onEdit: (QuickItem) -> Unit,
    private val onRemove: (QuickItem) -> Unit,
    private val onAdd: () -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = ArrayList<QuickItem>()

    var editMode: Boolean = false
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    fun submit(list: List<QuickItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size + 1

    override fun getItemViewType(position: Int): Int = if (position >= items.size) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_nobody_quick, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val h = holder as Holder
        styleLetter(h.letter)
        if (position >= items.size) {
            h.letter.visibility = TextView.VISIBLE
            h.letter.text = "+"
            h.icon.visibility = ImageView.GONE
            h.remove.visibility = View.GONE
            h.title.text = h.itemView.context.getString(R.string.nobody_browser_quick_add)
            h.itemView.setOnClickListener { onAdd() }
            h.itemView.setOnLongClickListener { false }
            return
        }
        val item = items[position]
        h.letter.text = BrowserIcons.letter(item.title, item.url)
        h.title.text = item.title
        h.remove.visibility = if (editMode) View.VISIBLE else View.GONE
        if (item.icon.startsWith("http")) {
            BrowserIcons.load(item.icon, h.icon, h.letter)
        } else {
            BrowserIcons.load(item.url, h.icon, h.letter)
        }
        h.itemView.setOnClickListener {
            if (editMode) onEdit(item) else onOpen(item)
        }
        h.itemView.setOnLongClickListener {
            onEdit(item)
            true
        }
        h.remove.setOnClickListener { onRemove(item) }
    }

    private fun styleLetter(view: TextView) {
        val accent = NbPalette.accent(view.context)
        val background = GradientDrawable()
        background.shape = GradientDrawable.OVAL
        background.setColor(accent)
        view.background = background
        view.setTextColor(NbPalette.onColor(accent))
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.quick_icon)
        val letter: TextView = view.findViewById(R.id.quick_letter)
        val remove: ImageView = view.findViewById(R.id.quick_remove)
        val title: TextView = view.findViewById(R.id.quick_title)
    }
}