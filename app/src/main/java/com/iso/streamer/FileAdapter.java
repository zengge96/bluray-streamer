package com.iso.streamer;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;

public class FileAdapter extends RecyclerView.Adapter<FileAdapter.ViewHolder> {
    private List<FileListActivity.FileItem> items = new ArrayList<>();
    private final OnItemClickListener listener;

    public interface OnItemClickListener {
        void onItemClick(FileListActivity.FileItem item);
    }

    public FileAdapter(OnItemClickListener listener) {
        this.listener = listener;
    }

    public void setItems(List<FileListActivity.FileItem> items) {
        this.items = items;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_file, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        FileListActivity.FileItem item = items.get(position);
        holder.bind(item);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    class ViewHolder extends RecyclerView.ViewHolder {
        private final ImageView ivIcon;
        private final TextView tvName;
        private final TextView tvSize;

        ViewHolder(View itemView) {
            super(itemView);
            ivIcon = itemView.findViewById(R.id.iv_icon);
            tvName = itemView.findViewById(R.id.tv_name);
            tvSize = itemView.findViewById(R.id.tv_size);
        }

        void bind(FileListActivity.FileItem item) {
            tvName.setText(item.name);
            
            if (item.isDir) {
                ivIcon.setImageResource(android.R.drawable.ic_menu_agenda);
                tvSize.setText("DIR");
            } else {
                String ext = "";
                if (item.name.contains(".")) {
                    ext = item.name.substring(item.name.lastIndexOf('.') + 1).toLowerCase();
                }
                if (ext.equals("m2ts") || ext.equals("mts") || ext.equals("mp4")) {
                    ivIcon.setImageResource(android.R.drawable.ic_media_play);
                } else {
                    ivIcon.setImageResource(android.R.drawable.ic_menu_save);
                }
                tvSize.setText(item.getFormattedSize());
            }

            itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onItemClick(item);
                }
            });
        }
    }
}