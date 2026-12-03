import aowtool.*; import java.io.*; import java.nio.file.*; import java.util.*; import java.util.zip.*;
public class JT { 
 static byte[] hOf(byte[] jar) throws Exception { ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(jar)); ZipEntry e; while((e=z.getNextEntry())!=null) if(e.getName().equals("h.class")){ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] b=new byte[8192];int n;while((n=z.read(b))>0)o.write(b,0,n);return o.toByteArray();} return null; }
 public static void main(String[] a) throws Exception {
  byte[] helper=null; try(ZipFile zf=new ZipFile("stock.jar")){ helper=zf.getInputStream(zf.getEntry("crk/Maps.class")).readAllBytes(); }
  JarProject p=new JarProject(new FileInputStream("stock.jar"),helper);
  System.out.println("maps="+p.maps.size()+" hasEnemyProducers(antes)="+p.hasEnemyProducers());
  ByteArrayOutputStream o=new ByteArrayOutputStream(); p.write(o);
  byte[] h1=hOf(o.toByteArray()); byte[] ref=Files.readAllBytes(Paths.get("../h_ref.class"));
  System.out.println("tanpa bangunan flip: h.class dipatch? "+ClassPatcher.hasEnemyProduction(h1)+" ; sama dgn Tahap3: "+Arrays.equals(h1,ref));
  // tambah Infantry Center musuh (UI 102)
  AowMap m=p.maps.get(p.maps.size()-1).map; String[] err=new String[1]; int idx=-1; 
  outer: for(int y=0;y<m.height-3&&idx<0;y++)for(int x=0;x<m.width-3;x++){ idx=m.addBuilding(102,x,y,0,err); if(idx>=0)break outer; }
  System.out.println("tambah 102: idx="+idx+" "+(idx>=0?Arrays.toString(m.buildings.get(idx)):err[0])+" hasEnemyProducers="+p.hasEnemyProducers());
  o=new ByteArrayOutputStream(); p.write(o); byte[] h2=hOf(o.toByteArray());
  System.out.println("h.class dipatch="+ClassPatcher.hasEnemyProduction(h2)+" spawn="+ClassPatcher.hasSpawnFlag(h2)+" sama dgn Tahap3: "+Arrays.equals(h2,ref)+" len="+h2.length);
  Files.write(Paths.get("out_stock_patched.jar"),o.toByteArray());
  // JAR sudah dipatch Tahap 3 -> tidak berubah
  byte[] helper2=helper; JarProject q=new JarProject(new FileInputStream("/mnt/user-data/uploads/AoW_2_Green_Build_EnemyProd.jar"),helper2);
  o=new ByteArrayOutputStream(); q.write(o); System.out.println("JAR Tahap3 -> h.class sama: "+Arrays.equals(hOf(o.toByteArray()),ref));
 }}
