package br.papito.launcher

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast

/** Gaveta com todos os apps instalados. */
class AppsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_apps)

        val repo = AppRepo(this)
        val list = repo.list()
        val grid = findViewById<GridView>(R.id.grid)

        grid.adapter = object : BaseAdapter() {
            override fun getCount(): Int = list.size
            override fun getItem(position: Int): Any = list[position]
            override fun getItemId(position: Int): Long = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val v = convertView ?: layoutInflater.inflate(R.layout.app_item, parent, false)
                val app = list[position]
                v.findViewById<ImageView>(R.id.app_icon).setImageDrawable(repo.icon(app.pkg))
                v.findViewById<TextView>(R.id.app_label).text = app.label
                return v
            }
        }
        grid.setOnItemClickListener { _, _, position, _ ->
            repo.launch(list[position].pkg)
            finish()
        }
        // Segurar um app mostra o nome técnico dele (ajuda a achar o app certo do CarPlay)
        grid.setOnItemLongClickListener { _, _, position, _ ->
            val a = list[position]
            Toast.makeText(this, "${a.label}\n${a.pkg}", Toast.LENGTH_LONG).show()
            true
        }
        findViewById<View>(R.id.close).setOnClickListener { finish() }
    }
}
