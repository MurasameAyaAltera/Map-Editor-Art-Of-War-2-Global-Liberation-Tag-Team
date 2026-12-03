import aowtool.ClassPatcher; import java.nio.file.*; import java.util.Arrays;
public class T { public static void main(String[] a) throws Exception {
 byte[] o=Files.readAllBytes(Paths.get("h_orig.class")), ref=Files.readAllBytes(Paths.get("h_ref.class"));
 System.out.println("orig has: "+ClassPatcher.hasEnemyProduction(o)+" ref has: "+ClassPatcher.hasEnemyProduction(ref)+" ref native: "+ClassPatcher.hasNativeEnemyProduction(ref));
 byte[] r=ClassPatcher.patchEnemyProduction(o);
 System.out.println("len "+r.length+" ref "+ref.length+" identik: "+Arrays.equals(r,ref));
 byte[] r2=ClassPatcher.patchEnemyProduction(r); System.out.println("idempoten: "+(r2==r||Arrays.equals(r2,r)));
 byte[] n=new byte[ref.length]; System.arraycopy(ref,0,n,0,ref.length);
 // native detection without marker: blank the marker
 String m="aowmod.enemyprod"; byte[] mb=m.getBytes(); for(int i=0;i+mb.length<=n.length;i++){boolean ok=true;for(int j=0;j<mb.length;j++)if(n[i+j]!=mb[j]){ok=false;break;} if(ok){n[i]='x';}}
 System.out.println("native tanpa marker: "+ClassPatcher.hasEnemyProduction(n)+" / asli native? "+ClassPatcher.hasNativeEnemyProduction(o));
 try{ ClassPatcher.patchEnemyProduction(Files.readAllBytes(Paths.get("cf.py"))); }catch(Exception e){System.out.println("tolak non-class: "+e.getClass().getSimpleName());}
 Files.write(Paths.get("h_java_out.class"), r);
}}
