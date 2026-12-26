package app.morphe.extension.instagram.patches.uploads;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Scrub self-contained, unfragmented movies without relocating or decoding samples. */
final class UploadVideo {
    private static final int MAX_BOXES = 8192;
    private int tableBytesLeft = 16 << 20;
    private final RandomAccessFile input;
    // Each validated sample chunk removes its range. Never copy unreferenced bytes from mdat.
    private final TreeMap<Long, Long> unused = new TreeMap<>();
    private final List<Edit> edits = new ArrayList<>();
    private final byte[] buffer = new byte[64 * 1024];
    private int boxCount;

    private UploadVideo(RandomAccessFile input) {
        this.input = input;
    }

    static String clean(File source, File destination) throws IOException {
        try (RandomAccessFile input = new RandomAccessFile(source, "r");
             RandomAccessFile output = new RandomAccessFile(destination, "rw")) {
            require(output.length() == 0);
            UploadVideo video = new UploadVideo(input);
            long length = input.length();
            String extension = video.inspect(length);
            video.write(output, length);
            return extension;
        }
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Unsupported or incomplete movie");
    }

    private static final class Box {
        final String type;
        final long data, end;

        Box(String type, long data, long end) {
            this.type = type;
            this.data = data;
            this.end = end;
        }
    }

    private String fourcc() throws IOException {
        input.readFully(buffer, 0, 4);
        return new String(buffer, 0, 4, StandardCharsets.ISO_8859_1);
    }

    private List<Box> boxes(long start, long end, String... allowed) throws IOException {
        List<Box> boxes = new ArrayList<>();
        while (start < end) {
            require(++boxCount <= MAX_BOXES && end - start >= 8);
            input.seek(start);
            long size = input.readInt() & 0xffffffffL;
            String type = fourcc();
            if (size == 1) {
                require(end - start >= 16);
                size = input.readLong();
            }
            long data = input.getFilePointer();
            require(size >= data - start && size <= end - start);
            Box box = new Box(type, data, start + size);
            if (Arrays.asList(allowed).contains(type)) {
                boxes.add(box);
            } else {
                switch (type) {
                    case "uuid" -> {
                        // Adobe XMP only. Other UUIDs can carry signed C2PA manifests.
                        require(box.end - data >= 16 && input.readLong() == 0xbe7acfcb97a942e8L
                                && input.readLong() == 0x9c71999491e3afacL);
                        inspectTags(box.end);
                    }
                    case "udta", "meta", "ilst", "XMP_", "xml ", "loci", "©xyz" -> inspectTags(box.end);
                    case "free", "skip", "wide" -> { }
                    default -> throw new IOException("Unsupported movie box");
                }
                edits.add(new Edit(start, box.end, true));
            }
            start = box.end;
        }
        return boxes;
    }

    // A manifest reference or out-of-line item can survive removing the enclosing tags.
    private void inspectTags(long end) throws IOException {
        String tail = "", rawTail = "";
        while (input.getFilePointer() < end) {
            int n = (int) Math.min(buffer.length, end - input.getFilePointer());
            input.readFully(buffer, 0, n);
            String raw = new String(buffer, 0, n, StandardCharsets.ISO_8859_1);
            String window = rawTail + raw;
            long remaining = end - input.getFilePointer();
            require(!hasBox(window, "jumb", remaining) && !hasBox(window, "iloc", remaining));
            rawTail = window.substring(Math.max(0, window.length() - 7));
            String text = tail + raw.replace("\0", "").toLowerCase(Locale.ROOT);
            require(!text.contains("c2pa") && !text.contains("jumbf") && !text.contains("provenance")
                    && !text.contains("xmldsig"));
            tail = text.substring(Math.max(0, text.length() - 10));
        }
    }

