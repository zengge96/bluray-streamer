package com.iso.streamer.udf;

import java.io.*;
import java.net.*;
import java.util.*;
import android.util.Log;

/**
 * UDF ISO filesystem parser
 */
public class UdfParser {
    private static final String TAG = "UdfParser";
    private static final int DESC_TYPE_ANCHOR_VOL_PTR = 2;
    private static final int DESC_TYPE_PARTITION = 5;
    private static final int DESC_TYPE_LOGICAL_VOL = 6;
    private static final int DESC_TYPE_FILE_ID = 257;
    private static final int DESC_TYPE_EXTENDED_FILE = 266;
    private static final int DESC_TYPE_FILE_ENTRY = 261;
    private static final int ANCHOR_VOL_DESCRIPTOR_LOCATION = 256;

    private URL url;
    private URL actualUrl;
    private boolean isNetwork;
    private long partitionStart = 0;
    private long partitionLength = 0;
    private List<IsoFile> files = new ArrayList<>();

    private void log(String msg) {
        Log.d(TAG, msg);
    }

    public UdfParser(String urlStr) throws IOException {
        this.url = new URL(urlStr);
        this.isNetwork = true;
    }

    public List<IsoFile> parse() throws IOException {
        log("开始查找 Anchor Volume Descriptor...");
        long anchorOffset = findAnchorVolumeDescriptor();
        if (anchorOffset < 0) {
            throw new IOException("Cannot find Anchor VD");
        }
        log("找到 Anchor VD at offset: " + anchorOffset);
        parseVolumeDescriptors(anchorOffset);
        log("Partition start: " + partitionStart + ", length: " + partitionLength);
        parseMetadataPartition();
        log("解析完成，总文件数: " + files.size());
        return files;
    }

    public List<IsoFile> getFiles() {
        return files;
    }

    public long getPartitionStart() {
        return partitionStart;
    }

    private long findAnchorVolumeDescriptor() throws IOException {
        long offset = (long) ANCHOR_VOL_DESCRIPTOR_LOCATION * 2048;
        byte[] buf = readRange(offset, 2048);
        int tagId = ((buf[1] & 0xFF) << 8) | (buf[0] & 0xFF);
        if (tagId == DESC_TYPE_ANCHOR_VOL_PTR) {
            return offset;
        }
        return -1;
    }

    private void parseVolumeDescriptors(long anchorOffset) throws IOException {
        byte[] vds = readRange(32L * 2048, 32768);
        for (int i = 0; i < 32768; i += 2048) {
            if (i + 32 > vds.length) break;
            int tag = ((vds[i+1]&0xFF)<<8)|(vds[i]&0xFF);
            if (tag == DESC_TYPE_PARTITION) {
                partitionStart = ((vds[i+191]&0xFF)<<24)|((vds[i+190]&0xFF)<<16)|
                        ((vds[i+189]&0xFF)<<8)|(vds[i+188]&0xFF);
                partitionLength = ((vds[i+195]&0xFF)<<24)|((vds[i+194]&0xFF)<<16)|
                        ((vds[i+193]&0xFF)<<8)|(vds[i+192]&0xFF);
            }
        }
    }

    private void parseMetadataPartition() {
        log("解析 metadata partition... partitionStart=" + partitionStart);
        Set<String> seenNames = new HashSet<>();
        try {
            parseRootDirectory(seenNames);
            parseStreamDirectory(seenNames);
            parseBdmvDirectory(seenNames);
        } catch (Exception e) {
            log("Error parsing: " + e.getMessage());
            e.printStackTrace();
        }
        log("Found " + files.size() + " files total");
    }

    private void parseRootDirectory(Set<String> seenNames) {
        try {
            int rootDirSector = 320 + 16;
            byte[] feData = readSectors(rootDirSector, 1);
            int feTag = ((feData[1]&0xFF)<<8)|(feData[0]&0xFF);
            if (feTag != DESC_TYPE_EXTENDED_FILE && feTag != DESC_TYPE_FILE_ENTRY) {
                return;
            }
            long dirSize = readLong(feData, 56);
            if (dirSize <= 0 || dirSize > 10 * 1024 * 1024) return;
            int sectors = (int)((dirSize + 2047) / 2048);
            byte[] dirData = readSectors(rootDirSector, sectors);
            parseFileIdEntries(dirData, "", seenNames);
        } catch (Exception e) {
            System.out.println("Error parsing root dir: " + e.getMessage());
        }
    }

    private void parseStreamDirectory(Set<String> seenNames) {
        try {
            int streamDirSector = 320 + 30;
            byte[] dirEntry = readSectors(streamDirSector, 1);
            int tag = ((dirEntry[1]&0xFF)<<8)|(dirEntry[0]&0xFF);
            if (tag != DESC_TYPE_EXTENDED_FILE && tag != DESC_TYPE_FILE_ENTRY) return;
            long dirSize = readLong(dirEntry, 56);
            if (dirSize <= 0 || dirSize > 10 * 1024 * 1024) return;
            int sectors = (int)((dirSize + 2047) / 2048);
            byte[] dirData = readSectors(streamDirSector, sectors);
            parseFileIdEntries(dirData, "STREAM/", seenNames);
        } catch (Exception e) {
            System.out.println("Error parsing STREAM dir: " + e.getMessage());
        }
    }

