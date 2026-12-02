package hu.lacko.hivasjegyzet

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

data class Entry(
    val number: String,
    val title: String,
    val sub: String,
    val detail: String,
    val hasNotes: Boolean,
    val searchText: String,
    /** A hívások fülön: a hívás kezdete (0 = nem hívás) */
    val callDate: Long = 0,
    val callLabel: String = "",
    /** A dátumsor jobb oldalán a szám (üres, ha nem kell) */
    val subRight: String = ""
)

class EntryAdapter(private val onClick: (Entry) -> Unit) :
    RecyclerView.Adapter<EntryAdapter.VH>() {

    private var items: List<Entry> = emptyList()

    fun submit(list: List<Entry>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.e_title)
        val sub: TextView = v.findViewById(R.id.e_sub)
        val subRight: TextView = v.findViewById(R.id.e_sub_right)
        val subRow: View = v.findViewById(R.id.e_sub_row)
        val detail: TextView = v.findViewById(R.id.e_detail)
        val badge: TextView = v.findViewById(R.id.e_badge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_entry, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val e = items[position]
        h.title.text = e.title
        h.sub.text = e.sub
        h.subRight.text = e.subRight
        h.subRight.visibility = if (e.subRight.isBlank()) View.GONE else View.VISIBLE
        h.subRow.visibility = if (e.sub.isBlank() && e.subRight.isBlank()) View.GONE else View.VISIBLE
        h.detail.text = e.detail
        h.detail.visibility = if (e.detail.isBlank()) View.GONE else View.VISIBLE
        h.badge.visibility = if (e.hasNotes) View.VISIBLE else View.GONE
        h.itemView.setOnClickListener { onClick(e) }
    }
}