    // A four-character box type follows a binary size, not ordinary text in a title.
    private static boolean hasBox(String bytes, String type, long remaining) {
        for (int i = bytes.indexOf(type, 4); i >= 0; i = bytes.indexOf(type, i + 1)) {
            long size = 0;
            for (int j = i - 4; j < i; j++) size = (size << 8) | bytes.charAt(j);
            if (size == 0 || size == 1 || size >= 8 && size <= remaining + bytes.length() - i + 4) return true;
        }
        return false;
    }

    private static Box one(List<Box> boxes, String... types) throws IOException {
        Box found = null;
        for (Box box : boxes) {
            if (Arrays.asList(types).contains(box.type)) {
                require(found == null);
                found = box;
            }
        }
        require(found != null);
        return found;
    }

    private String inspect(long length) throws IOException {
        List<Box> root = boxes(0, length, "ftyp", "moov", "mdat");
        Box fileType = one(root, "ftyp");
        require(fileType == root.get(0) && fileType.end - fileType.data >= 8
                && (fileType.end - fileType.data) % 4 == 0);
        input.seek(fileType.data);
        String brand = fourcc();
        require(brand.matches("qt  |isom|iso[2-9]|mp4[12]|M4V |avc1|hvc1|av01"));
        for (Box box : root) {
            if (box.type.equals("mdat") && box.end > box.data) unused.put(box.data, box.end);
        }
        require(!unused.isEmpty());
        Box movie = one(root, "moov");
        List<Box> children = boxes(movie.data, movie.end, "mvhd", "trak", "iods");
        header(one(children, "mvhd"), 100);
        boolean video = false;
        for (Box box : children) {
            if (box.type.equals("trak")) video |= track(box);
        }
        require(video);
        unused.forEach((start, end) -> edits.add(new Edit(start, end, false)));
        return brand.equals("qt  ") ? "mov" : "mp4";
    }

    private void header(Box box, int size) throws IOException {
        input.seek(box.data);
        int version = input.readUnsignedByte();
        require(version <= 1 && box.end - box.data == size + 12 * version);
        long afterDates = box.data + 12 + 8 * version;
        edits.add(new Edit(box.data + 4, afterDates, false));
        input.seek(afterDates);
        require(input.readInt() != 0); // timescale or track ID
        if (box.type.equals("tkhd")) input.readInt(); // reserved
        long duration = version == 0 ? input.readInt() & 0xffffffffL : input.readLong();
        require(duration > 0 && (version != 0 || duration != 0xffffffffL));
    }

    private boolean track(Box track) throws IOException {
        List<Box> children = boxes(track.data, track.end, "tkhd", "mdia", "edts", "tapt", "tref");
        header(one(children, "tkhd"), 84);
        for (Box child : children) {
            if (child.type.equals("edts")) one(boxes(child.data, child.end, "elst"), "elst");
            if (child.type.equals("tapt")) boxes(child.data, child.end, "clef", "prof", "enof");
        }
        Box mdia = one(children, "mdia");
        List<Box> info = boxes(mdia.data, mdia.end, "mdhd", "hdlr", "minf", "elng");
        header(one(info, "mdhd"), 24);
        String handler = handler(one(info, "hdlr"));
        boolean video = handler.equals("vide");
        // Timed metadata tracks can put location samples in mdat, outside the tag boxes.
        require(video || handler.equals("soun"));
        Box minf = one(info, "minf");
        List<Box> mediaInfo = boxes(minf.data, minf.end, "vmhd", "smhd", "hdlr", "stbl", "dinf");
        Box mediaHeader = one(mediaInfo, "vmhd", "smhd");
        require(mediaHeader.type.equals(video ? "vmhd" : "smhd")
                && mediaHeader.end - mediaHeader.data == (video ? 12 : 8));
        for (Box box : mediaInfo) {
            if (box.type.equals("hdlr")) handler(box);
        }
        Box dinf = one(mediaInfo, "dinf");
        Box dref = one(boxes(dinf.data, dinf.end, "dref"), "dref");
        require(dref.end - dref.data >= 8);
        input.seek(dref.data);
        require(input.readLong() == 1);
        Box local = one(boxes(dref.data + 8, dref.end, "url ", "alis"), "url ", "alis");
        input.seek(local.data);
        require(local.end - local.data == 4 && input.readInt() == 1);
        samples(one(mediaInfo, "stbl"), video);
        return video;
    }

