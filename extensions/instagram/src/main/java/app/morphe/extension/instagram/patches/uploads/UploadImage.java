package app.morphe.extension.instagram.patches.uploads;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

final class UploadImage {
    private static final int MAX_BYTES = 64 * 1024 * 1024;
    private static final int MAX_PARTS = 16384;
    private static final int MAX_METADATA = 1024 * 1024;
    private static final long PNG = 0x89504e470d0a1a0aL;
    private static final byte[] ICC = "ICC_PROFILE\0".getBytes(ISO_8859_1);
    private static final byte[] EXIF = "Exif\0\0".getBytes(ISO_8859_1);

    private UploadImage() {}

    static String clean(File source, File destination) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(source)))) {
            int first = in.read(), second = in.read();
            boolean jpeg = first == 0xff && second == 0xd8;
            if (!jpeg) {
                if (first != 0x89 || second != 'P' || in.read() != 'N' || in.read() != 'G') return null;
                require(in.readInt() == (int) PNG);
            }
            require(source.length() <= MAX_BYTES && destination.length() == 0);
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(destination)))) {
                if (jpeg) jpeg(in, out);
                else png(in, out);
                require(in.read() == -1);
                return jpeg ? "jpg" : "png";
            }
        }
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid or unsupported upload image");
    }

    // Read only IFD0, never copy its pointers, subdirectories or thumbnail.
    private static byte[] orientation(byte[] data, int start) throws IOException {
        rejectProvenance(data);
        ByteBuffer tiff = ByteBuffer.wrap(data, start, data.length - start).slice();
        require(tiff.limit() >= 8);
        short order = tiff.getShort();
        require(order == 0x4949 || order == 0x4d4d);
        if (order == 0x4949) tiff.order(ByteOrder.LITTLE_ENDIAN);
        require(tiff.getShort() == 42);
        int offset = tiff.getInt();
        require(offset >= 8 && offset <= tiff.limit() - 6);
        int count = tiff.getShort(offset) & 0xffff;
        require(count * 12 <= tiff.limit() - offset - 6);
        int value = 0;
        for (int i = offset + 2; i < offset + 2 + count * 12; i += 12) {
            if (tiff.getShort(i) != 0x112) continue;
            require(value == 0 && tiff.getShort(i + 2) == 3 && tiff.getInt(i + 4) == 1);
            value = tiff.getShort(i + 8);
            require(value >= 1 && value <= 8);
        }
        if (value <= 1) return null;
        return new byte[] {'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1,
                1, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) value, 0, 0, 0, 0, 0, 0};
    }

    private static void rejectProvenance(byte[] data) throws IOException {
        rejectProvenance(new String(data, ISO_8859_1));
    }

    private static void rejectProvenance(String metadata) throws IOException {
        String text = metadata.replace("\0", "").toLowerCase(Locale.ROOT);
        require(!text.contains("c2pa") && !text.contains("jumbf") && !text.contains("provenance")
                && !text.contains("xmldsig"));
    }

    private static void jpeg(DataInputStream in, DataOutputStream out) throws IOException {
        out.writeShort(0xffd8);
        byte[] buffer = new byte[8192];
        boolean scan = false, exif = false, quantization = false, huffman = false;
        int components = 0, profiles = 0, totalProfiles = 0;
        ByteArrayOutputStream profile = new ByteArrayOutputStream();
        int marker = nextMarker(in);
        for (int parts = 0; parts < MAX_PARTS; parts++) {
            if (marker == 0xd9) {
                require(scan && profiles == totalProfiles);
                out.writeShort(0xffd9);
                return;
            }
            int size = in.readUnsignedShort() - 2;
            require(size >= 0);
            byte[] data = new byte[size];
            in.readFully(data);
            boolean keep = true;
            switch (marker) {
                case 0xe0 -> {
                    String id = new String(data, 0, Math.min(5, size), ISO_8859_1);
                    if (id.equals("JFXX\0")) {
                        keep = false;
                    } else {
                        require(id.equals("JFIF\0") && size >= 14);
                        require(size == 14 + 3 * (data[12] & 255) * (data[13] & 255));
                        // Keep density and aspect ratio, but discard the embedded thumbnail.
                        if (size > 14) data = Arrays.copyOf(data, 14);
                        data[12] = data[13] = 0;
                    }
                }
                case 0xe1 -> {
                    keep = false;
                    if (size >= EXIF.length && new String(data, 0, EXIF.length, ISO_8859_1).equals("Exif\0\0")) {
                        require(!exif && !scan);
                        exif = true;
                        byte[] clean = orientation(data, EXIF.length);
                        if (clean != null) {
                            out.writeShort(0xffe1);
                            out.writeShort(2 + EXIF.length + clean.length);
                            out.write(EXIF);
                            out.write(clean);
                        }
                    } else rejectProvenance(data);
                }
                case 0xe2 -> {
                    require(size > 14 && new String(data, 0, 12, ISO_8859_1).equals("ICC_PROFILE\0"));
                    require(!scan && size - 14 <= UploadColorProfile.MAX_BYTES - profile.size());
                    if (profiles == 0) totalProfiles = data[13] & 255;
                    profiles++;
                    require((data[13] & 255) == totalProfiles && (data[12] & 255) == profiles && profiles <= totalProfiles);
                    profile.write(data, 14, size - 14);
                    if (profiles == totalProfiles) writeProfile(out, UploadColorProfile.clean(profile.toByteArray()));
                    keep = false;
                }
                case 0xed, 0xfe -> {
                    rejectProvenance(data);
                    keep = false;
                }
                case 0xee -> require(size == 12 && new String(data, 0, 5, ISO_8859_1).equals("Adobe"));
                case 0xc0, 0xc1, 0xc2 -> {
                    require(components == 0 && size >= 9 && data[0] == 8 && size == 6 + 3 * data[5]
                            && (data[1] | data[2]) != 0 && (data[3] | data[4]) != 0);
                    components = data[5];
                    require(components <= 4);
                }
                case 0xdb -> {
                    require(size >= 65);
                    quantization = true;
                }
                case 0xc4 -> {
                    require(size >= 18);
                    huffman = true;
                }
                case 0xdd -> require(size == 2);
                case 0xda -> {
                    require(quantization && huffman && size >= 6 && size == 4 + 2 * data[0] && data[0] <= components);
                    scan = true;
                }
                // Includes APP11 (JUMBF); APP2 must be ICC, never MPF.
                default -> throw new IOException("Unsupported JPEG marker");
            }
            if (keep) {
                out.writeShort(0xff00 | marker);
                out.writeShort(data.length + 2);
                out.write(data);
            }
            marker = marker == 0xda ? copyScan(in, out, buffer) : nextMarker(in);
        }
        throw new IOException("Too many JPEG segments");
    }

    private static void writeProfile(DataOutputStream out, byte[] profile) throws IOException {
        int capacity = 65535 - 2 - 14; // Segment length and ICC marker header.
        int count = (profile.length + capacity - 1) / capacity;
        for (int i = 0; i < count; i++) {
            int length = Math.min(capacity, profile.length - i * capacity);
            out.writeShort(0xffe2);
            out.writeShort(2 + 14 + length);
            out.write(ICC);
            out.writeByte(i + 1);
            out.writeByte(count);
            out.write(profile, i * capacity, length);
        }
    }

    private static int nextMarker(DataInputStream in) throws IOException {
        require(in.readUnsignedByte() == 0xff);
        int marker;
        do marker = in.readUnsignedByte(); while (marker == 0xff);
        return marker;
    }

    // APP and COM segments can occur between scans or just before EOI.
    private static int copyScan(DataInputStream in, DataOutputStream out, byte[] buffer) throws IOException {
        boolean pixels = false;
        while (true) {
            in.mark(buffer.length);
            int n = in.read(buffer);
            require(n > 0);
            int i = 0;
            while (i < n) {
                if (buffer[i] != (byte) 0xff) i++;
                else if (i + 1 < n && scanByte(buffer[i + 1] & 255)) i += 2;
                else break;
            }
            out.write(buffer, 0, i);
            pixels |= i > 0;
            if (i == n) continue;
            in.reset();
            require(in.skipBytes(i) == i);
            int marker = nextMarker(in);
            if (!scanByte(marker)) {
                require(pixels);
                return marker;
            }
            out.writeShort(0xff00 | marker);
            pixels = true;
        }
    }

    private static boolean scanByte(int marker) {
        return marker == 0 || marker >= 0xd0 && marker <= 0xd7;
    }

    // XMP can reference a remote manifest even without an embedded signature chunk.
    private static int checkText(String type, byte[] data, byte[] buffer) throws IOException {
        String text = new String(data, ISO_8859_1);
        rejectProvenance(text);
        int offset = text.indexOf('\0') + 1;
        require(offset >= 2 && offset <= 80);
        if (type.equals("tEXt")) return 0;
        if (type.equals("iTXt")) {
            require(offset + 2 <= data.length && data[offset + 1] == 0);
            if (data[offset] == 0) return 0;
            require(data[offset] == 1);
            offset = text.indexOf('\0', offset + 2) + 1;
            require(offset > 0);
            offset = text.indexOf('\0', offset) + 1;
            require(offset > 0);
        } else {
            require(offset < data.length && data[offset] == 0);
            offset++;
        }
        byte[] decoded = inflate(data, offset, buffer, MAX_METADATA);
        rejectProvenance(decoded);
        return decoded.length;
    }

    private static byte[] inflate(byte[] data, int offset, byte[] buffer, int limit) throws IOException {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data, offset, data.length - offset);
            ByteArrayOutputStream decoded = new ByteArrayOutputStream();
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                require((n > 0 || inflater.finished()) && n <= limit - decoded.size());
                decoded.write(buffer, 0, n);
            }
            require(inflater.getRemaining() == 0);
            return decoded.toByteArray();
        } catch (DataFormatException e) {
            throw new IOException(e);
        } finally {
            inflater.end();
        }
    }

    private static void png(DataInputStream in, DataOutputStream out) throws IOException {
        out.writeLong(PNG);
        byte[] buffer = new byte[65536];
        byte[] name = new byte[4];
        CRC32 crc = new CRC32();
        int color = -1, depth = 0, palette = 0, inflated = 0;
        Set<String> seen = new HashSet<>();
        boolean pixels = false, ended = false;
        for (int parts = 0; parts < MAX_PARTS; parts++) {
            int size = in.readInt();
            in.readFully(name);
            String type = new String(name, ISO_8859_1);
            require(size >= 0 && size <= MAX_BYTES && type.equals("IHDR") == (parts == 0));
            crc.reset();
            crc.update(name);
            if (type.equals("IDAT")) {
                require(!ended && (color != 3 || palette != 0));
                seen.add(type);
                out.writeInt(size);
                out.write(name);
                pixels |= size != 0;
                for (int left = size; left > 0; ) {
                    int n = Math.min(left, buffer.length);
                    in.readFully(buffer, 0, n);
                    crc.update(buffer, 0, n);
                    out.write(buffer, 0, n);
                    left -= n;
                }
                require(in.readInt() == (int) crc.getValue());
                out.writeInt((int) crc.getValue());
                continue;
            }
            ended = seen.contains("IDAT");
            require(size <= MAX_METADATA);
            byte[] data = new byte[size];
            in.readFully(data);
            crc.update(data);
            require(in.readInt() == (int) crc.getValue());
            if (type.equals("tEXt") || type.equals("iTXt") || type.equals("zTXt")) {
                inflated += checkText(type, data, buffer);
                require(inflated <= MAX_METADATA);
                continue;
            }
            require(seen.add(type));
            if (ended) require(type.equals("IEND") || type.equals("eXIf") || type.equals("tIME"));
            switch (type) {
                case "IHDR" -> {
                    require(size == 13 && ByteBuffer.wrap(data).getInt() > 0 && ByteBuffer.wrap(data).getInt(4) > 0
                            && data[10] == 0 && data[11] == 0 && (data[12] == 0 || data[12] == 1));
                    depth = data[8];
                    color = data[9];
                    boolean lowDepth = depth == 1 || depth == 2 || depth == 4;
                    require(switch (color) {
                        case 0 -> lowDepth || depth == 8 || depth == 16;
                        case 3 -> lowDepth || depth == 8;
                        case 2, 4, 6 -> depth == 8 || depth == 16;
                        default -> false;
                    });
                }
                case "PLTE" -> {
                    require(!seen.contains("tRNS") && !seen.contains("bKGD") && color != 0 && color != 4
                            && size > 0 && size % 3 == 0 && size <= 768);
                    palette = size / 3;
                    require(color != 3 || palette <= 1 << depth);
                }
                case "tRNS" -> require(color == 0 && size == 2 || color == 2 && size == 6
                        || color == 3 && size > 0 && size <= palette);
                case "bKGD" -> require(color == 3 ? size == 1 && (data[0] & 255) < palette
                        : size == (color == 0 || color == 4 ? 2 : 6));
                case "pHYs" -> require(size == 9);
                case "cHRM" -> require(palette == 0 && size == 32);
                case "gAMA", "cICP" -> require(palette == 0 && size == 4);
                case "mDCv" -> require(palette == 0 && size == 24);
                case "cLLi" -> require(palette == 0 && size == 8);
                case "sBIT" -> require(palette == 0 && size == (color == 0 ? 1 : color == 4 ? 2 : color == 6 ? 4 : 3));
                case "sRGB" -> require(palette == 0 && size == 1 && !seen.contains("iCCP"));
                case "iCCP" -> {
                    require(palette == 0 && size > 3 && !seen.contains("sRGB"));
                    int end = 0;
                    while (end < size && data[end] != 0) end++;
                    require(end >= 1 && end <= 79 && end + 2 < size && data[end + 1] == 0);
                    byte[] profile = inflate(data, end + 2, buffer, UploadColorProfile.MAX_BYTES);
                    ByteArrayOutputStream payload = new ByteArrayOutputStream();
                    payload.write("ICC\0\0".getBytes(ISO_8859_1));
                    try (DeflaterOutputStream zip = new DeflaterOutputStream(payload)) {
                        zip.write(UploadColorProfile.clean(profile));
                    }
                    data = payload.toByteArray();
                    crc.reset();
                    crc.update(name);
                    crc.update(data);
                }
                case "eXIf" -> {
                    data = orientation(data, 0);
                    if (data == null) continue;
                    crc.reset();
                    crc.update(name);
                    crc.update(data);
                }
                case "tIME" -> {
                    require(size == 7);
                    continue;
                }
                case "IEND" -> require(pixels && size == 0);
                // Unknown chunks may carry animation, signatures (dSIG) or C2PA (caBX).
                default -> throw new IOException("Unsupported PNG chunk");
            }
            out.writeInt(data.length);
            out.write(name);
            out.write(data);
            out.writeInt((int) crc.getValue());
            if (type.equals("IEND")) return;
        }
        throw new IOException("Too many PNG chunks");
    }
}
