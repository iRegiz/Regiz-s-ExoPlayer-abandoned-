package com.example.exoplayerapp

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/**
 * Адаптер связывает список данных (треки) со строками на экране.
 * RecyclerView создаёт только столько строк, сколько помещается на экране,
 * и переиспользует их при прокрутке — поэтому тысячи треков не тормозят.
 */
class TrackAdapter(
    private val onTrackClick: (Track) -> Unit
) : RecyclerView.Adapter<TrackAdapter.Holder>() {

    private var tracks: List<Track> = emptyList()
    private var playingId = -1L   // id трека, который сейчас играет (для подсветки)

    fun submit(newTracks: List<Track>) {
        tracks = newTracks
        notifyDataSetChanged()
    }

    fun setPlayingId(id: Long) {
        val oldIndex = tracks.indexOfFirst { it.id == playingId }
        playingId = id
        val newIndex = tracks.indexOfFirst { it.id == id }
        if (oldIndex >= 0) notifyItemChanged(oldIndex)
        if (newIndex >= 0) notifyItemChanged(newIndex)
    }

    override fun getItemCount() = tracks.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_track, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val track = tracks[position]
        val isPlaying = track.id == playingId

        holder.title.text = if (isPlaying) "▶ ${track.title}" else track.title
        holder.title.setTypeface(null, if (isPlaying) Typeface.BOLD else Typeface.NORMAL)
        holder.artist.text = track.artist
        holder.artist.visibility = if (track.artist.isEmpty()) View.GONE else View.VISIBLE
        holder.itemView.setOnClickListener { onTrackClick(track) }
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.title)
        val artist: TextView = view.findViewById(R.id.artist)
    }
}
