package com.iso.streamer;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.iso.streamer.udf.IsoFile;
import com.iso.streamer.udf.UdfParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public class FileListActivity extends AppCompatActivity implements FileAdapter.OnItemClickListener {
    private static final String TAG = "FileListActivity";
    private TextView tvCurrentPath;
    private RecyclerView recyclerView;
    private FileAdapter adapter;
    private String currentPath = "";
    private int serverPort;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_file_list);
        
        tvCurrentPath = findViewById(R.id.tv_current_path);
        recyclerView = findViewById(R.id.recycler_view);
        
        serverPort = getIntent().getIntExtra("port", 8080);
        
        adapter = new FileAdapter(this);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);
        
        loadFiles("");
    }

    private void loadFiles(String path) {
        currentPath = path;
        tvCurrentPath.setText("/" + path);
        
        log("loadFiles: " + path);
        
        List<FileItem> items = new ArrayList<>();
        
        // Add parent directory
        if (!path.isEmpty()) {
            String parent = path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
            items.add(new FileItem("..", parent, true, 0));
        }
        
        // Get files in current path
        Set<FileItem> dirs = new TreeSet<>((a, b) -> {
            if (a.isDir != b.isDir) return b.isDir ? 1 : -1;
            return a.name.compareTo(b.name);
        });
        Set<FileItem> files = new TreeSet<>((a, b) -> a.name.compareTo(b.name));
        
        // 记录所有文件用于调试
        List<String> allParents = new ArrayList<>();
        
        for (IsoFile f : MainActivity.parser.getFiles()) {
            String parent = f.fullPath.contains("/") ? f.fullPath.substring(0, f.fullPath.lastIndexOf('/')) : "";
            if (!allParents.contains(parent) && !parent.isEmpty()) {
                allParents.add(parent);
            }
            
            if (path.isEmpty()) {
                // 根目录：显示顶层目录和文件
                if (parent.isEmpty()) {
                    // 文件直接在根目录
                    if (f.isDirectory) {
                        dirs.add(new FileItem(f.name, f.fullPath, true, 0));
                    } else {
                        files.add(new FileItem(f.name, f.fullPath, false, f.size));
                    }
                } else if (!parent.contains("/")) {
                    // 顶层目录
                    if (f.isDirectory) {
                        dirs.add(new FileItem(f.name, f.fullPath, true, 0));
                    } else {
                        files.add(new FileItem(f.name, f.fullPath, false, f.size));
                    }
                }
            } else {
                // 非根目录：正常匹配
                if (parent.equals(path)) {
                    if (f.isDirectory) {
                        dirs.add(new FileItem(f.name, f.fullPath, true, 0));
                    } else {
                        files.add(new FileItem(f.name, f.fullPath, false, f.size));
                    }
                }
            }
        }
        
        log("顶层目录: " + allParents);
        log("找到目录: " + dirs.size() + ", 文件: " + files.size());
        
        items.addAll(dirs);
        items.addAll(files);
        adapter.setItems(items);
    }

    @Override
    public void onItemClick(FileItem item) {
        if (item.name.equals("..")) {
            loadFiles(item.path);
        } else if (item.isDir) {
            loadFiles(item.path);
        } else {
            playFile(item.path);
        }
    }

    private void log(String msg) {
        Log.d(TAG, msg);
        MainActivity.log("[FileList] " + msg);
    }

    private void playFile(String fullPath) {
        Intent intent = new Intent(this, VideoPlayerActivity.class);
        intent.putExtra("port", serverPort);
        intent.putExtra("path", fullPath);
        startActivity(intent);
    }

    static class FileItem {
        String name;
        String path;
        boolean isDir;
        long size;

        FileItem(String name, String path, boolean isDir, long size) {
            this.name = name;
            this.path = path;
            this.isDir = isDir;
            this.size = size;
        }

        String getFormattedSize() {
            if (isDir) return "DIR";
            if (size <= 0) return "-";
            if (size < 1024) return size + " B";
            if (size < 1024 * 1024) return String.format("%.1f KB", size / 1024.0);
            if (size < 1024 * 1024 * 1024) return String.format("%.1f MB", size / (1024.0 * 1024));
            return String.format("%.2f GB", size / (1024.0 * 1024 * 1024));
        }
    }
}