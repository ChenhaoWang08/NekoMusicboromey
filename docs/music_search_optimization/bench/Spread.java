import java.util.*;
/** 跨全目录等宽抽样，固定四类单编辑变换。保留所有观察，不以结果筛样。 */
public class Spread {
    public static void main(String[] args) throws Exception {
        int n=Integer.parseInt(args[1]);
        int count=256;
        try (Eval.Engine engine=args[0].equals("F") ? Eval.original(true) : new Candidate(args[0])) {
            SplittableRandom r = new SplittableRandom(Long.parseLong(args[2]));
            var batch=new ArrayList<Eval.Query>();
            for(int i=0;i<count;i++) {
                int id=24*(i*(n/24-3)/count+2)+12+r.nextInt(12);
                String title=Fixture.title(id);
                int[] cp=title.codePoints().toArray();
                int pos=r.nextInt(cp.length-1);
                String left=new String(cp,0,pos);
                String right=new String(cp,pos+1,cp.length-pos-1);
                String error=switch(i%4) {
                    case 0 -> left+(cp[pos]=='q'?'v':'q')+right;
                    case 1 -> left+right;
                    case 2 -> left+"q"+Character.toString(cp[pos])+right;
                    default -> left+Character.toString(cp[pos+1])+Character.toString(cp[pos])
                                  +new String(cp,pos+2,cp.length-pos-2);
                };
                batch.add(new Eval.Query("S","exact",title,""+id));
                batch.add(new Eval.Query("S",new String[]{"replace","delete","insert","transpose"}[i%4],error,""+id));
            }
            Eval.run(engine,"spread",batch,1);
        }
    }
}
