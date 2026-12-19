package com.eshan.bornix;

import android.graphics.Bitmap;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Original pure-Java animated GIF (GIF89a) encoder written for Bornix.
 *
 * <p>Each frame gets its own local 256-colour table. If a frame uses at most
 * 256 distinct opaque colours the palette is exact (good for stickers, text
 * and flat artwork); otherwise colours are reduced with a median-cut
 * quantizer. Pixels with alpha below 128 become GIF transparency (palette
 * index 0 is reserved for them). The animation loops forever via the
 * NETSCAPE2.0 application extension, and pixel data is compressed with the
 * GIF variant of LZW (minimum code size 8, codes growing from 9 to 12 bits,
 * dictionary reset with a clear code when it fills).
 *
 * <p>The encoder core works on plain {@code int[]} ARGB pixels so it does not
 * depend on Android types; {@link #writeGif(File, List, int)} is the thin
 * Bitmap-facing wrapper.
 */
public final class GifMaker {

    private GifMaker() {
    }

    /**
     * Writes {@code frames} as a looping animated GIF to {@code out}.
     * Frames whose size differs from the first frame are scaled to match it.
     *
     * @param out     destination file (created or overwritten)
     * @param frames  animation frames, at least one, none null
     * @param delayMs delay between frames in milliseconds (clamped so the
     *                stored delay is at least 2/100 s, which players honour)
     * @return true on success, false on invalid input or any I/O failure
     *         (a partially written file is removed on failure)
     */
    public static boolean writeGif(File out, List<Bitmap> frames, int delayMs) {
        if (out == null || frames == null || frames.isEmpty()) {
            return false;
        }
        Bitmap first = frames.get(0);
        if (first == null) {
            return false;
        }
        int width = first.getWidth();
        int height = first.getHeight();
        if (width <= 0 || height <= 0 || width > 0xFFFF || height > 0xFFFF) {
            return false;
        }

        List<int[]> pixelFrames = new ArrayList<>(frames.size());
        for (Bitmap frame : frames) {
            if (frame == null) {
                return false;
            }
            Bitmap source = frame;
            Bitmap scaled = null;
            if (frame.getWidth() != width || frame.getHeight() != height) {
                scaled = Bitmap.createScaledBitmap(frame, width, height, true);
                source = scaled;
            }
            int[] pixels = new int[width * height];
            source.getPixels(pixels, 0, width, 0, 0, width, height);
            if (scaled != null && scaled != frame) {
                scaled.recycle();
            }
            pixelFrames.add(pixels);
        }

        int delayCs = Math.max(2, (delayMs + 5) / 10);
        if (delayCs > 0xFFFF) {
            delayCs = 0xFFFF;
        }

        boolean ok = false;
        try (OutputStream os = new BufferedOutputStream(new FileOutputStream(out))) {
            writeGifCore(os, pixelFrames, width, height, delayCs);
            os.flush();
            ok = true;
        } catch (IOException | RuntimeException e) {
            ok = false;
        }
        if (!ok) {
            // Do not leave a corrupt half-written GIF behind.
            try {
                if (out.exists() && !out.delete()) {
                    out.deleteOnExit();
                }
            } catch (SecurityException ignored) {
                // Nothing sensible left to do; caller already gets false.
            }
        }
        return ok;
    }

    // ------------------------------------------------------------------
    // Encoder core (plain pixels, no Android types)
    // ------------------------------------------------------------------

    private static void writeGifCore(OutputStream os, List<int[]> frames,
                                     int width, int height, int delayCs)
            throws IOException {
        // Header + logical screen descriptor (no global colour table;
        // colour resolution 7, background 0, square pixels).
        writeAscii(os, "GIF89a");
        writeShort(os, width);
        writeShort(os, height);
        os.write(0x70);
        os.write(0);
        os.write(0);

        // NETSCAPE2.0 looping extension, loop count 0 = forever.
        os.write(0x21);
        os.write(0xFF);
        os.write(11);
        writeAscii(os, "NETSCAPE2.0");
        os.write(3);
        os.write(1);
        writeShort(os, 0);
        os.write(0);

        for (int[] pixels : frames) {
            writeFrame(os, pixels, width, height, delayCs);
        }
        os.write(0x3B); // trailer
    }

    private static void writeFrame(OutputStream os, int[] pixels,
                                   int width, int height, int delayCs)
            throws IOException {
        IndexedFrame indexed = indexFrame(pixels);

        // Graphic control extension.
        int disposal = indexed.hasTransparency ? 2 : 1;
        os.write(0x21);
        os.write(0xF9);
        os.write(4);
        os.write((disposal << 2) | (indexed.hasTransparency ? 1 : 0));
        writeShort(os, delayCs);
        os.write(0); // transparent colour index (reserved slot 0)
        os.write(0);

        // Image descriptor with a 256-entry local colour table.
        os.write(0x2C);
        writeShort(os, 0);
        writeShort(os, 0);
        writeShort(os, width);
        writeShort(os, height);
        os.write(0x87); // local table present, not interlaced, 256 entries
        os.write(indexed.paletteRgb);

        // LZW-compressed indices in sub-blocks of at most 255 bytes.
        LzwWriter lzw = new LzwWriter(os);
        lzw.compress(indexed.indices);
        lzw.finish();
        os.write(0); // block terminator
    }

    private static void writeShort(OutputStream os, int value) throws IOException {
        os.write(value & 0xFF);
        os.write((value >> 8) & 0xFF);
    }

    private static void writeAscii(OutputStream os, String text) throws IOException {
        for (int i = 0; i < text.length(); i++) {
            os.write(text.charAt(i) & 0x7F);
        }
    }

    // ------------------------------------------------------------------
    // Colour quantization: exact palette when possible, else median-cut
    // ------------------------------------------------------------------

    private static final class IndexedFrame {
        final byte[] indices;
        final byte[] paletteRgb; // always 256 * 3 bytes, zero padded
        final boolean hasTransparency;

        IndexedFrame(byte[] indices, byte[] paletteRgb, boolean hasTransparency) {
            this.indices = indices;
            this.paletteRgb = paletteRgb;
            this.hasTransparency = hasTransparency;
        }
    }

    private static IndexedFrame indexFrame(int[] pixels) {
        boolean hasTransparency = false;
        int[] opaque = new int[pixels.length];
        int opaqueCount = 0;
        for (int pixel : pixels) {
            if ((pixel >>> 24) < 128) {
                hasTransparency = true;
            } else {
                opaque[opaqueCount++] = pixel & 0xFFFFFF;
            }
        }
        int offset = hasTransparency ? 1 : 0;
        int available = 256 - offset;

        // First try an exact palette (first-seen order).
        Map<Integer, Integer> exact = new LinkedHashMap<>();
        boolean exactFits = true;
        for (int i = 0; i < opaqueCount; i++) {
            if (!exact.containsKey(opaque[i])) {
                if (exact.size() >= available) {
                    exactFits = false;
                    break;
                }
                exact.put(opaque[i], exact.size() + offset);
            }
        }

        int[] palette = new int[256]; // packed RGB, slot 0 stays 0 if transparent
        Map<Integer, Integer> lookup;
        if (exactFits) {
            for (Map.Entry<Integer, Integer> e : exact.entrySet()) {
                palette[e.getValue()] = e.getKey();
            }
            lookup = exact;
        } else {
            int[] colours = medianCutPalette(opaque, opaqueCount, available);
            for (int i = 0; i < colours.length; i++) {
                palette[offset + i] = colours[i];
            }
            lookup = new HashMap<>();
        }

        byte[] indices = new byte[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            if ((pixel >>> 24) < 128) {
                indices[i] = 0;
            } else {
                int rgb = pixel & 0xFFFFFF;
                Integer index = lookup.get(rgb);
                if (index == null) {
                    index = nearestIndex(palette, offset, available, rgb);
                    lookup.put(rgb, index);
                }
                indices[i] = (byte) index.intValue();
            }
        }

        byte[] paletteRgb = new byte[256 * 3];
        for (int i = 0; i < 256; i++) {
            paletteRgb[i * 3] = (byte) (palette[i] >> 16);
            paletteRgb[i * 3 + 1] = (byte) (palette[i] >> 8);
            paletteRgb[i * 3 + 2] = (byte) palette[i];
        }
        return new IndexedFrame(indices, paletteRgb, hasTransparency);
    }

    private static int nearestIndex(int[] palette, int offset, int count, int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int best = offset;
        int bestDistance = Integer.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            int entry = palette[offset + i];
            int dr = r - ((entry >> 16) & 0xFF);
            int dg = g - ((entry >> 8) & 0xFF);
            int db = b - (entry & 0xFF);
            // Rough luminance weighting; green differences matter most.
            int distance = dr * dr * 3 + dg * dg * 4 + db * db * 2;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = offset + i;
                if (distance == 0) {
                    break;
                }
            }
        }
        return best;
    }

    /** One median-cut box: a set of packed-RGB sample pixels. */
    private static final class ColourBox {
        int[] pixels;
        int rMin, rMax, gMin, gMax, bMin, bMax;

        ColourBox(int[] pixels) {
            this.pixels = pixels;
            rMin = gMin = bMin = 255;
            rMax = gMax = bMax = 0;
            for (int rgb : pixels) {
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                if (r < rMin) rMin = r;
                if (r > rMax) rMax = r;
                if (g < gMin) gMin = g;
                if (g > gMax) gMax = g;
                if (b < bMin) bMin = b;
                if (b > bMax) bMax = b;
            }
        }

        int widestRange() {
            return Math.max(rMax - rMin, Math.max(gMax - gMin, bMax - bMin));
        }

        /** 0 = red, 1 = green, 2 = blue: the channel with the widest range. */
        int widestChannel() {
            int rRange = rMax - rMin;
            int gRange = gMax - gMin;
            int bRange = bMax - bMin;
            if (rRange >= gRange && rRange >= bRange) {
                return 0;
            }
            return gRange >= bRange ? 1 : 2;
        }

        int averageColour() {
            long rSum = 0, gSum = 0, bSum = 0;
            for (int rgb : pixels) {
                rSum += (rgb >> 16) & 0xFF;
                gSum += (rgb >> 8) & 0xFF;
                bSum += rgb & 0xFF;
            }
            int n = Math.max(1, pixels.length);
            int r = (int) (rSum / n);
            int g = (int) (gSum / n);
            int b = (int) (bSum / n);
            return (r << 16) | (g << 8) | b;
        }
    }

    /**
     * Median-cut quantization: repeatedly split the colour box with the
     * widest channel range at its median until {@code target} boxes exist,
     * then average each box into one palette colour. Large frames are
     * sampled (at most ~32k pixels) so this stays fast on a phone.
     */
    private static int[] medianCutPalette(int[] opaque, int opaqueCount, int target) {
        int sampleLimit = 32768;
        int stride = Math.max(1, (opaqueCount + sampleLimit - 1) / sampleLimit);
        int sampleCount = (opaqueCount + stride - 1) / stride;
        int[] sample = new int[sampleCount];
        int pos = 0;
        for (int i = 0; i < opaqueCount; i += stride) {
            sample[pos++] = opaque[i];
        }

        List<ColourBox> boxes = new ArrayList<>();
        boxes.add(new ColourBox(sample));
        while (boxes.size() < target) {
            int splitIndex = -1;
            int splitRange = 0;
            for (int i = 0; i < boxes.size(); i++) {
                ColourBox box = boxes.get(i);
                if (box.pixels.length > 1 && box.widestRange() > splitRange) {
                    splitRange = box.widestRange();
                    splitIndex = i;
                }
            }
            if (splitIndex < 0) {
                break; // nothing splittable left
            }
            ColourBox box = boxes.remove(splitIndex);
            sortByChannel(box.pixels, box.widestChannel());
            int mid = box.pixels.length / 2;
            boxes.add(new ColourBox(Arrays.copyOfRange(box.pixels, 0, mid)));
            boxes.add(new ColourBox(Arrays.copyOfRange(box.pixels, mid, box.pixels.length)));
        }

        int[] palette = new int[target];
        for (int i = 0; i < target; i++) {
            // If fewer boxes than target could be formed, repeat the last
            // colour; unused palette slots are harmless.
            palette[i] = boxes.get(Math.min(i, boxes.size() - 1)).averageColour();
        }
        return palette;
    }

    /**
     * Sorts packed-RGB pixels by one channel. The channel byte is rotated
     * into the most significant position so a plain {@link Arrays#sort(int[])}
     * orders by it, then every pixel is rotated back.
     */
    private static void sortByChannel(int[] pixels, int channel) {
        if (channel == 0) {
            Arrays.sort(pixels); // already ordered by red first
            return;
        }
        for (int i = 0; i < pixels.length; i++) {
            int rgb = pixels[i];
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;
            pixels[i] = channel == 1
                    ? (g << 16) | (r << 8) | b
                    : (b << 16) | (r << 8) | g;
        }
        Arrays.sort(pixels);
        for (int i = 0; i < pixels.length; i++) {
            int key = pixels[i];
            int hi = (key >> 16) & 0xFF;
            int mid = (key >> 8) & 0xFF;
            int lo = key & 0xFF;
            // channel 1 key was G,R,B; channel 2 key was B,R,G.
            pixels[i] = channel == 1
                    ? (mid << 16) | (hi << 8) | lo
                    : (mid << 16) | (lo << 8) | hi;
        }
    }

    // ------------------------------------------------------------------
    // GIF LZW compression
    // ------------------------------------------------------------------

    /**
     * GIF LZW encoder for 8-bit indices. Codes are packed LSB-first into
     * data sub-blocks of at most 255 bytes. The dictionary maps
     * (prefix code, next index) pairs to new codes; when it fills at 4096
     * entries a clear code is emitted and the dictionary restarts.
     */
    private static final class LzwWriter {
        private static final int MIN_CODE_SIZE = 8;
        private static final int CLEAR_CODE = 1 << MIN_CODE_SIZE;       // 256
        private static final int END_CODE = CLEAR_CODE + 1;             // 257
        private static final int FIRST_FREE = END_CODE + 1;             // 258
        private static final int MAX_CODES = 4096;

        private final OutputStream out;
        private final byte[] block = new byte[255];
        private int blockLength = 0;
        private int bitBuffer = 0;
        private int bitCount = 0;

        LzwWriter(OutputStream out) throws IOException {
            this.out = out;
            out.write(MIN_CODE_SIZE);
        }

        void compress(byte[] indices) throws IOException {
            Map<Integer, Integer> dictionary = new HashMap<>();
            int nextCode = FIRST_FREE;
            int codeSize = MIN_CODE_SIZE + 1;

            emit(CLEAR_CODE, codeSize);
            if (indices.length == 0) {
                emit(END_CODE, codeSize);
                return;
            }
            int prefix = indices[0] & 0xFF;
            for (int i = 1; i < indices.length; i++) {
                int next = indices[i] & 0xFF;
                int key = (prefix << 8) | next;
                Integer existing = dictionary.get(key);
                if (existing != null) {
                    prefix = existing;
                    continue;
                }
                emit(prefix, codeSize);
                if (nextCode < MAX_CODES) {
                    dictionary.put(key, nextCode);
                    nextCode++;
                    // Grow the code width once the dictionary has assigned
                    // a code that no longer fits the current width (the
                    // decoder trails the encoder by one entry, so this is
                    // the point where both sides widen together).
                    if (nextCode > (1 << codeSize) && codeSize < 12) {
                        codeSize++;
                    }
                } else {
                    emit(CLEAR_CODE, codeSize);
                    dictionary.clear();
                    nextCode = FIRST_FREE;
                    codeSize = MIN_CODE_SIZE + 1;
                }
                prefix = next;
            }
            emit(prefix, codeSize);
            emit(END_CODE, codeSize);
        }

        private void emit(int code, int codeSize) throws IOException {
            bitBuffer |= code << bitCount;
            bitCount += codeSize;
            while (bitCount >= 8) {
                writeBlockByte(bitBuffer & 0xFF);
                bitBuffer >>>= 8;
                bitCount -= 8;
            }
        }

        private void writeBlockByte(int value) throws IOException {
            block[blockLength++] = (byte) value;
            if (blockLength == block.length) {
                flushBlock();
            }
        }

        private void flushBlock() throws IOException {
            if (blockLength > 0) {
                out.write(blockLength);
                out.write(block, 0, blockLength);
                blockLength = 0;
            }
        }

        /** Pads the final partial byte and flushes the last sub-block. */
        void finish() throws IOException {
            if (bitCount > 0) {
                writeBlockByte(bitBuffer & 0xFF);
                bitBuffer = 0;
                bitCount = 0;
            }
            flushBlock();
        }
    }
}
