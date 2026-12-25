package com.kubryan.sfutilitybridge.music;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class NbsParserTest {

    private static void writeShort(ByteArrayOutputStream out, int val) {
        out.write(val & 0xFF);
        out.write((val >>> 8) & 0xFF);
    }

    private static void writeInt(ByteArrayOutputStream out, int val) {
        out.write(val & 0xFF);
        out.write((val >>> 8) & 0xFF);
        out.write((val >>> 16) & 0xFF);
        out.write((val >>> 24) & 0xFF);
    }

    private static void writeString(ByteArrayOutputStream out, String s) throws IOException {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        writeInt(out, b.length);
        out.write(b);
    }

    private static byte[] buildMinimalNbs(int version, String title, int tempoRaw) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (version == 0) {
            writeShort(out, 20); // Classic v0 song length
        } else {
            writeShort(out, 0);
            out.write(version);
            out.write(16); // vanilla instrument count
            if (version >= 3) writeShort(out, 20);
        }
        writeShort(out, 1); // 1 layer
        writeString(out, title);
        writeString(out, "Tester");
        writeString(out, "");
        writeString(out, "unit test");
        writeShort(out, tempoRaw);
        out.write(0); // autoSave
        out.write(10); // autoSaveDuration
        out.write(4); // timeSignature
        writeInt(out, 0);
        writeInt(out, 0);
        writeInt(out, 0);
        writeInt(out, 0);
        writeInt(out, 0);
        writeString(out, "");
        if (version >= 4) {
            out.write(1); // loop
            out.write(0); // maxLoopCount
            writeShort(out, 4); // loopStartTick
        }
        // Single note at tick 2, layer 0, instrument 0, key 45 (F#4 -> pitch 1.0)
        writeShort(out, 3); // tick jump from -1 -> 2
        writeShort(out, 1); // layer jump from -1 -> 0
        out.write(0); // instrument HARP
        out.write(45); // key
        if (version >= 4) {
            out.write(90); // velocity
            out.write(100); // panning
            writeShort(out, 0); // pitch
        }
        writeShort(out, 0); // end layers for tick
        writeShort(out, 0); // end notes
        return out.toByteArray();
    }

    @Test
    void parsesClassicV0AndOpenNbsV4AndV5() throws IOException {
        NbsSong v0 = NbsParser.parseBytes(buildMinimalNbs(0, "Classic", 1000));
        assertEquals(0, v0.version());
        assertEquals("Classic", v0.title());
        assertEquals(10.0f, v0.tempoTicksPerSecond(), 0.01f);
        assertEquals(1, v0.notesByTick().get(2).size());
        assertEquals(45, v0.notesByTick().get(2).get(0).key());

        NbsSong v4 = NbsParser.parseBytes(buildMinimalNbs(4, "ModernV4", 1250));
        assertEquals(4, v4.version());
        assertEquals("ModernV4", v4.title());
        assertTrue(v4.loop());
        assertEquals(4, v4.loopStartTick());
        assertEquals(90, v4.notesByTick().get(2).get(0).velocity());

        NbsSong v5 = NbsParser.parseBytes(buildMinimalNbs(5, "ModernV5", 1000));
        assertEquals(5, v5.version());
        assertEquals("ModernV5", v5.title());
    }

    @Test
    void convertsKeyToClampedPitchAndRejectsCorruptData() {
        assertEquals(1.0f, NbsParser.keyToPitch(45, 0), 0.001f);
        assertEquals(0.5f, NbsParser.keyToPitch(0, 0), 0.001f);
        assertEquals(2.0f, NbsParser.keyToPitch(87, 0), 0.001f);

        assertThrows(IOException.class, () -> NbsParser.parseBytes(new byte[]{1, 2, 3}));
        assertThrows(IOException.class, () -> NbsParser.parseBytes(new byte[32]));
    }
}
