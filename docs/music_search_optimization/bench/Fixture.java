import com.neko.music.Main;
import com.neko.music.config.ConfigManager;
import com.neko.music.database.DatabaseManager;
import com.neko.music.search.SearchIndexBuilder;
import com.neko.music.service.SearchIndexService;
import com.neko.music.util.MusicPinyinColumns;

import java.lang.reflect.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.regex.Pattern;

/** 只访问新建的本地模拟库。为原 MySQL 处理器适配 SQLite 方言，保留原候选窗口与评分。 */
class Fixture {
    static final long SEED = 20261224L;
    static final Path BASE = Path.of(System.getProperty("run.dir")).toAbsolutePath();
    static final Path MASTER = BASE.resolve("music.sqlite");
    static final Path INDEX = BASE.resolve("fulltext.sqlite");
    static final String[] TITLES = {"", "小苹果","Rage Your Dream","5:20","Sunflower","520",
        "Café","夜空 Dream","星🌙光","Same Name","Same Name","Same Name","Fly! (Part 2)",
        "晴天","星の夜","5:20AM","我在5:20睡觉13:14准时起","15:20","5:200","5:20PM","Flowering",
        "Rage Your Dreams","Rage Your Stream","Sunflowers","小青果","小苹果派","Sunflowing",
        "Something Different","River & Stone","海","AI","夜の光","Moon Beam","约定","Echo","Echo","未曾命名"};
    static final String[] STEMS = {"Love","Dream","Your","Rage","Dream","Your","Sky","Rain","小","苹果","海岸","夜",
        "青空","カナ","Star","日落","길","月光","风","Sun","花","Sunflower","Time","Sunshine","Apple","春天"};
    static final String[] MODS = {"Live","Remix","Edit","Reprise","原声版","Acoustic","Cover","2026"};
    static final String[] ARTISTS = {"Blue Wave","Aster", "云野","风车","夜雨","北の海","Nara","Echo Club"};
    static String title(int id) {
        if (id<TITLES.length) return TITLES[id];
        if (id==520) return "Other numeric record";
        var r = new SplittableRandom(SEED ^ (id * 0x5deece66dL));
        String a=STEMS[r.nextInt(STEMS.length)], b=STEMS[r.nextInt(STEMS.length)];
        String tail=" "+Long.toString(r.nextLong(1_000_000_000L),36);
        return switch (id%24) {
            case 0 -> a;
            case 1,2 -> a+" "+b;
            case 3 -> "Rage Your Dream "+MODS[id%MODS.length]+tail;
            case 4 -> "Sunflower "+b+tail;
            case 5 -> "小苹果"+b+tail;
            case 6 -> "15:20 "+b+tail;
            case 7 -> "5:200 "+a+tail;
            case 8 -> "夜🌙 "+b+tail;
            case 9 -> a+" "+b+" "+a+" "+b+" "+MODS[r.nextInt(MODS.length)]+tail;
            case 10 -> "Star "+id;
            case 11 -> a+" · "+b+tail;
            default -> a+" "+b+tail;
        };
    }
    static String artist(int i) {
        return switch (i) {
            case 1 -> "筷子兄弟";
            case 2 -> "m.o.v.e";
            case 9,10 -> "Same singer";
            case 11 -> "Other singer";
            case 13 -> "周杰伦";
            case 15 -> "刀酱";
            default -> ARTISTS[i%ARTISTS.length];
        };
    }
    static Connection open() throws SQLException {
        Connection db=DriverManager.getConnection("jdbc:sqlite:"+MASTER);
        org.sqlite.Function.create(db,"regexp",new org.sqlite.Function(){
            String prev; Pattern re;
            protected void xFunc()throws SQLException{
                if (!value_text(0).equals(prev)) re=Pattern.compile(prev=value_text(0));
                result(re.matcher(value_text(1)).find()?1:0);
            }
        });
        return (Connection)Proxy.newProxyInstance(Fixture.class.getClassLoader(),new Class[]{Connection.class},(p,m,args)->{
            if (m.getName().equals("prepareStatement")) {
                String sql=(String)args[0];
                if(sql.startsWith("(SELECT ")) args[0]="SELECT * FROM "+sql.replace(" UNION ALL (SELECT "," UNION ALL SELECT * FROM (SELECT ");
                if(args.length==3 && sql.contains("LEFT JOIN music_lyrics")) {
                    var stmt=db.prepareStatement(sql);
                    return Proxy.newProxyInstance(Fixture.class.getClassLoader(),new Class[]{PreparedStatement.class},(o,fn,a)->{
                        if(fn.getName().equals("setFetchSize")) return null;
                        return invoke(fn,stmt,a);
                    });
                }
            }
            return invoke(m,db,args);
        });
    }
    static Object invoke(Method m,Object obj,Object[] args)throws Throwable {
        try{return m.invoke(obj,args);}catch(InvocationTargetException e){throw e.getCause();}
    }
    static void set(Object instance,Class<?> c,String key,Object value)throws Exception{
        var f=c.getDeclaredField(key); f.setAccessible(true); f.set(instance,value);
    }
    static SearchIndexService wire(boolean optimized)throws Exception{
        var db=new DatabaseManager(null){public Connection getConnection()throws SQLException{return open();}};
        var config=new ConfigManager(){
            public String getSearchIndexPath(){return INDEX.toString();}
            public boolean isSearchIndexEnabled(){return true;}
            public boolean isTitleLookupEnabled(){return optimized;}
        };
        var index=new SearchIndexService(config,db);
        // 测试已有的只读索引，避免启动后台全量巡检干扰计时。
        set(index,SearchIndexService.class,"indexer",new SearchIndexBuilder(INDEX,Fixture::open));
        set(null,Main.class,"databaseManager",db);
        set(null,Main.class,"configManager",config);
        set(null,Main.class,"searchIndexService",index);
        return index;
    }
    static void catalog(int n)throws Exception{
        if(Files.exists(MASTER))throw new IllegalStateException("基准主库已存在，请使用新目录");
        try(var conn=open();var st=conn.createStatement()){
            st.execute("CREATE TABLE music (id INTEGER PRIMARY KEY, title TEXT NOT NULL,artist TEXT,album TEXT,language TEXT,duration INTEGER,upload_user_id INTEGER,created_at TIMESTAMP,max_quality TEXT,title_pinyin TEXT,title_pinyin_initials TEXT,title_word_initials TEXT,artist_pinyin TEXT,artist_pinyin_initials TEXT,artist_word_initials TEXT,album_pinyin TEXT)");
            st.execute("CREATE TABLE music_playability(music_id INTEGER PRIMARY KEY,playable BOOLEAN)");
            st.execute("CREATE TABLE music_lyrics(music_id INTEGER PRIMARY KEY,content TEXT,plain_text TEXT,format TEXT,is_placeholder INTEGER,size_bytes INTEGER,updated_at TIMESTAMP,content_hash TEXT)");
            st.execute("INSERT INTO music_lyrics VALUES(27,'海边还留着昨天的约定','海边还留着昨天的约定','lrc',0,30,0,'v1')");
            conn.setAutoCommit(false);
            try(var p=conn.prepareStatement("INSERT INTO music VALUES(?,?,?,?,'未知语言',181,1,?,'standard',?,?,?,?,?,?,?)")){
                for(int i=1;i<=n;i++){
                    String title=title(i),artist=artist(i),album="Record "+i%257;
                    p.setInt(1,i);p.setString(2,title);p.setString(3,artist);p.setString(4,album);p.setLong(5,i*1000L);
                    MusicPinyinColumns.bind(p,6,title,artist,album);p.addBatch();
                    if(i%1000==0)p.executeBatch();
                }
                p.executeBatch();
            }
            for(String key:List.of("created_at","artist","title_pinyin","title_pinyin_initials","title_word_initials","artist_pinyin","artist_pinyin_initials","artist_word_initials"))
                st.execute("CREATE INDEX idx_"+key+" ON music("+key+")");
            conn.commit();
        }
    }
    public static void main(String[] args)throws Exception{
        Files.createDirectories(BASE);
        long start=System.nanoTime();
        int n=Integer.parseInt(args[0]);
        if (args.length==1) catalog(n);
        long checkpoint=System.nanoTime();
        if(Files.exists(INDEX))throw new IllegalStateException("索引已存在，请使用新目录");
        try(var builder=new SearchIndexBuilder(INDEX,Fixture::open)){builder.ensureReady();}
        long end=System.nanoTime();
        try (var db=DriverManager.getConnection("jdbc:sqlite:"+INDEX);var st=db.createStatement();var rs=st.executeQuery("SELECT count(*) FROM search_docs")){
            if (!rs.next()||rs.getInt(1)!=n)throw new AssertionError("索引行数不一致");
        }
        System.out.printf(Locale.ROOT,"BUILD,%d,%.3f,%.3f,%d,%d%n",n,(checkpoint-start)/1e6,(end-checkpoint)/1e6,Files.size(MASTER),Files.size(INDEX));
    }
}
