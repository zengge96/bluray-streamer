package com.iso.streamer.udf;

public class IsoFile {
    public String name;
    public String fullPath;
    public long sector;
    public long size;
    public boolean isDirectory;

    public IsoFile(String name, String fullPath, long sector, long size, boolean isDirectory) {
        this.name = name;
        this.fullPath = fullPath;
        this.sector = sector;
        this.size = size;
        this.isDirectory = isDirectory;
    }

    public String getFormattedSize() {
        if (isDirectory) return "DIR";
        if (size <= 0) return "-";
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format("%.1f KB", size / 1024.0);
        if (size < 1024 * 1024 * 1024) return String.format("%.1f MB", size / (1024.0 * 1024));
        return String.format("%.2f GB", size / (1024.0 * 1024 * 1024));
    }
}