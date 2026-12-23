package com.tvlab.tv;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.File;
import java.io.StringReader;
import java.net.URL;
import java.nio.file.Files;
import java.util.Collections;
import org.junit.Test;

public final class CatalogueCacheTest {
    @Test public void roundTripsPlaylistAndGuideThroughJsonGzip() throws Exception {
        File dir = Files.createTempDirectory("tvplayer-cache-test").toFile();
        try {
            CatalogueCache cache = new CatalogueCache(dir);
            Playlist source = Playlist.parse(
                new BufferedReader(new StringReader(
                    "#EXTM3U x-tvg-url=\"epg.xml\"\n"
                        + "#EXTINF:-1 tvg-id=\"cctv1\" group-title=\"央视\" tvg-logo=\"logo.png\",CCTV-1\n"
                        + "http://example.test/cctv1.ts$高清\n"
                        + "http://example.test/cctv1_bk.ts$备用\n")),
                new URL("http://example.test/playlist.m3u"));
            source.guide.put("cctv1", Collections.singletonList(new Playlist.Programme(1000L, 2000L, "新闻联播")));

            cache.write("http://example.test/playlist.m3u", source);
            Playlist loaded = cache.read("http://example.test/playlist.m3u");
            assertNotNull(loaded);
            assertEquals("http://example.test/epg.xml", loaded.guideUrl);
            assertEquals(1, loaded.channels.size());
            Playlist.Channel ch = loaded.channels.get(0);
            assertEquals(1, ch.number);
            assertEquals("CCTV-1", ch.name);
            assertEquals("央视", ch.group);
            assertEquals(2, ch.lines.size());
            assertEquals("备用", ch.lines.get(1).label);
            assertEquals(1, loaded.guide.get("cctv1").size());
            assertEquals("新闻联播", loaded.guide.get("cctv1").get(0).title);

            assertNull(cache.read("http://example.test/other.m3u"));
            cache.clear();
            assertNull(cache.read("http://example.test/playlist.m3u"));
        } finally {
            File[] children = dir.listFiles();
            if (children != null) {
                for (File c : children) c.delete();
            }
            dir.delete();
        }
    }
}
