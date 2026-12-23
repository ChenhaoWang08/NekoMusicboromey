import com.neko.music.search.Analyzer;
import com.neko.music.search.FtsStore;
import com.neko.music.search.SearchIndexBuilder;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * 单曲更新。refresh.sh 为每个规模、每个方案创建独立副本和 JVM。
 * 顺序修改同一首歌 21 次，保留首次打开索引及首次分词成本。
 * 仅计 refreshOne 入口到返回，主库改名与独立连接的提交可见性检查在计时外。
 */
public final class Refresh {
    private static final int SONG = 4;

    private static long scalar(Connection db, String sql, Object... values) throws SQLException {
        try (var stmt = db.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) stmt.setObject(i + 1, values[i]);
            try (var rows = stmt.executeQuery()) {
                if (!rows.next()) throw new SQLException("Missing verification row");
                return rows.getLong(1);
            }
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    public static void main(String[] args) throws Exception {
        boolean integrated = args[0].equals("F");
        int size = Integer.parseInt(args[1]);
        for (var file : new java.nio.file.Path[] {
                Fixture.BASE.resolve(".refresh-copy"), Fixture.MASTER, Fixture.INDEX}) {
            check(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS), "Run refresh.sh on isolated copies");
        }
        check(FtsStore.versionsMatch(Fixture.INDEX.toString()), "Version mismatch, refusing to rebuild");
        try (var master = Fixture.open();
             var observer = DriverManager.getConnection("jdbc:sqlite:" + Fixture.INDEX);
             var builder = new SearchIndexBuilder(Fixture.INDEX, Fixture::open);
             var update = master.prepareStatement("UPDATE music SET title=? WHERE id=4")) {
            check(scalar(master, "SELECT max(id) FROM music") == size, "Wrong catalog");
            check(scalar(observer, "SELECT max(doc_id) FROM search_docs") == size, "Wrong index");
            check(scalar(observer, "SELECT value FROM search_meta WHERE key='schema_version'")
                    == FtsStore.SCHEMA_VERSION, "Wrong schema");
            long doc = scalar(observer, "SELECT doc_id FROM search_docs WHERE track_id='4'");
            String fingerprint = "SELECT indexed_mtime FROM search_docs WHERE track_id='4' AND doc_id=?";
            long before = scalar(observer, fingerprint, doc);
            for (int i = 0; i < 21; i++) {
                String title = i == 20 ? "Sunflower" : "Temporary Bloom" + i;
                update.setString(1, title);
                check(update.executeUpdate() == 1, "Catalog update failed");

                long start = System.nanoTime();
                builder.refreshOne(SONG);
                long ns = System.nanoTime() - start;

                // refreshOne may catch errors internally. Check what a different connection sees.
                long after = scalar(observer, fingerprint, doc);
                check(after != before && builder.indexVersion() == 0, "No committed update or full rebuild");
                before = after;
                String tokens = Analyzer.analyze(title, false).tokens();
                check(scalar(observer, "SELECT count(*) FROM search_fts WHERE rowid=? AND search_fts MATCH ?",
                        doc, "title_tok : \"" + tokens + "\"") == 1, "FTS title did not change");
                if (integrated) {
                    check(scalar(observer, "SELECT count(*) FROM title_lookup WHERE doc=? AND music_id=? AND raw=?",
                            doc, SONG, title) == 1, "Integrated lookup is stale");
                }
                System.out.println("UPDATE\t" + i + "\t" + ns);
            }
        }
    }
}
