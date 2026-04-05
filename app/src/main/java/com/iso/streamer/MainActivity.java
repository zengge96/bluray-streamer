package com.iso.streamer;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.iso.streamer.udf.UdfParser;
import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "BluRayISO";
    private static final int REQUEST_STORAGE_PERMISSION = 1001;
    
    private EditText etIsoUrl;
    private Button btnLoad;
    private ProgressBar progressBar;
    private TextView tvStatus;
    
    private ExecutorService executor;
    
    public static UdfParser parser;
    public static int serverPort = 0;
    public static String logFilePath = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        // 初始化日志
        initLog();
        log("=== App 启动 ===");
        
        setContentView(R.layout.activity_main);
        
        etIsoUrl = findViewById(R.id.et_iso_url);
        btnLoad = findViewById(R.id.btn_load);
        progressBar = findViewById(R.id.progress_bar);
        tvStatus = findViewById(R.id.tv_status);
        
        executor = Executors.newSingleThreadExecutor();
        
        btnLoad.setOnClickListener(v -> {
            // 先检查并请求存储权限
            if (checkStoragePermission()) {
                loadIso();
            } else {
                requestStoragePermission();
            }
        });
        
        etIsoUrl.setText("https://");
        log("onCreate 完成");
        
        // 启动时检查权限
        if (!checkStoragePermission()) {
            log("需要请求存储权限");
            // 不自动请求，让用户点击加载按钮时再请求
        } else {
            log("存储权限已拥有");
        }
    }

    private boolean checkStoragePermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) 
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestStoragePermission() {
        log("请求存储权限...");
        ActivityCompat.requestPermissions(this, 
            new String[]{
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, 
            REQUEST_STORAGE_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_STORAGE_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                log("存储权限已授予");
                Toast.makeText(this, "权限已授予", Toast.LENGTH_SHORT).show();
                loadIso();
            } else {
                log("存储权限被拒绝");
                Toast.makeText(this, "需要存储权限才能写日志", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void initLog() {
        try {
            // 使用日期+时间作为日志文件名，每次启动都是新文件
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.getDefault());
            String dateStr = sdf.format(new Date());
            File logDir = new File(Environment.getExternalStorageDirectory(), "TV/logs");
            if (!logDir.exists()) {
                boolean created = logDir.mkdirs();
                log("创建日志目录: " + created + ", path: " + logDir.getAbsolutePath());
            }
            File logFile = new File(logDir, "app_" + dateStr + ".log");
            logFilePath = logFile.getAbsolutePath();
            log("日志文件: " + logFilePath);
        } catch (Exception e) {
            Log.e(TAG, "Init log error: " + e.getMessage());
        }
    }

    public static void log(String msg) {
        try {
            String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
            String logMsg = time + " " + msg + "\n";
            Log.d(TAG, msg);
            if (!logFilePath.isEmpty()) {
                try (FileWriter fw = new FileWriter(logFilePath, true)) {
                    fw.write(logMsg);
                    fw.flush();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Log error: " + e.getMessage());
        }
    }

    private void loadIso() {
        String url = etIsoUrl.getText().toString().trim();
        log("点击加载按钮, URL: " + url);
        
        if (url.isEmpty() || !url.startsWith("http")) {
            Toast.makeText(this, "请输入有效的 HTTP URL", Toast.LENGTH_SHORT).show();
            log("无效的 URL");
            return;
        }
        
        btnLoad.setEnabled(false);
        progressBar.setVisibility(View.VISIBLE);
        tvStatus.setText("加载中...");
        
        executor.execute(() -> {
            try {
                log("开始解析 ISO...");
                parser = new UdfParser(url);
                parser.parse();
                log("解析完成, 文件数: " + parser.getFiles().size());
                
                if (parser.getFiles().isEmpty()) {
                    log("警告: 没有找到任何文件!");
                }
                
                runOnUiThread(() -> {
                    try {
                        log("启动 HTTP 服务器...");
                        HttpServer server = new HttpServer(parser);
                        server.start();
                        serverPort = server.getPort();
                        log("服务器启动成功, 端口: " + serverPort);
                        
                        Intent intent = new Intent(MainActivity.this, FileListActivity.class);
                        intent.putExtra("url", url);
                        intent.putExtra("port", serverPort);
                        startActivity(intent);
                        
                        btnLoad.setEnabled(true);
                        progressBar.setVisibility(View.GONE);
                        tvStatus.setText("");
                    } catch (Exception e) {
                        log("服务器错误: " + e.getMessage());
                        e.printStackTrace();
                        runOnUiThread(() -> {
                            Toast.makeText(MainActivity.this, "服务器错误: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            btnLoad.setEnabled(true);
                            progressBar.setVisibility(View.GONE);
                        });
                    }
                });
            } catch (Exception e) {
                log("解析失败: " + e.getMessage());
                e.printStackTrace();
                runOnUiThread(() -> {
                    Toast.makeText(this, "解析失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    btnLoad.setEnabled(true);
                    progressBar.setVisibility(View.GONE);
                    tvStatus.setText("");
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (executor != null) {
            executor.shutdown();
        }
        log("=== App 退出 ===");
    }
}