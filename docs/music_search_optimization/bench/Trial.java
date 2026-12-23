package com.neko.music.search;
import java.sql.*;
import java.util.*;
import static com.neko.music.search.TitleIndex.*;

/** 仅用于实验，统计特征永远不会进入线上路径。 */
public final class Trial {
    public static void build(Connection db,Connection master,String arm) throws Exception {
        boolean grams=!arm.equals("B");
        create(db,grams);
        db.setAutoCommit(false);
        try (Statement st=master.createStatement();ResultSet rs=st.executeQuery("SELECT id,title FROM music ORDER BY id")) {
            while (rs.next()) {
                int id=rs.getInt(1);
                put(db,id,id,rs.getString(2),grams);
                if (id%5000==0) db.commit();
            }
            db.commit();
        }
        db.setAutoCommit(true);
    }
    public static void update(Connection db,String arm,int id,String raw)throws Exception {
        put(db,id,id,raw,!arm.equals("B"));
    }
    public static List<Hit> run(Connection db,String arm,String q)throws Exception {
        if (q.isBlank()||q.codePointCount(0,q.length())>MAX_QUERY) return List.of();
        String key=normalize(q), alias=alias(key);
        if(key.isBlank()) return List.of();
        var rows=new LinkedHashMap<Integer,Row>();
        direct(db,rows,q,key,alias);
        boolean full=!rows.isEmpty() && !key.contains(":");
        if(!full) {
            prefix(db,rows,key);
            if(!arm.equals("B")) grams(db,rows,key.codePoints().toArray(),arm.equals("E"));
        }
        var hits=rank(q,key,alias,rows,!arm.equals("B"));
        if (Set.of("Pair","And","Reverse","Both").contains(arm) && hits.isEmpty()
                && key.length()<=64 && key.codePoints().anyMatch(Character::isLetter)) {
            int[] cp=key.codePoints().toArray();
            if (cp.length>=3) {
                int n=cp.length<7 ? 1 : (arm.equals("Pair") ? 2 : 3);
                for(int i=0;i<Math.min(6,cp.length-n);i++){
                    int p=i*(cp.length-n-1)/Math.min(5,cp.length-n-1);
                    int b=(p+cp.length/2)%(cp.length-n+1);
                    if (!arm.equals("Reverse")) postings(db,rows,gram(cp,p,n)+" AND "+gram(cp,b,n));
                    if (arm.equals("Both") || arm.equals("Reverse")) {
                        collect(db,rows,"doc IN (SELECT rowid FROM title_postings WHERE title_postings MATCH ? ORDER BY rowid DESC LIMIT 64)",gram(cp,p,n));
                    }
                }
                hits=rank(q,key,alias,rows,true);
            }
        }
        if(arm.equals("D")){
            var coords=new HashMap<Integer,Double>();
            for(Hit h:hits) coords.put(h.id(),difference(key,rows.get(h.id()).norm()));
            // 同一层级内，统计距离参与次级排序，保持原始准确命中优先。
            hits.sort(Comparator.comparingInt(Hit::tier).reversed()
                .thenComparingDouble(h->coords.get(h.id())).thenComparing(ORDER));
        }
        return hits;
    }
    private static void grams(Connection db, Map<Integer, Row> rows, int[] q, boolean anchored) throws SQLException {
        Set<String> probes = probes(q);
        if (anchored && probes.size() > 1) {
            postings(db,rows,String.join(" AND ",probes));
            if (rows.values().stream().anyMatch(r -> r.norm().contains(new String(q,0,q.length)))) return;
        }
        if (anchored && probes.size() >= 4) {
            var p = new ArrayList<>(probes);
            for (int i=0;i<p.size();i+=2)
                postings(db,rows,String.join(" AND ",p.subList(i,Math.min(i+2,p.size()))));
        } else {
            for (String p:probes) postings(db,rows,p);
        }
    }

    static double difference(String a,String b) {
        int[] x=a.codePoints().toArray(), y=b.codePoints().toArray();
        double ax=Arrays.stream(x).average().orElse(0), ay=Arrays.stream(y).average().orElse(0);
        double vx=0,vy=0,mse=0,delta=0;
        for(int ch:x)vx+=(ch-ax)*(ch-ax);
        for(int ch:y)vy+=(ch-ay)*(ch-ay);
        int n=Math.min(x.length,y.length);
        for(int i=0;i<n;i++){
            double d=x[i]-y[i];
            mse+=d*d;
            if(i>0)delta+=Math.abs(d-(x[i-1]-y[i-1]));
        }
        return Math.abs(ax-ay)+Math.abs(Math.sqrt(vx/x.length)-Math.sqrt(vy/y.length))
            +Math.sqrt(mse/n)+delta/Math.max(1,n-1)+Math.abs(x.length-y.length);
    }
}
