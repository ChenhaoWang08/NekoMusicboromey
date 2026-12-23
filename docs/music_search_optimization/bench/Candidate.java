import com.neko.music.search.Trial;
import com.neko.music.handlers.MusicSearchHandler;
import java.lang.reflect.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

class Candidate implements Eval.Engine {
    final String arm;
    final Method fetch, title;
    static Path path(String arm){return Fixture.BASE.resolve(arm.equals("B")?"b.sqlite":"c.sqlite");}
    final Collection<Connection> connections=new ConcurrentLinkedQueue<>();
    final ThreadLocal<Connection> local;
    Candidate(String arm)throws Exception{
        this.arm=arm;
        local=ThreadLocal.withInitial(()->{
            try{
                Connection c=DriverManager.getConnection("jdbc:sqlite:"+path(arm));
                connections.add(c); return c;
            }catch(Exception e){throw new IllegalStateException(e);}
        });
        fetch=MusicSearchHandler.class.getDeclaredMethod("fetchMusicByIdsWithPinyin",Connection.class,List.class);
        title=Class.forName(MusicSearchHandler.class.getName()+"$Music").getDeclaredMethod("getTitle");
        fetch.setAccessible(true); title.setAccessible(true);
    }
    public List<Integer> search(String q)throws Exception{
        var hits=Trial.run(local.get(),arm,q);
        List<Integer> ids=new ArrayList<>();
        for(var h:hits) {
            if(ids.size()>=50)break;
            ids.add(h.id());
        }
        try(Connection db=Fixture.open()){
            var rows=(Map<?,?>)fetch.invoke(new MusicSearchHandler(),db,ids);
            var result=new ArrayList<Integer>();
            for(var h:hits){
                Object row=rows.get(h.id());
                if(row!=null && h.title().equals(title.invoke(row)))result.add(h.id());
            }
            return result;
        }
    }
    public void close()throws Exception{for(Connection c:connections)c.close();}
    public static void main(String[] args)throws Exception{
        String arm=args[0];Path file=path(arm);
        if(Files.exists(file))throw new IllegalStateException("候选库已存在，请使用新目录");
        long start=System.nanoTime();
        try(Connection db=DriverManager.getConnection("jdbc:sqlite:"+file);var src=Fixture.open()){
            try(var st=db.createStatement()){st.execute("PRAGMA journal_mode=WAL");st.execute("PRAGMA synchronous=NORMAL");}
            Trial.build(db,src,arm);
            long end=System.nanoTime();
            System.out.println("CANDIDATE\t"+arm+"\t"+(end-start));
            for(int i=0;i<21;i++){
                db.setAutoCommit(false);
                long t=System.nanoTime();
                Trial.update(db,arm,4,i==20?"Sunflower":"Temporary Bloom"+i);
                db.commit();
                System.out.println("UPDATE\t"+arm+"\t"+(System.nanoTime()-t));
            }
        }
        System.out.println("SIZE\t"+arm+"\t"+Files.size(file));
    }
}
