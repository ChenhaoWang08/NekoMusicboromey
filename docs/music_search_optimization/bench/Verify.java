import com.neko.music.Main;
import com.neko.music.handlers.MusicSearchHandler;
import com.neko.music.search.SearchIndexBuilder;
import com.neko.music.search.SearchSession;
import com.neko.music.util.MusicPinyinColumns;

import java.io.BufferedWriter;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** 两个独立 JVM、两个新 run.dir。先运行 4，再运行 3000，结果追加到同一个 TSV。 */
public class Verify {
    private static final int ADDED = 9001;
    private static final String FIRST = "GarnetPebble";
    private static final String SECOND = "QuartzHarbor";
    private static final String LYRIC = "海边还留着昨天的约定";

    private final BufferedWriter out;
    private final int size;
    private int failed;

    Verify(BufferedWriter out, int size) {
        this.out = out;
        this.size = size;
    }

    private void check(String group, String input, Object expected, Object actual) throws Exception {
        boolean ok = expected.equals(actual);
        if (!ok) failed++;
        out.write(String.join("\t", Integer.toString(size), group, input, expected.toString(),
                actual.toString(), ok ? "PASS" : "FAIL"));
        out.newLine();
    }

    private void required(Eval.Engine engine) throws Exception {
        int count = 0;
        for (var item : Eval.cases) {
            if (!List.of("A", "B", "C", "D").contains(item.group())) continue;
            // 四首独立库不存在标题 520 和 ID 520，数字别名应定位到 5:20。
            int expected = item.q().equals("520") ? 3 : Integer.parseInt(item.ids());
            var ids = engine.search(item.q());
            check(item.group() + "/Top1", item.q(), expected, ids.isEmpty() ? "∅" : ids.getFirst());
            count++;
        }
        if (count != 27) throw new AssertionError("指定输入数变化 " + count);
        check("标题首字母前缀", "ry", List.of(2), engine.search("ry"));
    }

    private record Track(int id, String title, String artist, boolean lrc, String cover) {}

    private static Object read(Object object, String name) throws Exception {
        Method method = object.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(object);
    }

    /** 扩展 Eval 的 ID 断言，直接核对处理器构造的曲目字段，不调用播放或文件接口。 */
    private static List<Track> tracks(String query) throws Exception {
        Method method = MusicSearchHandler.class.getDeclaredMethod("searchMusic", String.class);
        method.setAccessible(true);
        List<Track> tracks = new ArrayList<>();
        for (var row : (List<?>) method.invoke(new MusicSearchHandler(), query)) {
            tracks.add(new Track((Integer) read(row, "getId"), (String) read(row, "getTitle"),
                    (String) read(row, "getArtist"), (Boolean) read(row, "getLrc"), (String) read(row, "getCoverPath")));
        }
        return tracks;
    }

    private void firstTrack(String query, int id, boolean lrc) throws Exception {
        var actual = tracks(query);
        check("原名、歌词标记、封面路径", query,
                new Track(id, Fixture.title(id), Fixture.artist(id), lrc, "/api/music/cover/" + id),
                actual.isEmpty() ? "∅" : actual.getFirst());
    }

    private static void writeSong(String title) throws Exception {
        try (var db = Fixture.open();
             var s = db.prepareStatement("""
                 INSERT OR REPLACE INTO music
                 VALUES (?, ?, ?, ?, '英语', 180, 1, 10000000, 'standard', ?, ?, ?, ?, ?, ?, ?)
                 """)) {
            s.setInt(1, ADDED);
            s.setString(2, title);
            s.setString(3, "FixtureBand");
            s.setString(4, "UnitRecord");
            MusicPinyinColumns.bind(s, 5, title, "FixtureBand", "UnitRecord");
            if (s.executeUpdate() != 1) throw new AssertionError("写入失败");
        }
    }

    private static List<Integer> indexed(String q) {
        return SearchSession.titles(Fixture.INDEX.toString(), q).stream().map(h -> h.id()).toList();
    }

    private void changes(Eval.Engine e, SearchIndexBuilder builder) throws Exception {
        writeSong(FIRST);
        // 受控夹具没有后台写线程。模拟入库通知已到达、索引任务仍在排队时的立即重放。
        Main.getSearchIndexService().onMusicChanged(ADDED);
        check("通知已到，索引未刷新", FIRST, List.of(), indexed(FIRST));
        check("入库后立即重放", FIRST, List.of(ADDED), e.search(FIRST));
        builder.refreshOne(ADDED);
        check("新增后刷新", FIRST, List.of(ADDED), e.search(FIRST));
        writeSong(SECOND);
        check("改名尚未刷新，直接读旧标题索引", FIRST, List.of(ADDED), indexed(FIRST));
        check("改名尚未刷新，处理器回表过滤旧标题", FIRST, List.of(), e.search(FIRST));
        builder.refresh();
        check("周期刷新后旧名", FIRST, List.of(), e.search(FIRST));
        check("周期刷新后新名", SECOND, List.of(ADDED), e.search(SECOND));
        concurrent(builder);
        try (var db = Fixture.open(); var s = db.prepareStatement("DELETE FROM music WHERE id=?")) {
            s.setInt(1, ADDED);
            if (s.executeUpdate() != 1) throw new AssertionError("删除失败");
        }
        check("删除尚未刷新，直接读旧标题索引", SECOND, List.of(ADDED), indexed(SECOND));
        check("删除尚未刷新，处理器过滤失效 ID", SECOND, List.of(), e.search(SECOND));
        builder.removeOne(ADDED);
        check("删除事件后直接读索引", SECOND, List.of(), indexed(SECOND));
        check("删除事件后读处理器", SECOND, List.of(), e.search(SECOND));
    }

