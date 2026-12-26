package app.morphe.extension.instagram.patches;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;

public class BrowserDomainsTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private static BrowserDomains domains(String lines) throws IOException {
        return new BrowserDomains(ByteBuffer.wrap(lines.getBytes(US_ASCII)));
    }

    @Test
    public void singleUniqueListNeedsNoCacheFile() throws IOException {
        BrowserDomains list = domains("ads.example\nads.example.org\n");
        BrowserDomains merged = BrowserDomains.merge(List.of(list), temp.newFile());
        assertEquals(2, merged.count());
        assertTrue(merged.matches("ads.example.org"));
    }

    @Test
    public void singleOlderListCanContainRepeatedLines() throws IOException {
        BrowserDomains list = domains("a.example\na.example\na.example\nz.example\nz.example\n");
        BrowserDomains merged = BrowserDomains.merge(List.of(list), temp.getRoot());
        assertEquals(2, merged.count());
        assertEquals(2, list.count());
        assertTrue(merged.matches("a.example"));
        assertTrue(merged.matches("z.example"));
        assertEquals(0, temp.getRoot().list().length);
    }

    @Test
    public void repeatedSourcesAndOverlapsKeepDistinctParentsAndChildren() throws IOException {
        ByteBuffer bytes = ByteBuffer.wrap("ads.example\nmid.example\nz.example\n".getBytes(US_ASCII));
        bytes.position(2);
        BrowserDomains first = new BrowserDomains(bytes);
        BrowserDomains second = domains("a.example\nads.example\nads.example\nsub.ads.example\nz.example\n");
        BrowserDomains merged = BrowserDomains.merge(List.of(first, second, first), temp.getRoot());
        assertEquals(0, temp.getRoot().list().length);
        assertEquals(5, merged.count());
        for (String host : List.of("a.example", "ads.example", "mid.example", "sub.ads.example", "z.example")) {
            assertTrue(host, merged.matches(host));
        }
        assertTrue(merged.matches("other.ads.example"));
        assertFalse(merged.matches("notads.example"));
        assertEquals(2, bytes.position());
        assertTrue(first.matches("mid.example"));
        assertFalse(first.matches("a.example"));
        assertFalse(second.matches("mid.example"));
    }
}
