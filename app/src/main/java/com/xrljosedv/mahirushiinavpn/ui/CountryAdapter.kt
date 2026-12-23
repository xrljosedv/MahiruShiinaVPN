package com.xrljosedv.mahirushiinavpn.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.xrljosedv.mahirushiinavpn.R
import com.xrljosedv.mahirushiinavpn.data.CountryInfo
import com.xrljosedv.mahirushiinavpn.data.ProxyNode

data class CountryUiRow(
    val country: CountryInfo,
    val cachedCount: Int,
    val expanded: Boolean = false,
    val loading: Boolean = false,
    val nodes: List<ProxyNode> = emptyList()
)

class CountryAdapter(
    private val onToggleCountry: (CountryInfo) -> Unit,
    private val onSelectNode: (ProxyNode) -> Unit
) : RecyclerView.Adapter<CountryAdapter.Holder>() {

    private var items: List<CountryUiRow> = emptyList()

    fun submitList(newItems: List<CountryUiRow>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_country_group, parent, false)
        return Holder(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val header: LinearLayout = itemView.findViewById(R.id.rowHeader)
        private val tvFlag: TextView = itemView.findViewById(R.id.tvFlag)
        private val tvName: TextView = itemView.findViewById(R.id.tvCountryName)
        private val tvSubtitle: TextView = itemView.findViewById(R.id.tvCountrySubtitle)
        private val tvBadge: TextView = itemView.findViewById(R.id.tvNodeCountBadge)
        private val tvArrow: TextView = itemView.findViewById(R.id.tvExpandArrow)
        private val container: LinearLayout = itemView.findViewById(R.id.layoutNodesContainer)

        fun bind(row: CountryUiRow) {
            val ctx = itemView.context
            tvFlag.text = row.country.flag
            tvName.text = row.country.nameEs
            tvArrow.text = if (row.expanded) "⌃" else "⌄"

            val totalAvailable = maxOf(row.cachedCount, row.nodes.size)
            if (totalAvailable > 0) {
                tvSubtitle.text = "${row.country.continent} • $totalAvailable nodos gratuitos listos"
                tvBadge.text = "⚡ $totalAvailable"
                tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.status_green))
            } else {
                tvSubtitle.text = "${row.country.continent} • Toca para buscar IP o Relay óptimo"
                tvBadge.text = "🔍 Auto"
                tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.gold_accent))
            }

            header.setOnClickListener { onToggleCountry(row.country) }

            container.removeAllViews()
            if (!row.expanded) {
                container.visibility = View.GONE
                return
            }

            container.visibility = View.VISIBLE
            if (row.loading) {
                val tv = TextView(ctx).apply {
                    text = "🔎 Escaneando 30+ fuentes + GeoIP y probando ping real..."
                    setTextColor(ContextCompat.getColor(ctx, R.color.gold_accent))
                    textSize = 12f
                    setPadding(8, 10, 8, 10)
                }
                container.addView(tv)
                return
            }

            val inflater = LayoutInflater.from(ctx)
            row.nodes.forEach { node ->
                val nodeView = inflater.inflate(R.layout.item_server_node, container, false)
                val tvTitle = nodeView.findViewById<TextView>(R.id.tvNodeTitle)
                val tvInfo = nodeView.findViewById<TextView>(R.id.tvNodeInfo)
                val tvPing = nodeView.findViewById<TextView>(R.id.tvNodePing)
                val btnUse = nodeView.findViewById<TextView>(R.id.btnNodeConnect)

                tvTitle.text = "${node.protocol.label} • ${node.displayAddress()}"
                val extra = if (node.isRegionalFallback && node.fallbackNote.isNotBlank()) {
                    node.fallbackNote
                } else {
                    "${node.source} • ${node.anonymity}"
                }
                tvInfo.text = extra
                tvPing.text = "${node.pingMs}ms"
                val pingColor = when {
                    node.pingMs < 180 -> R.color.status_green
                    node.pingMs < 450 -> R.color.status_amber
                    else -> R.color.status_red
                }
                tvPing.setTextColor(ContextCompat.getColor(ctx, pingColor))

                nodeView.setOnClickListener { onSelectNode(node) }
                btnUse.setOnClickListener { onSelectNode(node) }
                container.addView(nodeView)
            }
        }
    }
}
