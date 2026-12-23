import java.util.Arrays;
import java.util.Locale;

/** 重放全部标签，计算返回列表（最多 50 首）的 MRR。不代替计时轮。 */
public class RankAudit {
    public static void main(String[] args) throws Exception {
        String arm=args[0];
        try (Eval.Engine engine = switch (arm) {
            case "A", "F" -> Eval.original(arm.equals("F"));
            default -> (Eval.Engine)Class.forName("Candidate").getDeclaredConstructor(String.class).newInstance(arm);
        }) {
            int i=0;
            for (var q: Eval.cases) {
                var ids=engine.search(q.q());
                int rank=0;
                String rr="";
                if (!q.ids().equals("-")) {
                    var expected=Arrays.stream(q.ids().split(",")).map(Integer::valueOf).toList();
                    for(int j=0;j<ids.size();j++) if(expected.contains(ids.get(j))) {rank=j+1; break;}
                    rr=Double.toString(rank==0?0:1.0/rank);
                }
                System.out.printf(Locale.ROOT,"RANK\t%s\t%s\t%d\t%s\t%s\t%d\t%s\t%s%n",
                        args[1],arm,i++,q.q().length()>300?"z×4096":q.q(),q.ids(),rank,rr,ids);
            }
        }
    }
}