    private String handler(Box box) throws IOException {
        require(box.end - box.data >= 24);
        input.seek(box.data + 8);
        if (box.end > box.data + 24) edits.add(new Edit(box.data + 24, box.end, false));
        return fourcc();
    }

    private void description(Box box, boolean video) throws IOException {
        require(box.end - box.data >= 8);
        input.seek(box.data);
        require(input.readLong() == 1);
        String[] codecs = video ? new String[]{"avc1", "avc3", "hvc1", "hev1", "av01", "vp09", "mp4v", "dvh1", "dvhe"}
                : new String[]{"mp4a", "ac-3", "ec-3", "alac", "Opus", "lpcm", "sowt", "twos"};
        Box entry = one(boxes(box.data + 8, box.end, codecs), codecs);
        require(entry.end - entry.data >= (video ? 78 : 28));
        input.seek(entry.data + 6);
        require(input.readUnsignedShort() == 1);
        if (video) {
            edits.add(new Edit(entry.data + 42, entry.data + 74, false)); // compressor name
            String config = switch (entry.type) {
                case "avc1", "avc3" -> "avcC";
                case "av01" -> "av1C";
                case "vp09" -> "vpcC";
                case "mp4v" -> "esds";
                default -> "hvcC";
            };
            List<Box> properties = boxes(entry.data + 78, entry.end, config, "btrt", "pasp", "colr", "clap",
                    "fiel", "gama", "chrm", "mdcv", "clli", "dvcC", "dvvC", "ccst", "srat");
            for (Box property : properties) {
                if (property.type.equals("colr")) color(property);
            }
            Box decoder = one(properties, config);
            require(decoder.end > decoder.data);
        } else {
            int version = input.readUnsignedShort();
            int size = version == 0 ? 28 : version == 1 ? 44 : 64;
            require(version <= 2 && entry.end - entry.data >= size);
            List<Box> properties = boxes(entry.data + size, entry.end, "esds", "wave", "chan", "btrt",
                    "dac3", "dec3", "alac", "dOps", "srat");
            for (Box property : properties) {
                if (property.type.equals("wave")) {
                    boxes(property.data, property.end, "frma", "mp4a", "esds", "enda", "alac", "\0\0\0\0");
                }
            }
            if (entry.type.equals("mp4a")) one(properties, "esds", "wave");
        }
    }

    private void color(Box box) throws IOException {
        require(box.end - box.data >= 4);
        input.seek(box.data);
        String type = fourcc();
        long length = box.end - box.data - 4;
        if (type.equals("nclc") || type.equals("nclx")) {
            require(length == (type.equals("nclc") ? 6 : 7));
            return;
        }
        require((type.equals("prof") || type.equals("rICC")) && length <= UploadColorProfile.MAX_BYTES);
        require(length <= tableBytesLeft);
        tableBytesLeft -= (int) length;
        byte[] profile = new byte[(int) length];
        input.readFully(profile);
        edits.add(new Edit(box.data + 4, box.end, false, UploadColorProfile.clean(profile)));
    }

    private ByteBuffer table(Box box) throws IOException {
        long length = box.end - box.data;
        require(length >= 8 && length <= tableBytesLeft);
        tableBytesLeft -= (int) length;
        ByteBuffer table = ByteBuffer.allocate((int) length);
        input.seek(box.data);
        input.readFully(table.array());
        require(table.getInt() == 0);
        return table;
    }

    private static int count(ByteBuffer table, int width) throws IOException {
        require(table.remaining() >= 4);
        int count = table.getInt();
        require(count > 0 && table.remaining() == (long) count * width);
        return count;
    }

