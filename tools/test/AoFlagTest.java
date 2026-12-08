import aowtool.*;
import java.nio.file.*;
import java.util.*;
public class AoFlagTest {
  static int u2(byte[] b,int o){return ((b[o]&255)<<8)|(b[o+1]&255);}
  public static void main(String[] a) throws Exception {
    byte[] e = Files.readAllBytes(Paths.get(a[0]));
    // find method ao()V flags by brute parse via patcher helper: locate by scanning methods
    byte[] r = CustomCampaignPatcher.patchEClass(e);
    System.out.println("idempotent on new jar: " + (r == e || Arrays.equals(r, e)));
    // clear public flag on ao()V
    int cp = 10; int n = u2(e, 8); String[] utf = new String[n];
    for (int i=1;i<n;i++){ int t=e[cp]&255; cp++; switch(t){case 1:{int l=u2(e,cp);utf[i]=new String(e,cp+2,l,"ISO-8859-1");cp+=2+l;break;} case 3:case 4:case 9:case 10:case 11:case 12:cp+=4;break; case 5:case 6:cp+=8;i++;break; case 7:case 8:cp+=2;break; default: throw new Exception("tag "+t);} }
    cp+=6; int ic=u2(e,cp); cp+=2+2*ic; int fc=u2(e,cp); cp+=2; for(int i=0;i<fc;i++){cp+=6;int ac=u2(e,cp);cp+=2;for(int k=0;k<ac;k++){cp+=6+(int)(((e[cp+2]&255L)<<24)|((e[cp+3]&255)<<16)|((e[cp+4]&255)<<8)|(e[cp+5]&255));}}
    int mc=u2(e,cp); cp+=2; byte[] w=e.clone(); boolean done=false;
    for(int i=0;i<mc;i++){ String nm=utf[u2(e,cp+2)],ds=utf[u2(e,cp+4)]; if(nm.equals("ao")&&ds.equals("()V")){ int fl=u2(w,cp); System.out.println("ao flags="+Integer.toHexString(fl)); int nf=(fl&~1)|2; w[cp]=(byte)(nf>>8); w[cp+1]=(byte)nf; done=true;} int ac=u2(e,cp+6); cp+=8; for(int k=0;k<ac;k++){cp+=6+(int)(((e[cp+2]&255L)<<24)|((e[cp+3]&255)<<16)|((e[cp+4]&255)<<8)|(e[cp+5]&255));} }
    byte[] fixed = CustomCampaignPatcher.patchEClass(w);
    System.out.println("found ao: "+done+", restored identical to jar e.class: " + Arrays.equals(fixed, e));
  }
}
