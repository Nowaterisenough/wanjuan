package io.wanjuan.app.ui.rss.favorites

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.data.entities.RssArticle
import io.wanjuan.app.data.entities.RssStar
import io.wanjuan.app.databinding.DialogRssFavoriteConfigBinding
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding

class RssFavoritesDialog() : BaseDialogFragment(R.layout.dialog_rss_favorite_config, true) {

    constructor(rssArticle: RssArticle, saved: Boolean) : this() {
        arguments = Bundle().apply {
            putBoolean("saved", saved)
            putString("title", rssArticle.title)
            putString("group", rssArticle.group)
        }
    }

    constructor(rssStar: RssStar, saved: Boolean) : this() {
        arguments = Bundle().apply {
            putBoolean("saved", saved)
            putString("title", rssStar.title)
            putString("group", rssStar.group)
        }
    }

    private val binding by viewBinding(DialogRssFavoriteConfigBinding::bind)

    override fun onStart() {
        super.onStart()
        setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        binding.toolBar.setBackgroundColor(primaryColor)
        val arguments = arguments ?: let {
            dismiss()
            return
        }

        var title = arguments.getString("title")
        val saved = arguments.getBoolean("saved")
        binding.run {
            editTitle.setText(title)
            editGroup.setText(arguments.getString("group"))
            toolBar.setTitle(if (saved) R.string.rss_edit_favorite else R.string.rss_new_favorite)
            tvFooterLeft.setText(R.string.rss_remove_favorite)
            tvFooterLeft.visibility = if (saved) View.VISIBLE else View.GONE
            tvCancel.setOnClickListener {
                dismiss()
            }
            tvOk.setOnClickListener {
                val editTitle = editTitle.text.toString()
                if (editTitle.isNotBlank()) {
                    title = editTitle
                }
                val group = editGroup.text.toString().trim().ifBlank { RssStar().group }
                callback?.updateFavorite(title, group)
                dismiss()
            }
            tvFooterLeft.setOnClickListener {
                callback?.deleteFavorite()
                dismiss()
            }
        }
    }

    val callback get() = (parentFragment as? Callback) ?: (activity as? Callback)

    interface Callback {

        fun updateFavorite(title: String?, group: String?)

        fun deleteFavorite()

    }

}
