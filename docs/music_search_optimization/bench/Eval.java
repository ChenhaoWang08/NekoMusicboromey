import com.neko.music.handlers.MusicSearchHandler;
import com.neko.music.search.SearchIndexBuilder;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;

public class Eval {
    record Query(String group, String type, String q, String ids) {}
    static final List<Query> cases=new ArrayList<>();
    static void add(String g,String type,String ids,String... texts){
        for (String text:texts) cases.add(new Query(g,type,text,ids));
    }
    static {
        add("A","exact","1","小苹果");add("A","prefix","1","小苹");add("A","infix","1","苹果");
        add("A","fuzzy","1","小苹菓");add("A","normalized","1","小蘋果");add("A","alias","1","xiao ping guo");
        add("B","exact","2","Rage Your Dream");add("B","normalized","2","rage your dream","RAGE YOUR DREAM");
        add("B","prefix","2","Rage Your");add("B","infix","2","Your Dream");
        add("B","fuzzy","2","Rage Your Drean","Rage Your Drem","Rgae Your Dream");
        add("C","exact","3","5:20");add("C","normalized","3","５：２０","5：20");
        add("C","alias","3","五冒号二十");add("C","exact","5","520");add("C","prefix","3","5:2");
        add("D","exact","4","Sunflower");add("D","normalized","4","sunflower","SUNFLOWER");
        add("D","prefix","4","Sunflow");add("D","infix","4","flower");add("D","fuzzy","4","Sunflawer");
        add("D","alias","4","Sun Flower");
        add("E","empty","-","");add("E","short","29","海");add("E","long","-","z".repeat(4096));
        add("E","exact","7","夜空 Dream");add("E","normalized","6","Cafe\u0301");add("E","exact","8","星🌙光");
        add("E","exact","12","Fly! (Part 2)");add("E","duplicate","9,10,11","Same Name");
        add("E","negative","-","Qzxvj4476","XylophoNiq","ΩΔΨλ","幽冥β蒸馏塔","火焰阿尔卑斯","zerozooqz",
                "Norwichxx","Atlantis91","Telegraph765","NuhaQX","NotARealTrack99","📯🪴🚫","%_","-----","🦋🎸");
        add("E","alias","2","RYD");add("E","alias","13","qingtian","qt","zjl");
        add("E","combo","13","晴天 周杰伦","晴天周杰伦");add("E","lyrics","27","海边还留着昨天的约定");
        add("E","exact","14","星の夜");add("E","exact","30","AI");add("E","id","2","2");
        // 保留集分散在目录各处，目标是确定的原始 ID。只改变尾部的 1 个 ASCII 字符，不筛选结果。
        var rng=new SplittableRandom(91731);
        for(int i=0;i<36;i++){
            int id=24*rng.nextInt(3,120)+12+i%12;
            String q=Fixture.title(id);
            int pos=q.length()-2;
            add("H","exact",""+id,q);
            add("H","fuzzy",""+id,q.substring(0,pos)+(q.charAt(pos)=='q'?'x':'q')+q.substring(pos+1));
        }
    }
    interface Engine extends AutoCloseable {
        List<Integer> search(String q)throws Exception;
        default void close()throws Exception{}
    }
    static Engine original(boolean optimized)throws Exception{
        var service=Fixture.wire(optimized);
        Method m=MusicSearchHandler.class.getDeclaredMethod("searchMusic",String.class);
        m.setAccessible(true);
        var getter=Class.forName(MusicSearchHandler.class.getName()+"$Music").getDeclaredMethod("getId");
        getter.setAccessible(true);
        return new Engine(){
            public List<Integer> search(String q)throws Exception{
                var ids=new ArrayList<Integer>();
                for(Object v:(List<?>)m.invoke(new MusicSearchHandler(),q)) ids.add((Integer)getter.invoke(v));
                return ids;
            }
            public void close(){service.close();}
        };
    }
    static long cpu(){
        return ((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean()).getProcessCpuTime();
    }
    static String line(String tag,int i, Query item,long ns,List<Integer> result){
        return String.join("\t", tag,""+i,item.group,item.type,item.q.length()>300?"z×4096":item.q,
                item.ids,""+ns,result.stream().limit(10).map(String::valueOf).collect(java.util.stream.Collectors.joining(",")),""+result.size());
    }
    static void run(Engine search,String tag,List<Query> batch,int parallel)throws Exception{
        var log=new String[batch.size()];
        var latch=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(parallel)){
            List<Future<?>> jobs=new ArrayList<>();
            for(int j=0;j<parallel;j++){
                final int worker=j;
                jobs.add(pool.submit(()->{
                    latch.await();
                    for(int i=worker;i<batch.size();i+=parallel){
                        var item=batch.get(i);
                        long ts=System.nanoTime();
                        var result=search.search(item.q);
                        long elapsed=System.nanoTime()-ts;
                        if(new HashSet<>(result).size()!=result.size()||result.size()>50)throw new AssertionError("重复结果或数量超限");
                        log[i]=line(tag,i,item,elapsed,result);
                    }
                    return 0;
                }));
            }
            long start=cpu(), now=System.nanoTime();
            latch.countDown();
            for(var job:jobs)job.get();
            long elapsed=System.nanoTime()-now;
            long cost=cpu()-start;
            System.out.println("STATS\t"+tag+"\t"+batch.size()+"\t"+elapsed+"\t"+cost);
            for(String s:log)System.out.println("ROW\t"+s);
        }
    }
    public static void main(String[] args)throws Exception{
        String arm=args[0];int reps=Integer.parseInt(args[1]);
        long init=System.nanoTime();
        try(Engine e=switch(arm){
            case "A","F","OFF" -> original(arm.equals("F"));
            default -> (Engine)Class.forName("Candidate").getDeclaredConstructor(String.class).newInstance(arm);
        }){
            var first=e.search("Rage Your Dream");
            System.out.println("FIRST\t"+(System.nanoTime()-init)+"\t"+first);
            run(e,"quality",cases,1);
            var basket=new ArrayList<Query>();
            // 固定混合查询串，包含零命中、短词、中文、英文与错字。所有组顺序一致。
            var queries=List.of("小苹果","Rage Your Dream","5:20","Sunflower","小苹","Rage Your","Sunflow","5:2",
                    "Rgae Your Dream","小苹菓","Sunflawer","Rage Your Drem","RYD","苹果","Your Dream","Qzxvj4476");
            for(int j=0;j<reps;j++)for(String q:queries)basket.add(cases.stream().filter(i->i.q.equals(q)).findFirst().orElseThrow());
            Collections.shuffle(basket,new Random(Fixture.SEED));
            run(e,"warm1",basket,1);run(e,"warm4",basket,4);
        }
    }
}