    // 每轮先提交独立主库，再令四个读者与一个刷新者一起起跑，允许刷新前新名暂不可见。
    private void concurrent(SearchIndexBuilder builder) throws Exception {
        try (var pool = Executors.newFixedThreadPool(5)) {
            for (int round = 1; round <= 8; round++) {
                String after = round % 2 == 1 ? FIRST : SECOND;
                String before = round % 2 == 1 ? SECOND : FIRST;
                writeSong(after);
                var gate = new CyclicBarrier(5);
                List<Future<Boolean>> checks = new ArrayList<>();
                for (String query : List.of(before, after, "Rage Your Dream", "小苹果")) {
                    checks.add(pool.submit(() -> {
                        gate.await(10, TimeUnit.SECONDS);
                        var hits = tracks(query);
                        if (query.equals(before)) return hits.isEmpty();
                        if (query.equals(after)) return hits.isEmpty() || (hits.size() == 1
                                && hits.getFirst().id == ADDED && hits.getFirst().title.equals(after));
                        int expected = query.equals("小苹果") ? 1 : 2;
                        return !hits.isEmpty() && hits.getFirst().id == expected
                                && hits.getFirst().title.equals(query);
                    }));
                }
                var refreshed = pool.submit(() -> {
                    gate.await(10, TimeUnit.SECONDS);
                    builder.refreshOne(ADDED);
                    return true;
                });
                refreshed.get(20, TimeUnit.SECONDS);
                int passed = 0;
                for (var result : checks) if (result.get(20, TimeUnit.SECONDS)) passed++;
                String input = round + " " + before + " → " + after + " + Rage Your Dream + 小苹果";
                check("并发刷新时无错配，四路读校验通过数", input, 4, passed);
                check("并发刷新结束后新名可见", after, List.of(ADDED),
                        tracks(after).stream().map(Track::id).toList());
            }
        }
    }

    private void expanded() throws Exception {
        try (var engine = Eval.original(true);
             var builder = new SearchIndexBuilder(Fixture.INDEX, Fixture::open)) {
            check("启用：原名、真实编号、别名", "520", List.of(5, 520, 3), engine.search("520"));
            check("启用：按 ID", "2", List.of(2), engine.search("2"));
            check("同名歌曲按真实编号保留", "Same Name", List.of(9, 10, 11), engine.search("Same Name"));
            var artistHits = tracks("bw");
            var matched = artistHits.stream().filter(t -> "Blue Wave".equals(t.artist)
                    && Fixture.artist(t.id).equals(t.artist) && Fixture.title(t.id).equals(t.title)).findFirst();
            check("歌手首字母命中至少一首真实曲目", "bw", "Blue Wave",
                    matched.map(Track::artist).orElse("∅"));
            firstTrack("ＲＡＧＥ　ＹＯＵＲ　ＤＲＥＡＭ", 2, false);
            firstTrack("５：２０", 3, false);
            firstTrack(LYRIC, 27, true);
            firstTrack("LAYER STAKC FUNK", 28, true);
            changes(engine, builder);
        }
        try (var off = Eval.original(false)) {
            check("关闭：标题分支未接管", "520", true,
                    Main.getSearchIndexService().searchTitles("520") == null);
            check("关闭：恢复原数字 ID 优先", "520", List.of(520), off.search("520"));
            check("关闭：按 ID 只返回该歌曲", "2", List.of(2), off.search("2"));
            firstTrack(LYRIC, 27, true);
        }
        try (var on = Eval.original(true)) {
            check("重新开启：恢复标题优先", "520", List.of(5, 520, 3), on.search("520"));
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Verify 4|3000 output.tsv");
        int n = Integer.parseInt(args[0]);
        if (n != 4 && n != 3000) throw new IllegalArgumentException("仅用于 4/3000 独立样本");
        Files.createDirectories(Fixture.BASE);
        if (Files.exists(Fixture.INDEX)) throw new IllegalStateException("须使用独立空目录");
        Fixture.catalog(n);
        if (n == 4) {
            try (var db = Fixture.open(); var s = db.createStatement()) {
                s.execute("DELETE FROM music_lyrics");
            }
        }
        if (n == 3000) {
            try (var db = Fixture.open(); var s = db.createStatement()) {
                s.execute("INSERT INTO music_lyrics VALUES(28,'LAYER STACK FUNK','LAYER STACK FUNK','lrc',0,16,0,'v2')");
            }
        }
        try (var builder = new SearchIndexBuilder(Fixture.INDEX, Fixture::open)) {
            builder.ensureReady();
        }
        try (var out = Files.newBufferedWriter(Path.of(args[1]),
                n == 4 ? StandardOpenOption.CREATE_NEW : StandardOpenOption.APPEND)) {
            Verify run = new Verify(out, n);
            if (n == 4) {
                out.write("catalog_size\tcase\tinput\texpected\tactual\tstatus\n");
                try (var engine = Eval.original(true)) {
                    run.required(engine);
                }
            } else {
                run.expanded();
            }
            System.out.println("VERIFY\t" + n + "\tfailures\t" + run.failed);
        }
    }
}
