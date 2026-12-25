package com.kubryan.sfutilitybridge.music;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 零外部依賴之純 Java OpenNBS（Classic v0 與 v1–v5）二進位解析器。
 * 內建檔案大小、最大 tick 數與最大音符數安全上限，避免異常檔案造成 OOM 或崩潰。
 */
public final class NbsParser {

    public static final int MAX_TICKS = 60_000;
    public static final int MAX_NOTES = 250_000;
    public static final int MAX_LAYERS = 512;

    private NbsParser() {
    }

    public static NbsSong parseFile(Path file, int maxFileSizeMb) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            throw new IOException("NBS 檔案不存在：" + file);
        }
        long maxBytes = Math.max(1L, maxFileSizeMb) * 1024L * 1024L;
        long size = Files.size(file);
        if (size <= 0L || size > maxBytes) {
            throw new IOException("NBS 檔案大小超出上限（" + size + " bytes > " + maxBytes + " bytes）");
        }
        return parseBytes(Files.readAllBytes(file));
    }

    public static NbsSong parseBytes(byte[] data) throws IOException {
        if (data == null || data.length < 16) {
            throw new IOException("NBS 資料過短或為空");
        }
        Reader r = new Reader(data);
        int firstShort = r.readUnsignedShort();
        int version = 0;
        int songLength;
        if (firstShort == 0) {
            version = r.readUnsignedByte();
            r.readUnsignedByte(); // vanillaInstrumentCount
            songLength = (version >= 3) ? r.readUnsignedShort() : 0;
        } else {
            songLength = firstShort;
        }

        int layerCount = r.readUnsignedShort();
        if (layerCount > MAX_LAYERS) {
            throw new IOException("NBS 圖層數超過安全上限：" + layerCount);
        }
        String title = r.readString();
        String author = r.readString();
        r.readString(); // originalAuthor
        r.readString(); // description
        int tempoRaw = r.readUnsignedShort();
        float tempo = (tempoRaw > 0) ? (tempoRaw / 100.0f) : 10.0f;

        r.readUnsignedByte(); // autoSave
        r.readUnsignedByte(); // autoSaveDuration
        r.readUnsignedByte(); // timeSignature
        r.readInt(); // minutesSpent
        r.readInt(); // leftClicks
        r.readInt(); // rightClicks
        r.readInt(); // noteBlocksAdded
        r.readInt(); // noteBlocksRemoved
        r.readString(); // midi/schematic file name

        boolean loop = false;
        int loopStartTick = 0;
        if (version >= 4) {
            loop = r.readUnsignedByte() != 0;
            r.readUnsignedByte(); // maxLoopCount
            loopStartTick = r.readUnsignedShort();
        }

        Map<Integer, List<NbsSong.NbsNote>> notesByTick = new HashMap<>();
        int tick = -1;
        int maxSeenTick = 0;
        int noteCount = 0;
        while (true) {
            int tickJump = r.readUnsignedShort();
            if (tickJump == 0) break;
            tick += tickJump;
            if (tick < 0 || tick > MAX_TICKS) {
                throw new IOException("NBS tick 超過安全上限：" + tick);
            }
            if (tick > maxSeenTick) {
                maxSeenTick = tick;
            }
            int layer = -1;
            while (true) {
                int layerJump = r.readUnsignedShort();
                if (layerJump == 0) break;
                layer += layerJump;
                int instrument = r.readUnsignedByte();
                int key = r.readUnsignedByte();
                int velocity = 100;
                int pitchOffset = 0;
                if (version >= 4) {
                    velocity = r.readUnsignedByte();
                    r.readUnsignedByte(); // panning
                    pitchOffset = r.readShort();
                }
                if (++noteCount > MAX_NOTES) {
                    throw new IOException("NBS 音符總數超過安全上限：" + MAX_NOTES);
                }
                notesByTick.computeIfAbsent(tick, k -> new ArrayList<>())
                        .add(new NbsSong.NbsNote(layer, instrument, key, velocity, pitchOffset));
            }
        }

        int finalLength = Math.max(songLength, maxSeenTick + 1);
        int[] layerVolumes = new int[layerCount];
        for (int i = 0; i < layerCount; i++) {
            layerVolumes[i] = 100;
        }
        // 可選圖層資訊區段
        if (r.remaining() > 0 && layerCount > 0) {
            try {
                for (int i = 0; i < layerCount && r.remaining() > 0; i++) {
                    r.readString(); // layer name
                    if (version >= 4 && r.remaining() >= 1) {
                        r.readUnsignedByte(); // lock
                    }
                    if (r.remaining() >= 1) {
                        layerVolumes[i] = Math.clamp(r.readUnsignedByte(), 0, 100);
                    }
                    if (version >= 2 && r.remaining() >= 1) {
                        r.readUnsignedByte(); // stereo
                    }
                }
            } catch (IOException ignored) {
                // 部分舊檔結尾截斷圖層區段，安全保留預設 100% 音量
            }
        }

        return new NbsSong(
                version,
                title == null ? "" : title,
                author == null ? "" : author,
                tempo,
                finalLength,
                loop,
                Math.min(loopStartTick, finalLength),
                layerVolumes,
                notesByTick
        );
    }

    /**
     * 將 NBS 標準音符鍵位（0..87，45 = F#4）換算為 Minecraft 音高倍率（限制於 [0.5, 2.0]）。
     */
    public static float keyToPitch(int key, int pitchOffsetCents) {
        double semitones = (key - 45) + (pitchOffsetCents / 100.0);
        double pitch = Math.pow(2.0, semitones / 12.0);
        return (float) Math.clamp(pitch, 0.5, 2.0);
    }

    private static final class Reader {
        private final byte[] data;
        private int pos = 0;

        Reader(byte[] data) {
            this.data = data;
        }

        int remaining() {
            return data.length - pos;
        }

        private void ensure(int n) throws IOException {
            if (n < 0 || pos + n > data.length) {
                throw new IOException("NBS 資料意外結束（pos=" + pos + ", need=" + n + ", len=" + data.length + "）");
            }
        }

        int readUnsignedByte() throws IOException {
            ensure(1);
            return data[pos++] & 0xFF;
        }

        int readShort() throws IOException {
            ensure(2);
            int lo = data[pos++] & 0xFF;
            int hi = data[pos++] & 0xFF;
            return (short) ((hi << 8) | lo);
        }

        int readUnsignedShort() throws IOException {
            ensure(2);
            int lo = data[pos++] & 0xFF;
            int hi = data[pos++] & 0xFF;
            return (hi << 8) | lo;
        }

        int readInt() throws IOException {
            ensure(4);
            int b0 = data[pos++] & 0xFF;
            int b1 = data[pos++] & 0xFF;
            int b2 = data[pos++] & 0xFF;
            int b3 = data[pos++] & 0xFF;
            return (b3 << 24) | (b2 << 16) | (b1 << 8) | b0;
        }

        String readString() throws IOException {
            int len = readInt();
            if (len < 0 || len > 16_384) {
                throw new IOException("NBS 字串長度異常：" + len);
            }
            ensure(len);
            String s = new String(data, pos, len, StandardCharsets.UTF_8);
            pos += len;
            return s;
        }
    }
}
