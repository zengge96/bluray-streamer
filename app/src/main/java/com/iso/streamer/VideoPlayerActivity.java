package com.iso.streamer;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ProgressBar;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import java.net.URLEncoder;

public class VideoPlayerActivity extends AppCompatActivity {
    private ExoPlayer player;
    private int serverPort;
    private String filePath;
    private ProgressBar progressBar;

    @OptIn(markerClass = UnstableApi.class)
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        // 日志已经初始化过了，直接用
        MainActivity.log("========== VideoPlayer 启动 ==========");
        
        setContentView(R.layout.activity_video_player);
        
        // 隐藏系统栏，实现沉浸式播放
        View decorView = getWindow().getDecorView();
        decorView.setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | 
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | 
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        
        progressBar = findViewById(R.id.progress_bar);
        
        serverPort = getIntent().getIntExtra("port", 0);
        filePath = getIntent().getStringExtra("path");
        
        MainActivity.log("端口: " + serverPort + ", 文件: " + filePath);
        
        if (serverPort == 0 || filePath == null) {
            MainActivity.log("参数错误");
            finish();
            return;
        }
        
        initPlayer();
    }

    @OptIn(markerClass = UnstableApi.class)
    private void initPlayer() {
        player = new ExoPlayer.Builder(this).build();
        
        PlayerView playerView = findViewById(R.id.player_view);
        playerView.setPlayer(player);
        
        // 构建播放 URL
        String encodedPath;
        try {
            encodedPath = URLEncoder.encode(filePath, "UTF-8");
        } catch (Exception e) {
            encodedPath = filePath;
            MainActivity.log("VideoPlayer: URL编码错误: " + e.getMessage());
        }
        
        String videoUrl = "http://127.0.0.1:" + serverPort + "/play/" + encodedPath;
        MainActivity.log("VideoPlayer: URL=" + videoUrl);
        
        MediaItem mediaItem = MediaItem.fromUri(Uri.parse(videoUrl));
        player.setMediaItem(mediaItem);
        
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                MainActivity.log("VideoPlayer: state=" + playbackState);
                if (playbackState == Player.STATE_READY) {
                    progressBar.setVisibility(View.GONE);
                } else if (playbackState == Player.STATE_BUFFERING) {
                    progressBar.setVisibility(View.VISIBLE);
                }
            }
            
            @Override
            public void onPlayerError(androidx.media3.common.PlaybackException error) {
                MainActivity.log("VideoPlayer: 错误=" + error.getMessage());
            }
        });
        
        player.prepare();
        player.setPlayWhenReady(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null) {
            player.setPlayWhenReady(false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (player != null) {
            player.setPlayWhenReady(true);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (player != null) {
            player.release();
            player = null;
        }
    }
}