import aowtool.*;
import java.nio.file.*;
import java.util.*;
public class Quality {
  static int blockedPct(AowMap m, Passability p) { AowMap c = m.copy(); c.syncPassability(p); int b=0; for (int y=0;y<c.height;y++) for (int x=0;x<c.width;x++) if (c.isBlocked(x,y)) b++; return 100*b/(c.width*c.height); }
  // number of separate open regions larger than 20 cells, and share of open cells in the biggest one
  static int[] regions(AowMap m, Passability p) {
    AowMap c = m.copy(); c.syncPassability(p); int w=c.width,h=c.height; int[] id=new int[w*h]; Arrays.fill(id,-1); int n=0; List<Integer> sz=new ArrayList<Integer>(); int open=0;
    for (int s=0;s<w*h;s++){ if (c.isBlocked(s%w,s/w)) continue; open++; if(id[s]>=0) continue; ArrayDeque<Integer> q=new ArrayDeque<Integer>(); q.add(s); id[s]=n; int k=0; while(!q.isEmpty()){int i=q.poll();k++; int[] nb={i%w>0?i-1:-1,i%w<w-1?i+1:-1,i-w,i+w}; for(int j:nb) if(j>=0&&j<w*h&&!c.isBlocked(j%w,j/w)&&id[j]<0){id[j]=n;q.add(j);}} sz.add(k); n++; }
    int big=0, largest=0; for(int k:sz){ if(k>=20) big++; largest=Math.max(largest,k);} return new int[]{big, open==0?0:100*largest/open};
  }
  public static void main(String[] a) throws Exception {
    String dir=a[0]; Passability p = new Passability(Files.readAllBytes(Paths.get(dir,"d0")), Files.readAllBytes(Paths.get(dir,"ml")));
    int seeds=Integer.parseInt(a[1]);
    long[] sumStock=new long[3], sumOld=new long[3], sumNew=new long[3]; int n=0;
    System.out.println("map   stock(blk% regs main%)   lama(blk% regs main%)   terencana(blk% regs main%)   [-Dlayout=1 Mountain, 2 Forest]");
    for (int i=1;i<=15;i++) {
      byte[] raw=Files.readAllBytes(Paths.get(dir,"map"+i));
      AowMap st=AowMap.parse(raw);
      if (st.tileset>1) continue;
      int sb=blockedPct(st,p); int[] sr=regions(st,p);
      long ob=0,nb=0,or_=0,nr=0,om=0,nm=0;
      for (int s=0;s<seeds;s++) for (int mode=0;mode<2;mode++) {
        AowMap m=AowMap.parse(raw); RandomGen.Options o=new RandomGen.Options(); o.terrain=true;o.objects=true; o.seed=s*77+i; o.designed=mode==1; o.layout=Integer.getInteger("layout",0); o.forest=Integer.getInteger("forest",o.forest); o.rock=Integer.getInteger("rock",o.rock); o.water=Integer.getInteger("water",o.water);
        RandomGen.generate(m,p,o);
        int b=blockedPct(m,p); int[] r=regions(m,p);
        if (mode==0){ob+=b;or_+=r[0];om+=r[1];} else {nb+=b;nr+=r[0];nm+=r[1];}
      }
      System.out.printf("map%-2d  %3d%%  %2d  %3d%%        %3d%%  %2d  %3d%%        %3d%%  %2d  %3d%%%n", i, sb, sr[0], sr[1], ob/seeds, or_/seeds, om/seeds, nb/seeds, nr/seeds, nm/seeds);
      sumStock[0]+=sb; sumOld[0]+=ob/seeds; sumNew[0]+=nb/seeds; n++;
    }
    System.out.printf("rata-rata blokir: stock %d%%, lama %d%%, terencana %d%%%n", sumStock[0]/n, sumOld[0]/n, sumNew[0]/n);
  }
}
