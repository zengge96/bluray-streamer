package com.iso.streamer;

import android.util.Log;
import fi.iki.elonen.NanoHTTPD;
import com.iso.streamer.udf.IsoFile;
import com.iso.streamer.udf.UdfParser;
import java.io.*;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.*;

public class HttpServer extends NanoHTTPD {
    private static final String TAG = "HttpServer";
    private final UdfParser parser;

    public HttpServer(UdfParser parser) throws IOException {
        super(0); // Random port
        this.parser = parser;
        MainActivity.log("[HTTP] 服务器创建，端口将随机");
    }

    public int getPort() {
        return getListeningPort();
    }

    @Override
    public Response serve(IHTTPSession session) {
        String uri = session.getUri();
        try {
            if (uri.equals("/") || uri.isEmpty()) {
                return serveFileList("");
            }
            if (uri.startsWith("/files")) {
                String path = uri.substring(6);
                if (path.startsWith("/")) path = path.substring(1);
                return serveFileList(path);
            }
            if (uri.startsWith("/play/")) {
                String filename = uri.substring(6);
                return serveVideo(filename, false, session.getHeaders());
            }
            if (uri.startsWith("/download/")) {
                String filename = uri.substring(10);
                return serveVideo(filename, true, session.getHeaders());
            }
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found");
        } catch (Exception e) {
            MainActivity.log("[HTTP] 错误: " + e.getMessage());
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Error: " + e.getMessage());
        }
    }

    private Response serveFileList(String path) {
        List<IsoFile> files = getFilesInPath(path);
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><meta charset='utf-8'>");
        html.append("<title>Blu-ray ISO</title>");
        html.append("<style>");
        html.append("body{font-family:monospace;padding:20px;background:#1a1a2e;color:#fff}");
        html.append("a{color:#4fc3f7;display:block;padding:8px;text-decoration:none}");
        html.append("a:hover{background:rgba(255,255,255,0.1)}");
        html.append(".dir{color:#4caf50}");
        html.append(".file{color:#fff}");
        html.append(".size{color:#888;font-size:0.9em}");
        html.append("</style></head><body>");
        html.append("<h1>📁 /").append(path).append("</h1>");
        
        if (!path.isEmpty()) {
            String parent = path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
            html.append("<a href='/files/").append(parent).append("'>⬆ ..</a>");
        }
        
        Set<String> dirs = new TreeSet<>();
        Set<String> filesSet = new TreeSet<>();
        for (IsoFile f : files) {
            if (f.isDirectory) {
                dirs.add(f.name);
            } else {
                filesSet.add(f.name);
            }
        }
        
        for (String d : dirs) {
            html.append("<a class='dir' href='/files/").append(path).append("/").append(d).append("'>📁 ").append(d).append("</a>");
        }
        
        for (String f : filesSet) {
            String fullName = path.isEmpty() ? f : path + "/" + f;
            String ext = f.contains(".") ? f.substring(f.lastIndexOf('.') + 1).toLowerCase() : "";
            IsoFile fileObj = findFile(fullName);
            String sizeStr = fileObj != null ? fileObj.getFormattedSize() : "-";
            if (ext.equals("m2ts") || ext.equals("mts") || ext.equals("mp4")) {
                html.append("<a class='file' href='/play/").append(URLEncoder.encode(fullName)).append("'>▶ ").append(f);
                html.append(" <span class='size'>").append(sizeStr).append("</span></a>");
            } else {
                html.append("<a class='file' href='/download/").append(URLEncoder.encode(fullName)).append("'>📄 ").append(f);
                html.append(" <span class='size'>").append(sizeStr).append("</span></a>");
            }
        }
        
        html.append("</body></html>");
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html.toString());
    }

    private Response serveVideo(String filename, boolean isDownload, Map<String, String> headers) {
        try {
            filename = URLDecoder.decode(filename, "UTF-8");
        } catch (Exception e) {}
        
        MainActivity.log("[HTTP] serveVideo: " + filename);
        
        IsoFile file = findFile(filename);
        if (file == null) {
            MainActivity.log("[HTTP] 文件不存在: " + filename);
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "File not found: " + filename);
        }
        
        MainActivity.log("[HTTP] 文件: size=" + file.size + ", sector=" + file.sector);
        
        try {
            String rangeHeader = headers.get("range");
            long fileSize = file.size;
            long start = 0;
            long end = fileSize - 1;
            
            MainActivity.log("[HTTP] Range: " + rangeHeader);
            
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                String range = rangeHeader.substring(6);
                int dash = range.indexOf("-");
                if (dash >= 0) {
                    if (dash > 0) start = Long.parseLong(range.substring(0, dash));
                    if (dash < range.length() - 1) end = Long.parseLong(range.substring(dash + 1));
                }
            }
            
            end = Math.min(end, fileSize - 1);
            long contentLength = end - start + 1;
            
            MainActivity.log("[HTTP] 读取: start=" + start + ", len=" + contentLength);
            
            byte[] data = parser.readFileData(file, start, (int) contentLength);
            if (data == null) data = new byte[0];
            
            MainActivity.log("[HTTP] 返回: " + data.length + " bytes");
            
            Response response = newFixedLengthResponse(
                Response.Status.OK, "video/mp2t", new ByteArrayInputStream(data), data.length);
            
            response.addHeader("Accept-Ranges", "bytes");
            if (rangeHeader != null) {
                response.addHeader("Content-Range", "bytes " + start + "-" + end + "/" + fileSize);
            }
            
            String shortName = file.name;
            if (isDownload) {
                response.addHeader("Content-Disposition", "attachment; filename=\"" + shortName + "\"");
            } else {
                response.addHeader("Content-Disposition", "inline; filename=\"" + shortName + "\"");
            }
            
            return response;
        } catch (Exception e) {
            MainActivity.log("[HTTP] 读取错误: " + e.getMessage());
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Error reading file: " + e.getMessage());
        }
    }

    private List<IsoFile> getFilesInPath(String path) {
        List<IsoFile> result = new ArrayList<>();
        String prefix = path.isEmpty() ? "" : path + "/";
        
        for (IsoFile f : parser.getFiles()) {
            String parent = f.fullPath.contains("/") ? f.fullPath.substring(0, f.fullPath.lastIndexOf('/')) : "";
            if (path.isEmpty()) {
                if (!parent.isEmpty()) {
                    if (!parent.contains("/")) {
                        if (f.isDirectory && !result.contains(f)) {
                            result.add(f);
                        } else if (!f.isDirectory && !result.contains(f)) {
                            result.add(f);
                        }
                    }
                } else if (!f.isDirectory && !result.contains(f)) {
                    result.add(f);
                }
            } else {
                if (parent.equals(path)) {
                    result.add(f);
                }
            }
        }
        return result;
    }

    private IsoFile findFile(String filename) {
        for (IsoFile f : parser.getFiles()) {
            if (f.fullPath.equals(filename) || f.name.equals(filename)) {
                return f;
            }
        }
        return null;
    }
}