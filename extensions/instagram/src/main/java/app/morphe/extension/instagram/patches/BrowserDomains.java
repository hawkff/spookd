package app.morphe.extension.instagram.patches;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;

/** Sorted ASCII hosts, one per line. A browser request doesn't build a set of every domain. */
final class BrowserDomains {
    static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final int MAX_ENTRIES = 500_000;
    private final ByteBuffer hosts;

    BrowserDomains(ByteBuffer hosts) throws IOException {
        if (hosts.limit() == 0 || hosts.get(hosts.limit() - 1) != '\n') throw new IOException("Incomplete list");
        this.hosts = hosts;
    }

    static BrowserDomains open(File file) throws IOException {
        try (FileInputStream input = new FileInputStream(file)) {
            FileChannel channel = input.getChannel();
            if (channel.size() == 0 || channel.size() > MAX_BYTES) throw new IOException("Invalid list size");
            return new BrowserDomains(channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size()));
        }
    }

    /** The caller supplies the normalized host, never the URL, port or query. */
    boolean matches(String host) {
        for (int from = 0; from < host.length();) {
            int dot = host.indexOf('.', from);
            if (dot < 0) return false;
            if (contains(host, from)) return true;
            from = dot + 1;
        }
        return false;
    }

    private boolean contains(String host, int from) {
        int start = 0, end = hosts.limit();
        while (start < end) {
            int line = (start + end) >>> 1;
            while (line > start && hosts.get(line - 1) != '\n') line--;
            int i = line, j = from;
            while (j < host.length() && hosts.get(i) == host.charAt(j)) {
                i++;
                j++;
            }
            int next = j == host.length() ? '\n' : host.charAt(j);
            if (next == hosts.get(i)) return true;
            if (next < hosts.get(i)) {
                end = line;
            } else {
                while (hosts.get(i) != '\n') i++;
                start = i + 1;
            }
        }
        return false;
    }

    /** Validate the provider's entry count before replacing a working list. */
    static void compile(InputStream source, File output) throws IOException {
        BufferedInputStream input = new BufferedInputStream(source);
        ArrayList<String> domains = new ArrayList<>();
        byte[] line = new byte[2048];
        int length = 0, expected = -1;
        for (int bytes = 0; ; bytes++) {
            int c = input.read();
            if (bytes >= MAX_BYTES && c != -1) throw new IOException("List too large");
            if (c != -1 && c != '\n') {
                if (length == line.length) throw new IOException("Line too long");
                line[length++] = (byte) c;
                continue;
            }
            String text = new String(line, 0, length, StandardCharsets.US_ASCII).trim();
            length = 0;
            if (text.startsWith("# Number of entries:") || text.startsWith("# Entries:")) {
                try {
                    expected = Integer.parseInt(text.substring(text.indexOf(':') + 1).trim());
                } catch (NumberFormatException e) {
                    throw new IOException("Invalid entry count", e);
                }
            } else if (!text.isEmpty() && !text.startsWith("#")) {
                if (domains.size() >= MAX_ENTRIES || !validHost(text)) throw new IOException("Invalid domain list");
                domains.add(text);
            }
            if (c == -1) break;
        }
        if (domains.isEmpty() || domains.size() != expected) throw new IOException("Incomplete domain list");
        Collections.sort(domains);
        Files.write(output.toPath(), domains, StandardCharsets.US_ASCII);
    }

    static boolean validHost(String host) {
        if (host.length() > 253 || host.indexOf('.') < 1) return false;
        int label = 0;
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (c == '.') {
                if (label == 0) return false;
                label = 0;
            } else {
                if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '-' || c == '_')) return false;
                if (++label > 63) return false;
            }
        }
        return label != 0;
    }
}
