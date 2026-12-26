package app.morphe.extension.instagram.patches.uploads;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/** Keep ICC rendering tables at their original offsets. Do not copy unreferenced profile data. */
final class UploadColorProfile {
    static final int MAX_BYTES = 4 << 20;
    private static final int TABLE = 132;

    private UploadColorProfile() {}

    static byte[] clean(byte[] source) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(source);
        require(source.length >= TABLE && source.length <= MAX_BYTES && in.getInt(0) == source.length
                && signature(source, 36).equals("acsp") && (source[8] == 2 || source[8] == 4));
        int count = in.getInt(128);
        require(count > 0 && count <= 512 && count * 12 <= source.length - TABLE);

        byte[] clean = new byte[source.length];
        System.arraycopy(source, 0, clean, 0, 80);
        // Preferred CMM, creation date, platform, device manufacturer/model, creator and profile ID.
        Arrays.fill(clean, 4, 8, (byte) 0);
        Arrays.fill(clean, 24, 44, (byte) 0);
        System.arraycopy(source, 36, clean, 36, 4);
        Arrays.fill(clean, 48, 56, (byte) 0);
        ByteBuffer out = ByteBuffer.wrap(clean);
        out.putShort(24, (short) 2000).putShort(26, (short) 1).putShort(28, (short) 1);

        TreeMap<Integer, Integer> ranges = new TreeMap<>();
        int kept = 0;
        for (int i = 0; i < count; i++) {
            int entry = TABLE + 12 * i;
            int start = in.getInt(entry + 4), length = in.getInt(entry + 8);
            require(start >= TABLE + 12 * count && start % 4 == 0 && length >= 8 && length <= source.length - start);
            // Profiles often share one transfer curve across all three channels.
            Map.Entry<Integer, Integer> previous = ranges.lowerEntry(start + length);
            if (previous != null && previous.getValue() > start) {
                require(previous.getKey() == start && previous.getValue() == start + length);
            }
            ranges.put(start, start + length);
            String tag = signature(source, entry);
            switch (tag) {
                case "dmnd", "dmdd", "dscm", "vued", "meta", "targ", "pseq", "psid", "calt" -> { continue; }
            }
            String type = signature(source, start);
            if (tag.equals("desc") || tag.equals("cprt")) {
                // Both are required by standard display profiles. Substitute a neutral label.
                out.putInt(start, in.getInt(start));
                switch (type) {
                    case "text" -> require(length >= 9);
                    case "desc" -> {
                        require(length >= 91);
                        out.putInt(start + 8, 1); // Empty NUL-terminated ASCII description.
                    }
                    case "mluc" -> {
                        require(length >= 28);
                        out.putInt(start + 8, 1).putInt(start + 12, 12);
                        out.putInt(start + 16, 0x656e5553).putInt(start + 24, 28); // Empty en-US record.
                    }
                    default -> throw new IOException("Unsupported ICC description");
                }
            } else {
                switch (type) {
                    case "XYZ ", "curv", "para", "sf32", "uf32", "mft1", "mft2", "mAB ", "mBA ",
                            "chrm", "sig ", "cicp", "view", "meas", "vcgt" ->
                            System.arraycopy(source, start, clean, start, length);
                    default -> throw new IOException("Unsupported ICC table");
                }
            }
            System.arraycopy(source, entry, clean, TABLE + 12 * kept++, 12);
        }
        require(kept != 0);
        out.putInt(128, kept);
        return clean;
    }

    private static String signature(byte[] bytes, int start) {
        return new String(bytes, start, 4, StandardCharsets.ISO_8859_1);
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Unsupported color profile");
    }
}