    private void parseBdmvDirectory(Set<String> seenNames) {
        int[] dirSectors = {320 + 31, 320 + 32, 320 + 33};
        String[] dirNames = {"BDMV/", "PLAYLIST/", "CLIPINF/"};
        for (int i = 0; i < dirSectors.length; i++) {
            try {
                int dirSector = dirSectors[i];
                byte[] dirEntry = readSectors(dirSector, 1);
                int tag = ((dirEntry[1]&0xFF)<<8)|(dirEntry[0]&0xFF);
                if (tag != DESC_TYPE_EXTENDED_FILE && tag != DESC_TYPE_FILE_ENTRY) continue;
                long dirSize = readLong(dirEntry, 56);
                if (dirSize <= 0 || dirSize > 10 * 1024 * 1024) continue;
                int sectors = (int)((dirSize + 2047) / 2048);
                byte[] dirData = readSectors(dirSector, sectors);
                parseFileIdEntries(dirData, dirNames[i], seenNames);
            } catch (Exception e) {
                // Ignore
            }
        }
    }

    private void parseFileIdEntries(byte[] dirData, String prefix, Set<String> seenNames) {
        for (int offset = 0; offset + 38 <= dirData.length; offset += 4) {
            int ftag = ((dirData[offset+1]&0xFF)<<8)|(dirData[offset]&0xFF);
            if (ftag != DESC_TYPE_FILE_ID) continue;
            int idLen = dirData[offset + 19] & 0xFF;
            if (idLen == 0 || idLen > 256) continue;
            int implLen = ((dirData[offset+37]&0xFF)<<8)|(dirData[offset+36]&0xFF);
            long icbLoc = readLong(dirData, offset + 24);
            if (icbLoc == 0) continue;
            int nameStart = offset + 38 + implLen;
            if (nameStart + idLen > dirData.length) continue;
            String name = parseDstring(dirData, nameStart, idLen);
            if (name.length() == 0 || name.equals("\u0000")) continue;
            byte fileChar = dirData[offset + 18];
            boolean isDir = (fileChar & 0x02) != 0;
            if ((fileChar & 0x04) != 0) continue;
            String fullPath = prefix + name;
            if (seenNames.contains(fullPath)) continue;
            seenNames.add(fullPath);
            int feSector = 320 + (int) icbLoc;
            byte[] feData;
            try {
                feData = readSectors(feSector, 1);
            } catch (Exception e) {
                continue;
            }
            int feTag = ((feData[1]&0xFF)<<8)|(feData[0]&0xFF);
            if (feTag != DESC_TYPE_EXTENDED_FILE && feTag != DESC_TYPE_FILE_ENTRY) continue;
            long fileSize = readLong(feData, 56);
            long dataSector = partitionStart + 288;
            try {
                int adStart = 216;
                if (adStart + 8 <= feData.length) {
                    long dataPos = readLong(feData, adStart + 4);
                    dataSector = partitionStart + dataPos;
                }
            } catch (Exception e) {
                // Use default
            }
            IsoFile f = new IsoFile(name, fullPath, dataSector, fileSize, isDir);
            files.add(f);
            System.out.println("Found: " + fullPath + " sector=" + dataSector + " size=" + fileSize);
        }
    }

    private long readLong(byte[] data, int offset) {
        if (offset + 8 > data.length) return 0;
        return ((long)(data[offset + 7] & 0xFF) << 56) |
                ((long)(data[offset + 6] & 0xFF) << 48) |
                ((long)(data[offset + 5] & 0xFF) << 40) |
                ((long)(data[offset + 4] & 0xFF) << 32) |
                ((long)(data[offset + 3] & 0xFF) << 24) |
                ((long)(data[offset + 2] & 0xFF) << 16) |
                ((long)(data[offset + 1] & 0xFF) << 8) |
                (long)(data[offset] & 0xFF);
    }

    private String parseDstring(byte[] data, int start, int len) {
        if (len < 2) return "";
        if (data[start] == 0x10) {
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i + 1 < len && start + i + 1 < data.length; i += 2) {
                char c = (char)((data[start + i] << 8) | (data[start + i + 1] & 0xFF));
                if (c != 0) sb.append(c);
            }
            return sb.toString();
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < len && start + i < data.length; i++) {
                char c = (char)(data[start + i] & 0xFF);
                if (c >= 0x20 && c < 0x7F) sb.append(c);
            }
            return sb.toString();
        }
    }

    public byte[] readRange(long offset, int length) throws IOException {
        URL targetUrl = (actualUrl != null) ? actualUrl : url;
        HttpURLConnection conn = (HttpURLConnection) targetUrl.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Range", "bytes=" + offset + "-" + (offset + length - 1));
        conn.setConnectTimeout(30000);
        conn.setReadTimeout(60000);
        int responseCode = conn.getResponseCode();
        if (responseCode == 302 || responseCode == 301 || responseCode == 303) {
            String newUrlStr = conn.getHeaderField("Location");
            conn.disconnect();
            actualUrl = new URL(newUrlStr);
            conn = (HttpURLConnection) actualUrl.openConnection();
            conn.setRequestProperty("Range", "bytes=" + offset + "-" + (offset + length - 1));
            conn.setConnectTimeout(30000);
            conn.setReadTimeout(60000);
        }
        InputStream is = conn.getInputStream();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int read;
        while ((read = is.read(buf)) != -1 && baos.size() < length) {
            baos.write(buf, 0, Math.min(read, length - baos.size()));
        }
        is.close();
        conn.disconnect();
        return baos.toByteArray();
    }

    public byte[] readSectors(long sector, int count) throws IOException {
        long offset = sector * 2048L;
        return readRange(offset, count * 2048);
    }

    public byte[] readFileData(IsoFile file, long start, int length) throws IOException {
        long fileOffset = file.sector * 2048L + 4 + start;
        return readRange(fileOffset, length);
    }
}