    private void samples(Box box, boolean video) throws IOException {
        List<Box> tables = boxes(box.data, box.end, "stsd", "stts", "stsc", "stsz", "stco", "co64",
                "stss", "ctts", "sdtp", "sgpd", "sbgp", "cslg", "stps", "subs", "stsh", "stdp");
        description(one(tables, "stsd"), video);
        ByteBuffer sizes = table(one(tables, "stsz"));
        int fixed = sizes.getInt();
        require(fixed >= 0);
        int samples = count(sizes, fixed == 0 ? 4 : 0);
        ByteBuffer times = table(one(tables, "stts"));
        count(times, 8);
        long timed = 0;
        while (times.hasRemaining()) {
            int run = times.getInt();
            require(run > 0);
            timed += run;
            times.getInt();
        }
        require(timed == samples);

        Box offsets = one(tables, "stco", "co64");
        boolean wide = offsets.type.equals("co64");
        ByteBuffer chunks = table(offsets);
        int chunkCount = count(chunks, wide ? 8 : 4);
        ByteBuffer runs = table(one(tables, "stsc"));
        count(runs, 12);
        require(runs.getInt() == 1);
        int next = 1, perChunk = 0;
        for (int chunk = 1; chunk <= chunkCount; chunk++) {
            if (chunk == next) {
                perChunk = runs.getInt();
                require(perChunk > 0 && runs.getInt() == 1);
                next = runs.hasRemaining() ? runs.getInt() : chunkCount + 1;
                require(next > chunk && next <= chunkCount + 1);
            }
            require(perChunk <= samples);
            samples -= perChunk;
            long offset = wide ? chunks.getLong() : chunks.getInt() & 0xffffffffL;
            Map.Entry<Long, Long> data = unused.floorEntry(offset);
            long bytes = (long) fixed * perChunk;
            if (fixed == 0) {
                for (int i = 0; i < perChunk; i++) bytes += sizes.getInt() & 0xffffffffL;
            }
            require(data != null && bytes > 0 && bytes <= data.getValue() - offset);
            unused.remove(data.getKey());
            if (data.getKey() < offset) unused.put(data.getKey(), offset);
            if (offset + bytes < data.getValue()) unused.put(offset + bytes, data.getValue());
            // Bound temporary ranges while visiting heavily interleaved tracks one at a time.
            require(unused.size() <= 65536);
        }
        require(samples == 0 && !runs.hasRemaining());
    }

    private static final class Edit {
        final long start, end;
        final boolean free;
        final byte[] replacement;

        Edit(long start, long end, boolean free) {
            this(start, end, free, null);
        }

        Edit(long start, long end, boolean free, byte[] replacement) {
            this.replacement = replacement;
            this.start = start;
            this.end = end;
            this.free = free;
        }
    }

    private void write(RandomAccessFile output, long length) throws IOException {
        edits.sort(Comparator.comparingLong(edit -> edit.start));
        byte[] zeros = new byte[buffer.length];
        for (Edit edit : edits) {
            copy(output, edit.start);
            if (edit.replacement != null) output.write(edit.replacement);
            if (edit.free) {
                long size = edit.end - edit.start;
                output.writeInt(size > 0xffffffffL ? 1 : (int) size);
                output.writeBytes("free");
                if (size > 0xffffffffL) output.writeLong(size);
            }
            while (output.getFilePointer() < edit.end) {
                output.write(zeros, 0, (int) Math.min(zeros.length, edit.end - output.getFilePointer()));
            }
        }
        copy(output, length);
        require(input.length() == length);
    }

    private void copy(RandomAccessFile output, long end) throws IOException {
        long start = output.getFilePointer();
        input.seek(start);
        while (start < end) {
            int count = (int) Math.min(end - start, buffer.length);
            input.readFully(buffer, 0, count);
            output.write(buffer, 0, count);
            start += count;
        }
    }
}
